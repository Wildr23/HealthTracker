package com.gymtracker.app.data.health

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import com.googlecode.tesseract.android.TessBaseAPI
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class OcrExtractionResult(
    val text: String,
    val usedTesseract: Boolean,
    val errorMessage: String? = null
)

@Singleton
class MedicalDocumentOcrEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    @Volatile
    private var pdfBoxInitialized = false
    private val tessDownloadMutex = Mutex()

    private fun ensurePdfBox() {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context)
                    pdfBoxInitialized = true
                }
            }
        }
    }

    suspend fun extractText(filePath: String): OcrExtractionResult = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) {
            return@withContext OcrExtractionResult("", usedTesseract = false, errorMessage = "File not found")
        }

        if (file.extension.lowercase() in setOf("md", "txt")) {
            val txt = runCatching { file.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            return@withContext OcrExtractionResult(
                text = txt,
                usedTesseract = false,
                errorMessage = if (txt.isBlank()) "Empty text file" else null
            )
        }

        val isPdf = file.extension.equals("pdf", ignoreCase = true)
        if (isPdf) {
            val pdfText = runCatching {
                ensurePdfBox()
                PDDocument.load(file).use { doc ->
                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                    }
                    stripper.getText(doc).trim()
                }
            }.getOrDefault("")
            if (isReadableExtractedText(pdfText)) {
                return@withContext OcrExtractionResult(text = pdfText, usedTesseract = false)
            }
            return@withContext runPdfBitmapOcrStreaming(file)
        }

        val bmp = decodeScaledBitmap(file)
            ?: return@withContext OcrExtractionResult("", usedTesseract = true, errorMessage = "Cannot decode image")
        try {
            val langs = prepareTesseractLangs()
            val tess = TessBaseAPI()
            try {
                if (!tess.init(context.filesDir.absolutePath, langs)) {
                    error("Tesseract init failed")
                }
                tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
                tess.setVariable("preserve_interword_spaces", "1")
                tess.setImage(bmp)
                OcrExtractionResult(text = tess.utF8Text.orEmpty().trim(), usedTesseract = true)
            } finally {
                runCatching { tess.recycle() }
            }
        } catch (t: Throwable) {
            OcrExtractionResult("", usedTesseract = true, errorMessage = t.message ?: "OCR failed")
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Streams one PDF page bitmap at a time and recycles immediately after OCR to prevent OOM on
     * high-resolution multi-page clinic blanks.
     */
    private suspend fun runPdfBitmapOcrStreaming(pdfFile: File): OcrExtractionResult {
        val pfd = runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull() ?: return OcrExtractionResult("", usedTesseract = true, errorMessage = "Cannot open PDF")

        return try {
            val langs = prepareTesseractLangs()
            val tess = TessBaseAPI()
            try {
                if (!tess.init(context.filesDir.absolutePath, langs)) {
                    error("Tesseract init failed")
                }
                tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
                tess.setVariable("preserve_interword_spaces", "1")

                val sb = StringBuilder()
                PdfRenderer(pfd).use { renderer ->
                    val maxPages = renderer.pageCount.coerceAtMost(4)
                    for (i in 0 until maxPages) {
                        var bmp: Bitmap? = null
                        try {
                            renderer.openPage(i).use { page ->
                                val targetScale = (2400f / page.width.coerceAtLeast(1)).coerceIn(2.5f, 4.0f)
                                val w = (page.width * targetScale).toInt().coerceIn(800, 2480)
                                val h = (page.height * targetScale).toInt().coerceIn(800, 3508)
                                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp!!).drawColor(Color.WHITE)
                                page.render(bmp!!, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            }
                            tess.setImage(bmp)
                            val out = tess.utF8Text.orEmpty().trim()
                            if (out.isNotEmpty()) sb.appendLine(out)
                        } finally {
                            runCatching { bmp?.recycle() }
                        }
                    }
                }
                OcrExtractionResult(text = sb.toString().trim(), usedTesseract = true)
            } finally {
                runCatching { tess.recycle() }
            }
        } catch (t: Throwable) {
            OcrExtractionResult("", usedTesseract = true, errorMessage = t.message ?: "PDF OCR failed")
        } finally {
            runCatching { pfd.close() }
        }
    }

    private suspend fun prepareTesseractLangs(): String = tessDownloadMutex.withLock {
        val tessDir = File(context.filesDir, "tessdata").apply { mkdirs() }
        val ukrReady = ensureTrainedData(File(tessDir, "ukr.traineddata"), TESS_UKR_URL)
        val engReady = ensureTrainedData(File(tessDir, "eng.traineddata"), TESS_ENG_URL)
        buildList {
            if (ukrReady) add("ukr")
            if (engReady) add("eng")
        }.joinToString("+").ifBlank {
            error("Немає інтернету для першого завантаження мовного пакета OCR (ukr.traineddata)")
        }
    }

    private fun ensureTrainedData(target: File, urlStr: String): Boolean {
        if (target.exists() && target.length() > 100_000L) return true
        val tmp = File(target.parentFile, "${target.name}.tmp")
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 25_000
                instanceFollowRedirects = true
            }
            conn.inputStream.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            if (tmp.length() > 100_000L) {
                if (target.exists()) target.delete()
                tmp.renameTo(target)
            } else {
                tmp.delete()
                false
            }
        }.getOrElse {
            tmp.delete()
            false
        }
    }

    private fun isReadableExtractedText(text: String): Boolean {
        if (text.length < 25) return false
        val letterCount = text.count { it.isLetter() }
        if (letterCount < 15) return false
        val corrupted = text.count { ch ->
            ch == '\uFFFD' || (ch < ' ' && ch != '\n' && ch != '\r' && ch != '\t')
        }
        return corrupted.toFloat() / text.length.coerceAtLeast(1) < 0.15f
    }

    private fun decodeScaledBitmap(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        val sample = (maxDim / 2400).coerceAtLeast(1)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return decoded
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    companion object {
        private const val TESS_UKR_URL =
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/ukr.traineddata"
        private const val TESS_ENG_URL =
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata"
    }
}
