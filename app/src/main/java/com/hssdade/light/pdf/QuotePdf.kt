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
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PdfQuoteInput(
    val id: Int = 1,
    val clientName: String = "",
    val clientPhone: String = "",
    val clientEmail: String = "",
    val clientAddress: String = "",
    val serviceName: String = "",
    val descriptionEs: String = "",
    val descriptionEn: String = "",
    val observations: String = "",
    val photoUris: String = "",
    val signatureData: String = "",
    val total: Double = 0.0,
    val status: String = "Cotizada",
    val createdAt: Long = System.currentTimeMillis()
)

object QuotePdf {
    data class GeneratedPdf(val fileName: String, val uri: Uri?)

    private fun extractField(obj: Any, vararg names: String): Any? {
        if (obj is Map<*, *>) {
            for (n in names) {
                if (obj.containsKey(n)) return obj[n]
            }
            return null
        }
        val cls = obj.javaClass
        for (n in names) {
            try {
                val getter = cls.getMethod("get" + n.replaceFirstChar { it.uppercase() })
                return getter.invoke(obj)
            } catch (_: Exception) { }
            try {
                val field = cls.getDeclaredField(n)
                field.isAccessible = true
                return field.get(obj)
            } catch (_: Exception) { }
        }
        return null
    }

    private fun toPdfQuoteInput(source: Any): PdfQuoteInput {
        if (source is PdfQuoteInput) return source
        val idVal = (extractField(source, "id", "quoteId") as? Number)?.toInt() ?: 1
        val clientName = extractField(source, "clientName", "customerName", "client")?.toString() ?: ""
        val clientPhone = extractField(source, "clientPhone", "customerPhone", "phone")?.toString() ?: ""
        val clientEmail = extractField(source, "clientEmail", "customerEmail", "email")?.toString() ?: ""
        val clientAddress = extractField(source, "clientAddress", "jobAddress", "address")?.toString() ?: ""
        val serviceName = extractField(source, "serviceName", "services", "title")?.toString() ?: ""
        val descriptionEs = extractField(source, "descriptionEs", "scopeEs", "description")?.toString() ?: ""
        val descriptionEn = extractField(source, "descriptionEn", "scopeEn")?.toString() ?: ""
        val observations = extractField(source, "observations", "notes")?.toString() ?: ""
        val photoUris = extractField(source, "photoUris", "photos")?.toString() ?: ""
        val signatureData = extractField(source, "signatureData", "signature")?.toString() ?: ""
        val total = (extractField(source, "total", "totalAmount", "amount") as? Number)?.toDouble() ?: 0.0
        val status = extractField(source, "status")?.toString() ?: "Cotizada"
        val createdAt = (extractField(source, "createdAt", "timestamp", "dateMillis") as? Number)?.toLong()
            ?: System.currentTimeMillis()
        return PdfQuoteInput(
            id = idVal,
            clientName = clientName,
            clientPhone = clientPhone,
            clientEmail = clientEmail,
            clientAddress = clientAddress,
            serviceName = serviceName,
            descriptionEs = descriptionEs,
            descriptionEn = descriptionEn,
            observations = observations,
            photoUris = photoUris,
            signatureData = signatureData,
            total = total,
            status = status,
            createdAt = createdAt
        )
    }

    fun create(
        context: Context,
        quote: Any,
        companyLicense: String = "",
        companyPhone: String = "",
        brandName: String = "ApexBid",
        languageCode: String = "en",
        taxOrPermitAmount: Double = 0.0,
        paymentScheduleText: String = ""
    ): GeneratedPdf {
        val q = toPdfQuoteInput(quote)
        val doc = PdfDocument()
        val pageWidth = 612
        val pageHeight = 792
        val marginX = 40f
        val contentWidth = pageWidth - marginX * 2
        val bottomLimit = pageHeight - 66f

        val isEs = languageCode == "es"
        val isInvoice = q.status == "Facturada"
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

        val defaultFooter = if (isEs) {
            "Términos: Pago según acuerdo del proyecto. Cumplimiento con códigos eléctricos aplicables."
        } else {
            "Terms: Payment per project agreement. Work performed in accordance with applicable electrical codes."
        }
        val footerText = paymentScheduleText.ifBlank { defaultFooter }

        fun drawFooterOnPage(c: Canvas, pNum: Int) {
            val footerY = pageHeight - 36f
            val linePaint = Paint().apply { color = borderColor; strokeWidth = 1f }
            c.drawLine(marginX, footerY - 10f, pageWidth - marginX, footerY - 10f, linePaint)
            val footerLines = wrapText(footerText, mutedPaint, contentWidth - 65f)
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
            val hdrText = "${brandName.ifBlank { "ApexBid" }} · $docLabel #${q.id.toString().padStart(4, '0')} · ${q.clientName}"
            val smallHdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(hdrText.take(88), marginX, 25f, smallHdrPaint)
            return 62f
        }

        val headerPaint = Paint().apply { color = primaryColor }
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 96f, headerPaint)

