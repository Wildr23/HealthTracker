package com.gymtracker.app.ui.common

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.gymtracker.app.R
import java.io.File
import java.util.UUID

data class TempCaptureTarget(
    val file: File,
    val uri: Uri
)

/**
 * Manages app-private camera captures stored exclusively inside `cacheDir/ai_captures/`
 * and exposed to the system camera via [FileProvider] so photos never touch the public Gallery / DCIM.
 */
object PrivateCameraCapture {
    const val CAPTURE_DIR_NAME = "ai_captures"
    private const val MS_PER_HOUR = 3_600_000L

    fun capturesDir(context: Context): File =
        File(context.cacheDir, CAPTURE_DIR_NAME).apply { mkdirs() }

    fun createTempCaptureFile(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        uriProvider: (Context, File) -> Uri = { ctx, file ->
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        }
    ): TempCaptureTarget {
        val dir = capturesDir(context)
        val file = File(dir, "capture_${nowMs}_${UUID.randomUUID().toString().take(6)}.jpg")
        runCatching { file.createNewFile() }
        val uri = uriProvider(context, file)
        return TempCaptureTarget(file = file, uri = uri)
    }

    fun cleanupTempCapture(file: File?): Boolean {
        if (file == null) return false
        return runCatching {
            if (file.parentFile?.name != CAPTURE_DIR_NAME) return@runCatching false
            file.isFile && file.exists() && file.delete()
        }.getOrDefault(false)
    }

    fun cleanupTempCapture(context: Context, uri: Uri?): Boolean {
        if (uri == null) return false
        return when (uri.scheme) {
            "file" -> cleanupTempCapture(uri.path?.let(::File))
            "content" -> {
                if (uri.authority != "${context.packageName}.fileprovider") return false
                val segments = uri.pathSegments
                if (segments.size < 2 || segments[segments.size - 2] != CAPTURE_DIR_NAME) return false
                runCatching {
                    val dir = File(context.cacheDir, CAPTURE_DIR_NAME)
                    val candidate = File(dir, segments.last())
                    val rootPrefix = dir.canonicalPath + File.separator
                    if (!candidate.canonicalPath.startsWith(rootPrefix)) return@runCatching false
                    candidate.isFile && candidate.exists() && candidate.delete()
                }.getOrDefault(false)
            }
            else -> false
        }
    }

    fun sweepStaleCaptures(
        context: Context,
        maxAgeHours: Long = 24L,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        val dir = File(context.cacheDir, CAPTURE_DIR_NAME)
        if (!dir.exists() || !dir.isDirectory) return 0
        val cutoff = nowMs - maxAgeHours.coerceAtLeast(0L) * MS_PER_HOUR
        var deleted = 0
        dir.listFiles()?.forEach { child ->
            if (child.isFile && child.lastModified() < cutoff) {
                if (runCatching { child.delete() }.getOrDefault(false)) {
                    deleted++
                }
            }
        }
        return deleted
    }

    fun isCameraPermissionDeclaredInManifest(context: Context): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
        )
        info.requestedPermissions?.contains(Manifest.permission.CAMERA) == true
    }.getOrDefault(false)
}

/**
 * Launches the device camera targeting a private `cacheDir/ai_captures/` [FileProvider] URI.
 * Handles runtime `CAMERA` permission if declared in the manifest, configuration-change
 * persistence via [rememberSaveable], and immediate temp-file cleanup on cancel or error.
 */
@Composable
fun rememberPrivateCameraLauncher(
    onPhotoCaptured: (Uri, File) -> Unit,
    onError: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val currentOnPhotoCaptured by rememberUpdatedState(onPhotoCaptured)
    val currentOnError by rememberUpdatedState(onError)

    val permDeniedMsg = stringResource(R.string.camera_error_permission_denied)
    val noAppMsg = stringResource(R.string.camera_error_no_app)
    val captureFailedMsg = stringResource(R.string.camera_error_capture_failed)

    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingUriStr by rememberSaveable { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingPath?.let(::File)
        val uri = pendingUriStr?.let(Uri::parse)
        pendingPath = null
        pendingUriStr = null

        if (success && file != null && uri != null && file.exists() && file.length() > 0L) {
            currentOnPhotoCaptured(uri, file)
        } else {
            PrivateCameraCapture.cleanupTempCapture(file)
            if (success) {
                currentOnError(captureFailedMsg)
            }
        }
    }

    fun launchCameraNow() {
        PrivateCameraCapture.cleanupTempCapture(pendingPath?.let(::File))
        pendingPath = null
        pendingUriStr = null

        val target = runCatching { PrivateCameraCapture.createTempCaptureFile(context) }.getOrNull()
        if (target == null) {
            currentOnError(captureFailedMsg)
            return
        }

        pendingPath = target.file.absolutePath
        pendingUriStr = target.uri.toString()

        try {
            takePictureLauncher.launch(target.uri)
        } catch (_: ActivityNotFoundException) {
            pendingPath = null
            pendingUriStr = null
            PrivateCameraCapture.cleanupTempCapture(target.file)
            currentOnError(noAppMsg)
        } catch (_: SecurityException) {
            pendingPath = null
            pendingUriStr = null
            PrivateCameraCapture.cleanupTempCapture(target.file)
            currentOnError(permDeniedMsg)
        } catch (_: Throwable) {
            pendingPath = null
            pendingUriStr = null
            PrivateCameraCapture.cleanupTempCapture(target.file)
            currentOnError(captureFailedMsg)
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraNow()
        } else {
            currentOnError(permDeniedMsg)
        }
    }

    return {
        if (PrivateCameraCapture.isCameraPermissionDeclaredInManifest(context) &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
        ) {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        } else {
            launchCameraNow()
        }
    }
}

/**
 * Compact 2-option picker for choosing private-cache Camera capture vs Gallery / document picker.
 */
@Composable
fun PhotoSourcePickerDialog(
    title: String,
    galleryLabel: String = stringResource(R.string.photo_source_gallery),
    galleryIcon: ImageVector = Icons.Default.PhotoLibrary,
    subtitle: String? = stringResource(R.string.photo_source_private_hint),
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        onDismiss()
                        onTakePhoto()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(text = stringResource(R.string.photo_source_camera))
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickGallery()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = galleryIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(text = galleryLabel)
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}
