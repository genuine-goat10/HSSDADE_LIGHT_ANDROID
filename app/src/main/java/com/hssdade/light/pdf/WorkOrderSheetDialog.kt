package com.hssdade.light.pdf

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatWorkOrderPhone(digitsRaw: String): String {
    val d = digitsRaw.filter { it.isDigit() }.let {
        if (it.length == 11 && it.startsWith("1")) it.drop(1) else it
    }.take(10)
    return when {
        d.isEmpty() -> ""
        d.length <= 3 -> "($d"
        d.length <= 6 -> "(${d.substring(0, 3)}) ${d.substring(3)}"
        else -> "(${d.substring(0, 3)}) ${d.substring(3, 6)}-${d.substring(6)}"
    }
}

private class WorkOrderPhoneTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text.filter { it.isDigit() }.take(10)
        val formatted = buildString {
            for (i in digits.indices) {
                if (i == 0) append('(')
                if (i == 3) append(") ")
                if (i == 6) append('-')
                append(digits[i])
            }
        }
        val offsetTranslator = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val cleanOffset = offset.coerceIn(0, digits.length)
                return when {
                    digits.isEmpty() -> 0
                    cleanOffset <= 3 -> cleanOffset + 1
                    cleanOffset <= 6 -> cleanOffset + 3
                    else -> cleanOffset + 4
                }
            }

            override fun transformedToOriginal(offset: Int): Int {
                return when {
                    offset <= 1 -> 0
                    offset <= 4 -> (offset - 1).coerceAtMost(digits.length)
                    offset <= 6 -> 3.coerceAtMost(digits.length)
                    offset <= 9 -> (offset - 3).coerceAtMost(digits.length)
                    offset <= 10 -> 6.coerceAtMost(digits.length)
                    else -> (offset - 4).coerceAtMost(digits.length)
                }
            }
        }
        return TransformedText(AnnotatedString(formatted), offsetTranslator)
    }
}

