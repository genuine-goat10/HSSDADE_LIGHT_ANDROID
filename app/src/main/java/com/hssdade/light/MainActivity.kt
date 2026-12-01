package com.hssdade.light

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hssdade.light.ai.SmartScopeAssistant
import com.hssdade.light.data.ServiceCatalog
import com.hssdade.light.data.ServiceItem
import com.hssdade.light.pdf.WorkOrderData
import com.hssdade.light.pdf.WorkOrderMaterialLine
import com.hssdade.light.pdf.WorkOrderPdf
import com.hssdade.light.pdf.WorkOrderTechLine
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// ==================== DATA MODELS ====================

data class AppSettings(
    val companyName: String = "CITY LIGHTS ELECTRIC",
    val licenseNumber: String = "EC13007060",
    val phone: String = "305-496-3198",
    val address: String = "16136 SW 66 Terr., Miami, FL 33193",
    val defaultHourlyRate: Double = 95.0,
    val defaultHelperRate: Double = 40.0,
    val defaultMaterialMarkupPct: Double = 25.0,
    val taxRatePct: Double = 7.0,
    val paymentTerms: String = "TERMS: NET 20 DAYS",
    val logoUri: String? = null,
    val reminderMinutesBefore: Int = 10,
    val remindersEnabled: Boolean = true,
    val isProPlan: Boolean = true
)

data class AppointmentItem(
    val id: String,
    val title: String,
    val clientName: String,
    val address: String,
    val date: LocalDate,
    val time: LocalTime,
    val notes: String = ""
)

data class QuoteLineEntry(
    val service: ServiceItem,
    val quantity: Int = 1,
    val customHours: Double,
    val customMaterials: Double,
    val customDescriptionEs: String = "",
    val customDescriptionEn: String = ""
) {
    val lineSubtotal: Double
        get() = (customHours * ratePerHourForLine + customMaterials) * quantity

    val ratePerHourForLine: Double
        get() = customMaterials // Used when overridden per line; default calculated via helper
}

data class SavedQuoteRecord(
    val id: String,
    val clientName: String,
    val address: String,
    val dateLabel: String,
    val status: String, // "Pendiente", "Aprobada", "Completada"
    val totalAmount: Double,
    val scopeSummary: String
)

// ==================== REMINDER RECEIVER & SCHEDULER ====================

class AppointmentReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Cita programada hoy"
        val client = intent.getStringExtra(EXTRA_CLIENT) ?: ""
        val address = intent.getStringExtra(EXTRA_ADDRESS) ?: ""
        val mins = intent.getIntExtra(EXTRA_MINUTES, 10)

        AppointmentReminderHelper.ensureChannel(context)

        val bodyText = buildString {
            append("En $mins min: $title")
            if (client.isNotBlank()) append(" • $client")
            if (address.isNotBlank()) append(" (${address})")
        }

        val notif = NotificationCompat.Builder(context, AppointmentReminderHelper.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Recordatorio de cita — ApexBid")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(title.hashCode(), notif)
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CLIENT = "extra_client"
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_MINUTES = "extra_minutes"
    }
}

object AppointmentReminderHelper {
    const val CHANNEL_ID = "apexbid_appointment_reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Recordatorios de citas",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Avisos de citas del día con antelación configurada (10 minutos)"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun scheduleTodayReminders(
        context: Context,
        appointments: List<AppointmentItem>,
        minutesBefore: Int = 10,
        enabled: Boolean = true
    ) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val today = LocalDate.now()
        val nowMillis = System.currentTimeMillis()

        appointments.filter { it.date == today }.forEach { appt ->
            val apptDateTime = LocalDateTime.of(appt.date, appt.time)
            val triggerDateTime = apptDateTime.minusMinutes(minutesBefore.toLong())
            val triggerMillis = triggerDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

            val intent = Intent(context, AppointmentReminderReceiver::class.java).apply {
                putExtra(AppointmentReminderReceiver.EXTRA_TITLE, appt.title)
                putExtra(AppointmentReminderReceiver.EXTRA_CLIENT, appt.clientName)
                putExtra(AppointmentReminderReceiver.EXTRA_ADDRESS, appt.address)
                putExtra(AppointmentReminderReceiver.EXTRA_MINUTES, minutesBefore)
            }
            val reqCode = appt.id.hashCode()
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (!enabled || triggerMillis <= nowMillis) {
                alarmManager.cancel(pendingIntent)
            } else {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                    } else {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                    }
                } catch (_: SecurityException) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                }
            }
        }
    }
}

// ==================== MAIN ACTIVITY ====================

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppointmentReminderHelper.ensureChannel(this)

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = androidx.compose.ui.graphics.Color(0xFF0D47A1),
                    secondary = androidx.compose.ui.graphics.Color(0xFF1565C0),
                    background = androidx.compose.ui.graphics.Color(0xFFF5F7FA),
                    surface = androidx.compose.ui.graphics.Color.White
                )
            ) {
                ApexBidApp()
            }
        }
    }
}

