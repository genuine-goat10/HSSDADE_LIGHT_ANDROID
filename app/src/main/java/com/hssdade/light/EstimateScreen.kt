package com.hssdade.light

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hssdade.light.data.ClientEntity
import com.hssdade.light.data.QuoteEntity
import com.hssdade.light.data.ServiceCatalog
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.io.File
import java.text.NumberFormat
import java.util.Locale

private fun searchHomeDepotMaterial(context: Context, query: String) {
    val clean = query.trim()
    if (clean.isEmpty()) {
        Toast.makeText(context, "Enter material or part name", Toast.LENGTH_SHORT).show()
        return
    }
    val searchTerm = "site:homedepot.com $clean"
    val url = "https://www.google.com/search?q=${Uri.encode(searchTerm)}"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(context, "Browser not available", Toast.LENGTH_SHORT).show()
    }
}

private fun launchVisualIdentifier(context: Context, imageUri: Uri) {
    val lensIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/*"
        putExtra(Intent.EXTRA_STREAM, imageUri)
        setPackage("com.google.ar.lens")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(lensIntent)
    } catch (_: Exception) {
        val googleAppIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            setPackage("com.google.android.googlequicksearchbox")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(googleAppIntent)
        } catch (_: Exception) {
            val chooser = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/*"
                    putExtra(Intent.EXTRA_STREAM, imageUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Identify part with Google Lens"
            )
            context.startActivity(chooser)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteScreen(
    lang: String,
    clients: List<ClientEntity>,
    settings: EstimateSettings,
    isTablet: Boolean,
    editingQuote: QuoteEntity? = null,
    onCancelEdit: () -> Unit = {},
    onSave: (QuoteEntity) -> Unit
) {
    val context = LocalContext.current
    var client by remember { mutableStateOf("") }
    var clientPhone by remember { mutableStateOf("") }
    var clientEmail by remember { mutableStateOf("") }
    var clientAddress by remember { mutableStateOf("") }
    var clientExpanded by remember { mutableStateOf(false) }

    val selectedQuantities = remember { mutableStateMapOf<Int, Int>() }
    val selectedHours = remember { mutableStateMapOf<Int, Double>() }
    val hourTextInputs = remember { mutableStateMapOf<Int, String>() }
    val selectedMaterials = remember { mutableStateMapOf<Int, Double>() }
    val materialTextInputs = remember { mutableStateMapOf<Int, String>() }
    val selectedAdjustments = remember { mutableStateMapOf<Int, Double>() }
    val adjustmentTextInputs = remember { mutableStateMapOf<Int, String>() }
    val expandedServiceIds = remember { mutableStateListOf<Int>() }
    var showPricingExtrasSection by remember { mutableStateOf(false) }

    var showCatalogSheet by remember { mutableStateOf(false) }
    var showConduitCalculator by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var descEs by remember { mutableStateOf("") }
    var descEn by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var extraMaterials by remember { mutableStateOf("0") }
    var taxOrPermit by remember { mutableStateOf("0") }
    var customTotalOverride by remember { mutableStateOf("") }
    var servicesModifiedDuringEdit by remember { mutableStateOf(false) }
    var materialSearchQuery by remember { mutableStateOf("") }
    val attachedPhotos = remember { mutableStateListOf<String>() }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingLensFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(editingQuote) {
        if (editingQuote != null) {
            client = editingQuote.clientName
            clientPhone = editingQuote.clientPhone.filter { it.isDigit() }.take(10)
            clientEmail = editingQuote.clientEmail
            clientAddress = editingQuote.clientAddress
            descEs = editingQuote.descriptionEs
            descEn = editingQuote.descriptionEn
            val existingExtraMat = extractExtraMaterialsFromObservations(editingQuote.observations)
            val existingTaxPermit = extractTaxOrPermitsFromObservations(editingQuote.observations)
            val existingLineItems = extractLineItemsMapFromObservations(editingQuote.observations)
            notes = stripFinancialTags(editingQuote.observations)
            qty = if (editingQuote.quantity % 1.0 == 0.0) {
                editingQuote.quantity.toInt().toString()
            } else {
                editingQuote.quantity.toString()
            }
            extraMaterials = if (existingExtraMat > 0.0) {
                "%.2f".format(Locale.US, existingExtraMat).trimEnd('0').trimEnd('.')
            } else {
                "0"
            }
            taxOrPermit = if (existingTaxPermit > 0.0) {
                "%.2f".format(Locale.US, existingTaxPermit).trimEnd('0').trimEnd('.')
            } else {
                "0"
            }
            customTotalOverride = "%.2f".format(Locale.US, editingQuote.total)
            servicesModifiedDuringEdit = false

            selectedQuantities.clear()
            selectedHours.clear()
            hourTextInputs.clear()
            selectedMaterials.clear()
            materialTextInputs.clear()
            selectedAdjustments.clear()
            adjustmentTextInputs.clear()

            editingQuote.serviceName.split(" / ").forEach { part ->
                val qtyMatch = Regex("""^\(x(\d+)\)\s*(.+)$""").find(part.trim())
                val parsedCount = qtyMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val cleanNames = (qtyMatch?.groupValues?.get(2) ?: part.trim())
                    .split("|")
                    .map { it.trim() }
                val matchedSvc = ServiceCatalog.all.find { svc ->
                    cleanNames.any { n ->
                        svc.nameEn.equals(n, ignoreCase = true) || svc.nameEs.equals(n, ignoreCase = true)
                    }
                }
                if (matchedSvc != null) {
                    val savedVals = existingLineItems[matchedSvc.id]
                    val restoredHrs = savedVals?.getOrNull(1) ?: matchedSvc.hours
                    val restoredMat = savedVals?.getOrNull(2) ?: matchedSvc.materials
                    val restoredAdj = savedVals?.getOrNull(3) ?: 0.0
                    selectedQuantities[matchedSvc.id] = parsedCount
                    selectedHours[matchedSvc.id] = restoredHrs
                    hourTextInputs[matchedSvc.id] = formatQuarterHoursLabel(restoredHrs)
                    selectedMaterials[matchedSvc.id] = restoredMat
                    materialTextInputs[matchedSvc.id] = "%.2f".format(Locale.US, restoredMat).trimEnd('0').trimEnd('.')
                    selectedAdjustments[matchedSvc.id] = restoredAdj
                    adjustmentTextInputs[matchedSvc.id] = if (restoredAdj != 0.0) {
                        "%.2f".format(Locale.US, restoredAdj).trimEnd('0').trimEnd('.')
                    } else ""
                }
            }

            attachedPhotos.clear()
            editingQuote.photoUris.split("|")
                .filter { it.isNotBlank() && File(it).exists() }
                .forEach { attachedPhotos.add(it) }
        } else {
            val draft = loadNewQuoteDraft(context)
            selectedQuantities.clear()
            selectedHours.clear()
            hourTextInputs.clear()
            selectedMaterials.clear()
            materialTextInputs.clear()
            selectedAdjustments.clear()
            adjustmentTextInputs.clear()
            attachedPhotos.clear()
            customTotalOverride = ""
            servicesModifiedDuringEdit = false

            if (draft != null) {
                client = draft.optString("client", "")
                clientPhone = draft.optString("clientPhone", "").filter { it.isDigit() }.take(10)
                clientEmail = draft.optString("clientEmail", "")
                clientAddress = draft.optString("clientAddress", "")
                descEs = draft.optString("descEs", "")
                descEn = draft.optString("descEn", "")
                notes = draft.optString("notes", "")
                qty = draft.optString("qty", "1").ifBlank { "1" }
                extraMaterials = draft.optString("extraMaterials", "0").ifBlank { "0" }
                taxOrPermit = draft.optString("taxOrPermit", "0").ifBlank { "0" }

                val itemsArr = draft.optJSONArray("items") ?: JSONArray()
                for (i in 0 until itemsArr.length()) {
                    val obj = itemsArr.getJSONObject(i)
                    val id = obj.optInt("id", -1)
                    val count = obj.optInt("qty", 0)
                    if (id > 0 && count > 0) {
                        val svcObj = ServiceCatalog.all.find { it.id == id }
                        val hrsVal = obj.optDouble("hrs", svcObj?.hours ?: 1.0).coerceAtLeast(0.25)
                        val matVal = obj.optDouble("mat", svcObj?.materials ?: 0.0).coerceAtLeast(0.0)
                        val adjVal = obj.optDouble("adj", 0.0)

                        selectedQuantities[id] = count
                        selectedHours[id] = hrsVal
                        hourTextInputs[id] = formatQuarterHoursLabel(hrsVal)
                        selectedMaterials[id] = matVal
                        materialTextInputs[id] = "%.2f".format(Locale.US, matVal).trimEnd('0').trimEnd('.')
                        selectedAdjustments[id] = adjVal
                        adjustmentTextInputs[id] = if (adjVal != 0.0) {
                            "%.2f".format(Locale.US, adjVal).trimEnd('0').trimEnd('.')
                        } else ""
                        if (!expandedServiceIds.contains(id)) {
                            expandedServiceIds.add(id)
                        }
                    }
                }

                draft.optString("photoUris", "").split("|")
                    .filter { it.isNotBlank() && File(it).exists() }
                    .forEach { attachedPhotos.add(it) }
            } else {
                client = ""
                clientPhone = ""
                clientEmail = ""
                clientAddress = ""
                descEs = ""
                descEn = ""
                notes = ""
                qty = "1"
                extraMaterials = "0"
                taxOrPermit = "0"
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingCameraAction?.invoke()
        } else {
            Toast.makeText(context, tr(lang, "Enable Camera permission in Settings", "Habilita el permiso de Cámara en Ajustes"), Toast.LENGTH_LONG).show()
        }
        pendingCameraAction = null
    }

    fun launchWithCameraPermission(action: () -> Unit) {
        val hasCameraPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCameraPerm) {
            action()
        } else {
            pendingCameraAction = action
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        uris.take(6 - attachedPhotos.size).forEach { uri ->
            saveUriToInternalFile(context, uri, "gal")?.let { attachedPhotos.add(it) }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists() && attachedPhotos.size < 6) {
            attachedPhotos.add(file.absolutePath)
        }
    }

    val lensCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingLensFile
        if (success && file != null && file.exists()) {
            try {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                launchVisualIdentifier(context, uri)
            } catch (e: Exception) {
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val lensGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            launchVisualIdentifier(context, uri)
        }
    }

    val lifecycleOwnerQuote = LocalLifecycleOwner.current

    fun persistCurrentNewQuoteDraftNow() {
        if (editingQuote == null) {
            saveNewQuoteDraft(
                context = context,
                client = client,
                clientPhone = clientPhone,
                clientEmail = clientEmail,
                clientAddress = clientAddress,
                selectedQuantities = selectedQuantities,
                selectedHours = selectedHours,
                selectedMaterials = selectedMaterials,
                selectedAdjustments = selectedAdjustments,
                descEs = descEs,
                descEn = descEn,
                notes = notes,
                qty = qty,
                extraMaterials = extraMaterials,
                taxOrPermit = taxOrPermit,
                photoUris = attachedPhotos.toList()
            )
        }
    }

    LaunchedEffect(
        editingQuote, client, clientPhone, clientEmail, clientAddress,
        selectedQuantities.size, selectedQuantities.entries.joinToString { "${it.key}:${it.value}" },
        selectedHours.entries.joinToString { "${it.key}:${it.value}" },
        selectedMaterials.entries.joinToString { "${it.key}:${it.value}" },
        selectedAdjustments.entries.joinToString { "${it.key}:${it.value}" },
        descEs, descEn, notes, qty, extraMaterials, taxOrPermit, attachedPhotos.size
    ) {
        if (editingQuote == null) {
            delay(200)
            persistCurrentNewQuoteDraftNow()
        }
    }

    DisposableEffect(lifecycleOwnerQuote, editingQuote) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                persistCurrentNewQuoteDraftNow()
            }
        }
        lifecycleOwnerQuote.lifecycle.addObserver(observer)
        onDispose {
            persistCurrentNewQuoteDraftNow()
            lifecycleOwnerQuote.lifecycle.removeObserver(observer)
        }
    }

    val selectedWithQty = ServiceCatalog.all.mapNotNull { svc ->
        val count = selectedQuantities[svc.id] ?: 0
        if (count > 0) svc to count else null
    }

    val globalMultiplier = qty.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val additionalMaterials = extraMaterials.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val taxOrPermitAmount = taxOrPermit.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    val laborHours = selectedWithQty.sumOf { (svc, count) ->
        val unitHours = selectedHours[svc.id] ?: svc.hours
        unitHours * count
    }
    val baseServicesMaterials = selectedWithQty.sumOf { (svc, count) ->
        val unitMat = selectedMaterials[svc.id] ?: svc.materials
        unitMat * count
    }
    val totalServiceAdjustments = selectedWithQty.sumOf { (svc, _) ->
        selectedAdjustments[svc.id] ?: 0.0
    }
    val materials = baseServicesMaterials + additionalMaterials
    val cost = (laborHours * settings.hourlyOperatingCost + materials) * globalMultiplier
    val margin = settings.marginPercent / 100.0
    val rawTotal = (if (cost > 0 && margin < 1) cost / (1 - margin) else 0.0) + totalServiceAdjustments
    val safeRawTotal = rawTotal.coerceAtLeast(0.0)
    val subtotalBeforeTax = if (settings.applyMinimumVisit && safeRawTotal > 0 && safeRawTotal < settings.minimumVisit) {
        settings.minimumVisit
    } else {
        safeRawTotal
    }
    val calculatedTotal = subtotalBeforeTax + taxOrPermitAmount

    val total = if (editingQuote != null && !servicesModifiedDuringEdit) {
        customTotalOverride.toDoubleOrNull() ?: calculatedTotal
    } else {
        calculatedTotal
    }

    val money = NumberFormat.getCurrencyInstance(Locale.US)
    val serviceNamesEs = selectedWithQty.joinToString("\n") { (svc, count) ->
        val p = if (count > 1) "(x$count) " else ""
        "• $p${svc.nameEs}"
    }
    val serviceNamesEn = selectedWithQty.joinToString("\n") { (svc, count) ->
        val p = if (count > 1) "(x$count) " else ""
        "• $p${svc.nameEn}"
    }

    fun updateServiceQuantityAndRefreshAi(serviceId: Int, newCount: Int) {
        servicesModifiedDuringEdit = true
        if (newCount <= 0) {
            selectedQuantities.remove(serviceId)
            selectedHours.remove(serviceId)
            hourTextInputs.remove(serviceId)
            selectedMaterials.remove(serviceId)
            materialTextInputs.remove(serviceId)
            selectedAdjustments.remove(serviceId)
            adjustmentTextInputs.remove(serviceId)
        } else {
            selectedQuantities[serviceId] = newCount.coerceAtMost(99)
            val svcObj = ServiceCatalog.all.find { it.id == serviceId }
            if (!selectedHours.containsKey(serviceId)) {
                val defaultHrs = svcObj?.hours ?: 1.0
                selectedHours[serviceId] = defaultHrs
                hourTextInputs[serviceId] = formatQuarterHoursLabel(defaultHrs)
            }
            if (!selectedMaterials.containsKey(serviceId)) {
                val defaultMat = svcObj?.materials ?: 0.0
                selectedMaterials[serviceId] = defaultMat
                materialTextInputs[serviceId] = defaultMat.toString()
            }
            if (!selectedAdjustments.containsKey(serviceId)) {
                selectedAdjustments[serviceId] = 0.0
                adjustmentTextInputs[serviceId] = ""
            }
        }
        val updatedSelection = ServiceCatalog.all.mapNotNull { svc ->
            val c = selectedQuantities[svc.id] ?: 0
            if (c > 0) svc to c else null
        }
        if (updatedSelection.isNotEmpty()) {
            val (genEs, genEn) = buildSmartDescriptions(updatedSelection, "", "", notes)
            descEs = genEs
            descEn = genEn
        } else {
            descEs = ""
            descEn = ""
        }
    }

    if (showCatalogSheet) {
        val filtered = remember(searchQuery) {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) ServiceCatalog.all
            else ServiceCatalog.all.filter {
                it.nameEs.lowercase().contains(q) ||
                it.nameEn.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
            }
        }
        val grouped = remember(filtered) { filtered.groupBy { it.category } }

        ModalBottomSheet(onDismissRequest = { showCatalogSheet = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr(lang, "Service Catalog (${selectedQuantities.size})", "Catálogo de servicios (${selectedQuantities.size})"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showCatalogSheet = false }) { Text(tr(lang, "Done", "Listo")) }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(tr(lang, "Search by name or category...", "Buscar por nombre o categoría...")) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    grouped.forEach { (category, itemsInCat) ->
                        item(key = "cat_$category") {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = category,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        items(itemsInCat, key = { it.id }) { service ->
                            val currentCount = selectedQuantities[service.id] ?: 0
                            val isChecked = currentCount > 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        updateServiceQuantityAndRefreshAi(service.id, if (isChecked) 0 else 1)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        updateServiceQuantityAndRefreshAi(service.id, if (checked) 1 else 0)
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (lang == "es") service.nameEs else service.nameEn,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "${if (lang == "es") service.nameEn else service.nameEs} · ${service.hours}h · Mat: ${money.format(service.materials)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isChecked) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        FilledTonalIconButton(
                                            onClick = { updateServiceQuantityAndRefreshAi(service.id, currentCount - 1) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Filled.Remove, contentDescription = "Less", modifier = Modifier.size(16.dp))
                                        }
                                        Text(
                                            text = "$currentCount",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.width(24.dp),
                                            textAlign = TextAlign.Center
                                        )
                                        FilledTonalIconButton(
                                            onClick = { updateServiceQuantityAndRefreshAi(service.id, currentCount + 1) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "More", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val leftColumn: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (editingQuote != null) {
                        tr(lang, "Edit Estimate #${editingQuote.id}", "Editar Cotización #${editingQuote.id}")
                    } else {
                        tr(lang, "New Estimate", "Nueva cotización")
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                if (editingQuote != null) {
                    TextButton(onClick = onCancelEdit) {
                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "Cancel Edit", "Cancelar edición"))
                    }
                } else {
                    TextButton(
                        onClick = {
                            clearNewQuoteDraft(context)
                            client = ""
                            clientPhone = ""
                            clientEmail = ""
                            clientAddress = ""
                            selectedQuantities.clear()
                            selectedHours.clear()
                            hourTextInputs.clear()
                            selectedMaterials.clear()
                            materialTextInputs.clear()
                            selectedAdjustments.clear()
                            adjustmentTextInputs.clear()
                            descEs = ""
                            descEn = ""
                            notes = ""
                            qty = "1"
                            extraMaterials = "0"
                            taxOrPermit = "0"
                            attachedPhotos.clear()
                            Toast.makeText(context, tr(lang, "Draft cleared", "Borrador limpiado"), Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "Clear", "Limpiar"))
                    }
                }
            }
            Box {
                OutlinedButton(onClick = { clientExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (client.isBlank()) tr(lang, "Link Saved Customer", "Vincular cliente guardado") else "${tr(lang, "Client", "Cliente")}: $client")
                }
                DropdownMenu(expanded = clientExpanded, onDismissRequest = { clientExpanded = false }) {
                    clients.forEach { c ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(c.name, fontWeight = FontWeight.SemiBold)
                                    val sub = listOf(c.phone, c.address).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall)
                                }
                            },
                            onClick = {
                                client = c.name
                                clientPhone = c.phone.filter { it.isDigit() }.take(10)
                                clientEmail = c.email
                                clientAddress = c.address
                                clientExpanded = false
                            }
                        )
                    }
                }
            }
            OutlinedTextField(client, { client = it }, label = { Text(tr(lang, "Customer Name", "Nombre del cliente")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = clientPhone,
                    onValueChange = { clientPhone = it.filter { c -> c.isDigit() }.take(10) },
                    label = { Text(tr(lang, "Phone", "Teléfono"), maxLines = 1) },
                    placeholder = { Text("(XXX) XXX-XXXX") },
                    visualTransformation = UsPhoneVisualTransformation(),
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true
                )
                OutlinedTextField(
                    value = clientEmail,
                    onValueChange = { clientEmail = it },
                    label = { Text(tr(lang, "Email", "Correo"), maxLines = 1) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = clientAddress,
                    onValueChange = { clientAddress = it },
                    label = { Text(tr(lang, "Job Address", "Dirección del trabajo")) },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                FilledTonalIconButton(
                    onClick = { openInGoogleMaps(context, clientAddress) },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = "Maps")
                }
            }

            Button(onClick = { showCatalogSheet = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                val totalUnits = selectedWithQty.sumOf { it.second }
                Text(
                    if (selectedWithQty.isEmpty()) tr(lang, "Browse & Add Services (${ServiceCatalog.all.size})", "Buscar y agregar servicios (${ServiceCatalog.all.size})")
                    else tr(lang, "${selectedWithQty.size} service(s) · $totalUnits unit(s)", "${selectedWithQty.size} servicio(s) · $totalUnits unidad(es)")
                )
            }

            OutlinedButton(onClick = { showConduitCalculator = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Cable, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "NEC Conduit & Wire Calculator", "Calculadora Tubería y Cable (NEC)"))
            }

            if (showConduitCalculator) {
                ConduitFillCalculatorDialog(
                    lang = lang,
                    onDismiss = { showConduitCalculator = false },
                    onApplyToQuote = { summaryNote, estCost ->
                        val currentExtra = extraMaterials.toDoubleOrNull() ?: 0.0
                        val updatedExtra = currentExtra + estCost
                        extraMaterials = "%.2f".format(Locale.US, updatedExtra).trimEnd('0').trimEnd('.')
                        notes = if (notes.isBlank()) summaryNote else "$notes · $summaryNote"
                        servicesModifiedDuringEdit = true
                        showConduitCalculator = false
                    }
                )
            }

            if (selectedWithQty.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            tr(lang, "Included Services (${selectedWithQty.sumOf { it.second }})", "Servicios incluidos (${selectedWithQty.sumOf { it.second }})"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        selectedWithQty.forEach { (service, itemQty) ->
                            val unitHrs = selectedHours[service.id] ?: service.hours
                            val hrsText = hourTextInputs[service.id] ?: formatQuarterHoursLabel(unitHrs)
                            val unitMat = selectedMaterials[service.id] ?: service.materials
                            val matText = materialTextInputs[service.id] ?: unitMat.toString()
                            val adjVal = selectedAdjustments[service.id] ?: 0.0
                            val adjText = adjustmentTextInputs[service.id] ?: ""
                            val isExpanded = expandedServiceIds.contains(service.id)

                            val lineBaseCost = ((unitHrs * itemQty * settings.hourlyOperatingCost) + (unitMat * itemQty)) * globalMultiplier
                            val lineFinalPrice = ((if (lineBaseCost > 0 && margin < 1) lineBaseCost / (1 - margin) else 0.0) + adjVal).coerceAtLeast(0.0)
                            val lineUnitPrice = if (itemQty > 0) lineFinalPrice / itemQty else lineFinalPrice

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f).padding(end = 6.dp)) {
                                        Text(
                                            text = if (lang == "es") service.nameEs else service.nameEn,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${formatQuarterHoursLabel(unitHrs * itemQty)}h · ${money.format(lineUnitPrice)}/u · Total: ${money.format(lineFinalPrice)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        FilledTonalIconButton(
                                            onClick = { updateServiceQuantityAndRefreshAi(service.id, itemQty - 1) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Filled.Remove, contentDescription = "Decrease", modifier = Modifier.size(14.dp))
                                        }
                                        Text(
                                            text = "$itemQty",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                        FilledTonalIconButton(
                                            onClick = { updateServiceQuantityAndRefreshAi(service.id, itemQty + 1) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "Increase", modifier = Modifier.size(14.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                if (isExpanded) expandedServiceIds.remove(service.id)
                                                else expandedServiceIds.add(service.id)
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.Tune,
                                                contentDescription = "Tune hours & price",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                expandedServiceIds.remove(service.id)
                                                updateServiceQuantityAndRefreshAi(service.id, 0)
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }

                                if (isExpanded) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(tr(lang, "Hours (0.25h):", "Horas (0.25h):"), style = MaterialTheme.typography.labelMedium)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val nextH = stepQuarterHourValue(unitHrs, -0.25)
                                                    selectedHours[service.id] = nextH
                                                    hourTextInputs[service.id] = formatQuarterHoursLabel(nextH)
                                                    servicesModifiedDuringEdit = true
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.height(34.dp)
                                            ) {
                                                Text("-0.25", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                            }
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                modifier = Modifier.widthIn(min = 64.dp).height(34.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                                    Text(
                                                        text = "${formatQuarterHoursLabel(unitHrs)}h",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val nextH = stepQuarterHourValue(unitHrs, 0.25)
                                                    selectedHours[service.id] = nextH
                                                    hourTextInputs[service.id] = formatQuarterHoursLabel(nextH)
                                                    servicesModifiedDuringEdit = true
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.height(34.dp)
                                            ) {
                                                Text("+0.25", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                            }
                                        }
                                    }

                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = matText,
                                            onValueChange = { raw ->
                                                val filtered = raw.filter { it.isDigit() || it == '.' }.take(7)
                                                materialTextInputs[service.id] = filtered
                                                val parsedMat = filtered.toDoubleOrNull()
                                                if (parsedMat != null && parsedMat >= 0.0) {
                                                    selectedMaterials[service.id] = parsedMat
                                                    servicesModifiedDuringEdit = true
                                                }
                                            },
                                            label = { Text(tr(lang, "Base Mat ($/u)", "Mat. Base ($/u)")) },
                                            modifier = Modifier.weight(1f),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true
                                        )
                                        OutlinedTextField(
                                            value = adjText,
                                            onValueChange = { raw ->
                                                val filtered = raw.filter { it.isDigit() || it == '.' || it == '-' }.take(8)
                                                adjustmentTextInputs[service.id] = filtered
                                                val parsedAdj = filtered.toDoubleOrNull() ?: 0.0
                                                selectedAdjustments[service.id] = parsedAdj
                                                servicesModifiedDuringEdit = true
                                            },
                                            label = { Text(tr(lang, "Price Adj / Disc ($)", "Ajuste / Desc. ($)")) },
                                            placeholder = { Text("-25") },
                                            modifier = Modifier.weight(1f),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }


            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr(lang, "Materials & Parts Assistant", "Asistente de Materiales y Piezas"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = materialSearchQuery,
                            onValueChange = { materialSearchQuery = it },
                            label = { Text(tr(lang, "Check Home Depot Price", "Buscar precio en Home Depot")) },
                            placeholder = { Text("breaker 20A GFCI / mini split disconnect") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        FilledTonalButton(
                            onClick = {
                                val q = materialSearchQuery.ifBlank {
                                    selectedWithQty.firstOrNull()?.first?.let { "${it.nameEn} ${it.nameEs}" } ?: ""
                                }
                                searchHomeDepotMaterial(context, q)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp)
                        ) {
                            Icon(Icons.Filled.Storefront, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Price", "Precio"))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                launchWithCameraPermission {
                                    try {
                                        val (uri, file) = createTempCameraUri(context)
                                        pendingLensFile = file
                                        lensCameraLauncher.launch(uri)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Lens Camera", "Lens Cámara"), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { lensGalleryLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ImageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Lens Gallery", "Lens Galería"), maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    val rightColumn: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tr(lang, "Scope of Work Description", "Descripción General del Trabajo"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                FilledTonalButton(
                    onClick = {
                        val (genEs, genEn) = buildSmartDescriptions(selectedWithQty, descEs, descEn, notes)
                        descEs = genEs
                        descEn = genEn
                        Toast.makeText(context, tr(lang, "Detailed scope generated", "Descripción detallada generada"), Toast.LENGTH_SHORT).show()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr(lang, "AI Scope Writer", "Asistente IA"))
                }
            }

            OutlinedTextField(
                value = if (lang == "es") descEs else descEn,
                onValueChange = { newText ->
                    if (lang == "es") descEs = newText else descEn = newText
                },
                label = {
                    Text(tr(lang, "Work Description (English)", "Descripción del trabajo (Español)"))
                },
                trailingIcon = {
                    IconButton(onClick = {
                        val (genEs, genEn) = buildSmartDescriptions(selectedWithQty, descEs, descEn, notes)
                        descEs = genEs
                        descEn = genEn
                    }) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = "AI Improve", tint = MaterialTheme.colorScheme.primary)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4
            )

            OutlinedTextField(notes, { notes = it }, label = { Text(tr(lang, "Job Notes / Observations", "Observaciones")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(lang, "Job Photos (${attachedPhotos.size}/6)", "Fotos del trabajo (${attachedPhotos.size}/6)"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (attachedPhotos.size < 6) {
                                        launchWithCameraPermission {
                                            try {
                                                val (uri, file) = createTempCameraUri(context)
                                                pendingCameraFile = file
                                                cameraLauncher.launch(uri)
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "Camera", "Cámara"))
                            }
                            OutlinedButton(
                                onClick = {
                                    if (attachedPhotos.size < 6) galleryPicker.launch("image/*")
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "Gallery", "Galería"))
                            }
                        }
                    }
                    if (attachedPhotos.isNotEmpty()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            attachedPhotos.forEach { path ->
                                val bmp = remember(path) { BitmapFactory.decodeFile(path)?.asImageBitmap() }
                                Box(Modifier.size(72.dp)) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = "Photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                        )
                                    }
                                    IconButton(
                                        onClick = { attachedPhotos.remove(path) },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(22.dp)
                                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(11.dp))
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { showPricingExtrasSection = !showPricingExtrasSection },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                tr(lang, "Multiplier, Extra Materials & Price", "Multiplicador, Material Extra y Precio"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            val activeSummary = buildList {
                                if (globalMultiplier != 1.0) add("x$qty")
                                if (additionalMaterials > 0.0) add("${tr(lang, "Extra Mat", "Mat. extra")}: ${money.format(additionalMaterials)}")
                                if (taxOrPermitAmount > 0.0) add("${tr(lang, "Tax/Permits", "Imp./Permisos")}: ${money.format(taxOrPermitAmount)}")
                                if (editingQuote != null) add(tr(lang, "Custom price ready", "Precio editable listo"))
                            }.joinToString(" · ")
                            if (activeSummary.isNotBlank()) {
                                Text(
                                    text = activeSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showPricingExtrasSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "Expand pricing options"
                        )
                    }

                    if (showPricingExtrasSection) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = qty,
                                onValueChange = {
                                    qty = it
                                    servicesModifiedDuringEdit = true
                                },
                                label = { Text(tr(lang, "Multiplier", "Multiplicador")) },
                                modifier = Modifier.weight(1f),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = extraMaterials,
                                onValueChange = {
                                    extraMaterials = it
                                    servicesModifiedDuringEdit = true
                                },
                                label = { Text(tr(lang, "Extra Materials $", "Material extra $")) },
                                modifier = Modifier.weight(1f),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true
                            )
                        }

                        OutlinedTextField(
                            value = taxOrPermit,
                            onValueChange = {
                                taxOrPermit = it
                                servicesModifiedDuringEdit = true
                            },
                            label = { Text(tr(lang, "Tax / Permits ($)", "Impuestos / Permisos ($)")) },
                            placeholder = { Text("0.00") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )

                        if (editingQuote != null) {
                            OutlinedTextField(
                                value = customTotalOverride,
                                onValueChange = {
                                    customTotalOverride = it.filter { c -> c.isDigit() || c == '.' }
                                    servicesModifiedDuringEdit = false
                                },
                                label = { Text(tr(lang, "Final Price Override ($)", "Precio final editable ($)")) },
                                trailingIcon = {
                                    TextButton(onClick = {
                                        servicesModifiedDuringEdit = true
                                        customTotalOverride = "%.2f".format(Locale.US, calculatedTotal)
                                    }) {
                                        Text(tr(lang, "Recalc", "Recalcular"))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true
                            )
                        }
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr(lang, "Estimate Summary", "Resumen de cotización"), style = MaterialTheme.typography.titleMedium)
                    Text("${tr(lang, "Estimated Hours", "Horas estimadas")}: ${"%.2f".format(Locale.US, laborHours * globalMultiplier)}")
                    Text("${tr(lang, "Base + Extra Materials", "Materiales base + adicionales")}: ${money.format(materials * globalMultiplier)}")
                    if (additionalMaterials > 0.0) {
                        Text(
                            text = "${tr(lang, "Extra Materials (Itemized on Invoice/PDF)", "Material Extra (Desglosado en Factura/PDF)")}: ${money.format(additionalMaterials * globalMultiplier)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (taxOrPermitAmount > 0.0) {
                        Text(
                            text = "${tr(lang, "Tax / Permits", "Impuestos / Permisos")}: ${money.format(taxOrPermitAmount)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text("TOTAL", style = MaterialTheme.typography.labelLarge)
                    Text(money.format(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(
                        tr(lang, "Internal calculation: labor costs & margin are hidden from client PDF.", "Cálculo interno: no se incluyen costos ni margen en el PDF del cliente."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            var saveClientToDirectory by remember(editingQuote) { mutableStateOf(editingQuote == null) }
            if (editingQuote == null && client.isNotBlank()) {
                val alreadySaved = clients.any { it.name.equals(client.trim(), ignoreCase = true) }
                if (!alreadySaved) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = saveClientToDirectory,
                            onCheckedChange = { saveClientToDirectory = it },
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            tr(lang, "Save customer to Clients directory", "Guardar cliente en directorio de Clientes"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
            val canSave = client.isNotBlank() &&
                (selectedWithQty.isNotEmpty() || editingQuote != null) &&
                globalMultiplier > 0

            Button(
                onClick = {
                    if (canSave) {
                        val names = if (selectedWithQty.isNotEmpty()) {
                            selectedWithQty.joinToString(" / ") { (svc, count) ->
                                val prefix = if (count > 1) "(x$count) " else ""
                                "$prefix${svc.nameEn} | $prefix${svc.nameEs}"
                            }
                        } else {
                            editingQuote?.serviceName.orEmpty()
                        }
                        val (autoEs, autoEn) = buildSmartDescriptions(selectedWithQty, descEs, descEn, notes)
                        val finalEs = descEs.ifBlank { autoEs.ifBlank { serviceNamesEs } }
                        val finalEn = descEn.ifBlank { autoEn.ifBlank { serviceNamesEn } }
                        val cleanNotes = stripFinancialTags(notes)
                        val obsParts = mutableListOf<String>()
                        if (cleanNotes.isNotBlank()) obsParts.add(cleanNotes)
                        if (additionalMaterials > 0.0) {
                            obsParts.add("[Extra Materials: ${money.format(additionalMaterials * globalMultiplier)}]")
                        }
                        if (taxOrPermitAmount > 0.0) {
                            obsParts.add("[Tax/Permits: ${money.format(taxOrPermitAmount)}]")
                        }
                        if (selectedWithQty.isNotEmpty()) {
                            val lineSerialized = selectedWithQty.joinToString("|") { (svc, count) ->
                                val uHrs = selectedHours[svc.id] ?: svc.hours
                                val uMat = selectedMaterials[svc.id] ?: svc.materials
                                val uAdj = selectedAdjustments[svc.id] ?: 0.0
                                val bCost = ((uHrs * count * settings.hourlyOperatingCost) + (uMat * count)) * globalMultiplier
                                val fLine = ((if (bCost > 0 && margin < 1) bCost / (1 - margin) else 0.0) + uAdj).coerceAtLeast(0.0)
                                "${svc.id}=$count:${"%.4f".format(Locale.US, uHrs)}:${"%.2f".format(Locale.US, uMat)}:${"%.2f".format(Locale.US, uAdj)}:${"%.2f".format(Locale.US, fLine)}"
                            }
                            obsParts.add("[LineItems: $lineSerialized]")
                        }
                        val savedObservations = obsParts.joinToString(" · ")

                        val quoteToSave = if (editingQuote != null) {
                            editingQuote.copy(
                                clientName = client.trim(),
                                clientPhone = formatUsPhoneInput(clientPhone),
                                clientEmail = clientEmail.trim(),
                                clientAddress = clientAddress.trim(),
                                serviceName = names,
                                descriptionEs = finalEs,
                                descriptionEn = finalEn,
                                observations = savedObservations,
                                quantity = globalMultiplier,
                                total = total,
                                photoUris = attachedPhotos.joinToString("|")
                            )
                        } else {
                            QuoteEntity(
                                clientName = client.trim(),
                                clientPhone = formatUsPhoneInput(clientPhone),
                                clientEmail = clientEmail.trim(),
                                clientAddress = clientAddress.trim(),
                                serviceName = names,
                                descriptionEs = finalEs,
                                descriptionEn = finalEn,
                                observations = savedObservations,
                                quantity = globalMultiplier,
                                total = total,
                                status = "Pendiente",
                                photoUris = attachedPhotos.joinToString("|")
                            )
                        }
                        if (editingQuote == null) {
                            clearNewQuoteDraft(context)
                        }
                        onSave(quoteToSave)
                    }
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (editingQuote != null) tr(lang, "Update Estimate", "Actualizar cotización")
                    else tr(lang, "Save Estimate", "Guardar cotización")
                )
            }
        }
    }

    if (isTablet) {
        Row(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(Modifier.weight(1f)) { leftColumn() }
            VerticalDivider()
            Box(Modifier.weight(1f)) { rightColumn() }
        }
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            leftColumn()
            rightColumn()
        }
    }
}
