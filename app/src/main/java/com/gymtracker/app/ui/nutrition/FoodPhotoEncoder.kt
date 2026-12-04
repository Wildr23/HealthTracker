package com.gymtracker.app.ui.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decodes and downscales a picked food/label image Uri into a JPEG byte payload
 * suitable for `FoodAiParser.parseVision` (`VISION_OCR`) without persisting food photos to disk.
 */
@Singleton
class FoodPhotoEncoder @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun encodeUriToJpeg(uri: Uri): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            } ?: return@runCatching null

            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > MAX_DIMENSION_PX) {
                sampleSize *= 2
            }

            val decoded = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(
                    input,
                    null,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize }
                )
            } ?: return@runCatching null

            val rotated = rotateByExifIfNeeded(uri, decoded)
            try {
                val out = ByteArrayOutputStream()
                rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                "image/jpeg" to out.toByteArray()
            } finally {
                if (rotated !== decoded) runCatching { rotated.recycle() }
                runCatching { decoded.recycle() }
            }
        }.getOrNull()
    }

    private fun rotateByExifIfNeeded(uri: Uri, src: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return src
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    companion object {
        private const val MAX_DIMENSION_PX = 1600
        private const val JPEG_QUALITY = 85
    }
}
