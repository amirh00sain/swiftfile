package com.swiftfile.app.core

import org.json.JSONObject

// ---------------------------------------------------------------------------
// Data models (mirror the JSON emitted by rust-core/src/model.rs)
// ---------------------------------------------------------------------------

data class FileEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val modifiedMs: Long,
    val extension: String,
    val hidden: Boolean,
)

data class DirListing(
    val path: String,
    val parent: String?,
    val entries: List<FileEntry>,
    val totalFiles: Int,
    val totalDirs: Int,
    val totalSize: Long,
    val elapsedMs: Double,
)

data class SearchResult(
    val root: String,
    val query: String,
    val items: List<FileEntry>,
    val truncated: Boolean,
    val scannedCount: Long,
    val elapsedMs: Double,
)

data class OpResult(
    val source: String,
    val destination: String?,
    val bytes: Long,
    val items: Long,
    val renamed: Boolean,
)

data class DeleteResult(
    val path: String,
    val freedBytes: Long,
    val removed: Long,
)

data class FolderSize(
    val path: String,
    val size: Long,
    val files: Long,
)

data class CategoryStat(
    val key: String,
    val label: String,
    val size: Long,
    val count: Long,
)

data class FolderStat(
    val name: String,
    val path: String,
    val size: Long,
    val fileCount: Long,
)

data class StorageBreakdown(
    val path: String,
    val totalSize: Long,
    val fileCount: Long,
    val dirCount: Long,
    val categories: List<CategoryStat>,
    val topFolders: List<FolderStat>,
    val largestFiles: List<FileEntry>,
    val elapsedMs: Double,
)

/** Result of a core call: either data or a structured error `code`/`message`. */
sealed interface CoreResult<out T> {
    data class Ok<T>(val value: T) : CoreResult<T>
    data class Err(val code: String, val message: String) : CoreResult<Nothing>
}

enum class SortField(val wire: String, val label: String) {
    NAME("name", "Name"),
    SIZE("size", "Size"),
    DATE("date", "Date"),
    TYPE("type", "Type"),
}

// ---------------------------------------------------------------------------
// JNI bridge
// ---------------------------------------------------------------------------

/**
 * Kotlin side of the Rust core (`rust-core/`, library `libswiftfile_core.so`).
 *
 * Every native method returns a JSON envelope:
 * `{"ok":true,"data":{...}}` or `{"ok":false,"error":{"code":"...","message":"..."}}`.
 * The wrapper functions below parse it into typed models / [CoreResult].
 */