fun isHourlyLaborService(item: ServiceItem): Boolean {
    return item.id == 241 ||
        item.nameEs.equals("Labor por hora", ignoreCase = true) ||
        item.nameEn.equals("Hourly Labor", ignoreCase = true)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApexBidApp() {
    val context = LocalContext.current
    val currency = remember { NumberFormat.getCurrencyInstance(Locale.US) }

    // Request POST_NOTIFICATIONS on Android 13+
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Cotizar, 1: Citas/Clientes, 2: Historial, 3: Herramientas, 4: Ajuste
    var settings by remember { mutableStateOf(AppSettings()) }

    // Appointments state (includes today's sample appointment so 10-min reminder works immediately)
    val nowPlus12Min = remember { LocalTime.now().plusMinutes(12).withSecond(0).withNano(0) }
    var appointments by remember {
        mutableStateOf(
            listOf(
                AppointmentItem(
                    id = "APT-1",
                    title = "Revisión de panel y circuito dedicado",
                    clientName = "Adriano P. Granite",
                    address = "2479 NW 77 Terrace, Miami, FL 33147",
                    date = LocalDate.now(),
                    time = nowPlus12Min,
                    notes = "Llegar 10 min antes para acceso a cuarto eléctrico"
                )
            )
        )
    }

    LaunchedEffect(appointments, settings.reminderMinutesBefore, settings.remindersEnabled) {
        AppointmentReminderHelper.scheduleTodayReminders(
            context = context,
            appointments = appointments,
            minutesBefore = settings.reminderMinutesBefore,
            enabled = settings.remindersEnabled
        )
    }

    // Quote builder state
    var clientName by remember { mutableStateOf("") }
    var jobAddress by remember { mutableStateOf("") }
    var clientPhone by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Todos") }
    var searchQuery by remember { mutableStateOf("") }
    var rawNotesEs by remember { mutableStateOf("") }
    var rawNotesEn by remember { mutableStateOf("") }
    var assistedScopeEs by remember { mutableStateOf("") }
    var assistedScopeEn by remember { mutableStateOf("") }

    var quoteLines by remember {
        mutableStateOf<List<QuoteLineEntry>>(emptyList())
    }

    // Sync "Labor por hora" default hourly rate whenever settings.defaultHourlyRate changes
    LaunchedEffect(settings.defaultHourlyRate) {
        quoteLines = quoteLines.map { entry ->
            if (isHourlyLaborService(entry.service)) {
                entry.copy(customMaterials = settings.defaultHourlyRate)
            } else {
                entry
            }
        }
    }

    var savedQuotes by remember {
        mutableStateOf(
            listOf(
                SavedQuoteRecord(
                    id = "Q-1001",
                    clientName = "Adriano P. Granite",
                    address = "2479 NW 77 Terrace, 33147",
                    dateLabel = LocalDate.now().toString(),
                    status = "Pendiente",
                    totalAmount = 1697.0,
                    scopeSummary = "Reorganización de panel, circuitos y reubicación de compresor."
                )
            )
        )
    }

    var lastGeneratedPdfPath by remember { mutableStateOf<String?>(null) }

    val categories = remember {
        listOf("Todos") + ServiceCatalog.all.map { it.category }.distinct()
    }

    val filteredCatalog = remember(selectedCategory, searchQuery) {
        ServiceCatalog.all.filter { item ->
            val matchesCat = selectedCategory == "Todos" || item.category == selectedCategory
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                item.nameEs.lowercase().contains(q) ||
                item.nameEn.lowercase().contains(q) ||
                item.category.lowercase().contains(q)
            matchesCat && matchesQuery
        }
    }

    fun addServiceToQuote(item: ServiceItem) {
        val existingIdx = quoteLines.indexOfFirst { it.service.id == item.id }
        if (existingIdx >= 0) {
            val cur = quoteLines[existingIdx]
            quoteLines = quoteLines.toMutableList().apply {
                this[existingIdx] = cur.copy(quantity = cur.quantity + 1)
            }
        } else {
            val isLaborHour = isHourlyLaborService(item)
            val initialRateOrMat = if (isLaborHour) settings.defaultHourlyRate else item.materials
            val (descEs, descEn) = SmartScopeAssistant.buildDetailedLineItemDescription(item, 1)
            quoteLines = quoteLines + QuoteLineEntry(
                service = item,
                quantity = 1,
                customHours = item.hours,
                customMaterials = initialRateOrMat,
                customDescriptionEs = descEs,
                customDescriptionEn = descEn
            )
        }
    }

    fun lineTotal(entry: QuoteLineEntry): Double {
        return if (isHourlyLaborService(entry.service)) {
            // For "Labor por hora": customHours = hours, customMaterials = hourly rate from Settings (or edited)
            (entry.customHours * entry.customMaterials) * entry.quantity
        } else {
            val laborCost = entry.customHours * settings.defaultHourlyRate
            val matCost = entry.customMaterials * (1.0 + settings.defaultMaterialMarkupPct / 100.0)
            (laborCost + matCost) * entry.quantity
        }
    }

    val subtotalQuote = remember(quoteLines, settings) {
        quoteLines.sumOf { lineTotal(it) }
    }
    val taxQuote = subtotalQuote * (settings.taxRatePct / 100.0)
    val totalQuote = subtotalQuote + taxQuote

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("ApexBid • ${settings.companyName}", fontWeight = FontWeight.Bold)
                        Text(
                            "Catálogo: ${ServiceCatalog.all.size} servicios • Tarifa hora: ${currency.format(settings.defaultHourlyRate)}/h",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Build, contentDescription = null) },
                    label = { Text("Cotizar") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                    label = { Text("Citas") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.List, contentDescription = null) },
                    label = { Text("Historial") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Description, contentDescription = null) },
                    label = { Text("Herramientas") }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Ajuste") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> QuoteTabContent(
                    clientName = clientName,
                    onClientNameChange = { clientName = it },
                    jobAddress = jobAddress,
                    onJobAddressChange = { jobAddress = it },
                    clientPhone = clientPhone,
                    onClientPhoneChange = { clientPhone = it },
                    categories = categories,
                    selectedCategory = selectedCategory,
                    onSelectCategory = { selectedCategory = it },
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    filteredCatalog = filteredCatalog,
                    onAddService = { addServiceToQuote(it) },
                    quoteLines = quoteLines,
                    onUpdateLine = { idx, updated ->
                        quoteLines = quoteLines.toMutableList().apply { this[idx] = updated }
                    },
                    onRemoveLine = { idx ->
                        quoteLines = quoteLines.toMutableList().apply { removeAt(idx) }
                    },
                    rawNotesEs = rawNotesEs,
                    onRawNotesEsChange = { rawNotesEs = it },
                    rawNotesEn = rawNotesEn,
                    onRawNotesEnChange = { rawNotesEn = it },
                    assistedScopeEs = assistedScopeEs,
                    assistedScopeEn = assistedScopeEn,
                    onEnhanceScope = {
                        val pairs = quoteLines.map { it.service to it.quantity }
                        val (es, en) = SmartScopeAssistant.enhanceScopeOfWork(pairs, rawNotesEs, rawNotesEn)
                        assistedScopeEs = es
                        assistedScopeEn = en
                    },
                    subtotal = subtotalQuote,
                    tax = taxQuote,
                    total = totalQuote,
                    currency = currency,
                    settings = settings,
                    onSaveQuote = {
                        val newRec = SavedQuoteRecord(
                            id = "Q-${1000 + savedQuotes.size + 1}",
                            clientName = clientName.ifBlank { "Cliente sin nombre" },
                            address = jobAddress.ifBlank { "Dirección por confirmar" },
                            dateLabel = LocalDate.now().toString(),
                            status = "Pendiente",
                            totalAmount = totalQuote,
                            scopeSummary = assistedScopeEs.ifBlank {
                                quoteLines.joinToString("; ") { "${it.service.nameEs} (x${it.quantity})" }
                            }
                        )
                        savedQuotes = listOf(newRec) + savedQuotes
                        selectedTab = 2
                    }
                )

                1 -> AppointmentsTabContent(
                    appointments = appointments,
                    reminderMinutes = settings.reminderMinutesBefore,
                    remindersEnabled = settings.remindersEnabled,
                    onAddAppointment = { title, cli, addr, time, notes ->
                        val item = AppointmentItem(
                            id = "APT-${System.currentTimeMillis()}",
                            title = title,
                            clientName = cli,
                            address = addr,
                            date = LocalDate.now(),
                            time = time,
                            notes = notes
                        )
                        appointments = appointments + item
                        AppointmentReminderHelper.scheduleTodayReminders(
                            context, appointments, settings.reminderMinutesBefore, settings.remindersEnabled
                        )
                    },
                    onDeleteAppointment = { id ->
                        appointments = appointments.filterNot { it.id == id }
                    }
                )

                2 -> HistoryTabContent(
                    quotes = savedQuotes,
                    currency = currency,
                    onDeleteQuote = { id ->
                        savedQuotes = savedQuotes.filterNot { it.id == id }
                    },
                    onToggleStatus = { id ->
                        savedQuotes = savedQuotes.map { q ->
                            if (q.id == id) {
                                val next = when (q.status) {
                                    "Pendiente" -> "Aprobada"
                                    "Aprobada" -> "Completada"
                                    else -> "Pendiente"
                                }
                                q.copy(status = next)
                            } else q
                        }
                    }
                )

                3 -> ToolsWorkOrderTabContent(
                    settings = settings,
                    currency = currency,
                    defaultClientName = clientName,
                    defaultJobAddress = jobAddress,
                    defaultPhone = clientPhone,
                    initialDescriptionSeed = assistedScopeEs.ifBlank { rawNotesEs },
                    lastGeneratedPdfPath = lastGeneratedPdfPath,
                    onPdfGenerated = { path -> lastGeneratedPdfPath = path }
                )

                4 -> SettingsTabContent(
                    settings = settings,
                    onSettingsChange = { updated -> settings = updated },
                    currency = currency
                )
            }
        }
    }
}

