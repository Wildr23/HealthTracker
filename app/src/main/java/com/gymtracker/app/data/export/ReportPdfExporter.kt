package com.gymtracker.app.data.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.LabsRepository
import com.gymtracker.app.data.repo.MedicalRecordsRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.ComprehensiveReportBuilder
import com.gymtracker.app.domain.ComprehensiveReportDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReportPdfExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsRepo: UserPreferencesRepository,
    private val workoutRepository: WorkoutRepository,
    private val dailyVitalsDao: DailyVitalsDao,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val bodyWeightDao: BodyWeightDao,
    private val labsRepository: LabsRepository,
    private val supplementRepository: SupplementRepository,
    private val medicalRecordsRepository: MedicalRecordsRepository,
    private val healthJournalRepository: HealthJournalRepository
) {
    private fun exportsDir(): File = File(context.filesDir, "exports").apply { mkdirs() }

    suspend fun buildDocument(periodDays: Int, isUk: Boolean): ComprehensiveReportDocument = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.getOnce()
        val workouts = workoutRepository.observeCompletedWorkouts().first()
        val vitals = dailyVitalsDao.getAllOnce()
        val scaleMap = scaleReadingsRepository.readingsByDate.first()
        val bodyWeights = bodyWeightDao.getAllAsc()
        val labs = labsRepository.observeReportsWithMarkers().first()
        val stack = supplementRepository.observeAllActiveStack().first()
        val allergies = medicalRecordsRepository.observeAllergies().first()
        val cases = medicalRecordsRepository.observeCases().first()
        val prescriptions = medicalRecordsRepository.observePrescriptions().first()
        val painLogs = healthJournalRepository.observeActivePainLogs(72).first()

        ComprehensiveReportBuilder.build(
            periodDays = periodDays,
            isUk = isUk,
            prefs = prefs,
            completedWorkouts = workouts,
            vitals = vitals,
            scaleReadings = scaleMap,
            bodyWeights = bodyWeights,
            labs = labs,
            stack = stack,
            allergies = allergies,
            cases = cases,
            prescriptions = prescriptions,
            activePainLogs = painLogs,
            now = Instant.now()
        )
    }

    suspend fun exportPdfFile(periodDays: Int, isUk: Boolean): File = withContext(Dispatchers.IO) {
        val docModel = buildDocument(periodDays, isUk)
        val outFile = File(exportsDir(), "health_tracker_${docModel.periodDays}d_${docModel.generatedDate}.pdf")

        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        val contentWidth = (pageWidth - margin * 2).toInt()
        val bottomLimit = pageHeight - 44f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2563EB")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2937")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#374151")
            textSize = 10.5f
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6B7280")
            textSize = 9f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#E5E7EB")
            strokeWidth = 1f
        }

        val pdf = PdfDocument()
        try {
            var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas
            var y = margin

            fun drawFooter() {
                canvas.drawText("Health Tracker • ${docModel.subtitle}", margin, pageHeight - 20f, footerPaint)
                val pageLabel = if (isUk) "стор. $pageNum" else "p. $pageNum"
                canvas.drawText(pageLabel, pageWidth - margin - 40f, pageHeight - 20f, footerPaint)
            }

            fun newPage() {
                drawFooter()
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = margin
            }

            fun drawWrapped(text: String, paint: TextPaint, spacingAfter: Float) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1.08f)
                    .build()
                if (y + layout.height > bottomLimit) {
                    newPage()
                }
                canvas.save()
                canvas.translate(margin, y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + spacingAfter
            }

            drawWrapped(docModel.title, titlePaint, 4f)
            drawWrapped(docModel.subtitle, subPaint, 8f)
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 12f

            docModel.sections.forEach { sec ->
                if (y + 38f > bottomLimit) newPage()
                drawWrapped(sec.heading, sectionPaint, 5f)
                sec.bullets.forEach { bullet ->
                    drawWrapped("• $bullet", bodyPaint, 4f)
                }
                y += 8f
            }

            drawFooter()
            pdf.finishPage(page)
            FileOutputStream(outFile).use { os -> pdf.writeTo(os) }
        } finally {
            pdf.close()
        }
        outFile
    }

    suspend fun exportMarkdownFile(periodDays: Int, isUk: Boolean): File = withContext(Dispatchers.IO) {
        val docModel = buildDocument(periodDays, isUk)
        val outFile = File(exportsDir(), "health_tracker_${docModel.periodDays}d_${docModel.generatedDate}.md")
        outFile.writeText(docModel.markdown, Charsets.UTF_8)
        outFile
    }

    fun shareExportedFile(file: File, mimeType: String, chooserTitle: String): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