@Composable
fun WorkOrderSheetDialog(
    lang: String,
    brandName: String,
    companyLicense: String,
    companyPhone: String,
    companyAddress: String,
    defaultHourlyRate: Double,
    defaultHelperRate: Double,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
    val todayStr = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US).format(Date()) }

    var docType by remember { mutableStateOf("INVOICE") }
    var projectCategory by remember { mutableStateOf("COMMERCIAL") }
    var dateStr by remember { mutableStateOf(todayStr) }
    var clientName by remember { mutableStateOf("") }
    var jobAddress by remember { mutableStateOf("") }
    var billingAddress by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var termsLabel by remember { mutableStateOf("TERMS: NET 20 DAYS") }

    // Assisted Description of Work
    var rawWorkNotes by remember { mutableStateOf("") }
    var workLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var manualWorkLine by remember { mutableStateOf("") }

    // Labor lines
    val techList = remember { mutableStateListOf<WorkOrderTechLine>() }
    var techName by remember { mutableStateOf("") }
    var techHrs by remember { mutableStateOf("1") }
    var techRate by remember {
        mutableStateOf(
            if (defaultHourlyRate % 1.0 == 0.0) defaultHourlyRate.toInt().toString()
            else defaultHourlyRate.toString()
        )
    }

    // Material lines
    val matList = remember { mutableStateListOf<WorkOrderMaterialLine>() }
    var matQty by remember { mutableStateOf("1") }
    var matDesc by remember { mutableStateOf("") }
    var matCost by remember { mutableStateOf("0") }
    var taxStr by remember { mutableStateOf("0") }

    // Signature pad
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var sigBoxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var lastGeneratedPdf by remember { mutableStateOf<GeneratedWorkOrderPdf?>(null) }

    val totalLabor = techList.sumOf { it.amount }
    val totalMaterials = matList.sumOf { it.cost }
    val taxAmount = taxStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val grandTotal = totalLabor + totalMaterials + taxAmount

    fun expandNotesToWorkLines(raw: String): List<String> {
        val parts = raw.split(";", "\n", "•")
            .map { it.trim().removePrefix("-").trim() }
            .filter { it.isNotEmpty() }
        return parts.map { p ->
            val lower = p.lowercase(Locale.US)
            val detail = when {
                "panel" in lower || "breaker" in lower || "circuit" in lower ->
                    " — Includes NEC circuit identification, proper breaker/bus termination, and safety check."
                "relocat" in lower || "reubica" in lower || "ac" in lower || "compressor" in lower || "disconnect" in lower ->
                    " — Includes safe disconnect, relocation, conduit/whip routing, and voltage verification."
                "light" in lower || "luz" in lower || "wire" in lower || "pipe" in lower || "emt" in lower || "conduit" in lower ->
                    " — Installed per NEC code with proper supports, fittings, and continuity testing."
                else ->
                    " — Completed per NEC standards with operational testing."
            }
            "- $p$detail"
        }
    }

    fun buildAndDownloadPdf(): GeneratedWorkOrderPdf {
        val sigBitmap: Bitmap? = if (strokes.isNotEmpty()) {
            val w = sigBoxSize.width.coerceAtLeast(100)
            val h = sigBoxSize.height.coerceAtLeast(60)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            strokes.forEach { pts ->
                if (pts.size >= 2) {
                    val path = android.graphics.Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                    }
                    c.drawPath(path, paint)
                }
            }
            bmp
        } else null

        val finalDesc = if (workLines.isNotEmpty()) workLines
        else if (rawWorkNotes.isNotBlank()) expandNotesToWorkLines(rawWorkNotes)
        else listOf("- Electrical work performed per NEC.")

        val generated = WorkOrderPdf.generateWithDownload(
            context = context,
            data = WorkOrderData(
                docType = docType,
                projectCategory = projectCategory,
                date = dateStr,
                clientName = clientName.trim(),
                jobAddress = jobAddress.trim(),
                billingAddress = billingAddress.trim(),
                phone = formatWorkOrderPhone(phone).ifBlank { phone.trim() },
                descriptionLines = finalDesc,
                techLines = techList.toList(),
                materialLines = matList.toList(),
                taxAmount = taxAmount,
                termsLabel = termsLabel.trim().ifBlank { "TERMS: NET 20 DAYS" },
                companyName = brandName.ifBlank { "CITY LIGHTS ELECTRIC" },
                companyAddress = companyAddress,
                companyPhone = if (companyPhone.isNotBlank()) "Off: $companyPhone" else "",
                licenseNumber = companyLicense,
                customerSignature = sigBitmap,
                signatureDate = dateStr
            )
        )
        lastGeneratedPdf = generated
        sigBitmap?.recycle()
        return generated
    }

    fun openPdfViewer(pdf: GeneratedWorkOrderPdf) {
        val uri = pdf.uri ?: return
        try {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(viewIntent, if (lang == "es") "Abrir PDF" else "Open PDF"))
        } catch (e: Exception) {
            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun shareWorkOrderPdf(pdf: GeneratedWorkOrderPdf) {
        val uri = pdf.uri ?: return
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Work Order / $docType - ${clientName.ifBlank { brandName }}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(sendIntent, if (lang == "es") "Compartir PDF" else "Share PDF"))
        } catch (e: Exception) {
            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (lang == "es") "Orden de Trabajo / Tiempo y Materiales" else "Work Order / Time & Material",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${brandName.ifBlank { "CITY LIGHTS ELECTRIC" }} · ${if (companyLicense.isNotBlank()) "Lic. $companyLicense" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Document Type & Category
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (lang == "es") "Tipo de Documento y Categoría" else "Document Type & Category",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("INVOICE", "PROPOSAL", "CONTRACT", "CHANGE ORDER").forEach { t ->
                                    FilterChip(
                                        selected = docType == t,
                                        onClick = { docType = t },
                                        label = { Text(t, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("RESIDENTIAL", "COMMERCIAL").forEach { cat ->
                                    FilterChip(
                                        selected = projectCategory == cat,
                                        onClick = { projectCategory = cat },
                                        label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }

                    // 2. Client & Project Info
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (lang == "es") "Datos del Cliente y Obra" else "Client & Job Information",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = dateStr,
                                    onValueChange = { dateStr = it },
                                    label = { Text("DATE") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { input ->
                                        val digits = input.filter { c -> c.isDigit() }.let {
                                            if (it.length == 11 && it.startsWith("1")) it.drop(1) else it
                                        }.take(10)
                                        phone = digits
                                    },
                                    label = { Text("PHONE (XXX) XXX-XXXX") },
                                    visualTransformation = WorkOrderPhoneTransformation(),
                                    modifier = Modifier.weight(1.3f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    singleLine = true
                                )
                            }
                            OutlinedTextField(
                                value = clientName,
                                onValueChange = { clientName = it },
                                label = { Text("CLIENT NAME") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = jobAddress,
                                onValueChange = { jobAddress = it },
                                label = { Text("JOB ADDRESS") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = billingAddress,
                                onValueChange = { billingAddress = it },
                                label = { Text("BILLING ADDRESS") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    }

                    // 3. Assisted Description of Work
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (lang == "es") "Descripción del Trabajo (Asistida)" else "Description of Work (Assisted)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                value = rawWorkNotes,
                                onValueChange = { rawWorkNotes = it },
                                label = {
                                    Text(
                                        if (lang == "es") "Notas rápidas de campo (separa por punto y coma ; o línea)"
                                        else "Quick field notes (separate with ; or new line)"
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2
                            )
                            Button(
                                onClick = {
                                    if (rawWorkNotes.isNotBlank()) {
                                        workLines = workLines + expandNotesToWorkLines(rawWorkNotes)
                                        rawWorkNotes = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (lang == "es") "Mejorar y Agregar a Descripción" else "Enhance & Add to Description")
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = manualWorkLine,
                                    onValueChange = { manualWorkLine = it },
                                    label = { Text(if (lang == "es") "Línea adicional" else "Additional line") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                                FilledTonalButton(
                                    onClick = {
                                        if (manualWorkLine.isNotBlank()) {
                                            val formatted = if (manualWorkLine.trim().startsWith("-")) manualWorkLine.trim() else "- ${manualWorkLine.trim()}"
                                            workLines = workLines + formatted
                                            manualWorkLine = ""
                                        }
                                    }
                                ) {
                                    Text("+")
                                }
                            }

                            workLines.forEachIndexed { idx, line ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = { workLines = workLines.filterIndexed { i, _ -> i != idx } },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // 4. Labor Table
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("LABOR", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(money.format(totalLabor), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = techName,
                                    onValueChange = { techName = it },
                                    label = { Text("TECHNICIAN") },
                                    modifier = Modifier.weight(1.3f),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = techHrs,
                                    onValueChange = { techHrs = it.filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text("HRS") },
                                    modifier = Modifier.weight(0.7f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = techRate,
                                    onValueChange = { techRate = it.filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text("RATE $") },
                                    modifier = Modifier.weight(0.8f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val h = techHrs.toDoubleOrNull() ?: 1.0
                                        val r = techRate.toDoubleOrNull() ?: defaultHourlyRate
                                        if (techName.isNotBlank() && h > 0.0) {
                                            techList.add(WorkOrderTechLine(techName.trim(), h, r))
                                            techName = ""
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (lang == "es") "+ Agregar Técnico" else "+ Add Tech")
                                }
                                OutlinedButton(
                                    onClick = {
                                        techRate = if (defaultHelperRate % 1.0 == 0.0) defaultHelperRate.toInt().toString() else defaultHelperRate.toString()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Helper ${money.format(defaultHelperRate)}/h", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            techList.forEachIndexed { idx, t ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${t.technician} · ${t.hours}h @ ${money.format(t.rate)} = ${money.format(t.amount)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { techList.removeAt(idx) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // 5. Materials Table
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("MATERIALS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(money.format(totalMaterials), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = matQty,
                                    onValueChange = { matQty = it },
                                    label = { Text("QTY") },
                                    modifier = Modifier.weight(0.65f),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = matDesc,
                                    onValueChange = { matDesc = it },
                                    label = { Text("MATERIAL / PART") },
                                    modifier = Modifier.weight(1.45f),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = matCost,
                                    onValueChange = { matCost = it.filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text("COST $") },
                                    modifier = Modifier.weight(0.8f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (matDesc.isNotBlank()) {
                                        matList.add(
                                            WorkOrderMaterialLine(
                                                qty = matQty.trim().ifBlank { "1" },
                                                description = matDesc.trim(),
                                                cost = matCost.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                                            )
                                        )
                                        matDesc = ""
                                        matCost = "0"
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (lang == "es") "+ Agregar Material" else "+ Add Material")
                            }
                            matList.forEachIndexed { idx, m ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "[${m.qty}] ${m.description} — ${money.format(m.cost)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { matList.removeAt(idx) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // 6. Terms, Tax, Total & Signature
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = termsLabel,
                                    onValueChange = { termsLabel = it },
                                    label = { Text("TERMS") },
                                    modifier = Modifier.weight(1.4f),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = taxStr,
                                    onValueChange = { taxStr = it.filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text("TAX $") },
                                    modifier = Modifier.weight(0.8f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )
                            }

                            Text(
                                text = "TOTAL: ${money.format(grandTotal)} (Materials ${money.format(totalMaterials)} + Labor ${money.format(totalLabor)})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Text(
                                text = if (lang == "es") "Firma del Cliente (CUSTOMER SIGNATURE)" else "CUSTOMER SIGNATURE",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp)
                                    .background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(8.dp))
                                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(8.dp))
                                    .onSizeChanged { sigBoxSize = it }
                                    .pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = { offset -> currentStroke = listOf(offset) },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                currentStroke = currentStroke + change.position
                                            },
                                            onDragEnd = {
                                                if (currentStroke.size > 1) strokes.add(currentStroke)
                                                currentStroke = emptyList()
                                            }
                                        )
                                    }
                            ) {
                                Canvas(Modifier.fillMaxSize()) {
                                    (strokes + listOf(currentStroke)).forEach { pts ->
                                        if (pts.size >= 2) {
                                            val p = androidx.compose.ui.graphics.Path().apply {
                                                moveTo(pts[0].x, pts[0].y)
                                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                            }
                                            drawPath(
                                                path = p,
                                                color = androidx.compose.ui.graphics.Color.Black,
                                                style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                            )
                                        }
                                    }
                                }
                            }
                            TextButton(onClick = { strokes.clear(); currentStroke = emptyList() }) {
                                Text(if (lang == "es") "Limpiar Firma" else "Clear Signature")
                            }

                            if (lastGeneratedPdf != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = if (lang == "es") {
                                                "✓ Guardado en Descargas: ${lastGeneratedPdf!!.fileName}"
                                            } else {
                                                "✓ Saved to Downloads: ${lastGeneratedPdf!!.fileName}"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Download, Open & Share PDF buttons
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val pdf = buildAndDownloadPdf()
                            val msg = if (pdf.savedToDownloads) {
                                if (lang == "es") "PDF descargado en Descargas: ${pdf.fileName}"
                                else "PDF saved to Downloads: ${pdf.fileName}"
                            } else {
                                if (lang == "es") "PDF generado: ${pdf.fileName}"
                                else "PDF generated: ${pdf.fileName}"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (lang == "es") "Descargar PDF (Descargas)" else "Download PDF (Downloads)")
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val pdf = lastGeneratedPdf ?: buildAndDownloadPdf()
                                openPdfViewer(pdf)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (lang == "es") "Abrir PDF" else "Open PDF")
                        }
                        FilledTonalButton(
                            onClick = {
                                val pdf = lastGeneratedPdf ?: buildAndDownloadPdf()
                                shareWorkOrderPdf(pdf)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (lang == "es") "Compartir" else "Share")
                        }
                    }
                }
            }
        }
    }
}
