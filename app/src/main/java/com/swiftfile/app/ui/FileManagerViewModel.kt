package com.swiftfile.app.ui

import android.app.Application
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.swiftfile.app.core.CoreResult
import com.swiftfile.app.core.FileEntry
import com.swiftfile.app.core.RustCore
import com.swiftfile.app.core.SortField
import com.swiftfile.app.core.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ClipboardMode { NONE, COPY, CUT }

data class Crumb(val name: String, val path: String)

/** Everything the Material 3 UI renders comes from this single immutable state. */
data class FileManagerUiState(
    val currentPath: String = "",
    val entries: List<FileEntry> = emptyList(),
    val totalFiles: Int = 0,
    val totalDirs: Int = 0,
    val totalSize: Long = 0L,
    val listingElapsedMs: Double = 0.0,
    val loading: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val sortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true,
    val showHidden: Boolean = false,
    // Live search
    val searchActive: Boolean = false,
    val query: String = "",
    val searchResults: List<FileEntry> = emptyList(),
    val searching: Boolean = false,
    val searchTruncated: Boolean = false,
    val searchScanned: Long = 0L,
    val searchElapsedMs: Double = 0.0,
    // Selection & clipboard
    val selectedPaths: Set<String> = emptySet(),
    val clipboard: List<String> = emptyList(),
    val clipboardMode: ClipboardMode = ClipboardMode.NONE,
    // Storage breakdown bottom sheet
    val breakdownSheetVisible: Boolean = false,
    val breakdownLoading: Boolean = false,
    val breakdown: StorageBreakdown? = null,
) {
    val breadcrumbs: List<Crumb> get() = buildCrumbs(currentPath)
    val canGoUp: Boolean get() = currentPath.isNotEmpty() && currentPath != "/"
}

