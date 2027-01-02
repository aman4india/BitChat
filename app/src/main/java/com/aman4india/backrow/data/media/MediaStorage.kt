package com.aman4india.backrow.data.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import com.aman4india.backrow.core.logging.P2pTraceLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps BackRow's own copy of every photo, video and file. Picked items stay viewable after the
 * original is moved, and messages in the database hold only a file URI.
 */
@Singleton
class MediaStorage @Inject constructor(@ApplicationContext private val context: Context) {

    private val mediaDir get() = File(context.filesDir, DIRECTORY).apply { mkdirs() }

    /** Copies [source] in, or returns null if it can't be read. */
    suspend fun import(source: Uri, name: String? = null): Uri? = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openInputStream(source) }.getOrNull()
            ?.let { save(it, name ?: displayName(source)) }
    }

    /** Copies in a file that Nearby left in its download folder, then removes the original. */
    suspend fun importReceived(source: Uri, name: String?): Uri? {
        val imported = import(source, name ?: "file") ?: return null
        withContext(Dispatchers.IO) { runCatching { context.contentResolver.delete(source, null, null) } }
        return imported
    }

    /** Stores media that arrived inline as a `data:` URI. */
    suspend fun importInline(dataUri: String): Uri? = withContext(Dispatchers.IO) {
        val header = dataUri.substringBefore(',', "")
        val mime = header.removePrefix("data:").substringBefore(';')
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        runCatching { Base64.decode(dataUri.substringAfter(','), Base64.DEFAULT) }.getOrNull()
            ?.let { save(it.inputStream(), "media.$extension") }
    }

    /** Deletes our copies. Other phones choose the content of their messages, so anything outside our folder is left alone. */
    suspend fun delete(contents: List<String>) = withContext(Dispatchers.IO) {
        val folder = mediaDir.canonicalFile
        for (content in contents) {
            val uri = Uri.parse(content)
            if (uri.scheme != "file") continue
            val file = runCatching { File(uri.path.orEmpty()).canonicalFile }.getOrNull() ?: continue
            if (file.parentFile == folder) file.delete()
        }
    }

    fun mimeType(uri: Uri): String {
        val extension = uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
    }

    private fun save(input: InputStream, name: String): Uri? {
        val file = File(mediaDir, "${UUID.randomUUID()}$SEPARATOR${safeFileName(name)}")
        return runCatching {
            input.use { from -> file.outputStream().use { to -> from.copyTo(to) } }
            Uri.fromFile(file)
        }.onFailure {
            P2pTraceLogger.warn("media_save_failed", "file=${file.name}", it)
            file.delete()
        }.getOrNull()
    }

    private fun displayName(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "file"
        if ('.' in name) return name
        val extension = context.contentResolver.getType(uri)
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        return if (extension == null) name else "$name.$extension"
    }

    companion object {
        const val DIRECTORY = "media"
        private const val SEPARATOR = "__"
        private const val MAX_NAME_LENGTH = 80

        /** The name the file had before it was stored. */
        fun originalName(contentUri: String): String =
            Uri.parse(contentUri).lastPathSegment.orEmpty().substringAfter(SEPARATOR).ifBlank { "File" }

        /** File names also come from other devices, so they must not be able to pick a directory. */
        fun safeFileName(name: String): String = name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\p{Cntrl}:*?\"<>|#%]"), "_")
            .trimStart('.')
            .takeLast(MAX_NAME_LENGTH)
            .ifBlank { "file" }
    }
}
