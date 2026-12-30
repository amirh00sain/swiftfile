package com.swiftfile.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.swiftfile.app.core.FileEntry
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

// ---------------------------------------------------------------------------
// Formatting helpers
// ---------------------------------------------------------------------------

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = -1
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    return when {
        value >= 100 -> String.format(Locale.US, "%.0f %s", value, units[index])
        value >= 10 -> String.format(Locale.US, "%.1f %s", value, units[index])
        else -> String.format(Locale.US, "%.2f %s", value, units[index])
    }
}

fun formatElapsed(elapsedMs: Double): String =
    if (elapsedMs >= 1000.0) String.format(Locale.US, "%.2f s", elapsedMs / 1000.0)
    else String.format(Locale.US, "%.1f ms", max(0.0, elapsedMs))

fun formatDate(ms: Long): String {
    if (ms <= 0L) return ""
    return SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(ms))
}

/** Secondary line under a file name in the list. */
fun fileSubtitle(entry: FileEntry): String {
    val when_ = formatDate(entry.modifiedMs)
    return if (entry.isDir) {
        if (when_.isEmpty()) "Folder" else "Folder · $when_"
    } else {
        val size = formatBytes(entry.size)
        if (when_.isEmpty()) size else "$size · $when_"
    }
}

/** Secondary line for a search result, showing where the match lives. */
fun searchResultSubtitle(entry: FileEntry): String {
    val parent = entry.path.substringBeforeLast('/', "/").ifEmpty { "/" }
    val detail = if (entry.isDir) "Folder" else formatBytes(entry.size)
    return "$parent · $detail"
}

// ---------------------------------------------------------------------------
// File categories (mirrors rust-core/src/ops.rs category_for)
// ---------------------------------------------------------------------------

fun categoryFor(extension: String): String = when (extension.lowercase(Locale.US)) {
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "tif", "tiff", "svg", "ico", "avif", "raw", "dng" -> "images"
    "mp4", "mkv", "avi", "mov", "3gp", "webm", "m4v", "flv", "wmv", "mpg", "mpeg" -> "videos"
    "mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma", "amr", "mid", "midi" -> "audio"
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "rtf", "odt", "ods", "odp", "csv", "epub", "mobi" -> "documents"
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "iso", "cab", "lz4", "zst" -> "archives"
    "apk", "apks", "apkm", "xapk", "aab", "dex", "so", "exe", "msi" -> "apps"
    "json", "xml", "yaml", "yml", "html", "htm", "css", "js", "ts", "jsx", "tsx", "py", "rs", "kt", "java", "c", "cpp", "h", "hpp", "sh", "bat", "gradle", "properties", "toml", "sql", "ini" -> "code"
    else -> "other"
}

fun mimeTypeFor(extension: String): String = when (extension.lowercase(Locale.US)) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "bmp" -> "image/bmp"
    "heic", "heif" -> "image/heic"
    "svg" -> "image/svg+xml"
    "mp4", "m4v" -> "video/mp4"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    "avi" -> "video/x-msvideo"
    "mov" -> "video/quicktime"
    "3gp" -> "video/3gpp"
    "mp3" -> "audio/mpeg"
    "wav" -> "audio/x-wav"
    "ogg" -> "audio/ogg"
    "flac" -> "audio/flac"
    "m4a" -> "audio/mp4"
    "aac" -> "audio/aac"
    "pdf" -> "application/pdf"
    "zip" -> "application/zip"
    "rar" -> "application/vnd.rar"
    "7z" -> "application/x-7z-compressed"
    "tar" -> "application/x-tar"
    "gz" -> "application/gzip"
    "apk" -> "application/vnd.android.package-archive"
    "txt", "md", "log", "csv" -> "text/plain"
    "html", "htm" -> "text/html"
    "json" -> "application/json"
    "xml" -> "text/xml"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "epub" -> "application/epub+zip"
    else -> "*/*"
}

// ---------------------------------------------------------------------------
// Intents: open a file / share selected files through our FileProvider
// ---------------------------------------------------------------------------

private fun contentUri(context: Context, path: String): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))

fun openFileWithSystem(context: Context, entry: FileEntry, onError: (String) -> Unit) {
    try {
        val uri = contentUri(context, entry.path)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeTypeFor(entry.extension))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, entry.name))
    } catch (e: Exception) {
        onError("No app can open \"${entry.name}\"")
    }
}

fun shareEntries(context: Context, entries: List<FileEntry>, onError: (String) -> Unit) {
    val files = entries.filter { !it.isDir }
    if (files.isEmpty()) {
        onError("Folders can't be shared directly — select files instead")
        return
    }
    try {
        val uris = ArrayList<Uri>(files.map { contentUri(context, it.path) })
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeTypeFor(files[0].extension)
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "Share ${files.size} item(s)"))
    } catch (e: Exception) {
        onError("Sharing failed: ${e.message ?: "unknown error"}")
    }
}
