package com.hssdade.light.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.util.Locale

data class WorkOrderTechLine(
    val technician: String,
    val hours: Double,
    val rate: Double
) {
    val amount: Double get() = hours * rate
}

data class WorkOrderMaterialLine(
    val qty: String,
    val description: String,
    val cost: Double = 0.0
)

data class WorkOrderData(
    val docType: String = "INVOICE", // INVOICE, PROPOSAL, CONTRACT, CHANGE ORDER
    val projectCategory: String = "COMMERCIAL", // RESIDENTIAL, COMMERCIAL
    val date: String = "",
    val clientName: String = "",
    val jobAddress: String = "",
    val billingAddress: String = "",
    val phone: String = "",
    val descriptionLines: List<String> = emptyList(),
    val techLines: List<WorkOrderTechLine> = emptyList(),
    val materialLines: List<WorkOrderMaterialLine> = emptyList(),
    val totalMaterialsOverride: Double? = null,
    val taxAmount: Double = 0.0,
    val termsLabel: String = "TERMS: NET 20 DAYS",
    val companyName: String = "CITY LIGHTS ELECTRIC",
    val companySubtitle: String = "Licensed Electrical Contractor",
    val companyTagline: String = "Residential • Commercial • Industrial",
    val companyAddress: String = "",
    val companyPhone: String = "",
    val licenseNumber: String = "",
    val logoUri: String? = null,
    val customerSignature: Bitmap? = null,
    val signatureDate: String = ""
) {
    val totalLabor: Double get() = techLines.sumOf { it.amount }
    val totalMaterials: Double get() = totalMaterialsOverride ?: materialLines.sumOf { it.cost }
    val grandTotal: Double get() = totalMaterials + totalLabor + taxAmount
}

data class GeneratedWorkOrderPdf(
    val file: File,
    val uri: Uri?,
    val fileName: String,
    val savedToDownloads: Boolean
)

object WorkOrderPdf {

    private val currency = NumberFormat.getCurrencyInstance(Locale.US)

    private fun loadCompanyLogo(context: Context, logoUri: String?): Bitmap? {
        // 1. Check custom company logo saved in Settings (`company_logo.png`)
        try {
            val internalLogo = File(context.filesDir, "company_logo.png")
            if (internalLogo.exists()) {
                BitmapFactory.decodeFile(internalLogo.absolutePath)?.let { return it }
            }
        } catch (_: Exception) { }

        // 2. Check explicit URI if provided
        if (!logoUri.isNullOrBlank()) {
            try {
                context.contentResolver.openInputStream(Uri.parse(logoUri))?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { return it }
                }
            } catch (_: Exception) { }
        }

