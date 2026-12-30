package com.swiftfile.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swiftfile.app.core.FileEntry
import com.swiftfile.app.core.SortField

// ---------------------------------------------------------------------------
// Dialog state
// ---------------------------------------------------------------------------

private sealed interface SwiftFileDialog {
    data object NewFolder : SwiftFileDialog
    data object NewFile : SwiftFileDialog
    data class Rename(val entry: FileEntry) : SwiftFileDialog
    data class Delete(val paths: List<String>, val names: List<String>, val hasFolder: Boolean) : SwiftFileDialog
}

private data class Tone(val container: Color, val content: Color)

private data class FileVisual(val icon: ImageVector, val container: Color, val content: Color)

@Composable
private fun categoryTone(key: String): Tone {
    val scheme = MaterialTheme.colorScheme
    return when (key) {
        "images" -> Tone(scheme.tertiaryContainer, scheme.onTertiaryContainer)
        "videos" -> Tone(scheme.secondaryContainer, scheme.onSecondaryContainer)
        "audio" -> Tone(scheme.tertiaryContainer, scheme.onTertiaryContainer)
        "documents" -> Tone(scheme.primaryContainer, scheme.onPrimaryContainer)
        "archives" -> Tone(scheme.secondaryContainer, scheme.onSecondaryContainer)
        "apps" -> Tone(scheme.primaryContainer, scheme.onPrimaryContainer)
        "code" -> Tone(scheme.secondaryContainer, scheme.onSecondaryContainer)
        else -> Tone(scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
    }
}

private fun categoryIcon(key: String): ImageVector = when (key) {
    "images" -> Icons.Rounded.Image
    "videos" -> Icons.Rounded.Movie
    "audio" -> Icons.Rounded.Audiotrack
    "documents" -> Icons.Rounded.Description
    "archives" -> Icons.Rounded.FolderZip
    "apps" -> Icons.Rounded.Android
    "code" -> Icons.Rounded.Code
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

@Composable
private fun fileVisual(entry: FileEntry): FileVisual {
    val scheme = MaterialTheme.colorScheme
    if (entry.isDir) {
        return FileVisual(Icons.Rounded.Folder, scheme.primaryContainer, scheme.onPrimaryContainer)
    }
    val key = categoryFor(entry.extension)
    val tone = categoryTone(key)
    return FileVisual(categoryIcon(key), tone.container, tone.content)
}

// ---------------------------------------------------------------------------
// Main Material 3 screen
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FileManagerScreen(
    viewModel: FileManagerViewModel,
    darkTheme: Boolean?,
    onCycleTheme: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    var dialog by remember { mutableStateOf<SwiftFileDialog?>(null) }
    var fabMenuOpen by remember { mutableStateOf(false) }

    // Entries currently selected (search results included) for Share / Rename / Delete.
    val entryByPath = remember(state.entries, state.searchResults) {
        (state.entries + state.searchResults).associateBy { it.path }
    }
    val selectedEntries = state.selectedPaths.mapNotNull { entryByPath[it] }

    val openEntry: (FileEntry) -> Unit = { entry ->
        when {
            state.selectedPaths.isNotEmpty() -> viewModel.toggleSelection(entry.path)
            entry.isDir -> viewModel.navigateTo(entry.path)
            else -> openFileWithSystem(context, entry, viewModel::postMessage)
        }
    }
    val selectEntry: (FileEntry) -> Unit = { entry -> viewModel.toggleSelection(entry.path) }

    // System back: close sheet → clear selection → close search → go up.
    BackHandler(
        enabled = state.breakdownSheetVisible || state.selectedPaths.isNotEmpty() || state.searchActive || state.canGoUp
    ) {
        when {
            state.breakdownSheetVisible -> viewModel.closeStorageBreakdown()
            state.selectedPaths.isNotEmpty() -> viewModel.clearSelection()
            state.searchActive -> viewModel.closeSearch()
            else -> viewModel.navigateUp()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            when {
                state.searchActive -> SearchTopBar(
                    query = state.query,
                    onQueryChange = viewModel::onQueryChange,
                    onClose = viewModel::closeSearch,
                    onClear = viewModel::clearQuery,
                )

                state.selectedPaths.isNotEmpty() -> SelectionTopBar(
                    count = state.selectedPaths.size,
                    onClose = viewModel::clearSelection,
                    onSelectAll = viewModel::selectAllVisible,
                )

                else -> MainTopBar(
                    title = folderTitle(state.currentPath),
                    canGoUp = state.canGoUp,
                    onUp = viewModel::navigateUp,
                    onSearch = viewModel::openSearch,
                    sortField = state.sortField,
                    sortAscending = state.sortAscending,
                    showHidden = state.showHidden,
                    themeLabel = when (darkTheme) {
                        null -> "System"
                        false -> "Light"
                        true -> "Dark"
                    },
                    onSort = viewModel::setSort,
                    onToggleDirection = viewModel::toggleSortDirection,
                    onToggleHidden = viewModel::toggleShowHidden,
                    onOpenBreakdown = viewModel::openStorageBreakdown,
                    onSelectAll = viewModel::selectAllVisible,
                    onRefresh = viewModel::refresh,
                    onCycleTheme = onCycleTheme,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        bottomBar = {
            if (state.selectedPaths.isNotEmpty()) {
                SelectionBar(
                    canRename = state.selectedPaths.size == 1,
                    onCopy = viewModel::copySelection,
                    onMove = viewModel::cutSelection,
                    onRename = {
                        val first = selectedEntries.firstOrNull()
                        if (first != null) dialog = SwiftFileDialog.Rename(first)
                    },
                    onDelete = {
                        dialog = SwiftFileDialog.Delete(
                            paths = state.selectedPaths.toList(),
                            names = selectedEntries.map { it.name }.ifEmpty { state.selectedPaths.map { p -> p.substringAfterLast('/') } },
                            hasFolder = selectedEntries.any { it.isDir },
                        )
                    },
                    onShare = { shareEntries(context, selectedEntries, viewModel::postMessage) },
                )
            }
        },
        floatingActionButton = {
            if (!state.searchActive && state.selectedPaths.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.clipboard.isNotEmpty()) {
                        ExtendedFloatingActionButton(
                            onClick = viewModel::paste,
                            icon = {
                                Icon(
                                    if (state.clipboardMode == ClipboardMode.CUT) Icons.Rounded.ContentCut else Icons.Rounded.ContentPaste,
                                    contentDescription = null,
                                )
                            },
                            text = { Text("Paste ${state.clipboard.size}") },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Box {
                        if (state.clipboard.isEmpty()) {
                            ExtendedFloatingActionButton(
                                onClick = { fabMenuOpen = true },
                                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                text = { Text("New") },
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else {
                            SmallFloatingActionButton(
                                onClick = { fabMenuOpen = true },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "New")
                            }
                        }
                        DropdownMenu(
                            expanded = fabMenuOpen,
                            onDismissRequest = { fabMenuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("New folder") },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    fabMenuOpen = false
                                    dialog = SwiftFileDialog.NewFolder
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("New file") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null) },
                                onClick = {
                                    fabMenuOpen = false
                                    dialog = SwiftFileDialog.NewFile
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!state.searchActive) {
                BreadcrumbRow(
                    crumbs = state.breadcrumbs,
                    onCrumbClick = { path -> if (path != state.currentPath) viewModel.navigateTo(path) },
                    showHidden = state.showHidden,
                    onToggleHidden = viewModel::toggleShowHidden,
                    sortField = state.sortField,
                    sortAscending = state.sortAscending,
                    onSort = viewModel::setSort,
                    onToggleDirection = viewModel::toggleSortDirection,
                )
                if (state.clipboard.isNotEmpty()) {
                    ClipboardBanner(
                        count = state.clipboard.size,
                        isCut = state.clipboardMode == ClipboardMode.CUT,
                        onPaste = viewModel::paste,
                        onClear = viewModel::clearClipboard,
                    )
                }
            }

            val showProgress = state.loading || state.busy || (state.searchActive && state.searching)
            if (showProgress) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(MaterialTheme.shapes.extraSmall),
                )
            } else {
                Spacer(Modifier.height(4.dp))
            }

            if (state.searchActive) {
                SearchContent(
                    state = state,
                    onOpen = openEntry,
                    onLongPress = selectEntry,
                )
            } else {
                DirectoryContent(
                    state = state,
                    onOpen = openEntry,
                    onLongPress = selectEntry,
                    onRetry = viewModel::refresh,
                )
            }
        }
    }

    // ---- Dialogs (Material 3 AlertDialogs) ----
    when (val current = dialog) {
        is SwiftFileDialog.NewFolder -> NameInputDialog(
            title = "New folder",
            initial = "",
            label = "Folder name",
            confirmLabel = "Create",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                viewModel.createFolder(name)
                dialog = null
            },
        )

        is SwiftFileDialog.NewFile -> NameInputDialog(
            title = "New file",
            initial = "",
            label = "File name",
            confirmLabel = "Create",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                viewModel.createFile(name)
                dialog = null
            },
        )

        is SwiftFileDialog.Rename -> NameInputDialog(
            title = "Rename",
            initial = current.entry.name,
            label = "New name",
            confirmLabel = "Rename",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                viewModel.renameEntry(current.entry.path, name)
                dialog = null
            },
        )

        is SwiftFileDialog.Delete -> DeleteDialog(
            count = current.paths.size,
            names = current.names,
            hasFolder = current.hasFolder,
            onDismiss = { dialog = null },
            onConfirm = {
                viewModel.deletePaths(current.paths)
                dialog = null
            },
        )

        null -> Unit
    }

    // ---- Storage breakdown bottom sheet ----
    if (state.breakdownSheetVisible) {
        ModalBottomSheet(
            onDismissRequest = viewModel::closeStorageBreakdown,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            StorageSheetContent(
                state = state,
                onAnalyze = { viewModel.analyzeStorage() },
                onOpenFolder = { path ->
                    viewModel.closeStorageBreakdown()
                    viewModel.navigateTo(path)
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Top bars
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTopBar(
    title: String,
    canGoUp: Boolean,
    onUp: () -> Unit,
    onSearch: () -> Unit,
    sortField: SortField,
    sortAscending: Boolean,
    showHidden: Boolean,
    themeLabel: String,
    onSort: (SortField) -> Unit,
    onToggleDirection: () -> Unit,
    onToggleHidden: () -> Unit,
    onOpenBreakdown: () -> Unit,
    onSelectAll: () -> Unit,
    onRefresh: () -> Unit,
    onCycleTheme: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }

    CenterAlignedTopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (canGoUp) {
                IconButton(onClick = onUp) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up one folder")
                }
            }
        },
        actions = {
            IconButton(onClick = onSearch) {
                Icon(Icons.Rounded.Search, contentDescription = "Search")
            }
            Box {
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortField.entries.forEach { field ->
                        DropdownMenuItem(
                            text = { Text("Sort by ${field.label.lowercase()}") },
                            leadingIcon = {
                                if (sortField == field) {
                                    Icon(Icons.Rounded.Check, contentDescription = null)
                                } else {
                                    Spacer(Modifier.size(24.dp))
                                }
                            },
                            onClick = {
                                sortMenuOpen = false
                                onSort(field)
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(if (sortAscending) "Ascending" else "Descending") },
                        leadingIcon = {
                            Icon(
                                if (sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            sortMenuOpen = false
                            onToggleDirection()
                        },
                    )
                }
            }
            Box {
                IconButton(onClick = { overflowOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (showHidden) "Hide hidden files" else "Show hidden files") },
                        leadingIcon = {
                            Icon(
                                if (showHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            overflowOpen = false
                            onToggleHidden()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Storage breakdown") },
                        leadingIcon = { Icon(Icons.Rounded.PieChart, contentDescription = null) },
                        onClick = {
                            overflowOpen = false
                            onOpenBreakdown()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Select all") },
                        leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                        onClick = {
                            overflowOpen = false
                            onSelectAll()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Refresh") },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        onClick = {
                            overflowOpen = false
                            onRefresh()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Theme: $themeLabel") },
                        leadingIcon = { Icon(Icons.Rounded.DarkMode, contentDescription = null) },
                        onClick = { onCycleTheme() },
                    )
                }
            }
        },
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    onClear: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
            // Field not attached yet; the user can tap it to focus.
        }
    }
    Surface(color = MaterialTheme.colorScheme.surface) {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onSearch = {},
                    expanded = false,
                    onExpandedChange = {},
                    modifier = Modifier.focusRequester(focusRequester),
                    placeholder = {
                        Text(
                            "Search this folder and subfolders",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close search")
                        }
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = onClear) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                )
            },
            expanded = false,
            onExpandedChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            colors = SearchBarDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        ) {}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
) {
    CenterAlignedTopAppBar(
        title = { Text("$count selected", style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
            }
        },
        actions = {
            IconButton(onClick = onSelectAll) {
                Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            scrolledContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            navigationIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            titleContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            actionIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    )
}

// ---------------------------------------------------------------------------
// Breadcrumbs + quick toggle chips
// ---------------------------------------------------------------------------

@Composable
private fun BreadcrumbRow(
    crumbs: List<Crumb>,
    onCrumbClick: (String) -> Unit,
    showHidden: Boolean,
    onToggleHidden: () -> Unit,
    sortField: SortField,
    sortAscending: Boolean,
    onSort: (SortField) -> Unit,
    onToggleDirection: () -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(crumbs) { index, crumb ->
            val isCurrent = index == crumbs.lastIndex
            AssistChip(
                onClick = { onCrumbClick(crumb.path) },
                label = {
                    Text(
                        crumb.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp),
                    )
                },
                leadingIcon = when {
                    isCurrent -> {
                        {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        }
                    }

                    index == 0 -> {
                        {
                            Icon(
                                Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        }
                    }

                    else -> null
                },
                colors = if (isCurrent) {
                    AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                } else {
                    AssistChipDefaults.assistChipColors()
                },
            )
        }
        item(key = "chip_hidden") {
            FilterChip(
                selected = showHidden,
                onClick = onToggleHidden,
                label = { Text("Hidden") },
                leadingIcon = {
                    Icon(
                        if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
            )
        }
        item(key = "chip_sort") {
            Box {
                AssistChip(
                    onClick = { sortMenuOpen = true },
                    label = {
                        Text("Sort: ${sortField.label} ${if (sortAscending) "↑" else "↓"}")
                    },
                    leadingIcon = {
                        Icon(
                            Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                )
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortField.entries.forEach { field ->
                        DropdownMenuItem(
                            text = { Text("Sort by ${field.label.lowercase()}") },
                            leadingIcon = {
                                if (sortField == field) {
                                    Icon(Icons.Rounded.Check, contentDescription = null)
                                } else {
                                    Spacer(Modifier.size(24.dp))
                                }
                            },
                            onClick = {
                                sortMenuOpen = false
                                onSort(field)
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(if (sortAscending) "Ascending" else "Descending") },
                        leadingIcon = {
                            Icon(
                                if (sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            sortMenuOpen = false
                            onToggleDirection()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClipboardBanner(
    count: Int,
    isCut: Boolean,
    onPaste: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (isCut) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "$count item(s) ${if (isCut) "cut" else "copied"}",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onPaste,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
            ) {
                Text("Paste")
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear clipboard")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// File list
// ---------------------------------------------------------------------------

@Composable
private fun DirectoryContent(
    state: FileManagerUiState,
    onOpen: (FileEntry) -> Unit,
    onLongPress: (FileEntry) -> Unit,
    onRetry: () -> Unit,
) {
    when {
        state.loading && state.entries.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator() }

        state.error != null && state.entries.isEmpty() -> EmptyHint(
            icon = Icons.Rounded.FolderOff,
            title = "Can't open this folder",
            body = state.error,
            actionLabel = "Try again",
            onAction = onRetry,
        )

        state.entries.isEmpty() -> EmptyHint(
            icon = Icons.Rounded.FolderOpen,
            title = "This folder is empty",
            body = "Create a folder or paste something with the buttons below.",
        )

        else -> FileList(
            entries = state.entries,
            selectedPaths = state.selectedPaths,
            subtitleFor = ::fileSubtitle,
            header = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.totalDirs} folders · ${state.totalFiles} files · ${formatBytes(state.totalSize)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatElapsed(state.listingElapsedMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            onOpen = onOpen,
            onLongPress = onLongPress,
        )
    }
}

@Composable
private fun SearchContent(
    state: FileManagerUiState,
    onOpen: (FileEntry) -> Unit,
    onLongPress: (FileEntry) -> Unit,
) {
    when {
        state.query.isBlank() -> EmptyHint(
            icon = Icons.Rounded.Search,
            title = "Search ${folderTitle(state.currentPath)}",
            body = "Type to search files and folders here and in every subfolder. Results update live as you type.",
        )

        state.searchResults.isEmpty() && !state.searching -> EmptyHint(
            icon = Icons.Rounded.SearchOff,
            title = "No matches for \"${state.query}\"",
            body = "Scanned ${state.searchScanned} entries in ${formatElapsed(state.searchElapsedMs)}.",
        )

        else -> FileList(
            entries = state.searchResults,
            selectedPaths = state.selectedPaths,
            subtitleFor = ::searchResultSubtitle,
            header = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = buildString {
                            append("${state.searchResults.size} result(s)")
                            if (state.searchTruncated) append(" · best matches")
                            append(" · ${formatElapsed(state.searchElapsedMs)}")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            },
            onOpen = onOpen,
            onLongPress = onLongPress,
        )
    }
}

@Composable
private fun FileList(
    entries: List<FileEntry>,
    selectedPaths: Set<String>,
    subtitleFor: (FileEntry) -> String,
    header: (@Composable () -> Unit)?,
    onOpen: (FileEntry) -> Unit,
    onLongPress: (FileEntry) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 136.dp),
    ) {
        item(key = "header") {
            if (header != null) header() else Spacer(Modifier.height(4.dp))
        }
        itemsIndexed(entries, key = { _, entry -> entry.path }) { index, entry ->
            val selected = selectedPaths.contains(entry.path)
            val isFirst = index == 0
            val isLast = index == entries.lastIndex
            val shape = RoundedCornerShape(
                topStart = if (isFirst) 16.dp else 0.dp,
                topEnd = if (isFirst) 16.dp else 0.dp,
                bottomStart = if (isLast) 16.dp else 0.dp,
                bottomEnd = if (isLast) 16.dp else 0.dp,
            )
            Surface(
                shape = shape,
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
            ) {
                Column {
                    FileRow(
                        entry = entry,
                        selected = selected,
                        subtitle = subtitleFor(entry),
                        onClick = { onOpen(entry) },
                        onLongClick = { onLongPress(entry) },
                    )
                    if (!isLast) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    entry: FileEntry,
    selected: Boolean,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val visual = fileVisual(entry)
    val scheme = MaterialTheme.colorScheme
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
            supportingColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        ),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(visual.container),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.content,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        headlineContent = {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            when {
                selected -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = scheme.primary,
                )

                entry.isDir -> Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                )
            }
        },
    )
}

// ---------------------------------------------------------------------------
// Selection bottom bar (pill tonal action buttons)
// ---------------------------------------------------------------------------

@Composable
private fun SelectionBar(
    canRename: Boolean,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionAction(Icons.Rounded.ContentCopy, "Copy", enabled = true, onClick = onCopy)
            SelectionAction(Icons.Rounded.ContentCut, "Move", enabled = true, onClick = onMove)
            SelectionAction(Icons.Rounded.Edit, "Rename", enabled = canRename, onClick = onRename)
            SelectionAction(Icons.Rounded.Delete, "Delete", enabled = true, onClick = onDelete, errorTone = true)
            SelectionAction(Icons.Rounded.Share, "Share", enabled = true, onClick = onShare)
        }
    }
}

@Composable
private fun SelectionAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    errorTone: Boolean = false,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(60.dp),
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            colors = if (errorTone) {
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                IconButtonDefaults.filledTonalIconButtonColors()
            },
        ) {
            Icon(icon, contentDescription = label)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Empty / error state
// ---------------------------------------------------------------------------

@Composable
private fun EmptyHint(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

// ---------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------

@Composable
private fun NameInputDialog(
    title: String,
    initial: String,
    label: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
            // Field not attached yet; user can tap it.
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (value.isNotBlank()) onConfirm(value.trim())
                    },
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value.trim()) },
                enabled = value.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun DeleteDialog(
    count: Int,
    names: List<String>,
    hasFolder: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                Icons.Rounded.Delete,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = {
            Text(
                if (count == 1 && names.isNotEmpty()) "Delete \"${names.first()}\"?" else "Delete $count items?",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Text(
                buildString {
                    if (count > 1 && names.isNotEmpty()) {
                        append(names.take(3).joinToString(", "))
                        if (names.size > 3) append(" and ${names.size - 3} more")
                        append("\n\n")
                    }
                    append("This can't be undone.")
                    if (hasFolder) append(" Folders and everything inside them will be permanently deleted.")
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

// ---------------------------------------------------------------------------
// Storage breakdown bottom sheet content
// ---------------------------------------------------------------------------

@Composable
private fun StorageSheetContent(
    state: FileManagerUiState,
    onAnalyze: () -> Unit,
    onOpenFolder: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val breakdown = state.breakdown
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
    ) {
        Text("Storage breakdown", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(2.dp))
        Text(
            folderTitle(state.currentPath),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        when {
            state.breakdownLoading && breakdown == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Scanning folders…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            breakdown == null -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(scheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.PieChart,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                                tint = scheme.onPrimaryContainer,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "See what is taking up space in this folder",
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onAnalyze) { Text("Analyze") }
                    }
                }
            }

            else -> {
                // Total size card
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Total size", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(formatBytes(breakdown.totalSize), style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${breakdown.fileCount} files · ${breakdown.dirCount} folders · scanned in ${formatElapsed(breakdown.elapsedMs)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (breakdown.categories.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("By type", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    breakdown.categories.forEach { category ->
                        val fraction = if (breakdown.totalSize > 0L) {
                            (category.size.toDouble() / breakdown.totalSize.toDouble()).toFloat()
                        } else {
                            0f
                        }
                        val tone = categoryTone(category.key)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(tone.container),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        categoryIcon(category.key),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = tone.content,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    category.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${formatBytes(category.size)} · ${category.count}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { fraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(MaterialTheme.shapes.small),
                                color = tone.content,
                                trackColor = scheme.surfaceContainerHighest,
                            )
                        }
                    }
                }

                if (breakdown.topFolders.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("Biggest folders", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            breakdown.topFolders.forEachIndexed { index, folder ->
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    modifier = Modifier.clickable { onOpenFolder(folder.path) },
                                    leadingContent = {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(scheme.secondaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.Folder,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                                tint = scheme.onSecondaryContainer,
                                            )
                                        }
                                    },
                                    headlineContent = {
                                        Text(
                                            folder.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    supportingContent = {
                                        Text("${folder.fileCount} files", style = MaterialTheme.typography.bodySmall)
                                    },
                                    trailingContent = {
                                        Text(formatBytes(folder.size), style = MaterialTheme.typography.labelLarge)
                                    },
                                )
                                if (index < breakdown.topFolders.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 64.dp),
                                        color = scheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (breakdown.largestFiles.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("Largest files", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            breakdown.largestFiles.forEachIndexed { index, file ->
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(scheme.tertiaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                categoryIcon(categoryFor(file.extension)),
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                                tint = scheme.onTertiaryContainer,
                                            )
                                        }
                                    },
                                    headlineContent = {
                                        Text(
                                            file.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            file.path.substringBeforeLast('/', "/").ifEmpty { "/" },
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    trailingContent = {
                                        Text(formatBytes(file.size), style = MaterialTheme.typography.labelLarge)
                                    },
                                )
                                if (index < breakdown.largestFiles.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 64.dp),
                                        color = scheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (breakdown.categories.isEmpty() && breakdown.topFolders.isEmpty() && breakdown.largestFiles.isEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "This folder is empty.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