// ==================== TAB 0: COTIZAR ====================

@Composable
fun QuoteTabContent(
    clientName: String,
    onClientNameChange: (String) -> Unit,
    jobAddress: String,
    onJobAddressChange: (String) -> Unit,
    clientPhone: String,
    onClientPhoneChange: (String) -> Unit,
    categories: List<String>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    filteredCatalog: List<ServiceItem>,
    onAddService: (ServiceItem) -> Unit,
    quoteLines: List<QuoteLineEntry>,
    onUpdateLine: (Int, QuoteLineEntry) -> Unit,
    onRemoveLine: (Int) -> Unit,
    rawNotesEs: String,
    onRawNotesEsChange: (String) -> Unit,
    rawNotesEn: String,
    onRawNotesEnChange: (String) -> Unit,
    assistedScopeEs: String,
    assistedScopeEn: String,
    onEnhanceScope: () -> Unit,
    subtotal: Double,
    tax: Double,
    total: Double,
    currency: NumberFormat,
    settings: AppSettings,
    onSaveQuote: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Datos del Cliente y Proyecto", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = clientName,
                        onValueChange = onClientNameChange,
                        label = { Text("Cliente") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = jobAddress,
                        onValueChange = onJobAddressChange,
                        label = { Text("Dirección del trabajo") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = clientPhone,
                        onValueChange = onClientPhoneChange,
                        label = { Text("Teléfono") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Catálogo de Servicios (${filteredCatalog.size} mostrados)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        label = { Text("Buscar servicio (ej. Labor por hora, Luz de pared, GFCI, Panel...)") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { onSelectCategory(cat) },
                                label = { Text(cat, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }

        items(filteredCatalog.take(30), key = { it.id }) { item ->
            val isLaborHour = isHourlyLaborService(item)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAddService(item) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.nameEs, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (isLaborHour) {
                                "Tarifa por defecto en Ajuste: ${currency.format(settings.defaultHourlyRate)}/h • Editable"
                            } else {
                                "${item.category} • ${item.hours}h base • Mat. base ${currency.format(item.materials)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = { onAddService(item) }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Agregar")
                    }
                }
            }
        }

        if (quoteLines.isNotEmpty()) {
            item {
                Text("Servicios en la Cotización (Modificación Completa)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            }
            items(quoteLines.size) { idx ->
                val line = quoteLines[idx]
                val isLaborHour = isHourlyLaborService(line.service)
                val computedLineTotal = if (isLaborHour) {
                    (line.customHours * line.customMaterials) * line.quantity
                } else {
                    val laborCost = line.customHours * settings.defaultHourlyRate
                    val matCost = line.customMaterials * (1.0 + settings.defaultMaterialMarkupPct / 100.0)
                    (laborCost + matCost) * line.quantity
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(line.service.nameEs, fontWeight = FontWeight.Bold)
                                Text(
                                    if (isLaborHour) "Usa tarifa de Ajuste (${currency.format(settings.defaultHourlyRate)}/h) o ajústala aquí"
                                    else "Subtotal línea: ${currency.format(computedLineTotal)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(currency.format(computedLineTotal), fontWeight = FontWeight.Bold)
                            IconButton(onClick = { onRemoveLine(idx) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Quitar")
                            }
                        }

                        // Quantity & fine hour step controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Cant.:", style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(
                                    onClick = {
                                        if (line.quantity > 1) onUpdateLine(idx, line.copy(quantity = line.quantity - 1))
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("-") }
                                Text("${line.quantity}", fontWeight = FontWeight.Bold)
                                OutlinedButton(
                                    onClick = { onUpdateLine(idx, line.copy(quantity = line.quantity + 1)) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("+") }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Horas:", style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(
                                    onClick = {
                                        val nextH = (line.customHours - 0.25).coerceAtLeast(0.25)
                                        onUpdateLine(idx, line.copy(customHours = nextH))
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("-0.25") }
                                Text("${line.customHours}h", fontWeight = FontWeight.Bold)
                                OutlinedButton(
                                    onClick = {
                                        onUpdateLine(idx, line.copy(customHours = line.customHours + 0.25))
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("+0.25") }
                            }
                        }

                        // Editable hours & rate/materials
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = line.customHours.toString(),
                                onValueChange = { txt ->
                                    txt.toDoubleOrNull()?.let { v ->
                                        onUpdateLine(idx, line.copy(customHours = v.coerceAtLeast(0.0)))
                                    }
                                },
                                label = { Text("Horas") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = line.customMaterials.toString(),
                                onValueChange = { txt ->
                                    txt.toDoubleOrNull()?.let { v ->
                                        onUpdateLine(idx, line.copy(customMaterials = v.coerceAtLeast(0.0)))
                                    }
                                },
                                label = {
                                    Text(if (isLaborHour) "Tarifa $/h (Ajuste)" else "Materiales $")
                                },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                        }

                        if (isLaborHour) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateLine(
                                        idx,
                                        line.copy(customMaterials = settings.defaultHourlyRate)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Restablecer tarifa de Ajuste (${currency.format(settings.defaultHourlyRate)}/h)")
                            }
                        }

                        // Per-service detailed description & AI enrichment
                        OutlinedTextField(
                            value = line.customDescriptionEs,
                            onValueChange = { desc -> onUpdateLine(idx, line.copy(customDescriptionEs = desc)) },
                            label = { Text("Descripción detallada del servicio (ES)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = {
                                val (es, en) = SmartScopeAssistant.buildDetailedLineItemDescription(
                                    line.service,
                                    line.quantity,
                                    line.customDescriptionEs
                                )
                                onUpdateLine(idx, line.copy(customDescriptionEs = es, customDescriptionEn = en))
                            }) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Expandir detalle técnico")
                            }
                        }
                    }
                }
            }
        }

        // Assisted Scope of Work Section
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Descripción Asistida del Alcance (IA)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = rawNotesEs,
                        onValueChange = onRawNotesEsChange,
                        label = { Text("Notas rápidas de campo o alcance (ES)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rawNotesEn,
                        onValueChange = onRawNotesEnChange,
                        label = { Text("Field notes / scope (EN - opcional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = onEnhanceScope,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Generar / Mejorar Alcance Detallado")
                    }
                    if (assistedScopeEs.isNotBlank()) {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = assistedScopeEs,
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // Totals & Save
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal:")
                        Text(currency.format(subtotal), fontWeight = FontWeight.SemiBold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Impuesto (${settings.taxRatePct}%):")
                        Text(currency.format(tax))
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Estimado:", fontWeight = FontWeight.Bold)
                        Text(currency.format(total), fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onSaveQuote,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Text("Guardar Cotización en Historial")
                    }
                }
            }
        }
    }
}

// ==================== TAB 1: CITAS (10 MIN REMINDER) ====================

@Composable
fun AppointmentsTabContent(
    appointments: List<AppointmentItem>,
    reminderMinutes: Int,
    remindersEnabled: Boolean,
    onAddAppointment: (String, String, String, LocalTime, String) -> Unit,
    onDeleteAppointment: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var client by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var hourText by remember { mutableStateOf("09") }
    var minuteText by remember { mutableStateOf("30") }
    var notes by remember { mutableStateOf("") }

    val timeFmt = remember { DateTimeFormatter.ofPattern("hh:mm a") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recordatorio de Citas del Día", fontWeight = FontWeight.Bold)
                    Text(
                        text = if (remindersEnabled) {
                            "Notificación activa con $reminderMinutes minutos de antelación para citas de hoy."
                        } else {
                            "Notificaciones desactivadas en Ajuste."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Motivo / Servicio de la cita") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = client,
                        onValueChange = { client = it },
                        label = { Text("Cliente") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Dirección") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = hourText,
                            onValueChange = { hourText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text("Hora (0-23)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = minuteText,
                            onValueChange = { minuteText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text("Min (0-59)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notas") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            val h = (hourText.toIntOrNull() ?: 9).coerceIn(0, 23)
                            val m = (minuteText.toIntOrNull() ?: 0).coerceIn(0, 59)
                            if (title.isNotBlank()) {
                                onAddAppointment(title.trim(), client.trim(), address.trim(), LocalTime.of(h, m), notes.trim())
                                title = ""
                                client = ""
                                address = ""
                                notes = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Agendar Cita y Programar Aviso ($reminderMinutes min antes)")
                    }
                }
            }
        }

        items(appointments, key = { it.id }) { appt ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${appt.time.format(timeFmt)} • ${appt.title}", fontWeight = FontWeight.Bold)
                        if (appt.clientName.isNotBlank()) Text("Cliente: ${appt.clientName}", style = MaterialTheme.typography.bodySmall)
                        if (appt.address.isNotBlank()) Text("Dirección: ${appt.address}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Aviso: ${appt.time.minusMinutes(reminderMinutes.toLong()).format(timeFmt)} ($reminderMinutes min antes)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { onDeleteAppointment(appt.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Eliminar")
                    }
                }
            }
        }
    }
}

// ==================== TAB 2: HISTORIAL ====================

@Composable
fun HistoryTabContent(
    quotes: List<SavedQuoteRecord>,
    currency: NumberFormat,
    onDeleteQuote: (String) -> Unit,
    onToggleStatus: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(quotes, key = { it.id }) { q ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${q.id} • ${q.clientName}", fontWeight = FontWeight.Bold)
                        Text(currency.format(q.totalAmount), fontWeight = FontWeight.Bold)
                    }
                    Text("${q.address} • ${q.dateLabel}", style = MaterialTheme.typography.bodySmall)
                    if (q.scopeSummary.isNotBlank()) {
                        Text(q.scopeSummary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FilterChip(
                            selected = q.status == "Aprobada",
                            onClick = { onToggleStatus(q.id) },
                            label = { Text("Estado: ${q.status}") }
                        )
                        IconButton(onClick = { onDeleteQuote(q.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Borrar")
                        }
                    }
                }
            }
        }
    }
}

// ==================== TAB 3: HERRAMIENTAS (WORK ORDER / T&M PDF) ====================

@Composable
fun ToolsWorkOrderTabContent(
    settings: AppSettings,
    currency: NumberFormat,
    defaultClientName: String,
    defaultJobAddress: String,
    defaultPhone: String,
    initialDescriptionSeed: String,
    lastGeneratedPdfPath: String?,
    onPdfGenerated: (String) -> Unit
) {
    val context = LocalContext.current

    var docType by remember { mutableStateOf("INVOICE") }
    var projectCategory by remember { mutableStateOf("COMMERCIAL") }
    var dateStr by remember {
        mutableStateOf(LocalDate.now().format(DateTimeFormatter.ofPattern("MM/dd/yyyy")))
    }
    var clientName by remember(defaultClientName) { mutableStateOf(defaultClientName.ifBlank { "Adriano P. Granite" }) }
    var jobAddress by remember(defaultJobAddress) { mutableStateOf(defaultJobAddress.ifBlank { "2479 NW 77 Terrace, 33147" }) }
    var billingAddress by remember { mutableStateOf("33147") }
    var phone by remember(defaultPhone) { mutableStateOf(defaultPhone.ifBlank { "786-663-8482" }) }

    var rawFieldDesc by remember(initialDescriptionSeed) {
        mutableStateOf(
            initialDescriptionSeed.ifBlank {
                "Reorganize electrical panel and remove unused circuits; identify existing circuit and add new circuit for work area and water pump; add circuit for heavy duty machine; relocation of AC compressor and disconnect."
            }
        )
    }
    var assistedDescLines by remember {
        mutableStateOf(
            listOf(
                "- Reorganize electrical panel and remove unused circuits.",
                "- Identify existing circuit and add new circuit for work area and water pump.",
                "- Add circuit for heavy duty machine; install connectors and EMT raceways.",
                "- Relocation of AC compressor and corresponding disconnect."
            )
        )
    }

    var techLines by remember {
        mutableStateOf(
            listOf(
                WorkOrderTechLine("Harol", 10.0, 60.0),
                WorkOrderTechLine("Julio", 10.0, settings.defaultHelperRate)
            )
        )
    }
    var newTechName by remember { mutableStateOf("") }
    var newTechHrs by remember { mutableStateOf("2.0") }
    var newTechRate by remember { mutableStateOf(settings.defaultHourlyRate.toString()) }

    var materialLines by remember {
        mutableStateOf(
            listOf(
                WorkOrderMaterialLine("100", "Pipe 1/2 EMT", 120.0),
                WorkOrderMaterialLine("4", "Box 1900", 36.0),
                WorkOrderMaterialLine("10", "Recep. TR 20A", 85.0),
                WorkOrderMaterialLine("1", "Disconnect 60A", 145.0),
                WorkOrderMaterialLine("100'", "Wire #12 THHN", 211.0)
            )
        )
    }
    var newMatQty by remember { mutableStateOf("1") }
    var newMatDesc by remember { mutableStateOf("") }
    var newMatCost by remember { mutableStateOf("0.0") }

    var taxText by remember { mutableStateOf("0.0") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    // Signature pad state
    var paths by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var currentPath by remember { mutableStateOf<List<Offset>>(emptyList()) }

    val totalLabor = techLines.sumOf { it.amount }
    val totalMaterials = materialLines.sumOf { it.cost }
    val taxAmount = taxText.toDoubleOrNull() ?: 0.0
    val grandTotal = totalLabor + totalMaterials + taxAmount

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Orden de Trabajo / Hoja de Tiempo y Materiales", fontWeight = FontWeight.Bold)
                    Text(
                        "Documento específico por proyecto con descripción asistida, técnicos, materiales, términos y firma.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("INVOICE", "PROPOSAL", "CONTRACT", "CHANGE ORDER").forEach { t ->
                            FilterChip(
                                selected = docType == t,
                                onClick = { docType = t },
                                label = { Text(t) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("RESIDENTIAL", "COMMERCIAL").forEach { cat ->
                            FilterChip(
                                selected = projectCategory == cat,
                                onClick = { projectCategory = cat },
                                label = { Text(cat) }
                            )
                        }
                    }

                    OutlinedTextField(value = dateStr, onValueChange = { dateStr = it }, label = { Text("Fecha") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = clientName, onValueChange = { clientName = it }, label = { Text("Cliente") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = jobAddress, onValueChange = { jobAddress = it }, label = { Text("Dirección del trabajo (Job Address)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = billingAddress, onValueChange = { billingAddress = it }, label = { Text("Dirección de cobro (Billing Address)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Teléfono") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
            }
        }

        // Assisted Description of Work
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Descripción Asistida del Trabajo (Description of Work)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = rawFieldDesc,
                        onValueChange = { rawFieldDesc = it },
                        label = { Text("Notas del proyecto o trabajos realizados") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val chunks = rawFieldDesc
                                .split(";", "\\n")
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                            assistedDescLines = if (chunks.isNotEmpty()) {
                                chunks.map { chunk ->
                                    val clean = chunk.removePrefix("-").removePrefix("•").trim()
                                    val (es, _) = SmartScopeAssistant.buildDetailedLineItemDescription(
                                        ServiceItem(
                                            id = 999,
                                            category = "Circuitos nuevos",
                                            nameEs = clean,
                                            nameEn = clean,
                                            hours = 1.0,
                                            materials = 0.0
                                        )
                                    )
                                    es
                                }
                            } else {
                                listOf("- Trabajo eléctrico ejecutado según normativa NEC.")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Mejorar Descripción con Detalles Técnicos")
                    }
                    assistedDescLines.forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Labor Table
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mano de Obra por Técnico (Total: ${currency.format(totalLabor)})", fontWeight = FontWeight.Bold)
                    techLines.forEachIndexed { idx, t ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${t.technician} • ${t.hours}h @ ${currency.format(t.rate)} = ${currency.format(t.amount)}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            IconButton(onClick = {
                                techLines = techLines.toMutableList().apply { removeAt(idx) }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = null)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(value = newTechName, onValueChange = { newTechName = it }, label = { Text("Técnico") }, modifier = Modifier.weight(1.3f), singleLine = true)
                        OutlinedTextField(value = newTechHrs, onValueChange = { newTechHrs = it }, label = { Text("Hrs") }, modifier = Modifier.weight(0.7f), singleLine = true)
                        OutlinedTextField(value = newTechRate, onValueChange = { newTechRate = it }, label = { Text("$/h") }, modifier = Modifier.weight(0.8f), singleLine = true)
                    }
                    OutlinedButton(
                        onClick = {
                            val h = newTechHrs.toDoubleOrNull() ?: 1.0
                            val r = newTechRate.toDoubleOrNull() ?: settings.defaultHourlyRate
                            if (newTechName.isNotBlank()) {
                                techLines = techLines + WorkOrderTechLine(newTechName.trim(), h, r)
                                newTechName = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ Agregar Técnico")
                    }
                }
            }
        }

        // Materials Table
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Materiales del Proyecto (Total: ${currency.format(totalMaterials)})", fontWeight = FontWeight.Bold)
                    materialLines.forEachIndexed { idx, m ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Cant. ${m.qty}: ${m.description} (${currency.format(m.cost)})", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            IconButton(onClick = {
                                materialLines = materialLines.toMutableList().apply { removeAt(idx) }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = null)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(value = newMatQty, onValueChange = { newMatQty = it }, label = { Text("Cant.") }, modifier = Modifier.weight(0.6f), singleLine = true)
                        OutlinedTextField(value = newMatDesc, onValueChange = { newMatDesc = it }, label = { Text("Material") }, modifier = Modifier.weight(1.4f), singleLine = true)
                        OutlinedTextField(value = newMatCost, onValueChange = { newMatCost = it }, label = { Text("Costo $") }, modifier = Modifier.weight(0.8f), singleLine = true)
                    }
                    OutlinedButton(
                        onClick = {
                            val cVal = newMatCost.toDoubleOrNull() ?: 0.0
                            if (newMatDesc.isNotBlank()) {
                                materialLines = materialLines + WorkOrderMaterialLine(newMatQty.ifBlank { "1" }, newMatDesc.trim(), cVal)
                                newMatDesc = ""
                                newMatCost = "0.0"
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ Agregar Material")
                    }
                }
            }
        }

        // Signature & Generate PDF
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Firma del Cliente y Generación de PDF", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = taxText,
                        onValueChange = { taxText = it },
                        label = { Text("Impuesto / Tax ($)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .background(androidx.compose.ui.graphics.Color.White)
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset -> currentPath = listOf(offset) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentPath = currentPath + change.position
                                    },
                                    onDragEnd = {
                                        if (currentPath.isNotEmpty()) {
                                            paths = paths + listOf(currentPath)
                                            currentPath = emptyList()
                                        }
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            for (p in paths + listOfNotNull(currentPath.takeIf { it.isNotEmpty() })) {
                                if (p.size > 1) {
                                    val path = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(p.first().x, p.first().y)
                                        for (pt in p.drop(1)) lineTo(pt.x, pt.y)
                                    }
                                    drawPath(
                                        path = path,
                                        color = androidx.compose.ui.graphics.Color.Black,
                                        style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { paths = emptyList(); currentPath = emptyList() }) {
                            Text("Limpiar Firma")
                        }
                    }

                    Text("Total General: ${currency.format(grandTotal)}", fontWeight = FontWeight.Bold)

                    Button(
                        onClick = {
                            val sigBitmap = renderSignatureBitmap(paths)
                            val pdfFile = WorkOrderPdf.generate(
                                context = context,
                                data = WorkOrderData(
                                    docType = docType,
                                    projectCategory = projectCategory,
                                    date = dateStr,
                                    clientName = clientName,
                                    jobAddress = jobAddress,
                                    billingAddress = billingAddress,
                                    phone = phone,
                                    descriptionLines = assistedDescLines,
                                    techLines = techLines,
                                    materialLines = materialLines,
                                    taxAmount = taxAmount,
                                    termsLabel = settings.paymentTerms,
                                    companyName = settings.companyName,
                                    companyAddress = settings.address,
                                    companyPhone = "Off: ${settings.phone}",
                                    licenseNumber = settings.licenseNumber,
                                    logoUri = settings.logoUri,
                                    customerSignature = sigBitmap,
                                    signatureDate = dateStr
                                )
                            )
                            onPdfGenerated(pdfFile.absolutePath)
                            statusMessage = "PDF generado: ${pdfFile.name}"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Generar PDF Orden de Trabajo (T&M)")
                    }

                    statusMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    lastGeneratedPdfPath?.let { Text("Ruta: $it", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
    }
}

private fun renderSignatureBitmap(strokes: List<List<Offset>>): Bitmap? {
    if (strokes.isEmpty()) return null
    val bmp = Bitmap.createBitmap(420, 120, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (pts in strokes) {
        if (pts.size > 1) {
            val path = Path().apply {
                moveTo(pts.first().x.coerceIn(0f, 419f), pts.first().y.coerceIn(0f, 119f))
                for (p in pts.drop(1)) {
                    lineTo(p.x.coerceIn(0f, 419f), p.y.coerceIn(0f, 119f))
                }
            }
            canvas.drawPath(path, paint)
        }
    }
    return bmp
}

// ==================== TAB 4: AJUSTE ====================

@Composable
fun SettingsTabContent(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    currency: NumberFormat
) {
    var hourlyRateText by remember(settings.defaultHourlyRate) { mutableStateOf(settings.defaultHourlyRate.toString()) }
    var helperRateText by remember(settings.defaultHelperRate) { mutableStateOf(settings.defaultHelperRate.toString()) }
    var markupText by remember(settings.defaultMaterialMarkupPct) { mutableStateOf(settings.defaultMaterialMarkupPct.toString()) }
    var taxText by remember(settings.taxRatePct) { mutableStateOf(settings.taxRatePct.toString()) }
    var companyName by remember(settings.companyName) { mutableStateOf(settings.companyName) }
    var licenseNumber by remember(settings.licenseNumber) { mutableStateOf(settings.licenseNumber) }
    var paymentTerms by remember(settings.paymentTerms) { mutableStateOf(settings.paymentTerms) }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            onSettingsChange(settings.copy(logoUri = uri.toString()))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Valores por Defecto y Tarifas", fontWeight = FontWeight.Bold)
                    Text(
                        "El servicio \"Labor por hora\" toma por defecto la tarifa por hora configurada aquí (${currency.format(settings.defaultHourlyRate)}/h) y permite editarla o ajustar horas/cantidad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = hourlyRateText,
                        onValueChange = { hourlyRateText = it },
                        label = { Text("Tarifa por defecto — Labor por hora ($/h)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = helperRateText,
                        onValueChange = { helperRateText = it },
                        label = { Text("Tarifa ayudante ($/h)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = markupText,
                        onValueChange = { markupText = it },
                        label = { Text("Recargo materiales por defecto (%)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = taxText,
                        onValueChange = { taxText = it },
                        label = { Text("Impuesto / Tax (%)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recordatorios de Citas (10 min de antelación)", fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Activar notificación de citas del día")
                        Switch(
                            checked = settings.remindersEnabled,
                            onCheckedChange = { onSettingsChange(settings.copy(remindersEnabled = it)) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Antelación: ${settings.reminderMinutesBefore} min", modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = {
                            onSettingsChange(settings.copy(reminderMinutesBefore = 10))
                        }) { Text("10 min") }
                        OutlinedButton(onClick = {
                            onSettingsChange(settings.copy(reminderMinutesBefore = 15))
                        }) { Text("15 min") }
                        OutlinedButton(onClick = {
                            onSettingsChange(settings.copy(reminderMinutesBefore = 30))
                        }) { Text("30 min") }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Empresa, Logo y Términos PDF", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = companyName, onValueChange = { companyName = it }, label = { Text("Nombre de empresa") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = licenseNumber, onValueChange = { licenseNumber = it }, label = { Text("Licencia (ej. EC13007060)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = paymentTerms, onValueChange = { paymentTerms = it }, label = { Text("Términos de pago") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedButton(onClick = { logoPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Image, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (settings.logoUri != null) "Cambiar Logo de Empresa" else "Seleccionar Logo de Empresa")
                    }
                    Button(
                        onClick = {
                            onSettingsChange(
                                settings.copy(
                                    companyName = companyName.trim().ifBlank { settings.companyName },
                                    licenseNumber = licenseNumber.trim(),
                                    paymentTerms = paymentTerms.trim().ifBlank { settings.paymentTerms },
                                    defaultHourlyRate = hourlyRateText.toDoubleOrNull() ?: settings.defaultHourlyRate,
                                    defaultHelperRate = helperRateText.toDoubleOrNull() ?: settings.defaultHelperRate,
                                    defaultMaterialMarkupPct = markupText.toDoubleOrNull() ?: settings.defaultMaterialMarkupPct,
                                    taxRatePct = taxText.toDoubleOrNull() ?: settings.taxRatePct
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Guardar Ajustes")
                    }
                }
            }
        }
    }
}
