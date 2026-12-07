package com.hssdade.light.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.hssdade.light.AppFileStorage
import com.hssdade.light.ProPlanManager
import com.hssdade.light.data.QuoteEntity
import com.hssdade.light.extractExtraMaterialsFromObservations
import com.hssdade.light.extractLineItemsMapFromObservations
import com.hssdade.light.stripFinancialTags
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object QuotePdf {
    data class GeneratedPdf(val fileName: String, val uri: Uri?)

    fun create(
        context: Context,
        quote: QuoteEntity,
        companyLicense: String = "",
        companyPhone: String = "",
        brandName: String = "ApexBid",
        languageCode: String = "en",
        taxOrPermitAmount: Double = 0.0
    ): GeneratedPdf {
        val doc = PdfDocument()
        val pageWidth = 612
        val pageHeight = 792
        val marginX = 40f
        val contentWidth = pageWidth - marginX * 2
        val bottomLimit = pageHeight - 66f

        val isEs = languageCode == "es"
        val isInvoice = quote.status == "Facturada"
        val money = NumberFormat.getCurrencyInstance(Locale.US)
        val dateFmt = SimpleDateFormat("MM/dd/yyyy", Locale.US)

        val primaryColor = Color.parseColor("#145A72")
        val darkText = Color.parseColor("#1B262C")
        val mutedText = Color.parseColor("#5C6B73")
        val lightBg = Color.parseColor("#F4F8FA")
        val borderColor = Color.parseColor("#D5E1E6")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DCEBF0")
            textSize = 9.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 9.8f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedText
            textSize = 8.8f
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas

        fun drawFooterOnPage(c: Canvas, pNum: Int) {
            val footerY = pageHeight - 36f
            val linePaint = Paint().apply { color = borderColor; strokeWidth = 1f }
            c.drawLine(marginX, footerY - 10f, pageWidth - marginX, footerY - 10f, linePaint)
            val paymentFooter = ProPlanManager.buildPaymentScheduleText(context, languageCode)
            val footerLines = wrapText(paymentFooter, mutedPaint, contentWidth - 65f)
            var fy = footerY + 2f
            footerLines.take(2).forEach { fl ->
                c.drawText(fl, marginX, fy, mutedPaint)
                fy += 11f
            }
            val pageStr = if (isEs) "Pág. $pNum" else "Page $pNum"
            val pWidth = mutedPaint.measureText(pageStr)
            c.drawText(pageStr, pageWidth - marginX - pWidth, footerY + 2f, mutedPaint)
        }

        fun startNewPage(): Float {
            drawFooterOnPage(canvas, pageNumber)
            doc.finishPage(page)
            pageNumber++
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            page = doc.startPage(pageInfo)
            canvas = page.canvas

            val miniHeaderPaint = Paint().apply { color = primaryColor }
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 40f, miniHeaderPaint)
            val docLabel = if (isInvoice) (if (isEs) "FACTURA" else "INVOICE") else (if (isEs) "COTIZACIÓN" else "ESTIMATE")
            val hdrText = "${brandName.ifBlank { "ApexBid" }} · $docLabel #${quote.id.toString().padStart(4, '0')} · ${quote.clientName}"
            val smallHdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(hdrText.take(88), marginX, 25f, smallHdrPaint)
            return 62f
        }

        // Page 1 Header Banner
        val headerPaint = Paint().apply { color = primaryColor }
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 96f, headerPaint)

        var textStartX = marginX
        val logoFile = File(context.filesDir, "company_logo.png")
        val logoBmp: Bitmap? = try {
            if (logoFile.exists()) BitmapFactory.decodeFile(logoFile.absolutePath)
            else BitmapFactory.decodeResource(context.resources, com.hssdade.light.R.drawable.apexbid_icon)
        } catch (_: Exception) {
            null
        }
        if (logoBmp != null) {
            val destRect = RectF(marginX, 18f, marginX + 56f, 74f)
            val clipPath = Path().apply { addRoundRect(RectF(destRect), 10f, 10f, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(logoBmp, null, destRect, null)
            canvas.restore()
            logoBmp.recycle()
            textStartX = marginX + 66f
        }

        val docTitle = if (isInvoice) (if (isEs) "FACTURA" else "INVOICE") else (if (isEs) "COTIZACIÓN" else "ESTIMATE")
        val docNum = "#${quote.id.toString().padStart(4, '0')}"
        val rightTitleW = docTitlePaint.measureText(docTitle)
        val rightSub = "$docNum · ${dateFmt.format(Date(quote.createdAt))}"
        val rightSubW = subtitlePaint.measureText(rightSub)
        val rightBlockLeft = pageWidth - marginX - maxOf(rightTitleW, rightSubW) - 10f

        val displayBrand = brandName.ifBlank { "ApexBid" }
        canvas.drawText(displayBrand, textStartX, 40f, titlePaint)
        val subLine = buildList {
            if (companyLicense.isNotBlank()) add("Lic: $companyLicense")
            if (companyPhone.isNotBlank()) add("Tel: $companyPhone")
        }.joinToString(" · ").ifBlank {
            if (isEs) "Servicios Eléctricos" else "Electrical Services"
        }
        canvas.drawText(subLine.take(44), textStartX, 60f, subtitlePaint)

        canvas.drawText(docTitle, pageWidth - marginX - rightTitleW, 40f, docTitlePaint)
        canvas.drawText(rightSub, pageWidth - marginX - rightSubW, 60f, subtitlePaint)

        var y = 114f

        // Client Card
        val cardPaint = Paint().apply { color = lightBg }
        val strokePaint = Paint().apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val clientRect = RectF(marginX, y, pageWidth - marginX, y + 74f)
        canvas.drawRoundRect(clientRect, 8f, 8f, cardPaint)
        canvas.drawRoundRect(clientRect, 8f, 8f, strokePaint)

        canvas.drawText(if (isEs) "CLIENTE / PROYECTO" else "CUSTOMER / PROJECT", marginX + 12f, y + 18f, sectionPaint)
        canvas.drawText(quote.clientName, marginX + 12f, y + 35f, boldBodyPaint)
        val contactLine = listOf(quote.clientPhone, quote.clientEmail).filter { it.isNotBlank() }.joinToString("   |   ")
        if (contactLine.isNotBlank()) {
            canvas.drawText(contactLine, marginX + 12f, y + 50f, bodyPaint)
        }
        if (quote.clientAddress.isNotBlank()) {
            canvas.drawText(quote.clientAddress, marginX + 12f, y + 64f, mutedPaint)
        }
        y += 90f

        // Services Table Header
        canvas.drawText(if (isEs) "SERVICIOS INCLUIDOS" else "INCLUDED SERVICES", marginX, y, sectionPaint)
        y += 10f
        val tblHeaderPaint = Paint().apply { color = primaryColor }
        canvas.drawRect(marginX, y, pageWidth - marginX, y + 22f, tblHeaderPaint)
        val tblHdrText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(if (isEs) "Descripción del Servicio" else "Service Description", marginX + 8f, y + 15f, tblHdrText)
        val unitHdr = if (isEs) "C/U" else "Unit"
        val amtHdr = if (isEs) "Importe" else "Amount"
        canvas.drawText(unitHdr, pageWidth - marginX - 115f - tblHdrText.measureText(unitHdr), y + 15f, tblHdrText)
        canvas.drawText(amtHdr, pageWidth - marginX - 8f - tblHdrText.measureText(amtHdr), y + 15f, tblHdrText)
        y += 32f

        val lineItemsMap = extractLineItemsMapFromObservations(quote.observations)
        val serviceParts = splitServiceEntries(quote.serviceName)
        val extraMat = extractExtraMaterialsFromObservations(quote.observations)
        val netServiceBudget = (quote.total - extraMat - taxOrPermitAmount).coerceAtLeast(0.0)
        val mappedValues = lineItemsMap.values.toList()

        val parsedMeta = serviceParts.mapIndexed { idx, rawPart ->
            val rawTrimmed = rawPart.trim()
            val qtyMatch = Regex("""^\(x(\d+)\)\s*(.+)$""").find(rawTrimmed)
            val itemCount = (qtyMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1).coerceAtLeast(1)
            val namePart = qtyMatch?.groupValues?.get(2) ?: rawTrimmed
            val cleanName = namePart.split("|").let { arr ->
                if (arr.size >= 2) (if (isEs) arr[1].trim() else arr[0].trim()) else namePart.trim()
            }.removePrefix("• ").trim()
            val displayItemName = if (itemCount > 1 && !cleanName.startsWith("(x")) "(x$itemCount) $cleanName" else cleanName
            val explicitAmt = mappedValues.getOrNull(idx)?.getOrNull(4)?.takeIf { it > 0.0 }
            Triple(itemCount, displayItemName, explicitAmt)
        }

        val allHaveExplicit = parsedMeta.isNotEmpty() && parsedMeta.all { it.third != null }
        val explicitSum = parsedMeta.sumOf { it.third ?: 0.0 }
        val totalUnitsWeight = parsedMeta.sumOf { it.first }.coerceAtLeast(1)

        parsedMeta.forEach { (itemCount, displayItemName, explicitAmt) ->
            val lineTotalAmount = when {
                allHaveExplicit && explicitSum > 0.0 -> {
                    val scale = if (netServiceBudget > 0.0) netServiceBudget / explicitSum else 1.0
                    (explicitAmt ?: 0.0) * scale
                }
                explicitAmt != null -> explicitAmt
                netServiceBudget > 0.0 -> netServiceBudget * (itemCount.toDouble() / totalUnitsWeight.toDouble())
                else -> 0.0
            }
            val unitPriceAmount = if (lineTotalAmount > 0.0) lineTotalAmount / itemCount else 0.0

            val wrapped = wrapText("• $displayItemName", bodyPaint, contentWidth - 155f)
            val neededH = wrapped.size * 14f + 6f
            if (y + neededH > bottomLimit) {
                y = startNewPage()
            }
            wrapped.forEachIndexed { lineIdx, line ->
                canvas.drawText(line, marginX + 6f, y, bodyPaint)
                if (lineIdx == 0 && lineTotalAmount > 0.0) {
                    val uStr = money.format(unitPriceAmount)
                    val pStr = money.format(lineTotalAmount)
                    canvas.drawText(uStr, pageWidth - marginX - 105f - mutedPaint.measureText(uStr), y, mutedPaint)
                    canvas.drawText(pStr, pageWidth - marginX - 8f - boldBodyPaint.measureText(pStr), y, boldBodyPaint)
                }
                y += 14f
            }
            canvas.drawLine(marginX, y - 2f, pageWidth - marginX, y - 2f, strokePaint)
            y += 6f
        }

        // Totals Block
        val totalsHeight = 46f + (if (extraMat > 0.0) 16f else 0f) + (if (taxOrPermitAmount > 0.0) 16f else 0f)
        if (y + totalsHeight > bottomLimit) {
            y = startNewPage()
        }
        y += 4f
        if (extraMat > 0.0) {
            val lbl = if (isEs) "Materiales adicionales:" else "Extra materials:"
            val valStr = money.format(extraMat)
            canvas.drawText(lbl, pageWidth - marginX - 180f, y, bodyPaint)
            canvas.drawText(valStr, pageWidth - marginX - 8f - boldBodyPaint.measureText(valStr), y, boldBodyPaint)
            y += 16f
        }
        if (taxOrPermitAmount > 0.0) {
            val lbl = if (isEs) "Impuestos / Permisos:" else "Tax / Permits:"
            val valStr = money.format(taxOrPermitAmount)
            canvas.drawText(lbl, pageWidth - marginX - 180f, y, bodyPaint)
            canvas.drawText(valStr, pageWidth - marginX - 8f - boldBodyPaint.measureText(valStr), y, boldBodyPaint)
            y += 16f
        }

        val totalBox = RectF(pageWidth - marginX - 210f, y, pageWidth - marginX, y + 32f)
        canvas.drawRoundRect(totalBox, 6f, 6f, cardPaint)
        canvas.drawRoundRect(totalBox, 6f, 6f, strokePaint)
        canvas.drawText("TOTAL", totalBox.left + 12f, totalBox.top + 21f, boldBodyPaint)
        val totalStr = money.format(quote.total)
        canvas.drawText(totalStr, totalBox.right - 12f - totalPaint.measureText(totalStr), totalBox.top + 22f, totalPaint)
        y += 46f

        // Scope of Work (Multi-page aware)
        val scopeText = if (isEs) quote.descriptionEs.ifBlank { quote.descriptionEn } else quote.descriptionEn.ifBlank { quote.descriptionEs }
        if (scopeText.isNotBlank()) {
            if (y + 34f > bottomLimit) y = startNewPage()
            canvas.drawText(if (isEs) "ALCANCE DEL TRABAJO" else "SCOPE OF WORK", marginX, y, sectionPaint)
            y += 15f
            scopeText.lines().forEach { paragraph ->
                val trimmed = paragraph.trim()
                val isBullet = trimmed.startsWith("•")
                val pLines = if (trimmed.isEmpty()) listOf("") else wrapText(trimmed, bodyPaint, contentWidth - (if (isBullet) 12f else 0f))
                pLines.forEachIndexed { lIdx, ln ->
                    if (y + 14f > bottomLimit) {
                        y = startNewPage()
                    }
                    val xPos = if (isBullet && lIdx > 0) marginX + 10f else marginX
                    canvas.drawText(ln, xPos, y, bodyPaint)
                    y += 14f
                }
            }
            y += 8f
        }

        // Notes / Observations (Multi-page aware)
        val cleanNotes = stripFinancialTags(quote.observations)
        if (cleanNotes.isNotBlank()) {
            if (y + 32f > bottomLimit) y = startNewPage()
            canvas.drawText(if (isEs) "NOTAS Y CONDICIONES" else "NOTES & TERMS", marginX, y, sectionPaint)
            y += 14f
            cleanNotes.lines().forEach { paragraph ->
                val trimmed = paragraph.trim()
                val pLines = if (trimmed.isEmpty()) listOf("") else wrapText(trimmed, mutedPaint, contentWidth)
                pLines.forEach { ln ->
                    if (y + 13f > bottomLimit) {
                        y = startNewPage()
                    }
                    canvas.drawText(ln, marginX, y, mutedPaint)
                    y += 13f
                }
            }
            y += 10f
        }

        // Attached Job Photos (Multi-page aware)
        val photoPaths = quote.photoUris.split("|").filter { it.isNotBlank() && File(it).exists() }
        if (photoPaths.isNotEmpty()) {
            if (y + 115f > bottomLimit) y = startNewPage()
            canvas.drawText(if (isEs) "EVIDENCIA FOTOGRÁFICA" else "JOB SITE PHOTOS", marginX, y, sectionPaint)
            y += 10f
            var xPhoto = marginX
            photoPaths.forEach { path ->
                if (xPhoto + 155f > pageWidth - marginX) {
                    xPhoto = marginX
                    y += 112f
                }
                if (y + 105f > bottomLimit) {
                    y = startNewPage()
                    xPhoto = marginX
                }
                val bmp = decodeSampledBitmap(path, 450, 300)
                if (bmp != null) {
                    val rect = RectF(xPhoto, y, xPhoto + 150f, y + 100f)
                    canvas.drawBitmap(bmp, null, rect, null)
                    canvas.drawRect(rect, strokePaint)
                    bmp.recycle()
                    xPhoto += 162f
                }
            }
            y += 116f
        }

        // Customer Signature Block (Multi-page aware)
        if (quote.signatureData.isNotBlank()) {
            if (y + 85f > bottomLimit) y = startNewPage()
            canvas.drawText(if (isEs) "FIRMA DE ACEPTACIÓN DEL CLIENTE" else "CUSTOMER ACCEPTANCE SIGNATURE", marginX, y, sectionPaint)
            y += 8f
            val sigBox = RectF(marginX, y, marginX + 220f, y + 62f)
            canvas.drawRoundRect(sigBox, 6f, 6f, strokePaint)
            val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#143C4E")
                style = Paint.Style.STROKE
                strokeWidth = 2.2f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            quote.signatureData.split(";").forEach { strokeStr ->
                val pts = strokeStr.split("|").mapNotNull { pair ->
                    val xy = pair.split(",")
                    if (xy.size == 2) {
                        val nx = xy[0].toFloatOrNull()
                        val ny = xy[1].toFloatOrNull()
                        if (nx != null && ny != null) {
                            (sigBox.left + nx * sigBox.width()) to (sigBox.top + ny * sigBox.height())
                        } else null
                    } else null
                }
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts[0].first, pts[0].second)
                        for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
                    }
                    canvas.drawPath(path, sigPaint)
                }
            }
        }

        drawFooterOnPage(canvas, pageNumber)
        doc.finishPage(page)

        val safeClient = quote.clientName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "Client" }
        val prefix = if (isInvoice) "Invoice" else "Estimate"
        val fileName = "${prefix}_${safeClient}_${quote.id}.pdf"
        val outFile = File(context.cacheDir, fileName)
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()

        val subFolder = if (isInvoice) "Invoices" else "Quotes"
        AppFileStorage.saveFileToApexBidFolder(context, outFile, fileName, "application/pdf", subFolder)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        return GeneratedPdf(fileName, uri)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun saveCopyToDownloads(context: Context, sourceFile: File, fileName: String) {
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
                        sourceFile.inputStream().use { it.copyTo(out) }
                    }
                }
            }
        } catch (_: Exception) { }
    }
}
private fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var inSampleSize = 1
            if (opts.outHeight > reqHeight || opts.outWidth > reqWidth) {
                val halfH = opts.outHeight / 2
                val halfW = opts.outWidth / 2
                while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            BitmapFactory.decodeFile(path, decodeOpts)
        } catch (_: Exception) {
            null
        }
    }
private fun splitServiceEntries(raw: String): List<String> {
        val tokens = raw.split(" / ").map { it.trim() }.filter { it.isNotBlank() }
        if (!raw.contains("|")) return tokens
        val merged = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            val cur = tokens[i]
            if (cur.contains("|")) {
                merged.add(cur)
                i++
            } else if (i + 1 < tokens.size && tokens[i + 1].contains("|")) {
                merged.add("$cur / ${tokens[i + 1]}")
                i += 2
            } else if (merged.isNotEmpty()) {
                merged[merged.lastIndex] = "${merged.last()} / $cur"
                i++
            } else {
                merged.add(cur)
                i++
            }
        }
        return merged
    }