private data class BatchSummary(
    val succeeded: Int = 0,
    val failed: Int = 0,
    val bytes: Long = 0L,
    val lastError: String? = null,
)

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(FileManagerUiState())
    val state: StateFlow<FileManagerUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val backStack = ArrayDeque<String>()
    private var searchJob: Job? = null
    private var loadJob: Job? = null
    private var initialized = false

    // -----------------------------------------------------------------------
    // Navigation & listing
    // -----------------------------------------------------------------------

    private fun defaultRoot(): String {
        val external = Environment.getExternalStorageDirectory()?.absolutePath
        return if (!external.isNullOrBlank()) external else "/storage/emulated/0"
    }

    /** Called once storage access is granted. */
    fun loadInitial() {
        if (initialized) return
        initialized = true
        _state.update { it.copy(currentPath = defaultRoot()) }
        refresh()
    }

    fun refresh() {
        val path = _state.value.currentPath
        if (path.isEmpty()) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val snapshot = _state.value
            val result = withContext(Dispatchers.IO) {
                RustCore.listDirectory(path, snapshot.sortField, snapshot.sortAscending, snapshot.showHidden)
            }
            when (result) {
                is CoreResult.Ok -> _state.update { st ->
                    if (st.currentPath != path) st
                    else st.copy(
                        entries = result.value.entries,
                        totalFiles = result.value.totalFiles,
                        totalDirs = result.value.totalDirs,
                        totalSize = result.value.totalSize,
                        listingElapsedMs = result.value.elapsedMs,
                        loading = false,
                        error = null,
                    )
                }
                is CoreResult.Err -> _state.update { st ->
                    if (st.currentPath != path) st
                    else st.copy(loading = false, entries = emptyList(), error = result.message)
                }
            }
        }
    }

    fun navigateTo(path: String) {
        val current = _state.value.currentPath
        if (path == current) return
        if (current.isNotEmpty()) backStack.addLast(current)
        searchJob?.cancel()
        RustCore.cancelSearch()
        _state.update {
            it.copy(
                currentPath = path,
                searchActive = false,
                query = "",
                searchResults = emptyList(),
                searching = false,
                searchTruncated = false,
                selectedPaths = emptySet(),
                loading = true,
                error = null,
            )
        }
        refresh()
    }

    /** Goes back through the visited-folder stack, then falls back to the parent folder. */
    fun navigateUp() {
        val current = _state.value.currentPath
        if (current.isEmpty() || current == "/") return
        searchJob?.cancel()
        RustCore.cancelSearch()
        if (backStack.isNotEmpty()) {
            val previous = backStack.removeLast()
            _state.update {
                it.copy(
                    currentPath = previous,
                    searchActive = false,
                    query = "",
                    searchResults = emptyList(),
                    searching = false,
                    searchTruncated = false,
                    selectedPaths = emptySet(),
                    loading = true,
                    error = null,
                )
            }
            refresh()
            return
        }
        val parent = File(current).parent
        if (parent != null && parent != current) navigateTo(parent)
    }

    fun openEntry(entry: FileEntry) {
        if (entry.isDir) navigateTo(entry.path)
    }

    // -----------------------------------------------------------------------
    // Sorting / hidden files
    // -----------------------------------------------------------------------

    fun setSort(field: SortField) {
        _state.update { it.copy(sortField = field) }
        refresh()
        rerunSearchIfNeeded()
    }

    fun toggleSortDirection() {
        _state.update { it.copy(sortAscending = !it.sortAscending) }
        refresh()
        rerunSearchIfNeeded()
    }

    fun toggleShowHidden() {
        _state.update { it.copy(showHidden = !it.showHidden) }
        refresh()
        rerunSearchIfNeeded()
    }

    // -----------------------------------------------------------------------
    // Live search (debounced, recursive, cancellable)
    // -----------------------------------------------------------------------

    fun openSearch() {
        _state.update {
            it.copy(
                searchActive = true,
                query = "",
                searchResults = emptyList(),
                searching = false,
                searchTruncated = false,
                selectedPaths = emptySet(),
            )
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        RustCore.cancelSearch()
        _state.update {
            it.copy(
                searchActive = false,
                query = "",
                searchResults = emptyList(),
                searching = false,
                searchTruncated = false,
            )
        }
    }

    fun clearQuery() {
        searchJob?.cancel()
        RustCore.cancelSearch()
        _state.update {
            it.copy(query = "", searchResults = emptyList(), searching = false, searchTruncated = false)
        }
    }

    fun onQueryChange(newQuery: String) {
        _state.update { if (it.searchActive) it.copy(query = newQuery) else it.copy(searchActive = true, query = newQuery) }
        runSearch(newQuery, debounceMs = 180)
    }

    private fun rerunSearchIfNeeded() {
        val st = _state.value
        if (st.searchActive && st.query.isNotBlank()) runSearch(st.query, debounceMs = 0)
    }

    private fun runSearch(query: String, debounceMs: Long) {
        searchJob?.cancel()
        RustCore.cancelSearch()
        if (query.isBlank()) {
            _state.update { it.copy(searchResults = emptyList(), searching = false, searchTruncated = false, searchScanned = 0, searchElapsedMs = 0.0) }
            return
        }
        val root = _state.value.currentPath
        val includeHidden = _state.value.showHidden
        _state.update { it.copy(searching = true) }
        searchJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            val result = withContext(Dispatchers.IO) {
                RustCore.search(root, query, maxResults = 300, maxDepth = 12, includeHidden = includeHidden)
            }
            if (!isActive) return@launch
            when (result) {
                is CoreResult.Ok -> _state.update { st ->
                    if (st.query != query) st
                    else st.copy(
                        searchResults = result.value.items,
                        searching = false,
                        searchTruncated = result.value.truncated,
                        searchScanned = result.value.scannedCount,
                        searchElapsedMs = result.value.elapsedMs,
                    )
                }
                is CoreResult.Err -> _state.update { it.copy(searching = false) }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Selection
    // -----------------------------------------------------------------------

    fun toggleSelection(path: String) {
        _state.update { st ->
            val selected = if (st.selectedPaths.contains(path)) st.selectedPaths - path else st.selectedPaths + path
            st.copy(selectedPaths = selected)
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedPaths = emptySet()) }
    }

    fun selectAllVisible() {
        val st = _state.value
        val visible = if (st.searchActive && st.query.isNotBlank()) st.searchResults else st.entries
        _state.update { it.copy(selectedPaths = visible.map { e -> e.path }.toSet()) }
    }

    // -----------------------------------------------------------------------
    // Clipboard (copy / cut / paste)
    // -----------------------------------------------------------------------

    fun copySelection() {
        val selected = _state.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        _state.update {
            it.copy(
                clipboard = selected,
                clipboardMode = ClipboardMode.COPY,
                selectedPaths = emptySet(),
            )
        }
        postMessage("Copied ${selected.size} item(s) — pick a folder and paste")
    }

    fun cutSelection() {
        val selected = _state.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        _state.update {
            it.copy(
                clipboard = selected,
                clipboardMode = ClipboardMode.CUT,
                selectedPaths = emptySet(),
            )
        }
        postMessage("Cut ${selected.size} item(s) — pick a folder and paste")
    }

    fun clearClipboard() {
        _state.update { it.copy(clipboard = emptyList(), clipboardMode = ClipboardMode.NONE) }
    }

    fun paste() {
        val snapshot = _state.value
        if (snapshot.clipboard.isEmpty()) return
        val items = snapshot.clipboard
        val destDir = snapshot.currentPath
        val mode = snapshot.clipboardMode
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val summary = withContext(Dispatchers.IO) {
                var succeeded = 0
                var failed = 0
                var bytes = 0L
                var lastError: String? = null
                for (src in items) {
                    val result = if (mode == ClipboardMode.CUT) {
                        RustCore.move(src, destDir)
                    } else {
                        RustCore.copy(src, destDir, overwrite = false)
                    }
                    when (result) {
                        is CoreResult.Ok -> {
                            succeeded++
                            bytes += result.value.bytes
                        }
                        is CoreResult.Err -> {
                            failed++
                            lastError = result.message
                        }
                    }
                }
                BatchSummary(succeeded, failed, bytes, lastError)
            }
            _state.update { st ->
                st.copy(
                    busy = false,
                    clipboard = if (mode == ClipboardMode.CUT) emptyList() else st.clipboard,
                    clipboardMode = if (mode == ClipboardMode.CUT) ClipboardMode.NONE else st.clipboardMode,
                )
            }
            val verb = if (mode == ClipboardMode.CUT) "Moved" else "Copied"
            postMessage(
                if (summary.failed == 0) {
                    "$verb ${summary.succeeded} item(s) • ${formatBytes(summary.bytes)}"
                } else {
                    "${summary.succeeded} succeeded, ${summary.failed} failed: ${summary.lastError ?: "unknown error"}"
                }
            )
            reloadAfterChange()
        }
    }

    // -----------------------------------------------------------------------
    // Create / rename / delete
    // -----------------------------------------------------------------------

    fun createFolder(name: String) {
        val parent = _state.value.currentPath
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) { RustCore.createFolder(parent, name) }
            _state.update { it.copy(busy = false) }
            when (result) {
                is CoreResult.Ok -> {
                    postMessage("Folder \"${result.value.name}\" created")
                    reloadAfterChange()
                }
                is CoreResult.Err -> postMessage("Could not create folder: ${result.message}")
            }
        }
    }

    fun createFile(name: String) {
        val parent = _state.value.currentPath
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) { RustCore.createFile(parent, name) }
            _state.update { it.copy(busy = false) }
            when (result) {
                is CoreResult.Ok -> {
                    postMessage("File \"${result.value.name}\" created")
                    reloadAfterChange()
                }
                is CoreResult.Err -> postMessage("Could not create file: ${result.message}")
            }
        }
    }

    fun renameEntry(path: String, newName: String) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) { RustCore.rename(path, newName) }
            _state.update { it.copy(busy = false) }
            when (result) {
                is CoreResult.Ok -> {
                    postMessage("Renamed to \"${result.value.name}\"")
                    reloadAfterChange()
                }
                is CoreResult.Err -> postMessage("Could not rename: ${result.message}")
            }
        }
    }

    fun deletePaths(paths: List<String>) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val summary = withContext(Dispatchers.IO) {
                var succeeded = 0
                var failed = 0
                var freed = 0L
                var lastError: String? = null
                for (path in paths) {
                    when (val result = RustCore.delete(path)) {
                        is CoreResult.Ok -> {
                            succeeded++
                            freed += result.value.freedBytes
                        }
                        is CoreResult.Err -> {
                            failed++
                            lastError = result.message
                        }
                    }
                }
                BatchSummary(succeeded, failed, freed, lastError)
            }
            _state.update { st ->
                st.copy(
                    busy = false,
                    selectedPaths = st.selectedPaths - paths.toSet(),
                    clipboard = st.clipboard.filterNot { paths.contains(it) },
                )
            }
            postMessage(
                if (summary.failed == 0) {
                    "Deleted ${summary.succeeded} item(s) • freed ${formatBytes(summary.bytes)}"
                } else {
                    "${summary.succeeded} deleted, ${summary.failed} failed: ${summary.lastError ?: "unknown error"}"
                }
            )
            reloadAfterChange()
        }
    }

    // -----------------------------------------------------------------------
    // Storage breakdown sheet
    // -----------------------------------------------------------------------

    fun openStorageBreakdown() {
        val path = _state.value.currentPath
        _state.update { it.copy(breakdownSheetVisible = true) }
        analyzeStorage(path)
    }

    fun closeStorageBreakdown() {
        _state.update { it.copy(breakdownSheetVisible = false) }
    }

    fun analyzeStorage(path: String = _state.value.currentPath) {
        viewModelScope.launch {
            _state.update { it.copy(breakdownLoading = true, breakdown = null) }
            val result = withContext(Dispatchers.IO) { RustCore.storageBreakdown(path) }
            when (result) {
                is CoreResult.Ok -> _state.update { it.copy(breakdownLoading = false, breakdown = result.value) }
                is CoreResult.Err -> {
                    _state.update { it.copy(breakdownLoading = false, breakdown = null) }
                    postMessage("Analysis failed: ${result.message}")
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private fun reloadAfterChange() {
        refresh()
        rerunSearchIfNeeded()
    }

    fun postMessage(message: String) {
        _messages.tryEmit(message)
    }
}

/** Breadcrumb trail; collapses /storage/emulated/0 into a single "Internal" crumb. */
fun buildCrumbs(path: String): List<Crumb> {
    if (path.isEmpty()) return emptyList()
    val crumbs = mutableListOf<Crumb>()
    val internalRoot = "/storage/emulated/0"
    var base: String
    var rest: String
    if (path == internalRoot || path.startsWith("$internalRoot/")) {
        crumbs.add(Crumb("Internal", internalRoot))
        base = internalRoot
        rest = path.removePrefix(internalRoot)
    } else if (path == "/") {
        crumbs.add(Crumb("Device", "/"))
        return crumbs
    } else {
        crumbs.add(Crumb("Device", "/"))
        base = ""
        rest = path
    }
    for (segment in rest.split('/')) {
        if (segment.isEmpty()) continue
        base = if (base == "/" || base.isEmpty()) "/$segment" else "$base/$segment"
        crumbs.add(Crumb(segment, base))
    }
    return crumbs
}

/** User-facing title for a folder path. */
fun folderTitle(path: String): String = when {
    path.isEmpty() -> "SwiftFile"
    path == "/" -> "Device"
    path == "/storage/emulated/0" -> "Internal storage"
    else -> path.substringAfterLast('/').ifEmpty { path }
}
