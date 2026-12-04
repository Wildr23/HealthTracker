package com.gymtracker.app.ui.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

sealed interface FoodPhotoEncodeResult {
    data class Success(
        val mimeType: String,
        val bytes: ByteArray,
        val width: Int,
        val height: Int
    ) : FoodPhotoEncodeResult

    data class Failure(val reason: String) : FoodPhotoEncodeResult
}

/**
 * Decodes and downscales a picked food/label image Uri into a JPEG byte payload
 * suitable for `FoodAiParser.parseVision` (`VISION_OCR`) without persisting food photos to disk.
 *
 * Uses [ImageDecoder] on API 28+ (native Samsung HEIC/HEIF + EXIF rotation + target scaling)
 * and a single-read in-memory [BitmapFactory] fallback so content streams are never reused.
 */
@Singleton
class FoodPhotoEncoder @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun encodeUriToJpeg(uri: Uri): FoodPhotoEncodeResult = withContext(Dispatchers.IO) {
        val mimeHint = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        Log.d(TAG, "Encoding food photo uri=$uri mime=$mimeHint sdk=${Build.VERSION.SDK_INT}")

        var primaryError: Throwable? = null
        val bitmapPair: Pair<Bitmap, String>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { decodeWithImageDecoder(uri) to "ImageDecoder" }
                .onFailure { err ->
                    primaryError = err
                    Log.w(TAG, "ImageDecoder failed for uri=$uri, trying BitmapFactory fallback: ${err.javaClass.simpleName}: ${err.message}")
                }
                .getOrNull()
        } else {
            null
        } ?: runCatching {
            decodeWithBitmapFactoryFallback(uri)?.let { it to "BitmapFactory" }
        }.onFailure { err ->
            Log.w(TAG, "BitmapFactory fallback failed for uri=$uri: ${err.javaClass.simpleName}: ${err.message}")
            if (primaryError == null) primaryError = err
        }.getOrNull()

        if (bitmapPair == null) {
            val reason = primaryError?.let { "${it.javaClass.simpleName}: ${it.message ?: "decode returned null"}" }
                ?: "Could not decode image stream"
            Log.w(TAG, "encodeUriToJpeg failed: $reason")
            return@withContext FoodPhotoEncodeResult.Failure(reason)
        }

        val (bitmap, engine) = bitmapPair
        val width = bitmap.width
        val height = bitmap.height
        try {
            val out = ByteArrayOutputStream()
            val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            val bytes = out.toByteArray()
            if (!compressed || bytes.isEmpty()) {
                val reason = "JPEG compression produced empty bytes (${width}x${height})"
                Log.w(TAG, reason)
                return@withContext FoodPhotoEncodeResult.Failure(reason)
            }
            Log.d(TAG, "Encoded food photo via $engine: ${width}x${height}, ${bytes.size} bytes")
            FoodPhotoEncodeResult.Success(
                mimeType = "image/jpeg",
                bytes = bytes,
                width = width,
                height = height
            )
        } catch (t: Throwable) {
            val reason = "JPEG encode error: ${t.javaClass.simpleName}: ${t.message}"
            Log.w(TAG, reason, t)
            FoodPhotoEncodeResult.Failure(reason)
        } finally {
            runCatching { bitmap.recycle() }
        }
    }

    private fun decodeWithImageDecoder(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            error("ImageDecoder requires API 28+")
        }
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val srcW = info.size.width.coerceAtLeast(1)
            val srcH = info.size.height.coerceAtLeast(1)
            val maxDim = maxOf(srcW, srcH)
            if (maxDim > MAX_DIMENSION_PX) {
                val scale = MAX_DIMENSION_PX.toDouble() / maxDim.toDouble()
                val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    /**
     * Reads the content URI stream ONCE into memory so bounds decoding, bitmap decoding,
     * and EXIF orientation inspection never reuse a consumed InputStream or reopen a transient SAF URI.
     */
    private fun decodeWithBitmapFactoryFallback(uri: Uri): Bitmap? {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(chunk)
                if (n <= 0) break
                total += n
                if (total > MAX_INPUT_BYTES) {
                    error("Image exceeds ${MAX_INPUT_BYTES / (1024 * 1024)} MB limit")
                }
                buf.write(chunk, 0, n)
            }
            buf.toByteArray()
        } ?: return null

        if (rawBytes.isEmpty()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxDim / sampleSize > MAX_DIMENSION_PX) {
            sampleSize *= 2
        }

        val decoded = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        ) ?: return null

        val rotated = rotateByExifIfNeeded(rawBytes, decoded)
        if (rotated !== decoded) {
            runCatching { decoded.recycle() }
        }
        return rotated
    }

    private fun rotateByExifIfNeeded(rawBytes: ByteArray, src: Bitmap): Bitmap {
        val orientation = runCatching {
            ByteArrayInputStream(rawBytes).use { bais ->
                ExifInterface(bais).getAttributeInt(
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
        private const val TAG = "FoodPhotoEncoder"
        private const val MAX_DIMENSION_PX = 1280
        private const val JPEG_QUALITY = 82
        private const val MAX_INPUT_BYTES = 25 * 1024 * 1024
    }
}