class RustCore {
    companion object {
        init {
            System.loadLibrary("swiftfile_core")
        }

        // -- raw JNI entry points (symbols: Java_com_swiftfile_app_core_RustCore_*) --
        @JvmStatic
        external fun nativeListDirectory(
            path: String,
            sortField: String,
            ascending: Boolean,
            showHidden: Boolean,
        ): String

        @JvmStatic
        external fun nativeSearch(
            root: String,
            query: String,
            maxResults: Int,
            maxDepth: Int,
            includeHidden: Boolean,
        ): String

        @JvmStatic
        external fun nativeCancelSearch()

        @JvmStatic
        external fun nativeStorageBreakdown(path: String): String

        @JvmStatic
        external fun nativeFolderSize(path: String): String

        @JvmStatic
        external fun nativeGetEntry(path: String): String

        @JvmStatic
        external fun nativeCreateFolder(parent: String, name: String): String

        @JvmStatic
        external fun nativeCreateFile(parent: String, name: String): String

        @JvmStatic
        external fun nativeRename(path: String, newName: String): String

        @JvmStatic
        external fun nativeDelete(path: String): String

        @JvmStatic
        external fun nativeCopy(source: String, destDir: String, overwrite: Boolean): String

        @JvmStatic
        external fun nativeMove(source: String, destDir: String): String

        // -- typed wrappers --

        fun listDirectory(
            path: String,
            sort: SortField = SortField.NAME,
            ascending: Boolean = true,
            showHidden: Boolean = false,
        ): CoreResult<DirListing> = envelope(
            nativeListDirectory(path, sort.wire, ascending, showHidden)
        ) { data ->
            DirListing(
                path = data.getString("path"),
                parent = data.nullableString("parent"),
                entries = data.getJSONArray("entries").toEntries(),
                totalFiles = data.optInt("totalFiles", 0),
                totalDirs = data.optInt("totalDirs", 0),
                totalSize = data.optLong("totalSize", 0L),
                elapsedMs = data.optDouble("elapsedMs", 0.0),
            )
        }

        fun search(
            root: String,
            query: String,
            maxResults: Int = 300,
            maxDepth: Int = 12,
            includeHidden: Boolean = false,
        ): CoreResult<SearchResult> = envelope(
            nativeSearch(root, query, maxResults, maxDepth, includeHidden)
        ) { data ->
            SearchResult(
                root = data.getString("root"),
                query = data.optString("query", query),
                items = data.getJSONArray("items").toEntries(),
                truncated = data.optBoolean("truncated", false),
                scannedCount = data.optLong("scannedCount", 0L),
                elapsedMs = data.optDouble("elapsedMs", 0.0),
            )
        }

        fun cancelSearch() {
            try {
                nativeCancelSearch()
            } catch (_: Throwable) {
                // Library not loaded yet — nothing to cancel.
            }
        }

        fun storageBreakdown(path: String): CoreResult<StorageBreakdown> = envelope(
            nativeStorageBreakdown(path)
        ) { data ->
            val categories = mutableListOf<CategoryStat>()
            val cats = data.optJSONArray("categories")
            if (cats != null) {
                for (i in 0 until cats.length()) {
                    val c = cats.getJSONObject(i)
                    categories.add(
                        CategoryStat(
                            key = c.optString("key", "other"),
                            label = c.optString("label", "Other"),
                            size = c.optLong("size", 0L),
                            count = c.optLong("count", 0L),
                        )
                    )
                }
            }
            val folders = mutableListOf<FolderStat>()
            val tops = data.optJSONArray("topFolders")
            if (tops != null) {
                for (i in 0 until tops.length()) {
                    val f = tops.getJSONObject(i)
                    folders.add(
                        FolderStat(
                            name = f.optString("name", ""),
                            path = f.optString("path", ""),
                            size = f.optLong("size", 0L),
                            fileCount = f.optLong("fileCount", 0L),
                        )
                    )
                }
            }
            StorageBreakdown(
                path = data.getString("path"),
                totalSize = data.optLong("totalSize", 0L),
                fileCount = data.optLong("fileCount", 0L),
                dirCount = data.optLong("dirCount", 0L),
                categories = categories,
                topFolders = folders,
                largestFiles = data.optJSONArray("largestFiles")?.toEntries() ?: emptyList(),
                elapsedMs = data.optDouble("elapsedMs", 0.0),
            )
        }

        fun folderSize(path: String): CoreResult<FolderSize> = envelope(
            nativeFolderSize(path)
        ) { data ->
            FolderSize(
                path = data.getString("path"),
                size = data.optLong("size", 0L),
                files = data.optLong("files", 0L),
            )
        }

        fun getEntry(path: String): CoreResult<FileEntry> = envelope(
            nativeGetEntry(path)
        ) { data -> data.toEntry() }

        fun createFolder(parent: String, name: String): CoreResult<FileEntry> = envelope(
            nativeCreateFolder(parent, name)
        ) { data -> data.toEntry() }

        fun createFile(parent: String, name: String): CoreResult<FileEntry> = envelope(
            nativeCreateFile(parent, name)
        ) { data -> data.toEntry() }

        fun rename(path: String, newName: String): CoreResult<FileEntry> = envelope(
            nativeRename(path, newName)
        ) { data -> data.toEntry() }

        fun delete(path: String): CoreResult<DeleteResult> = envelope(
            nativeDelete(path)
        ) { data ->
            DeleteResult(
                path = data.getString("path"),
                freedBytes = data.optLong("freedBytes", 0L),
                removed = data.optLong("removed", 0L),
            )
        }

        fun copy(source: String, destDir: String, overwrite: Boolean = false): CoreResult<OpResult> = envelope(
            nativeCopy(source, destDir, overwrite)
        ) { data -> data.toOpResult() }

        fun move(source: String, destDir: String): CoreResult<OpResult> = envelope(
            nativeMove(source, destDir)
        ) { data -> data.toOpResult() }
    }
}

// ---------------------------------------------------------------------------
// JSON parsing helpers
// ---------------------------------------------------------------------------

private inline fun <T> envelope(raw: String, parse: (JSONObject) -> T): CoreResult<T> {
    return try {
        val root = JSONObject(raw)
        if (root.optBoolean("ok", false)) {
            val data = root.optJSONObject("data") ?: JSONObject()
            CoreResult.Ok(parse(data))
        } else {
            val error = root.optJSONObject("error")
            CoreResult.Err(
                code = error?.optString("code", "ERROR") ?: "ERROR",
                message = error?.optString("message", "Unknown core error") ?: "Unknown core error",
            )
        }
    } catch (t: Throwable) {
        CoreResult.Err("PARSE_ERROR", t.message ?: "Could not read the core response")
    }
}

private fun JSONObject.nullableString(key: String): String? =
    if (has(key) && !isNull(key)) getString(key) else null

private fun JSONObject.toEntry(): FileEntry = FileEntry(
    name = optString("name", ""),
    path = optString("path", ""),
    isDir = optBoolean("isDir", false),
    size = optLong("size", 0L),
    modifiedMs = optLong("modifiedMs", 0L),
    extension = optString("extension", ""),
    hidden = optBoolean("hidden", false),
)

private fun org.json.JSONArray.toEntries(): List<FileEntry> {
    val list = ArrayList<FileEntry>(length())
    for (i in 0 until length()) {
        val obj = optJSONObject(i) ?: continue
        list.add(obj.toEntry())
    }
    return list
}

private fun JSONObject.toOpResult(): OpResult = OpResult(
    source = optString("source", ""),
    destination = nullableString("destination"),
    bytes = optLong("bytes", 0L),
    items = optLong("items", 0L),
    renamed = optBoolean("renamed", false),
)
