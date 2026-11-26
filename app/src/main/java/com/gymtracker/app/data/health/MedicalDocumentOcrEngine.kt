package com.gymtracker.app.data.health

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.googlecode.tesseract.android.TessBaseAPI
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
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

    private fun ensurePdfBox() {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(context)
            pdfBoxInitialized = true
        }
    }

    suspend fun extractText(filePath: String): OcrExtractionResult = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) {
            return@withContext OcrExtractionResult("", usedTesseract = false, errorMessage = "File not found")
        }

        val isPdf = file.extension.equals("pdf", ignoreCase = true)
        if (isPdf) {
            val pdfText = runCatching {
                ensurePdfBox()
                PDDocument.load(file).use { doc ->
                    PDFTextStripper().getText(doc).trim()
                }
            }.getOrDefault("")
            if (pdfText.length >= 25) {
                return@withContext OcrExtractionResult(text = pdfText, usedTesseract = false)
            }
            return@withContext runPdfBitmapOcr(file)
        }

        val bmp = decodeScaledBitmap(file)
            ?: return@withContext OcrExtractionResult("", usedTesseract = true, errorMessage = "Cannot decode image")
        try {
            val text = runTesseractOnBitmaps(listOf(bmp))
            OcrExtractionResult(text = text, usedTesseract = true)
        } catch (t: Throwable) {
            OcrExtractionResult("", usedTesseract = true, errorMessage = t.message ?: "OCR failed")
        } finally {
            bmp.recycle()
        }
    }

    private fun runPdfBitmapOcr(pdfFile: File): OcrExtractionResult {
        val pfd = runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull() ?: return OcrExtractionResult("", usedTesseract = true, errorMessage = "Cannot open PDF")

        val bitmaps = mutableListOf<Bitmap>()
        return try {
            PdfRenderer(pfd).use { renderer ->
                val maxPages = renderer.pageCount.coerceAtMost(3)
                for (i in 0 until maxPages) {
                    renderer.openPage(i).use { page ->
                        val scale = 2
                        val bmp = Bitmap.createBitmap(
                            (page.width * scale).coerceAtMost(2400),
                            (page.height * scale).coerceAtMost(3200),
                            Bitmap.Config.ARGB_8888
                        )
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps += bmp
                    }
                }
            }
            val text = runTesseractOnBitmaps(bitmaps)
            OcrExtractionResult(text = text, usedTesseract = true)
        } catch (t: Throwable) {
            OcrExtractionResult("", usedTesseract = true, errorMessage = t.message ?: "PDF OCR failed")
        } finally {
            bitmaps.forEach { runCatching { it.recycle() } }
            runCatching { pfd.close() }
        }
    }

    private fun runTesseractOnBitmaps(bitmaps: List<Bitmap>): String {
        val tessDir = File(context.filesDir, "tessdata").apply { mkdirs() }
        val ukrReady = ensureTrainedData(File(tessDir, "ukr.traineddata"), TESS_UKR_URL)
        val engReady = ensureTrainedData(File(tessDir, "eng.traineddata"), TESS_ENG_URL)
        val langs = buildList {
            if (ukrReady) add("ukr")
            if (engReady) add("eng")
        }.joinToString("+").ifBlank {
            error("Немає інтернету для першого завантаження мовного пакета OCR (ukr.traineddata)")
        }

        val tess = TessBaseAPI()
        return try {
            val ok = tess.init(context.filesDir.absolutePath, langs)
            if (!ok) error("Tesseract init failed")
            buildString {
                for (bmp in bitmaps) {
                    tess.setImage(bmp)
                    val out = tess.utF8Text.orEmpty().trim()
                    if (out.isNotEmpty()) appendLine(out)
                }
            }.trim()
        } finally {
            runCatching { tess.recycle() }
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
                tmp.renameTo(target)
                true
            } else {
                tmp.delete()
                false
            }
        }.getOrElse {
            tmp.delete()
            false
        }
    }

    private fun decodeScaledBitmap(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        val sample = (maxDim / 2000).coerceAtLeast(1)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    companion object {
        private const val TESS_UKR_URL =
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/ukr.traineddata"
        private const val TESS_ENG_URL =
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata"
    }
}