        // 3. Fallback to app icon resource (`R.drawable.apexbid_icon`)
        return try {
            val resId = context.resources.getIdentifier("apexbid_icon", "drawable", context.packageName)
            if (resId != 0) BitmapFactory.decodeResource(context.resources, resId) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun saveCopyToDownloads(context: Context, sourceFile: File, fileName: String): Uri? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (itemUri != null) {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        sourceFile.inputStream().use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                }
                itemUri
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val destFile = File(downloadsDir, fileName)
                sourceFile.inputStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun generateWithDownload(context: Context, data: WorkOrderData): GeneratedWorkOrderPdf {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(612, 792, 1).create() // US Letter 8.5x11 in @ 72dpi
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val margin = 28f
        val contentW = 612f - margin * 2f

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val thinLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#444444")
            style = Paint.Style.STROKE
            strokeWidth = 0.6f
        }
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6E8EC")
            style = Paint.Style.FILL
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 9.5f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 12.5f
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 9f
        }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222222")
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 7.5f
        }
        val smallBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 7.5f
        }

        var y = margin

        // ================= TOP HEADER =================
        val leftHeaderW = contentW * 0.42f
        val rightHeaderX = margin + leftHeaderW
        val rightHeaderW = contentW - leftHeaderW
        val headerH = 118f

        // Left: Company logo + details
        val logoBmp = loadCompanyLogo(context, data.logoUri)
        var logoDrawn = false
        if (logoBmp != null) {
            val targetH = 42f
            val ratio = logoBmp.width.toFloat() / logoBmp.height.toFloat().coerceAtLeast(1f)
            val targetW = (targetH * ratio).coerceAtMost(leftHeaderW - 14f)
            val dst = RectF(margin + 4f, y + 2f, margin + 4f + targetW, y + 2f + targetH)
            c.drawBitmap(logoBmp, null, dst, null)
            logoBmp.recycle()
            logoDrawn = true
        }
        val compStartY = if (logoDrawn) y + 56f else y + 16f
        c.drawText(data.companyName.uppercase(), margin + 4f, compStartY, titlePaint)
        c.drawText(data.companySubtitle, margin + 4f, compStartY + 13f, boldPaint)
        c.drawText(data.companyTagline, margin + 4f, compStartY + 24f, smallPaint)
        if (data.companyAddress.isNotBlank()) {
            c.drawText(data.companyAddress, margin + 4f, compStartY + 35f, smallPaint)
        }
        if (data.companyPhone.isNotBlank()) {
            val phoneY = if (data.companyAddress.isNotBlank()) compStartY + 46f else compStartY + 36f
            c.drawText(data.companyPhone, margin + 4f, phoneY, smallBoldPaint)
        }

        // Right: Document type checkboxes + Client/Job info box
        c.drawRect(rightHeaderX, y, rightHeaderX + rightHeaderW, y + headerH, borderPaint)

        // Checkboxes row (top 26pt)
        val cbH = 26f
        c.drawLine(rightHeaderX, y + cbH, rightHeaderX + rightHeaderW, y + cbH, borderPaint)
        val col1X = rightHeaderX + 8f
        val col2X = rightHeaderX + rightHeaderW * 0.36f
        val col3X = rightHeaderX + rightHeaderW * 0.68f

        drawCheckbox(c, col1X, y + 4f, "INVOICE", data.docType.equals("INVOICE", true), smallBoldPaint, borderPaint)
        drawCheckbox(c, col1X, y + 15f, "PROPOSAL", data.docType.equals("PROPOSAL", true), smallBoldPaint, borderPaint)
        drawCheckbox(c, col2X, y + 4f, "CONTRACT", data.docType.equals("CONTRACT", true), smallBoldPaint, borderPaint)
        drawCheckbox(c, col2X, y + 15f, "CHANGE ORDER", data.docType.equals("CHANGE ORDER", true), smallBoldPaint, borderPaint)
        drawCheckbox(c, col3X, y + 4f, "RESIDENTIAL", data.projectCategory.equals("RESIDENTIAL", true), smallBoldPaint, borderPaint)
        drawCheckbox(c, col3X, y + 15f, "COMMERCIAL", data.projectCategory.equals("COMMERCIAL", true), smallBoldPaint, borderPaint)

        // Client info rows (5 rows of ~18.4pt each)
        val infoStartY = y + cbH
        val rowH = (headerH - cbH) / 5f
        val infoFields = listOf(
            "DATE:" to data.date,
            "CLIENT NAME:" to data.clientName,
            "JOB ADDRESS:" to data.jobAddress,
            "BILLING ADDRESS:" to data.billingAddress,
            "PHONE:" to data.phone
        )
        infoFields.forEachIndexed { idx, (label, value) ->
            val ry = infoStartY + idx * rowH
            if (idx > 0) c.drawLine(rightHeaderX, ry, rightHeaderX + rightHeaderW, ry, thinLinePaint)
            c.drawText(label, rightHeaderX + 5f, ry + 8f, smallBoldPaint)
            c.drawText(value, rightHeaderX + 82f, ry + 13f, boldPaint)
        }

        y += headerH + 6f

        // ================= MAIN SPLIT BODY =================
        val bodyH = 485f
        val leftColW = contentW * 0.51f
        val rightColX = margin + leftColW
        val rightColW = contentW - leftColW

        c.drawRect(margin, y, margin + contentW, y + bodyH, borderPaint)
        c.drawLine(rightColX, y, rightColX, y + bodyH, borderPaint)

        // Left Header: DESCRIPTION OF WORK
        val secHdrH = 18f
        c.drawRect(margin, y, margin + leftColW, y + secHdrH, headerBgPaint)
        c.drawRect(margin, y, margin + leftColW, y + secHdrH, borderPaint)
        c.drawText("DESCRIPTION OF WORK", margin + leftColW * 0.26f, y + 12.5f, boldPaint)

        // Left Ruled Lines (24 lines)
        val descStartY = y + secHdrH
        val descRowCount = 24
        val descRowH = (bodyH - secHdrH) / descRowCount
        for (i in 1 until descRowCount) {
            val ly = descStartY + i * descRowH
            c.drawLine(margin, ly, margin + leftColW, ly, thinLinePaint)
        }

        // Wrap and draw description lines across ruled rows
        val wrappedDesc = wrapLines(data.descriptionLines, textPaint, leftColW - 14f)
        wrappedDesc.take(descRowCount - 2).forEachIndexed { idx, line ->
            c.drawText(line, margin + 7f, descStartY + (idx + 1) * descRowH - 4f, textPaint)
        }
        // Bottom company & license stamp on last two ruled lines
        c.drawText(data.companyName, margin + 7f, descStartY + (descRowCount - 1) * descRowH - 4f, boldPaint)
        if (data.licenseNumber.isNotBlank()) {
            c.drawText("Lic. ${data.licenseNumber}", margin + 7f, descStartY + descRowCount * descRowH - 4f, boldPaint)
        }

        // Right Top: LABOR (Header + Subheader + 4 tech rows)
        c.drawRect(rightColX, y, rightColX + rightColW, y + secHdrH, headerBgPaint)
        c.drawRect(rightColX, y, rightColX + rightColW, y + secHdrH, borderPaint)
        c.drawText("LABOR", rightColX + rightColW * 0.43f, y + 12.5f, boldPaint)

        val subHdrY = y + secHdrH
        val subHdrH = 15f
        c.drawLine(rightColX, subHdrY + subHdrH, rightColX + rightColW, subHdrY + subHdrH, borderPaint)

        val techColW = rightColW * 0.44f
        val hrsColW = rightColW * 0.16f
        val rateColW = rightColW * 0.20f

        val xTech = rightColX
        val xHrs = xTech + techColW
        val xRate = xHrs + hrsColW
        val xAmt = xRate + rateColW

        c.drawText("TECHNICIAN", xTech + 6f, subHdrY + 11f, smallBoldPaint)
        c.drawText("HRS", xHrs + 6f, subHdrY + 11f, smallBoldPaint)
        c.drawText("RATE", xRate + 6f, subHdrY + 11f, smallBoldPaint)
        c.drawText("AMOUNT", xAmt + 4f, subHdrY + 11f, smallBoldPaint)

        val laborRows = 4
        val laborRowH = 18.5f
        val laborTableEndY = subHdrY + subHdrH + laborRows * laborRowH

        c.drawLine(xHrs, subHdrY, xHrs, laborTableEndY, thinLinePaint)
        c.drawLine(xRate, subHdrY, xRate, laborTableEndY, thinLinePaint)
        c.drawLine(xAmt, subHdrY, xAmt, laborTableEndY, thinLinePaint)

        for (i in 0 until laborRows) {
            val ry = subHdrY + subHdrH + i * laborRowH
            c.drawLine(rightColX, ry + laborRowH, rightColX + rightColW, ry + laborRowH, thinLinePaint)
            data.techLines.getOrNull(i)?.let { t ->
                c.drawText(t.technician, xTech + 6f, ry + 13f, textPaint)
                c.drawText(formatHrs(t.hours), xHrs + 6f, ry + 13f, textPaint)
                c.drawText(currency.format(t.rate), xRate + 4f, ry + 13f, textPaint)
                c.drawText(currency.format(t.amount), xAmt + 4f, ry + 13f, boldPaint)
            }
        }

        // Right Bottom: MATERIALS
        val matHdrY = laborTableEndY
        c.drawRect(rightColX, matHdrY, rightColX + rightColW, matHdrY + secHdrH, headerBgPaint)
        c.drawRect(rightColX, matHdrY, rightColX + rightColW, matHdrY + secHdrH, borderPaint)

        val qtyW = 38f
        c.drawLine(rightColX + qtyW, matHdrY, rightColX + qtyW, y + bodyH, thinLinePaint)
        c.drawText("QTY", rightColX + 9f, matHdrY + 12.5f, smallBoldPaint)
        c.drawText("MATERIALS", rightColX + qtyW + (rightColW - qtyW) * 0.34f, matHdrY + 12.5f, boldPaint)

        val matStartY = matHdrY + secHdrH
        val matRows = 19
        val matRowH = (y + bodyH - matStartY) / matRows
        for (i in 0 until matRows) {
            val ry = matStartY + i * matRowH
            if (i > 0) c.drawLine(rightColX, ry, rightColX + rightColW, ry, thinLinePaint)
            data.materialLines.getOrNull(i)?.let { m ->
                c.drawText(m.qty.take(6), rightColX + 6f, ry + matRowH - 4.5f, textPaint)
                val costSuffix = if (m.cost > 0.0 && data.totalMaterialsOverride == null) " (${currency.format(m.cost)})" else ""
                val fullMatText = "${m.description}$costSuffix"
                val maxMatW = rightColW - qtyW - 12f
                var displayMat = fullMatText
                while (displayMat.length > 3 && textPaint.measureText(displayMat) > maxMatW) {
                    displayMat = displayMat.dropLast(1)
                }
                if (displayMat.length < fullMatText.length) displayMat = displayMat.dropLast(1) + "…"
                c.drawText(displayMat, rightColX + qtyW + 6f, ry + matRowH - 4.5f, textPaint)
            }
        }

        y += bodyH + 6f

        // ================= FOOTER: LEGAL TERMS & TOTALS =================
        val footerH = 104f
        val totalsW = 165f
        val legalW = contentW - totalsW - 8f

        c.drawText(data.termsLabel.uppercase(), margin + 28f, y + 14f, titlePaint)
        val legal1 = "ALL PAST DUE INVOICES ARE SUBJECT TO A 1 ½% PER MONTH FINANCE"
        val legal2 = "CHARGE. (18% PER ANNUM)."
        val legal3 = "BY SIGNING THIS CONTRACT, CUSTOMER AGREES THAT IF PAYMENT IS NOT"
        val legal4 = "RECEIVED FOR SERVICES RENDERED OR IF COLLECTION PROCEEDINGS ARE"
        val legal5 = "NECESSARY TO ENFORCE PAYMENT, CUSTOMER SHALL BE LIABLE TO"
        val legal6 = "CONTRACTOR AND/OR ASSIGNEES FOR ALL COSTS AND REASONABLE"
        val legal7 = "ATTORNEY AS FEES INCURRED TO ENFORCE ITS RIGHTS."

        c.drawText(legal1, margin + 2f, y + 30f, smallBoldPaint)
        c.drawText(legal2, margin + 2f, y + 40f, smallBoldPaint)
        c.drawText(legal3, margin + 2f, y + 55f, smallBoldPaint)
        c.drawText(legal4, margin + 2f, y + 64f, smallBoldPaint)
        c.drawText(legal5, margin + 2f, y + 73f, smallBoldPaint)
        c.drawText(legal6, margin + 2f, y + 82f, smallBoldPaint)
        c.drawText(legal7, margin + 2f, y + 91f, smallBoldPaint)

        // Right: Totals Grid (4 rows)
        val totX = margin + legalW + 8f
        val totLabelW = totalsW * 0.52f
        val totRowH = footerH / 4f
        c.drawRect(totX, y, totX + totalsW, y + footerH, borderPaint)
        c.drawLine(totX + totLabelW, y, totX + totLabelW, y + footerH, borderPaint)

        val totalRows = listOf(
            "TOTAL\nMATERIALS" to currency.format(data.totalMaterials),
            "TOTAL\nLABOR" to currency.format(data.totalLabor),
            "TAX" to if (data.taxAmount > 0.0) currency.format(data.taxAmount) else "—",
            "TOTAL" to currency.format(data.grandTotal)
        )
        totalRows.forEachIndexed { idx, (lbl, valStr) ->
            val ry = y + idx * totRowH
            if (idx > 0) c.drawLine(totX, ry, totX + totalsW, ry, borderPaint)
            val parts = lbl.split("\n")
            if (parts.size == 2) {
                c.drawText(parts[0], totX + 8f, ry + 11f, smallBoldPaint)
                c.drawText(parts[1], totX + 8f, ry + 20f, smallBoldPaint)
            } else {
                c.drawText(lbl, totX + 14f, ry + 16f, boldPaint)
            }
            val valPaint = if (idx == 3) titlePaint else boldPaint
            c.drawText(valStr, totX + totLabelW + 8f, ry + 17f, valPaint)
        }

        y += footerH + 18f

        // ================= SIGNATURE LINE =================
        c.drawText("CUSTOMER SIGNATURE:", margin, y, boldPaint)
        val sigLineStartX = margin + 115f
        val sigLineEndX = margin + contentW - 125f
        c.drawLine(sigLineStartX, y, sigLineEndX, y, borderPaint)

        data.customerSignature?.let { sig ->
            val sigRect = RectF(sigLineStartX + 12f, y - 26f, sigLineStartX + 150f, y - 2f)
            c.drawBitmap(sig, null, sigRect, null)
        }

        c.drawText("DATE:", sigLineEndX + 8f, y, boldPaint)
        c.drawLine(sigLineEndX + 38f, y, margin + contentW, y, borderPaint)
        if (data.signatureDate.isNotBlank()) {
            c.drawText(data.signatureDate, sigLineEndX + 42f, y - 3f, boldPaint)
        }

        doc.finishPage(page)

        val safeClient = data.clientName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "Client" }
        val prefix = data.docType.replace(" ", "_")
        val fileName = "WorkOrder_${prefix}_${safeClient}_${System.currentTimeMillis()}.pdf"
        val cacheFile = File(context.cacheDir, fileName)
        FileOutputStream(cacheFile).use { out -> doc.writeTo(out) }
        doc.close()

        val downloadsUri = saveCopyToDownloads(context, cacheFile, fileName)
        val providerUri = try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        } catch (_: Exception) {
            downloadsUri
        }

        return GeneratedWorkOrderPdf(
            file = cacheFile,
            uri = providerUri ?: downloadsUri,
            fileName = fileName,
            savedToDownloads = downloadsUri != null
        )
    }

    fun generate(context: Context, data: WorkOrderData): File {
        return generateWithDownload(context, data).file
    }

    private fun drawCheckbox(
        c: Canvas,
        x: Float,
        y: Float,
        label: String,
        checked: Boolean,
        textPaint: Paint,
        borderPaint: Paint
    ) {
        val boxSize = 7.5f
        c.drawRect(x, y, x + boxSize, y + boxSize, borderPaint)
        if (checked) {
            c.drawLine(x + 1.5f, y + 4f, x + 3.2f, y + 6f, borderPaint)
            c.drawLine(x + 3.2f, y + 6f, x + 6.5f, y + 1.5f, borderPaint)
        }
        c.drawText(label, x + boxSize + 4f, y + 6.8f, textPaint)
    }

    private fun wrapLines(rawLines: List<String>, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        for (raw in rawLines) {
            val clean = raw.trim()
            if (clean.isEmpty()) continue
            val words = clean.split(Regex("\\s+"))
            var current = ""
            for (w in words) {
                val candidate = if (current.isEmpty()) w else "$current $w"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) result.add(current)
                    current = w
                }
            }
            if (current.isNotEmpty()) result.add(current)
        }
        return result
    }

    private fun formatHrs(h: Double): String {
        return if (h % 1.0 == 0.0) h.toInt().toString() else String.format(Locale.US, "%.2f", h)
    }
}