        var textStartX = marginX
        val logoFile = File(context.filesDir, "company_logo.png")
        val logoBmp: Bitmap? = try {
            if (logoFile.exists()) BitmapFactory.decodeFile(logoFile.absolutePath) else null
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
            textStartX = marginX + 66f
        }

        val docTitle = if (isInvoice) (if (isEs) "FACTURA" else "INVOICE") else (if (isEs) "COTIZACIÓN" else "ESTIMATE")
        val docNum = "#${q.id.toString().padStart(4, '0')}"
        val rightTitleW = docTitlePaint.measureText(docTitle)
        val rightSub = "$docNum · ${dateFmt.format(Date(q.createdAt))}"
        val rightSubW = subtitlePaint.measureText(rightSub)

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
        canvas.drawText(q.clientName, marginX + 12f, y + 35f, boldBodyPaint)
        val contactLine = listOf(q.clientPhone, q.clientEmail).filter { it.isNotBlank() }.joinToString("   |   ")
        if (contactLine.isNotBlank()) {
            canvas.drawText(contactLine, marginX + 12f, y + 50f, bodyPaint)
        }
        if (q.clientAddress.isNotBlank()) {
            canvas.drawText(q.clientAddress, marginX + 12f, y + 64f, mutedPaint)
        }
        y += 90f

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

        // Extract per-line totals if serialized in observations (`[LineItems: id=count:hrs:mat:adj:fLine|...]`)
        val parsedLineTotals: List<Double> = Regex("""\[LineItems:\s*([^\]]+)\]""")
            .find(q.observations)
            ?.groupValues?.get(1)
            ?.split("|")
            ?.mapNotNull { entry ->
                val parts = entry.trim().split("=")
                if (parts.size == 2) {
                    val nums = parts[1].split(":").mapNotNull { it.toDoubleOrNull() }
                    if (nums.size >= 5) nums[4] else null
                } else null
            } ?: emptyList()

        val serviceParts: List<String> = q.serviceName.split(" / ").filter { it.isNotBlank() }
        val netServiceBudget: Double = (q.total - taxOrPermitAmount).coerceAtLeast(0.0)
        val partCount: Int = serviceParts.size.coerceAtLeast(1)

        val rawLineAmounts: List<Double> = if (parsedLineTotals.size == serviceParts.size && parsedLineTotals.sum() > 0.0) {
            val rawSum = parsedLineTotals.sum()
            val scale = if (netServiceBudget > 0.0) netServiceBudget / rawSum else 1.0
            parsedLineTotals.map { it * scale }
        } else {
            List(partCount) { netServiceBudget / partCount.toDouble() }
        }

