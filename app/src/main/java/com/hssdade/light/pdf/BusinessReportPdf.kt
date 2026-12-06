package com.hssdade.light.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.hssdade.light.data.AppointmentEntity
import com.hssdade.light.data.QuoteEntity
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BusinessReportPdf {
    fun create(
        context: Context,
        periodLabel: String,
        rangeSubtitle: String,
        quotes: List<QuoteEntity>,
        appointments: List<AppointmentEntity>,
        brandName: String = "ApexBid",
        companyLicense: String = "",
        companyPhone: String = "",
        languageCode: String = "en"
    ): QuotePdf.GeneratedPdf {
        val doc = PdfDocument()
        val pageWidth = 612
        val pageHeight = 792
        val marginX = 40f
        val contentWidth = pageWidth - marginX * 2
        val bottomLimit = pageHeight - 56f

        val isEs = languageCode == "es"
        val money = NumberFormat.getCurrencyInstance(Locale.US)
        val dateFmt = SimpleDateFormat("MM/dd/yyyy", Locale.US)

        val primaryColor = Color.parseColor("#145A72")
        val darkText = Color.parseColor("#1B262C")
        val mutedText = Color.parseColor("#5C6B73")
        val lightBg = Color.parseColor("#F4F8FA")
        val borderColor = Color.parseColor("#D5E1E6")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DCEBF0")
            textSize = 10f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 9.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedText
            textSize = 8.5f
        }
        val linePaint = Paint().apply {
            color = borderColor
            strokeWidth = 1f
        }

        var pageNum = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas

        fun nextPage(): Float {
            canvas.drawText(
                if (isEs) "Pág. $pageNum" else "Page $pageNum",
                pageWidth - marginX - 45f,
                pageHeight - 24f,
                mutedPaint
            )
            doc.finishPage(page)
            pageNum++
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            page = doc.startPage(pageInfo)
            canvas = page.canvas
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 40f, Paint().apply { color = primaryColor })
            val hdr = "${brandName.ifBlank { "ApexBid" }} · $periodLabel"
            canvas.drawText(hdr, marginX, 25f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 11f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            })
            return 62f
        }

        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 88f, Paint().apply { color = primaryColor })
        canvas.drawText(brandName.ifBlank { "ApexBid" }, marginX, 36f, titlePaint)
        val infoSub = buildList {
            add(if (isEs) "Informe Financiero y Operativo" else "Financial & Operations Report")
            if (companyLicense.isNotBlank()) add("Lic: $companyLicense")
            if (companyPhone.isNotBlank()) add("Tel: $companyPhone")
        }.joinToString("  ·  ")
        canvas.drawText(infoSub, marginX, 55f, subtitlePaint)
        canvas.drawText("$periodLabel ($rangeSubtitle)", marginX, 72f, subtitlePaint)

        var y = 108f

        val invoicedSum = quotes.filter { it.status == "Facturada" }.sumOf { it.total }
        val approvedSum = quotes.filter { it.status == "Aprobada" }.sumOf { it.total }
        val pendingSum = quotes.filter { it.status == "Pendiente" }.sumOf { it.total }
        val completedVisits = appointments.count { it.status == "Completada" }

        val summaryRect = RectF(marginX, y, pageWidth - marginX, y + 66f)
        canvas.drawRoundRect(summaryRect, 8f, 8f, Paint().apply { color = lightBg })
        canvas.drawRoundRect(summaryRect, 8f, 8f, linePaint)

        canvas.drawText(
            "${if (isEs) "Facturado" else "Invoiced"}: ${money.format(invoicedSum)}",
            marginX + 12f,
            y + 22f,
            boldBody
        )
        canvas.drawText(
            "${if (isEs) "Aprobado" else "Approved"}: ${money.format(approvedSum)}",
            marginX + 210f,
            y + 22f,
            boldBody
        )
        canvas.drawText(
            "${if (isEs) "Pendiente" else "Pending"}: ${money.format(pendingSum)}",
            marginX + 12f,
            y + 46f,
            bodyPaint
        )
        canvas.drawText(
            "${if (isEs) "Visitas completadas" else "Completed visits"}: $completedVisits / ${appointments.size}",
            marginX + 210f,
            y + 46f,
            bodyPaint
        )
        y += 88f

        canvas.drawText(
            if (isEs) "DETALLE DE COTIZACIONES Y FACTURAS (${quotes.size})" else "QUOTES & INVOICES DETAIL (${quotes.size})",
            marginX,
            y,
            sectionPaint
        )
        y += 18f

        quotes.forEach { q ->
            if (y + 24f > bottomLimit) {
                y = nextPage()
            }
            val dt = dateFmt.format(Date(q.createdAt))
            val displayStatus = if (isEs) q.status else when (q.status) {
                "Facturada" -> "Invoiced"
                "Aprobada" -> "Approved"
                else -> "Pending"
            }
            val leftStr = "$dt · ${q.clientName} [$displayStatus]"
            val rightStr = money.format(q.total)
            canvas.drawText(leftStr.take(66), marginX, y, bodyPaint)
            canvas.drawText(rightStr, pageWidth - marginX - boldBody.measureText(rightStr), y, boldBody)
            y += 14f
            canvas.drawLine(marginX, y, pageWidth - marginX, y, linePaint)
            y += 8f
        }

        canvas.drawText(
            if (isEs) "Pág. $pageNum" else "Page $pageNum",
            pageWidth - marginX - 45f,
            pageHeight - 24f,
            mutedPaint
        )
        doc.finishPage(page)

        val safePeriod = periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Report" }
        val fileName = "Report_${safePeriod}_${System.currentTimeMillis()}.pdf"
        val outFile = File(context.cacheDir, fileName)
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (itemUri != null) {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        outFile.inputStream().use { it.copyTo(out) }
                    }
                }
            }
        } catch (_: Exception) { }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        return QuotePdf.GeneratedPdf(fileName, uri)
    }
}
