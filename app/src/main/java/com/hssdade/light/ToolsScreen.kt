package com.hssdade.light

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.hssdade.light.ai.GeminiPlanAnalyzer
import com.hssdade.light.data.AppointmentEntity
import com.hssdade.light.data.QuoteEntity
import com.hssdade.light.data.ServiceCatalog
import com.hssdade.light.pdf.WorkOrderSheetDialog
import kotlinx.coroutines.launch
import java.io.File
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun ToolsScreen(
    lang: String,
    quotes: List<QuoteEntity> = emptyList(),
    appointments: List<AppointmentEntity> = emptyList(),
    settings: EstimateSettings = EstimateSettings(),
    isTablet: Boolean,
    onOpenConduitModal: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val billingManager = remember { BillingManager(context) }
    val billingState by billingManager.uiState.collectAsState()
    val proPreviewUnlocked = billingState.isProActive

    DisposableEffect(billingManager) {
        billingManager.startConnection()
        onDispose { billingManager.endConnection() }
    }

    fun startProCheckout(planId: String) {
        val activity = context as? Activity
        if (activity == null) {
            Toast.makeText(context, tr(lang, "Unable to open Google Play checkout", "No se pudo abrir el pago de Google Play"), Toast.LENGTH_SHORT).show()
            return
        }
        billingManager.launchSubscriptionFlow(activity, planId) { errMsg ->
            Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
        }
    }
    var showConduitDialog by remember { mutableStateOf(false) }
    var showWorkOrderDialog by remember { mutableStateOf(false) }

    if (showWorkOrderDialog) {
        WorkOrderSheetDialog(
            lang = lang,
            brandName = settings.brandName,
            companyLicense = settings.companyLicense,
            companyPhone = settings.companyPhone,
            companyAddress = settings.defaultStartAddress,
            defaultHourlyRate = settings.hourlyOperatingCost,
            defaultHelperRate = settings.helperHourly,
            onDismiss = { showWorkOrderDialog = false }
        )
    }

    // Commercial / Custom PDF Template state (Pro Feature #1)
    var selectedTemplateId by remember { mutableStateOf(ProPlanManager.getTemplateId(context)) }
    var validityDaysStr by remember { mutableStateOf(ProPlanManager.getValidityDays(context).toString()) }
    var customTermsEs by remember { mutableStateOf(ProPlanManager.getCustomTermsEs(context)) }
    var customTermsEn by remember { mutableStateOf(ProPlanManager.getCustomTermsEn(context)) }

    // Voltage Drop Calculator state (1-phase 120V / 240V)
    var voltageStr by remember { mutableStateOf("240") }
    var ampsStr by remember { mutableStateOf("40") }
    var distanceFtStr by remember { mutableStateOf("75") }
    var selectedGaugeIdx by remember { mutableStateOf(3) } // #8 AWG default

    val voltage = (voltageStr.toDoubleOrNull() ?: 240.0).coerceAtLeast(1.0)
    val amps = (ampsStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val distFt = (distanceFtStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val wireSpec = NecConduitTables.wireGauges.getOrElse(selectedGaugeIdx) { NecConduitTables.wireGauges[3] }

    val cmByIndex = listOf(
        4110.0, 6530.0, 10380.0, 16510.0, 26240.0, 41740.0, 52620.0, 66360.0, 83690.0,
        105600.0, 133100.0, 167800.0, 211600.0, 250000.0, 300000.0, 350000.0, 400000.0, 500000.0
    )
    val circMils = cmByIndex.getOrElse(selectedGaugeIdx) { 16510.0 }
    val voltageDropVolts = (2.0 * 12.9 * amps * distFt) / circMils
    val voltageDropPct = (voltageDropVolts / voltage) * 100.0
    val isDropGood = voltageDropPct <= 3.0

    fun applyPresetTemplate(id: String) {
        selectedTemplateId = id
        when (id) {
            "commercial" -> {
                validityDaysStr = "30"
                customTermsEs = "Propuesta comercial: 50% de anticipo para programación/materiales, 40% al completar canalización/cableado y 10% contra entrega y pruebas finales. Incluye garantía de 1 año en mano de obra."
                customTermsEn = "Commercial bid: 50% deposit for scheduling/materials, 40% upon rough-in completion, and 10% upon final testing/handover. Includes 1-year workmanship warranty."
            }
            "residential" -> {
                validityDaysStr = "15"
                customTermsEs = "Cotización residencial: Pago al finalizar el trabajo y verificar el correcto funcionamiento de los equipos/circuitos intervenidos. Garantía de 1 año en mano de obra."
                customTermsEn = "Residential estimate: Payment due upon job completion and verification of installed devices/circuits. Includes 1-year workmanship warranty."
            }
            else -> {
                validityDaysStr = "14"
                customTermsEs = "Servicio y mantenimiento preventivo: Facturación al cierre de la visita técnica. Incluye diagnóstico, pruebas operativas y reporte del estado del sistema."
                customTermsEn = "Service & preventative maintenance: Billed upon completion of service visit. Includes diagnostics, operational testing, and system condition notes."
            }
        }
        ProPlanManager.savePdfTemplateConfig(
            context = context,
            templateId = selectedTemplateId,
            validityDays = validityDaysStr.toIntOrNull() ?: 30,
            termsEs = customTermsEs,
            termsEn = customTermsEn
        )
    }

    if (showConduitDialog) {
        ConduitFillCalculatorDialog(
            lang = lang,
            onDismiss = { showConduitDialog = false },
            onApplyToQuote = { summaryNote, _ ->
                showConduitDialog = false
                Toast.makeText(
                    context,
                    tr(lang, "Calculated: $summaryNote", "Calculado: $summaryNote"),
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    // Pro Feature #3: Mixed-Gauge Conduit Fill Calculator
    var mixedPipeSize by remember { mutableStateOf("3/4\"") }
    var gaugeAIdx by remember { mutableStateOf(1) } // #12 AWG
    var countAStr by remember { mutableStateOf("4") }
    var gaugeBIdx by remember { mutableStateOf(2) } // #10 AWG
    var countBStr by remember { mutableStateOf("2") }
    var gaugeCIdx by remember { mutableStateOf(3) } // #8 AWG
    var countCStr by remember { mutableStateOf("0") }

    val activeConduitSpec = NecConduitTables.conduits.firstOrNull() ?: NecConduitTables.conduits[0]
    val mixedPipeSizes = remember(activeConduitSpec) { activeConduitSpec.areas40Pct.keys.toList() }
    LaunchedEffect(mixedPipeSizes) {
        if (mixedPipeSize !in mixedPipeSizes && mixedPipeSizes.isNotEmpty()) {
            mixedPipeSize = mixedPipeSizes[1.coerceAtMost(mixedPipeSizes.lastIndex)]
        }
    }

    val wA = NecConduitTables.wireGauges.getOrElse(gaugeAIdx) { NecConduitTables.wireGauges[1] }
    val wB = NecConduitTables.wireGauges.getOrElse(gaugeBIdx) { NecConduitTables.wireGauges[2] }
    val wC = NecConduitTables.wireGauges.getOrElse(gaugeCIdx) { NecConduitTables.wireGauges[3] }

    val nA = (countAStr.toIntOrNull() ?: 0).coerceAtLeast(0)
    val nB = (countBStr.toIntOrNull() ?: 0).coerceAtLeast(0)
    val nC = (countCStr.toIntOrNull() ?: 0).coerceAtLeast(0)
    val totalMixedWires = nA + nB + nC

    val combinedAreaSqIn = (nA * wA.areaThhnSqIn) + (nB * wB.areaThhnSqIn) + (nC * wC.areaThhnSqIn)
    val pipeArea40 = activeConduitSpec.areas40Pct[mixedPipeSize] ?: 0.213
    val pipeArea100 = pipeArea40 / 0.40
    val allowedPctMixed = when (totalMixedWires) {
        0 -> 0.40
        1 -> 0.53
        2 -> 0.31
        else -> 0.40
    }
    val maxAllowedMixedArea = pipeArea100 * allowedPctMixed
    val mixedFillPct = if (pipeArea100 > 0.0) (combinedAreaSqIn / pipeArea100) * 100.0 else 0.0
    val mixedFits = combinedAreaSqIn <= maxAllowedMixedArea + 1e-6
    val mixedSuggestedPipe = NecConduitTables.recommendedConduitSize(
        conduit = activeConduitSpec,
        totalWireAreaSqIn = combinedAreaSqIn,
        totalWireCount = totalMixedWires
    )

    val fieldToolsCol: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                tr(lang, "Field Documents & Calculators (NEC)", "Documentos de Campo y Calculadoras (NEC)"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // Tool 0: Work Order / Time & Material Sheet PDF (PRO)
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                tr(lang, "Work Order / Time & Material", "Orden de Trabajo / Tiempo y Materiales"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = if (proPreviewUnlocked) Color(0xFF2D8A78).copy(alpha = 0.2f) else MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (proPreviewUnlocked) tr(lang, "PRO UNLOCKED", "PRO ACTIVO") else "PRO",
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (proPreviewUnlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (!proPreviewUnlocked) {
                        Text(
                            tr(
                                lang,
                                "Unlock Pro to generate Work Orders / Time & Material PDFs (Invoice, Proposal, Contract, Change Order) with assisted descriptions, labor by tech, materials & signature.",
                                "Activa el Plan Pro para generar Órdenes de Trabajo / Tiempo y Materiales en PDF (Factura, Propuesta, Contrato, Orden de Cambio) con descripción asistida, mano de obra, materiales y firma."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { startProCheckout(BillingManager.PLAN_YEARLY) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Start 7-Day Free Trial (Pro)", "Probar 7 Días Gratis (Pro)"))
                        }
                    } else {
                        Text(
                            tr(
                                lang,
                                "Generate project work orders (Invoice, Proposal, Contract, Change Order) with assisted work description, labor by technician, materials, terms & signature.",
                                "Genera órdenes de trabajo por proyecto (Factura, Propuesta, Contrato, Orden de Cambio) con descripción asistida, mano de obra por técnico, materiales, términos y firma."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { showWorkOrderDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Create Work Order (T&M)", "Crear Orden de Trabajo (T&M)"))
                        }
                    }
                }
            }

            // Tool 1: Conduit Fill & Max Wires
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Cable, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                tr(lang, "Conduit Fill & Max Wire Table", "Llenado de Tubería y Máx. Cables"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                tr(lang, "CORE", "BASE"),
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        tr(
                            lang,
                            "Check max wires allowed by pipe size (EMT, PVC Sch 40/80, RMC, Liquidtight) and wire gauge.",
                            "Consulta el máximo de cables permitidos según el tamaño de tubería (EMT, PVC Sch 40/80, RMC, Liquidtight) y calibre."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showConduitDialog = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Open Table", "Abrir Tabla"))
                        }
                        OutlinedButton(onClick = onOpenConduitModal, modifier = Modifier.weight(1f)) {
                            Text(tr(lang, "In Quote", "En Cotizar"))
                        }
                    }
                }
            }

            // Tool 2: Voltage Drop Calculator (1-Phase)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(
                                tr(lang, "Voltage Drop Check (1-Ph)", "Caída de Voltaje (Monofásico)"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = if (isDropGood) Color(0xFF2D8A78).copy(alpha = 0.2f) else Color(0xFFFFA000).copy(alpha = 0.22f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${"%.2f".format(Locale.US, voltageDropPct)}% (${"%.1f".format(Locale.US, voltageDropVolts)}V)",
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isDropGood) MaterialTheme.colorScheme.secondary else Color(0xFFE65100),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("120", "240").forEach { vOpt ->
                            FilterChip(
                                selected = voltageStr == vOpt,
                                onClick = { voltageStr = vOpt },
                                label = { Text("${vOpt}V") }
                            )
                        }
                        NecConduitTables.wireGauges.take(10).forEachIndexed { idx, gSpec ->
                            FilterChip(
                                selected = selectedGaugeIdx == idx,
                                onClick = { selectedGaugeIdx = idx },
                                label = { Text(gSpec.gauge) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ampsStr,
                            onValueChange = { ampsStr = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text(tr(lang, "Amps (A)", "Amperios (A)")) },
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = distanceFtStr,
                            onValueChange = { distanceFtStr = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text(tr(lang, "One-Way ft", "Distancia (ft)")) },
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )
                    }

                    Text(
                        text = if (isDropGood) {
                            tr(
                                lang,
                                "Within recommended ≤3% branch drop guideline using ${wireSpec.gauge} copper.",
                                "Dentro de la recomendación de ≤3% de caída en ramal usando cobre ${wireSpec.gauge}."
                            )
                        } else {
                            tr(
                                lang,
                                "Above 3% branch recommendation — consider a larger wire gauge for long runs.",
                                "Supera el 3% recomendado en ramal — evalúa subir calibre por distancia."
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Tool 3: Mixed-Gauge Conduit Fill (PRO)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.SettingsInputComponent, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                tr(lang, "Mixed-Gauge Conduit Fill", "Llenado Tubería Cables Mezclados"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = if (proPreviewUnlocked) Color(0xFF2D8A78).copy(alpha = 0.2f) else MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (proPreviewUnlocked) tr(lang, "PRO UNLOCKED", "PRO ACTIVO") else "PRO",
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (proPreviewUnlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (!proPreviewUnlocked) {
                        Text(
                            tr(
                                lang,
                                "Unlock mixed wire gauge calculations (#12 + #10 + #8 in one conduit) and minimum pipe sizing.",
                                "Activa el Plan Pro para combinar distintos calibres en un mismo tubo y verificar el diámetro mínimo recomendado."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("1/2\"", "3/4\"", "1\"", "1-1/4\"", "1-1/2\"", "2\"").forEach { sz ->
                                FilterChip(
                                    selected = mixedPipeSize == sz,
                                    onClick = { mixedPipeSize = sz },
                                    label = { Text(sz, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.height(30.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { gaugeAIdx = (gaugeAIdx + 1) % NecConduitTables.wireGauges.size },
                                modifier = Modifier.weight(1.25f).height(36.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("A: ${wA.gauge}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedTextField(
                                value = countAStr,
                                onValueChange = { countAStr = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text(tr(lang, "Qty A", "Cant. A"), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodySmall,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { gaugeBIdx = (gaugeBIdx + 1) % NecConduitTables.wireGauges.size },
                                modifier = Modifier.weight(1.25f).height(36.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("B: ${wB.gauge}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedTextField(
                                value = countBStr,
                                onValueChange = { countBStr = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text(tr(lang, "Qty B", "Cant. B"), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodySmall,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { gaugeCIdx = (gaugeCIdx + 1) % NecConduitTables.wireGauges.size },
                                modifier = Modifier.weight(1.25f).height(36.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("C: ${wC.gauge}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedTextField(
                                value = countCStr,
                                onValueChange = { countCStr = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text(tr(lang, "Qty C", "Cant. C"), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodySmall,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true
                            )
                        }

                        Surface(
                            color = if (mixedFits) Color(0xFF2D8A78).copy(alpha = 0.15f) else Color(0xFFB3261E).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (mixedFits) {
                                        tr(
                                            lang,
                                            "Fits $mixedPipeSize (${"%.1f".format(Locale.US, mixedFillPct)}% fill · $totalMixedWires wires)",
                                            "Cabe en $mixedPipeSize (${"%.1f".format(Locale.US, mixedFillPct)}% llenado · $totalMixedWires cables)"
                                        )
                                    } else {
                                        tr(
                                            lang,
                                            "Over limit in $mixedPipeSize (${"%.1f".format(Locale.US, mixedFillPct)}%) → Use $mixedSuggestedPipe",
                                            "Excede en $mixedPipeSize (${"%.1f".format(Locale.US, mixedFillPct)}%) → Usar $mixedSuggestedPipe"
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (mixedFits) MaterialTheme.colorScheme.secondary else Color(0xFFD32F2F)
                                )
                                Text(
                                    text = tr(
                                        lang,
                                        "Min pipe: $mixedSuggestedPipe · Area: ${"%.3f".format(Locale.US, combinedAreaSqIn)} in²",
                                        "Tubo mín.: $mixedSuggestedPipe · Área: ${"%.3f".format(Locale.US, combinedAreaSqIn)} in²"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val parts = buildList {
                                    if (nA > 0) add("$nA× ${wA.gauge}")
                                    if (nB > 0) add("$nB× ${wB.gauge}")
                                    if (nC > 0) add("$nC× ${wC.gauge}")
                                }.joinToString(" + ").ifBlank { "0 wires" }
                                val summary = if (lang == "es") {
                                    "Llenado mixto en $mixedPipeSize: $parts (${"%.1f".format(Locale.US, mixedFillPct)}%, mín. $mixedSuggestedPipe)."
                                } else {
                                    "Mixed fill in $mixedPipeSize: $parts (${"%.1f".format(Locale.US, mixedFillPct)}%, min $mixedSuggestedPipe)."
                                }
                                clipboard.setText(AnnotatedString(summary))
                                Toast.makeText(
                                    context,
                                    tr(lang, "Mixed conduit summary copied", "Resumen de tubería mixta copiado"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Copy Mixed Fill Note", "Copiar Cálculo Mixto"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    val monetizationRoadmapCol: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                tr(lang, "Pro Plan & Commercial PDF Templates", "Plan Pro y Plantillas PDF Comerciales"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // ApexBid Pro Subscription Card (Google Play Billing)
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                if (proPreviewUnlocked) tr(lang, "ApexBid Pro · Active", "ApexBid Pro · Activo")
                                else tr(lang, "ApexBid Pro · 7-Day Free Trial", "ApexBid Pro · 7 Días Gratis"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (proPreviewUnlocked) {
                            Surface(
                                color = Color(0xFF2D8A78).copy(alpha = 0.22f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = tr(lang, "ACTIVE", "ACTIVO"),
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (proPreviewUnlocked) {
                        Text(
                            tr(
                                lang,
                                "All Pro tools are unlocked: Work Order PDFs, AI Blueprint Estimator, Commercial Templates, Mixed-Gauge Conduit Fill & Crew Profitability Report.",
                                "Todas las funciones Pro están activas: Órdenes de Trabajo PDF, Estimador IA de Planos, Plantillas Comerciales, Tubería Mixta y Rentabilidad del Equipo."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = { BillingManager.openManageSubscriptions(context) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Manage Subscription in Google Play", "Administrar Suscripción en Google Play"))
                        }
                    } else {
                        Text(
                            tr(
                                lang,
                                "Unlock Work Orders (T&M), AI Blueprint Take-Off, Commercial PDF Templates, Mixed-Gauge Conduit Fill & Crew Profitability Report. Cancel anytime during your 7-day free trial.",
                                "Desbloquea Órdenes de Trabajo (T&M), Estimador IA de Planos, Plantillas PDF Comerciales, Tubería Mixta y Reporte de Rentabilidad del Equipo. Cancela cuando quieras durante los 7 días gratis."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { startProCheckout(BillingManager.PLAN_YEARLY) },
                                modifier = Modifier.weight(1.15f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        tr(lang, "Yearly · ${billingState.yearlyPrice}/yr", "Anual · ${billingState.yearlyPrice}/año"),
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        tr(lang, "Best Value · Save 33%", "Mejor Valor · Ahorra 33%"),
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { startProCheckout(BillingManager.PLAN_MONTHLY) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        tr(lang, "Monthly", "Mensual"),
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${billingState.monthlyPrice}/${tr(lang, "mo", "mes")}",
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                        TextButton(
                            onClick = {
                                billingManager.queryActiveSubscriptions { active ->
                                    val msg = if (active) {
                                        tr(lang, "Pro subscription restored!", "¡Suscripción Pro restaurada!")
                                    } else {
                                        tr(lang, "No active subscription found on this Google account.", "No se encontró suscripción activa en esta cuenta de Google.")
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(tr(lang, "Restore Purchases", "Restaurar Compras"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Pro Feature #1: Commercial / Custom PDF Templates
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                tr(lang, "Commercial & Custom PDF Templates", "Plantillas PDF Comerciales / Personalizadas"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = if (proPreviewUnlocked) Color(0xFF2D8A78).copy(alpha = 0.2f) else MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (proPreviewUnlocked) tr(lang, "PRO UNLOCKED", "PRO ACTIVO") else "PRO",
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (proPreviewUnlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (!proPreviewUnlocked) {
                        Text(
                            tr(
                                lang,
                                "Unlock Commercial & Custom PDF Templates to customize payment milestones, warranty terms, and quote validity blocks.",
                                "Activa el interruptor de Plan Pro arriba para configurar plantillas comerciales, vigencia de cotización y condiciones personalizadas para tus PDFs."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { startProCheckout(BillingManager.PLAN_YEARLY) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Start 7-Day Free Trial (Pro)", "Probar 7 Días Gratis (Pro)"))
                        }
                    } else {
                        Text(
                            tr(lang, "Select PDF Template Style:", "Estilo de plantilla PDF:"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "commercial" to tr(lang, "Commercial Bid", "Comercial / Obra"),
                                "residential" to tr(lang, "Residential", "Residencial"),
                                "service" to tr(lang, "Service & PM", "Servicio / Mto.")
                            ).forEach { (id, label) ->
                                FilterChip(
                                    selected = selectedTemplateId == id,
                                    onClick = { applyPresetTemplate(id) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = validityDaysStr,
                            onValueChange = { validityDaysStr = it.filter { c -> c.isDigit() }.take(3) },
                            label = { Text(tr(lang, "Quote Validity (days)", "Vigencia de cotización (días)")) },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = if (lang == "es") customTermsEs else customTermsEn,
                            onValueChange = { updatedText ->
                                if (lang == "es") customTermsEs = updatedText else customTermsEn = updatedText
                            },
                            label = {
                                Text(
                                    tr(
                                        lang,
                                        "Custom Commercial Terms & Scope Block",
                                        "Condiciones comerciales y alcance personalizado"
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 5
                        )

                        val formattedBlock = remember(lang, selectedTemplateId, validityDaysStr, customTermsEs, customTermsEn) {
                            val days = (validityDaysStr.toIntOrNull() ?: 30).coerceIn(1, 365)
                            val terms = if (lang == "es") customTermsEs.trim() else customTermsEn.trim()
                            if (lang == "es") {
                                "Vigencia: $days días · $terms"
                            } else {
                                "Valid for: $days days · $terms"
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    ProPlanManager.savePdfTemplateConfig(
                                        context = context,
                                        templateId = selectedTemplateId,
                                        validityDays = validityDaysStr.toIntOrNull() ?: 30,
                                        termsEs = customTermsEs,
                                        termsEn = customTermsEn
                                    )
                                    Toast.makeText(
                                        context,
                                        tr(lang, "PDF template saved", "Plantilla PDF guardada"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "Save", "Guardar"))
                            }
                            Button(
                                onClick = {
                                    ProPlanManager.savePdfTemplateConfig(
                                        context = context,
                                        templateId = selectedTemplateId,
                                        validityDays = validityDaysStr.toIntOrNull() ?: 30,
                                        termsEs = customTermsEs,
                                        termsEn = customTermsEn
                                    )
                                    val draft = loadNewQuoteDraft(context)
                                    val prevNotes = draft?.optString("notes", "").orEmpty()
                                    val mergedNotes = listOfNotNull(
                                        prevNotes.takeIf { it.isNotBlank() },
                                        formattedBlock
                                    ).joinToString(" · ")
                                    saveNewQuoteDraft(
                                        context = context,
                                        client = draft?.optString("client", "").orEmpty(),
                                        clientPhone = draft?.optString("clientPhone", "").orEmpty(),
                                        clientEmail = draft?.optString("clientEmail", "").orEmpty(),
                                        clientAddress = draft?.optString("clientAddress", "").orEmpty(),
                                        selectedQuantities = emptyMap(),
                                        selectedHours = emptyMap(),
                                        selectedMaterials = emptyMap(),
                                        selectedAdjustments = emptyMap(),
                                        descEs = draft?.optString("descEs", "").orEmpty(),
                                        descEn = draft?.optString("descEn", "").orEmpty(),
                                        notes = mergedNotes,
                                        qty = draft?.optString("qty", "1").orEmpty().ifBlank { "1" },
                                        extraMaterials = draft?.optString("extraMaterials", "0").orEmpty().ifBlank { "0" },
                                        taxOrPermit = draft?.optString("taxOrPermit", "0").orEmpty().ifBlank { "0" },
                                        photoUris = emptyList()
                                    )
                                    clipboard.setText(AnnotatedString(formattedBlock))
                                    Toast.makeText(
                                        context,
                                        tr(lang, "Template added to quote & copied", "Plantilla añadida a Cotizar y copiada"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onOpenConduitModal()
                                },
                                modifier = Modifier.weight(1.3f)
                            ) {
                                Icon(Icons.Filled.PlaylistAddCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "Apply to Quote", "Usar en Cotizar"))
                            }
                        }
                    }
                }
            }

            // Pro Feature #2: Advanced Profitability & Crew Earnings Report
            val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
            var profitPeriod by remember { mutableStateOf("ytd") } // "month", "ytd", "all"

            val periodStartMillis = remember(profitPeriod) {
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                when (profitPeriod) {
                    "month" -> {
                        cal.set(Calendar.DAY_OF_MONTH, 1)
                        cal.timeInMillis
                    }
                    "ytd" -> {
                        cal.set(Calendar.DAY_OF_YEAR, 1)
                        cal.timeInMillis
                    }
                    else -> 0L
                }
            }

            val periodQuotes = remember(quotes, periodStartMillis) {
                if (periodStartMillis == 0L) quotes else quotes.filter { it.createdAt >= periodStartMillis }
            }
            val billedQuotes = remember(periodQuotes) { periodQuotes.filter { it.status == "Facturada" } }
            val approvedQuotes = remember(periodQuotes) { periodQuotes.filter { it.status == "Aprobada" } }
            val sourceQuotes = remember(billedQuotes, approvedQuotes) {
                if (billedQuotes.isNotEmpty()) billedQuotes else approvedQuotes
            }
            val grossRevenue = remember(sourceQuotes) { sourceQuotes.sumOf { it.total } }
            val marginRatio = (settings.marginPercent / 100.0).coerceIn(0.0, 0.85)
            val estOperatingCost = remember(grossRevenue, marginRatio) {
                grossRevenue * (1.0 - marginRatio)
            }
            val estNetProfit = remember(grossRevenue, estOperatingCost) {
                (grossRevenue - estOperatingCost).coerceAtLeast(0.0)
            }
            val avgTicket = remember(sourceQuotes) {
                if (sourceQuotes.isNotEmpty()) sourceQuotes.sumOf { it.total } / sourceQuotes.size else 0.0
            }
            val totalEstHours = remember(sourceQuotes, settings, marginRatio) {
                sourceQuotes.sumOf { q ->
                    val lineItems = extractLineItemsMapFromObservations(q.observations)
                    if (lineItems.isNotEmpty()) {
                        lineItems.values.sumOf { (it[0] * it[1]) * q.quantity }
                    } else {
                        val taxAmt = extractTaxOrPermitsFromObservations(q.observations)
                        val extraMat = extractExtraMaterialsFromObservations(q.observations)
                        val estCost = (q.total - taxAmt).coerceAtLeast(0.0) * (1.0 - marginRatio)
                        val laborPool = (estCost - extraMat).coerceAtLeast(0.0)
                        if (settings.hourlyOperatingCost > 0.0) laborPool / settings.hourlyOperatingCost else 0.0
                    }
                }
            }
            val estLeadEarnings = remember(totalEstHours, settings) {
                totalEstHours * settings.electricianHourly
            }
            val estHelperEarnings = remember(totalEstHours, settings) {
                totalEstHours * settings.helperHourly
            }
            val estOverheadAndReserve = remember(totalEstHours, settings) {
                val baseCrew = settings.electricianHourly + settings.helperHourly
                totalEstHours * ((baseCrew * (settings.reservePercent / 100.0)) + settings.overheadHourly)
            }
            val completedApptsCount = remember(appointments, periodStartMillis) {
                appointments.count { it.status == "Completada" && (periodStartMillis == 0L || it.scheduledAt >= periodStartMillis) }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(
                                tr(lang, "Advanced Profitability & Crew Report", "Rentabilidad y Ganancias del Equipo"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = if (proPreviewUnlocked) Color(0xFF2D8A78).copy(alpha = 0.2f) else MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (proPreviewUnlocked) tr(lang, "PRO UNLOCKED", "PRO ACTIVO") else "PRO",
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (proPreviewUnlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (!proPreviewUnlocked) {
                        Text(
                            tr(
                                lang,
                                "Unlock net profit estimation, operating cost breakdown, and Lead Electrician / Helper estimated earnings for tax & owner reference.",
                                "Activa el Plan Pro para ver ganancia neta, costos operativos y estimado de ganancias del Técnico Principal y Ayudante para control interno y taxes."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "month" to tr(lang, "This Month", "Este Mes"),
                                "ytd" to tr(lang, "Year to Date (Tax)", "Año Actual (Taxes)"),
                                "all" to tr(lang, "All Time", "Todo")
                            ).forEach { (id, label) ->
                                FilterChip(
                                    selected = profitPeriod == id,
                                    onClick = { profitPeriod = id },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(
                                        tr(lang, "Est. Profit", "Ganancia Est."),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        money.format(estNetProfit),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(
                                        tr(lang, "Est. Cost", "Costo Est."),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        money.format(estOperatingCost),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        // Crew Estimated Earnings (Lead Electrician & Helper)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(
                                        tr(lang, "Lead Electrician", "Técnico Principal"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        money.format(estLeadEarnings),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "${formatQuarterHoursLabel(totalEstHours)}h × ${money.format(settings.electricianHourly)}/h",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(
                                        tr(lang, "Helper", "Ayudante"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        money.format(estHelperEarnings),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        "${formatQuarterHoursLabel(totalEstHours)}h × ${money.format(settings.helperHourly)}/h",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Text(
                            text = tr(
                                lang,
                                "Revenue basis: ${money.format(grossRevenue)} · Avg job: ${money.format(avgTicket)} · Reserve/Overhead: ${money.format(estOverheadAndReserve)} · Completed visits: $completedApptsCount",
                                "Base ingresos: ${money.format(grossRevenue)} · Ticket prom.: ${money.format(avgTicket)} · Provisión/Gastos: ${money.format(estOverheadAndReserve)} · Citas completadas: $completedApptsCount"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            text = tr(
                                lang,
                                "Internal estimate based on configured hourly rates — for owner reference only, not official payroll or tax advice.",
                                "Estimado interno según tarifas configuradas — solo referencia para el propietario, no sustituye nómina ni asesoría fiscal."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedButton(
                            onClick = {
                                val periodTag = when (profitPeriod) {
                                    "month" -> tr(lang, "This Month", "Este Mes")
                                    "ytd" -> tr(lang, "Year to Date", "Año Actual")
                                    else -> tr(lang, "All Time", "Todo")
                                }
                                val reportText = if (lang == "es") {
                                    "Reporte de Rentabilidad y Equipo (${settings.brandName} · $periodTag): Ingresos ${money.format(grossRevenue)} | Horas est. ${formatQuarterHoursLabel(totalEstHours)}h | Técnico Principal ${money.format(estLeadEarnings)} | Ayudante ${money.format(estHelperEarnings)} | Provisión/Gastos ${money.format(estOverheadAndReserve)} | Ganancia neta est. ${money.format(estNetProfit)} | Ticket prom. ${money.format(avgTicket)}."
                                } else {
                                    "Profitability & Crew Report (${settings.brandName} · $periodTag): Revenue ${money.format(grossRevenue)} | Est. Hours ${formatQuarterHoursLabel(totalEstHours)}h | Lead Electrician ${money.format(estLeadEarnings)} | Helper ${money.format(estHelperEarnings)} | Reserve/Overhead ${money.format(estOverheadAndReserve)} | Est. Net Profit ${money.format(estNetProfit)} | Avg job ${money.format(avgTicket)}."
                                }
                                clipboard.setText(AnnotatedString(reportText))
                                Toast.makeText(
                                    context,
                                    tr(lang, "Profitability & crew summary copied", "Resumen de rentabilidad y equipo copiado"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Copy Profitability & Crew Summary", "Copiar Resumen de Rentabilidad y Equipo"))
                        }
                    }
                }
            }

            // Pro Feature #4: Automatic Blueprint / Floor Plan Image Take-Off (Gemini Vision)
            val planScope = rememberCoroutineScope()
            var planType by remember { mutableStateOf("residential") }
            var planOutletsStr by remember { mutableStateOf("0") }
            var planSwitchesStr by remember { mutableStateOf("0") }
            var planLightsStr by remember { mutableStateOf("0") }
            var planCircuitsStr by remember { mutableStateOf("0") }
            var planPanelsStr by remember { mutableStateOf("0") }
            var planSqFtStr by remember { mutableStateOf("0") }
            var planPhotoPath by remember { mutableStateOf("") }
            var planScanSummaryEn by remember { mutableStateOf("") }
            var planScanSummaryEs by remember { mutableStateOf("") }
            var isAnalyzingPlan by remember { mutableStateOf(false) }
            var pendingPlanCameraFile by remember { mutableStateOf<File?>(null) }
            // Desactivado por defecto para evitar doble cobro de materiales
            var includeEstMaterials by remember { mutableStateOf(false) }
            var includeTemplateTerms by remember { mutableStateOf(true) }

            fun runAutoPlanTakeOff(path: String, mode: String) {
                if (path.isBlank() || !File(path).exists()) return
                isAnalyzingPlan = true
                planScanSummaryEn = "Analyzing blueprint with AI..."
                planScanSummaryEs = "Analizando plano con IA..."
                planScope.launch {
                    val res = GeminiPlanAnalyzer.analyzePlanImage(path, mode)
                    isAnalyzingPlan = false
                    res.onSuccess { scanned ->
                        planOutletsStr = scanned.outlets.toString()
                        planSwitchesStr = scanned.switches.toString()
                        planLightsStr = scanned.lights.toString()
                        planCircuitsStr = scanned.circuits.toString()
                        planPanelsStr = scanned.panels.toString()
                        planSqFtStr = scanned.sqFt.toString()
                        val confTag = scanned.confidence.uppercase(Locale.US)
                        planScanSummaryEn = "AI ($confTag): ${scanned.summaryEn}"
                        planScanSummaryEs = "IA ($confTag): ${scanned.summaryEs}"
                    }.onFailure { err ->
                        planScanSummaryEn = "Offline/Error — adjust counts manually below."
                        planScanSummaryEs = "Sin conexión/Error — ajusta las cantidades manualmente abajo."
                        Toast.makeText(
                            context,
                            tr(lang, "AI scan unavailable: ${err.message}", "Escaneo IA no disponible: ${err.message}"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

            val planGalleryLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) {
                    val savedPath = saveUriToInternalFile(context, uri, "plan")
                    if (savedPath != null) {
                        planPhotoPath = savedPath
                        runAutoPlanTakeOff(savedPath, planType)
                    }
                }
            }

            val planCameraLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.TakePicture()
            ) { success ->
                val f = pendingPlanCameraFile
                if (success && f != null && f.exists()) {
                    planPhotoPath = f.absolutePath
                    runAutoPlanTakeOff(f.absolutePath, planType)
                }
            }

            val planPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    try {
                        val (uri, file) = createTempCameraUri(context)
                        pendingPlanCameraFile = file
                        planCameraLauncher.launch(uri)
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(
                        context,
                        tr(lang, "Enable Camera permission to photograph plans", "Activa el permiso de Cámara para fotografiar planos"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            val nOutlets = (planOutletsStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val nSwitches = (planSwitchesStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val nLights = (planLightsStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val nCircuits = (planCircuitsStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val nPanels = (planPanelsStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val sqFtVal = (planSqFtStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)

            val planFactor = when (planType) {
                "commercial" -> 1.35
                "remodel" -> 1.25
                else -> 1.0
            }
            val estPlanHours = ((nOutlets * 0.45) + (nSwitches * 0.35) + (nLights * 0.65) + (nCircuits * 2.25) + (nPanels * 6.0) + (sqFtVal / 450.0)) * planFactor
            val estPlanMaterials = ((nOutlets * 18.0) + (nSwitches * 14.0) + (nLights * 32.0) + (nCircuits * 95.0) + (nPanels * 380.0) + (sqFtVal * 0.35)) * planFactor
            val estPlanSubtotal = (estPlanHours * settings.hourlyOperatingCost) + estPlanMaterials
            val marginFrac = (settings.marginPercent / 100.0).coerceIn(0.0, 0.85)
            val estPlanQuotePrice = if (marginFrac < 1.0) estPlanSubtotal / (1.0 - marginFrac) else estPlanSubtotal

            val planMoney = remember { NumberFormat.getCurrencyInstance(Locale.US) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Architecture, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                tr(lang, "Auto Plan Image Estimator", "Estimador Automático por Plano"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = if (proPreviewUnlocked) Color(0xFF2D8A78).copy(alpha = 0.2f) else MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (proPreviewUnlocked) tr(lang, "PRO UNLOCKED", "PRO ACTIVO") else "PRO",
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (proPreviewUnlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (!proPreviewUnlocked) {
                        Text(
                            tr(
                                lang,
                                "Unlock AI plan take-off: select or snap a blueprint image and let Gemini Vision estimate outlets, switches, lights, circuits, panels, area & price.",
                                "Activa el Plan Pro para elegir o fotografiar un plano y que Gemini Vision estime tomas, switches, luces, circuitos, paneles, área y presupuesto."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "residential" to tr(lang, "Residential", "Residencial"),
                                "commercial" to tr(lang, "Commercial", "Comercial"),
                                "remodel" to tr(lang, "Remodel", "Remodelación")
                            ).forEach { (id, label) ->
                                FilterChip(
                                    selected = planType == id,
                                    onClick = {
                                        planType = id
                                        if (planPhotoPath.isNotBlank()) {
                                            runAutoPlanTakeOff(planPhotoPath, id)
                                        }
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                        try {
                                            val (uri, file) = createTempCameraUri(context)
                                            pendingPlanCameraFile = file
                                            planCameraLauncher.launch(uri)
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                                        }
                                    } else {
                                        planPermLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "Snap Plan", "Foto Plano"), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { planGalleryLauncher.launch("image/*") },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "Load Plan", "Subir Plano"), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (planPhotoPath.isNotBlank() && File(planPhotoPath).exists()) {
                            val planBmp = remember(planPhotoPath) { BitmapFactory.decodeFile(planPhotoPath)?.asImageBitmap() }
                            if (planBmp != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                ) {
                                    Image(
                                        bitmap = planBmp,
                                        contentDescription = "Plan Preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    IconButton(
                                        onClick = {
                                            planPhotoPath = ""
                                            planOutletsStr = "0"
                                            planSwitchesStr = "0"
                                            planLightsStr = "0"
                                            planCircuitsStr = "0"
                                            planPanelsStr = "0"
                                            planSqFtStr = "0"
                                            planScanSummaryEn = ""
                                            planScanSummaryEs = ""
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(24.dp)
                                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove plan", tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }

                        if (isAnalyzingPlan) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                Text(
                                    text = tr(lang, "Reading blueprint with Gemini Vision...", "Leyendo plano con Gemini Vision..."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (planPhotoPath.isNotBlank() && !isAnalyzingPlan) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (lang == "es") planScanSummaryEs else planScanSummaryEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = tr(
                                            lang,
                                            "Est. Quote: ${planMoney.format(estPlanQuotePrice)} · ~${formatQuarterHoursLabel(estPlanHours)} hrs · Mat: ${planMoney.format(estPlanMaterials)}",
                                            "Estimado aprox.: ${planMoney.format(estPlanQuotePrice)} · ~${formatQuarterHoursLabel(estPlanHours)} h · Mat.: ${planMoney.format(estPlanMaterials)}"
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(tr(lang, "Outlets", "Tomas"), style = MaterialTheme.typography.labelSmall)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    IconButton(
                                                        onClick = { planOutletsStr = (nOutlets - 1).coerceAtLeast(0).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                    Text("$nOutlets", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                                    IconButton(
                                                        onClick = { planOutletsStr = (nOutlets + 1).coerceAtMost(200).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                }
                                            }
                                        }
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(tr(lang, "Lights/Fans", "Luces/Vent."), style = MaterialTheme.typography.labelSmall)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    IconButton(
                                                        onClick = { planLightsStr = (nLights - 1).coerceAtLeast(0).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                    Text("$nLights", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                                    IconButton(
                                                        onClick = { planLightsStr = (nLights + 1).coerceAtMost(200).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                }
                                            }
                                        }
                                    }

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(tr(lang, "Circuits", "Circuitos"), style = MaterialTheme.typography.labelSmall)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    IconButton(
                                                        onClick = { planCircuitsStr = (nCircuits - 1).coerceAtLeast(0).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                    Text("$nCircuits", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                                    IconButton(
                                                        onClick = { planCircuitsStr = (nCircuits + 1).coerceAtMost(60).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                }
                                            }
                                        }
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(tr(lang, "Area (sq ft)", "Área (pies²)"), style = MaterialTheme.typography.labelSmall)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    IconButton(
                                                        onClick = { planSqFtStr = (sqFtVal.toInt() - 100).coerceAtLeast(0).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                    Text("${sqFtVal.toInt()}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                                    IconButton(
                                                        onClick = { planSqFtStr = (sqFtVal.toInt() + 100).coerceAtMost(50000).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                }
                                            }
                                        }
                                    }

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(tr(lang, "Switches", "Interruptores"), style = MaterialTheme.typography.labelSmall)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    IconButton(
                                                        onClick = { planSwitchesStr = (nSwitches - 1).coerceAtLeast(0).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                    Text("$nSwitches", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                                    IconButton(
                                                        onClick = { planSwitchesStr = (nSwitches + 1).coerceAtMost(150).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                }
                                            }
                                        }
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(tr(lang, "Panels", "Paneles"), style = MaterialTheme.typography.labelSmall)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    IconButton(
                                                        onClick = { planPanelsStr = (nPanels - 1).coerceAtLeast(0).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                    Text("$nPanels", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                                    IconButton(
                                                        onClick = { planPanelsStr = (nPanels + 1).coerceAtMost(10).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                }
                                            }
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = includeEstMaterials,
                                            onCheckedChange = { includeEstMaterials = it },
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            tr(lang, "Add extra rough-in materials (${planMoney.format(estPlanMaterials)})", "Sumar material extra de obra (${planMoney.format(estPlanMaterials)})"),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = includeTemplateTerms,
                                            onCheckedChange = { includeTemplateTerms = it },
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            tr(lang, "Include Pro PDF template terms", "Incluir términos de plantilla PDF Pro"),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    val draft = loadNewQuoteDraft(context)

                                    fun pickCatalogId(vararg keywords: String): Int? {
                                        val lowerKw = keywords.map { it.lowercase() }
                                        return ServiceCatalog.all.firstOrNull { svc ->
                                            val hay = "${svc.nameEn} ${svc.nameEs} ${svc.category}".lowercase()
                                            lowerKw.any { kw -> hay.contains(kw) }
                                        }?.id
                                    }

                                    val autoQtyMap = mutableMapOf<Int, Int>()
                                    val autoHrsMap = mutableMapOf<Int, Double>()
                                    val autoMatMap = mutableMapOf<Int, Double>()
                                    val autoAdjMap = mutableMapOf<Int, Double>()

                                    fun addServiceUnits(svcId: Int?, count: Int) {
                                        if (svcId == null || count <= 0) return
                                        val svcObj = ServiceCatalog.all.find { it.id == svcId } ?: return
                                        val prev = autoQtyMap[svcId] ?: 0
                                        val nextTotal = (prev + count).coerceAtMost(99)
                                        autoQtyMap[svcId] = nextTotal
                                        autoHrsMap[svcId] = svcObj.hours
                                        autoMatMap[svcId] = svcObj.materials
                                        autoAdjMap[svcId] = 0.0
                                    }

                                    if (nOutlets > 0) {
                                        val gfciCount = (nOutlets / 4).coerceAtLeast(1).coerceAtMost(nOutlets)
                                        val stdOutletCount = (nOutlets - gfciCount).coerceAtLeast(0)
                                        val outletId = pickCatalogId("outlet", "receptacle", "toma", "tomacorriente")
                                        val gfciId = pickCatalogId("gfci", "diferencial") ?: outletId
                                        if (stdOutletCount > 0) addServiceUnits(outletId, stdOutletCount)
                                        if (gfciCount > 0) addServiceUnits(gfciId, gfciCount)
                                    }

                                    if (nLights > 0) {
                                        val fanCount = if (nLights >= 4) (nLights / 5).coerceAtLeast(1) else 0
                                        val lightCount = (nLights - fanCount).coerceAtLeast(1)
                                        val lightId = pickCatalogId("recessed", "light", "luminaria", "luz", "iluminaci")
                                        val fanId = pickCatalogId("ceiling fan", "ventilador", "fan")
                                        addServiceUnits(lightId, lightCount)
                                        if (fanCount > 0 && fanId != null) addServiceUnits(fanId, fanCount)
                                    }

                                    if (nCircuits > 0) {
                                        val dedicatedId = pickCatalogId("dedicated circuit", "circuito dedicado", "circuit", "circuito")
                                        val breakerId = pickCatalogId("breaker", "interruptor termomagn", "subpanel", "panel")
                                        if (planType == "commercial") {
                                            val commBreakers = (nCircuits / 2).coerceAtLeast(1)
                                            val commCircuits = (nCircuits - commBreakers).coerceAtLeast(1)
                                            addServiceUnits(dedicatedId, commCircuits)
                                            addServiceUnits(breakerId ?: dedicatedId, commBreakers)
                                            if (nPanels == 0) {
                                                val panelId = pickCatalogId("subpanel", "panel")
                                                addServiceUnits(panelId, 1)
                                            }
                                        } else if (planType == "remodel" && nCircuits >= 4) {
                                            val extraBreakers = (nCircuits / 3).coerceAtLeast(1)
                                            addServiceUnits(dedicatedId, (nCircuits - extraBreakers).coerceAtLeast(1))
                                            addServiceUnits(breakerId ?: dedicatedId, extraBreakers)
                                        } else {
                                            addServiceUnits(dedicatedId ?: breakerId, nCircuits)
                                        }
                                    }

                                    if (nSwitches > 0) {
                                        val switchId = pickCatalogId("switch", "dimmer", "interruptor", "apagador")
                                        addServiceUnits(switchId, nSwitches)
                                    }

                                    if (nPanels > 0) {
                                        val panelId = pickCatalogId("panel upgrade", "subpanel", "panel", "tablero")
                                        addServiceUnits(panelId, nPanels)
                                    }

                                    val autoSelectedList = ServiceCatalog.all.mapNotNull { svc ->
                                        val c = autoQtyMap[svc.id] ?: 0
                                        if (c > 0) svc to c else null
                                    }

                                    val summaryText = if (lang == "es") {
                                        "Plano IA ($planType): $nOutlets tomas, $nSwitches switches, $nLights luces/vent., $nCircuits circuitos, $nPanels paneles, ${sqFtVal.toInt()} pies² (~${formatQuarterHoursLabel(estPlanHours)}h)"
                                    } else {
                                        "AI plan ($planType): $nOutlets outlets, $nSwitches switches, $nLights lights/fans, $nCircuits circuits, $nPanels panels, ${sqFtVal.toInt()} sq ft (~${formatQuarterHoursLabel(estPlanHours)}h)"
                                    }
                                    val templateClause = if (includeTemplateTerms) {
                                        val days = ProPlanManager.getValidityDays(context)
                                        val terms = if (lang == "es") ProPlanManager.getCustomTermsEs(context) else ProPlanManager.getCustomTermsEn(context)
                                        if (lang == "es") "Vigencia: $days días · $terms" else "Valid for: $days days · $terms"
                                    } else null
                                    val prevNotes = draft?.optString("notes", "").orEmpty()
                                    val mergedNotes = listOfNotNull(
                                        prevNotes.takeIf { it.isNotBlank() },
                                        summaryText,
                                        templateClause
                                    ).joinToString(" · ")

                                    val (genDescEs, genDescEn) = buildSmartDescriptions(
                                        selectedServicesWithQty = autoSelectedList,
                                        currentEs = draft?.optString("descEs", "").orEmpty(),
                                        currentEn = draft?.optString("descEn", "").orEmpty(),
                                        notes = mergedNotes
                                    )

                                    val photosList = buildList {
                                        draft?.optString("photoUris", "")?.split("|")?.filter { it.isNotBlank() && File(it).exists() }?.let { addAll(it) }
                                        if (planPhotoPath.isNotBlank() && File(planPhotoPath).exists() && !contains(planPhotoPath)) {
                                            add(planPhotoPath)
                                        }
                                    }.take(6)

                                    val extraMatStr = if (includeEstMaterials && estPlanMaterials > 0.0) {
                                        "%.2f".format(Locale.US, estPlanMaterials).trimEnd('0').trimEnd('.')
                                    } else "0"

                                    saveNewQuoteDraft(
                                        context = context,
                                        client = draft?.optString("client", "").orEmpty(),
                                        clientPhone = draft?.optString("clientPhone", "").orEmpty(),
                                        clientEmail = draft?.optString("clientEmail", "").orEmpty(),
                                        clientAddress = draft?.optString("clientAddress", "").orEmpty(),
                                        selectedQuantities = autoQtyMap,
                                        selectedHours = autoHrsMap,
                                        selectedMaterials = autoMatMap,
                                        selectedAdjustments = autoAdjMap,
                                        descEs = genDescEs,
                                        descEn = genDescEn,
                                        notes = mergedNotes,
                                        qty = "1",
                                        extraMaterials = extraMatStr,
                                        taxOrPermit = draft?.optString("taxOrPermit", "0").orEmpty().ifBlank { "0" },
                                        photoUris = photosList
                                    )
                                    Toast.makeText(
                                        context,
                                        tr(
                                            lang,
                                            "${autoSelectedList.size} services selected automatically in Quote",
                                            "${autoSelectedList.size} servicios seleccionados automáticamente en Cotizar"
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onOpenConduitModal()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr(lang, "Auto-Fill Quote from Plan", "Mostrar en la Cotización"))
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            tr(lang, "Electrical Tools & Pro Plan", "Herramientas y Plan Pro"),
            style = MaterialTheme.typography.titleLarge
        )

        if (isTablet) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f)) { fieldToolsCol() }
                Box(Modifier.weight(1f)) { monetizationRoadmapCol() }
            }
        } else {
            fieldToolsCol()
            monetizationRoadmapCol()
        }
    }
}