        serviceParts.forEachIndexed { idx, rawPart ->
            val rawTrimmed = rawPart.trim()
            val qtyMatch = Regex("""^\(x(\d+)\)\s*(.+)$""").find(rawTrimmed)
            val namePart: String = qtyMatch?.groupValues?.get(2) ?: rawTrimmed

            val cleanName: String = namePart.split("|").let { arr ->
                if (arr.size >= 2) (if (isEs) arr[1].trim() else arr[0].trim()) else namePart.trim()
            }.removePrefix("• ").trim()

            val innerQtyMatch = Regex("""^\(x(\d+)\)\s*(.+)$""").find(cleanName)
            val itemCount: Int = (qtyMatch?.groupValues?.get(1)?.toIntOrNull()
                ?: innerQtyMatch?.groupValues?.get(1)?.toIntOrNull()
                ?: 1).coerceAtLeast(1)
            val pureName: String = innerQtyMatch?.groupValues?.get(2)?.trim() ?: cleanName

            val displayItemName: String = if (itemCount > 1) "(x$itemCount) $pureName" else pureName

            val lineTotalAmount: Double = rawLineAmounts.getOrElse(idx) { netServiceBudget / partCount.toDouble() }
            val unitPriceAmount: Double = if (lineTotalAmount > 0.0) lineTotalAmount / itemCount.toDouble() else 0.0

            val wrapped = wrapText("• $displayItemName", bodyPaint, contentWidth - 165f)
            val lineStep = 15f
            val neededH = wrapped.size * lineStep + 6f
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
                y += lineStep
            }
            canvas.drawLine(marginX, y - 2f, pageWidth - marginX, y - 2f, strokePaint)
            y += 6f
        }

        val totalsHeight = 46f + (if (taxOrPermitAmount > 0.0) 16f else 0f)
        if (y + totalsHeight > bottomLimit) {
            y = startNewPage()
        }
        y += 4f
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
        val totalStr = money.format(q.total)
        canvas.drawText(totalStr, totalBox.right - 12f - totalPaint.measureText(totalStr), totalBox.top + 22f, totalPaint)
        y += 46f

        val scopeText = if (isEs) q.descriptionEs.ifBlank { q.descriptionEn } else q.descriptionEn.ifBlank { q.descriptionEs }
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

        val cleanNotes = q.observations
            .replace(Regex("""\[Extra Materials:[^\]]*\]""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""\[Tax/Permits:[^\]]*\]""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""\[LineItems:[^\]]*\]""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""\b\d+=\d+:[0-9.:|=-]+"""), "")
            .replace(Regex("""(?:\s*·\s*){2,}"""), " · ")
            .trim()
            .removePrefix("·")
            .removeSuffix("·")
            .trim()

        val validityDaysPref = try {
            context.getSharedPreferences("apexbid_pro_plan", Context.MODE_PRIVATE)
                .getInt("pro_pdf_validity_days", 15)
                .coerceIn(1, 365)
        } catch (_: Exception) {
            15
        }

        val notesSectionLines = buildList {
            if (cleanNotes.isNotBlank()) {
                add(cleanNotes)
            }
            val validityBullet = if (isEs) {
                "• Validez de la cotización: $validityDaysPref días calendario."
            } else {
                "• Quote validity: $validityDaysPref calendar days."
            }
            if (!isInvoice && (cleanNotes.isBlank() || (!cleanNotes.contains("Validez", ignoreCase = true) && !cleanNotes.contains("validity", ignoreCase = true)))) {
                add(validityBullet)
            }
            if (footerText.isNotBlank()) {
                val paymentLine = if (footerText.startsWith("•")) footerText else "• $footerText"
                if (cleanNotes.isBlank() || !cleanNotes.contains(footerText, ignoreCase = true)) {
                    add(paymentLine)
                }
            }
            val warrantyBullet = if (isEs) {
                "• 1 año de garantía en mano de obra según normas NEC."
            } else {
                "• 1-year workmanship warranty in accordance with NEC standards."
            }
            if (cleanNotes.isBlank() || (!cleanNotes.contains("garantía", ignoreCase = true) && !cleanNotes.contains("warranty", ignoreCase = true))) {
                add(warrantyBullet)
            }
        }

        if (notesSectionLines.isNotEmpty()) {
            if (y + 32f > bottomLimit) y = startNewPage()
            canvas.drawText(if (isEs) "NOTAS Y CONDICIONES" else "NOTES & TERMS", marginX, y, sectionPaint)
            y += 14f
            notesSectionLines.forEach { block ->
                block.lines().forEach { rawLn ->
                    val trimmedLn = rawLn.trim()
                    if (trimmedLn.isNotEmpty()) {
                        val isBullet = trimmedLn.startsWith("•") || trimmedLn.startsWith("-")
                        val wrappedLn = wrapText(trimmedLn, mutedPaint, contentWidth - (if (isBullet) 8f else 0f))
                        wrappedLn.forEachIndexed { idx, ln ->
                            if (y + 13f > bottomLimit) {
                                y = startNewPage()
                            }
                            val xOff = if (isBullet && idx > 0) marginX + 8f else marginX
                            canvas.drawText(ln, xOff, y, mutedPaint)
                            y += 13f
                        }
                    }
                }
            }
            y += 10f
        }

        val photoPaths = q.photoUris.split("|").filter { it.isNotBlank() && File(it).exists() }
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
                val bmp = BitmapFactory.decodeFile(path)
                if (bmp != null) {
                    val rect = RectF(xPhoto, y, xPhoto + 150f, y + 100f)
                    canvas.drawBitmap(bmp, null, rect, null)
                    canvas.drawRect(rect, strokePaint)
                    xPhoto += 162f
                }
            }
            y += 116f
        }

        if (q.signatureData.isNotBlank()) {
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
            q.signatureData.split(";").forEach { strokeStr ->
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

        val safeClient = q.clientName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "Client" }
        val prefix = if (isInvoice) "Invoice" else "Estimate"
        val fileName = "${prefix}_${safeClient}_${q.id}_${System.currentTimeMillis() % 100000}.pdf"
        val outFile = File(context.cacheDir, fileName)
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()

        saveCopyToDownloads(context, outFile, fileName)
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
