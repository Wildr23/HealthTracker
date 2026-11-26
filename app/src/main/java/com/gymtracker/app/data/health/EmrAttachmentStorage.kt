package com.gymtracker.app.data.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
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
                else -> "jpg"
            }
            val safePrefix = displayName.substringBeforeLast('.')
                .replace(Regex("""[^A-Za-z0-9_\-]"""), "_")
                .take(24)
                .ifBlank { "doc" }
            val outFile = File(vaultDir(), "${safePrefix}_${UUID.randomUUID().toString().take(8)}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            outFile.absolutePath
        }.getOrNull()
    }

    fun openAttachment(pathOrUri: String): Boolean {
        val intent = runCatching {
            val file = File(pathOrUri)
            val targetUri = if (file.exists()) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } else {
                Uri.parse(pathOrUri)
            }
            val mime = when {
                pathOrUri.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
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

    fun isPdfPath(path: String): Boolean = path.lowercase().endsWith(".pdf")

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
