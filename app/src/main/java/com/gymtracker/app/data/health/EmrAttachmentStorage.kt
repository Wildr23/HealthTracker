package com.gymtracker.app.data.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.gymtracker.app.widget.WidgetRefresher
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EmrAttachmentStorage @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun vaultDir(): File = File(context.filesDir, "emr_vault").apply { mkdirs() }

    /**
     * Copies an external SAF / Share URI into app-private filesDir/emr_vault so attachments
     * remain readable offline forever without leaking into the user's public gallery.
     */
    suspend fun importUriToVault(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val displayName = resolveDisplayName(uri)
            val ext = when {
                mime.contains("pdf") || displayName.endsWith(".pdf", ignoreCase = true) -> "pdf"
                mime.contains("png") || displayName.endsWith(".png", ignoreCase = true) -> "png"
                mime.contains("markdown") || displayName.endsWith(".md", ignoreCase = true) -> "md"
                mime.startsWith("text/") || displayName.endsWith(".txt", ignoreCase = true) -> "txt"
                else -> "jpg"
            }
            val safePrefix = displayName.substringBeforeLast('.')
                .replace(Regex("""[^A-Za-z0-9_\-]"""), "_")
                .take(24)
                .ifBlank { "doc" }
            val outFile = File(vaultDir(), "${safePrefix}_${UUID.randomUUID().toString().take(8)}.$ext")
            var totalRead = 0L
            val buf = ByteArray(8192)
            var exceeded = false
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        totalRead += n
                        if (totalRead > MAX_BINARY_BYTES) {
                            exceeded = true
                            break
                        }
                        output.write(buf, 0, n)
                    }
                }
            } ?: return@withContext null
            if (exceeded) {
                runCatching { outFile.delete() }
                return@withContext null
            }
            outFile.absolutePath
        }.getOrNull()
    }

    fun deleteAttachment(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching {
            val file = File(path)
            val vaultRoot = vaultDir().canonicalPath + File.separator
            if (!file.canonicalPath.startsWith(vaultRoot)) return@runCatching false
            file.exists() && file.delete()
        }.getOrDefault(false)
    }

    fun openAttachment(pathOrUri: String): Boolean {
        val intent = runCatching {
            val file = File(pathOrUri)
            val targetUri = if (file.exists()) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } else {
                Uri.parse(pathOrUri)
            }
            val lower = pathOrUri.lowercase()
            val mime = when {
                lower.endsWith(".pdf") -> "application/pdf"
                lower.endsWith(".md") -> "text/markdown"
                lower.endsWith(".txt") -> "text/plain"
                else -> "image/*"
            }
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(targetUri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull() ?: return false

        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun readTextFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = StringBuilder()
                val buf = CharArray(4096)
                input.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (out.length < MAX_TEXT_CHARS) {
                        val n = reader.read(buf, 0, minOf(buf.size, MAX_TEXT_CHARS - out.length))
                        if (n <= 0) break
                        out.append(buf, 0, n)
                    }
                }
                out.toString()
            }
        }.getOrNull()
    }

    fun isPdfPath(path: String): Boolean = path.lowercase().endsWith(".pdf")

    fun notifyDataChanged() {
        WidgetRefresher.refreshAll(context)
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    companion object {
        private const val MAX_BINARY_BYTES = 25L * 1024L * 1024L
        private const val MAX_TEXT_CHARS = 2_000_000
    }

    private fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx).orEmpty()
            }
        }
        return uri.lastPathSegment.orEmpty()
    }
}
