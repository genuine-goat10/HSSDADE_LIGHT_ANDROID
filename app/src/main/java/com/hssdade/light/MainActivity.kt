package com.hssdade.light

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import com.hssdade.light.data.*
import com.hssdade.light.pdf.BusinessReportPdf
import com.hssdade.light.pdf.QuotePdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = AppDatabase.getInstance(applicationContext)
        setContent {
            ApexBidApp(db)
        }
    }
}

private enum class AppTab(val en: String, val es: String, val icon: ImageVector) {
    HOME("Home", "Inicio", Icons.Default.Home),
    SCHEDULE("Schedule", "Agenda", Icons.Default.Event),
    ESTIMATE("Estimate", "Cotizar", Icons.Default.Calculate),
    QUOTES("Quotes", "Historial", Icons.Default.History),
    INVOICES("Invoices", "Facturas", Icons.Default.ReceiptLong),
    CLIENTS("Clients", "Clientes", Icons.Default.People),
    BUSINESS("Business", "Negocio", Icons.Default.BarChart),
    SETTINGS("Settings", "Ajustes", Icons.Default.Settings)
}

private data class SelectedServiceLine(
    val service: ElectricalServiceItem,
    val qty: Double = 1.0,
    val customHours: Double = service.hours,
    val customMaterials: Double = service.materials,
    val customAdjustment: Double = 0.0
)

private fun tr(lang: String, en: String, es: String): String = if (lang == "es") es else en

private fun isDarkThemeActive(themeMode: String): Boolean {
    return when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour >= 18 || hour < 6
        }
    }
}

private fun stepQuarterHour(currentHours: Double, delta: Double): Double {
    val next = ((currentHours + delta) * 4.0).roundToInt() / 4.0
    return next.coerceAtLeast(0.25)
}

private fun formatAddressSuggestion(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return ""
    val dirTokens = setOf("nw", "ne", "sw", "se", "n", "s", "e", "w", "fl", "us", "apt", "ste")
    return trimmed.split(Regex("\\s+")).joinToString(" ") { part ->
        val low = part.lowercase()
        when {
            low in dirTokens -> part.uppercase()
            part.any { it.isDigit() } -> part.uppercase()
            else -> low.replaceFirstChar { it.uppercase() }
        }
    }
}

@Composable
private fun ApexBidTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val lightColors = lightColorScheme(
        primary = Color(0xFF12394B),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD7ECF2),
        onPrimaryContainer = Color(0xFF0A2430),
        secondary = Color(0xFF2A8573),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD5F0EA),
        onSecondaryContainer = Color(0xFF0B362D),
        background = Color(0xFFF6F9FB),
        onBackground = Color(0xFF13202A),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF13202A),
        surfaceVariant = Color(0xFFE7EFF4),
        onSurfaceVariant = Color(0xFF425464),
        outline = Color(0xFF8FA3B3),
        outlineVariant = Color(0xFFCBD8E1)
    )
    val darkColors = darkColorScheme(
        primary = Color(0xFF69C6E0),
        onPrimary = Color(0xFF062532),
        primaryContainer = Color(0xFF164357),
        onPrimaryContainer = Color(0xFFD7ECF2),
        secondary = Color(0xFF56C9B1),
        onSecondary = Color(0xFF042B23),
        secondaryContainer = Color(0xFF164A40),
        onSecondaryContainer = Color(0xFFD5F0EA),
        background = Color(0xFF0D161C),
        onBackground = Color(0xFFE6EEF3),
        surface = Color(0xFF142129),
        onSurface = Color(0xFFE6EEF3),
        surfaceVariant = Color(0xFF1E303B),
        onSurfaceVariant = Color(0xFFB6C7D4),
        outline = Color(0xFF647B8C),
        outlineVariant = Color(0xFF2E4351)
    )
    MaterialTheme(
        colorScheme = if (darkTheme) darkColors else lightColors,
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApexBidApp(db: AppDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 720

    val settingsFlow by db.settingsDao().observeSettings().collectAsState(initial = null)
    val settings = settingsFlow ?: AppSettingsEntity()
    val lang = settings.languageCode.ifBlank { "en" }
    val darkTheme = isDarkThemeActive(settings.themeMode)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    LaunchedEffect(settingsFlow) {
        if (settingsFlow == null) {
            db.settingsDao().saveSettings(AppSettingsEntity())
        }
    }

    val quotes by db.quoteDao().observeAll().collectAsState(initial = emptyList())
    val clients by db.clientDao().observeAll().collectAsState(initial = emptyList())
    val appointments by db.appointmentDao().observeAll().collectAsState(initial = emptyList())

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var prefillClient by remember { mutableStateOf<ClientEntity?>(null) }
    var prefillAppt by remember { mutableStateOf<AppointmentEntity?>(null) }

    ApexBidTheme(darkTheme = darkTheme) {
        Scaffold(
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = settings.businessName.ifBlank { "ApexBid" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr(lang, "Electrical Estimates & Invoices", "Cotizaciones y Facturas Eléctricas"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    val nextMode = when (settings.themeMode) {
                                        "auto" -> "light"
                                        "light" -> "dark"
                                        else -> "auto"
                                    }
                                    scope.launch {
                                        db.settingsDao().saveSettings(settings.copy(themeMode = nextMode))
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = when (settings.themeMode) {
                                        "dark" -> Icons.Default.DarkMode
                                        "light" -> Icons.Default.LightMode
                                        else -> Icons.Default.BrightnessAuto
                                    },
                                    contentDescription = "Theme",
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    val nextLang = if (lang == "en") "es" else "en"
                                    scope.launch {
                                        db.settingsDao().saveSettings(settings.copy(languageCode = nextLang))
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(lang.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        val mobileTabs = listOf(
                            AppTab.HOME,
                            AppTab.SCHEDULE,
                            AppTab.ESTIMATE,
                            AppTab.QUOTES,
                            AppTab.INVOICES,
                            AppTab.CLIENTS,
                            AppTab.BUSINESS,
                            AppTab.SETTINGS
                        )
                        mobileTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.en) },
                                label = {
                                    Text(
                                        text = if (lang == "es") tab.es else tab.en,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                alwaysShowLabel = false
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.apexbid_icon),
                                    contentDescription = "Logo",
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "ApexBid",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    ) {
                        AppTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.en) },
                                label = { Text(if (lang == "es") tab.es else tab.en, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        AppTab.HOME -> HomeScreen(
                            quotes = quotes,
                            appointments = appointments,
                            clients = clients,
                            settings = settings,
                            lang = lang,
                            onNavigate = { currentTab = it },
                            onStartQuoteFromAppt = { appt ->
                                prefillAppt = appt
                                currentTab = AppTab.ESTIMATE
                            }
                        )
                        AppTab.SCHEDULE -> ScheduleScreen(
                            db = db,
                            appointments = appointments,
                            clients = clients,
                            quotes = quotes,
                            settings = settings,
                            lang = lang,
                            onCreateQuoteForAppt = { appt ->
                                prefillAppt = appt
                                currentTab = AppTab.ESTIMATE
                            }
                        )
                        AppTab.ESTIMATE -> EstimateScreen(
                            db = db,
                            clients = clients,
                            settings = settings,
                            lang = lang,
                            prefillClient = prefillClient,
                            prefillAppt = prefillAppt,
                            onClearPrefill = {
                                prefillClient = null
                                prefillAppt = null
                            },
                            onSaved = {
                                prefillClient = null
                                prefillAppt = null
                                currentTab = AppTab.QUOTES
                            }
                        )
                        AppTab.QUOTES -> QuotesHistoryScreen(
                            db = db,
                            quotes = quotes,
                            settings = settings,
                            lang = lang,
                            invoicesOnly = false
                        )
                        AppTab.INVOICES -> QuotesHistoryScreen(
                            db = db,
                            quotes = quotes.filter { it.status == "Facturada" },
                            settings = settings,
                            lang = lang,
                            invoicesOnly = true
                        )
                        AppTab.CLIENTS -> ClientsScreen(
                            db = db,
                            clients = clients,
                            lang = lang,
                            onNewEstimateForClient = { c ->
                                prefillClient = c
                                currentTab = AppTab.ESTIMATE
                            }
                        )
                        AppTab.BUSINESS -> BusinessOverviewScreen(
                            quotes = quotes,
                            appointments = appointments,
                            settings = settings,
                            lang = lang
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            db = db,
                            settings = settings,
                            quotes = quotes,
                            clients = clients,
                            appointments = appointments,
                            lang = lang
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(
    quotes: List<QuoteEntity>,
    appointments: List<AppointmentEntity>,
    clients: List<ClientEntity>,
    settings: AppSettingsEntity,
    lang: String,
    onNavigate: (AppTab) -> Unit,
    onStartQuoteFromAppt: (AppointmentEntity) -> Unit
) {
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
    val invoicedTotal = quotes.filter { it.status == "Facturada" }.sumOf { it.total }
    val pendingQuotes = quotes.filter { it.status != "Facturada" }
    val todayAppts = appointments.filter { isSameDay(it.scheduledAt, System.currentTimeMillis()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(lang, "Quick Field Actions", "Acciones Rápidas en Campo"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onNavigate(AppTab.ESTIMATE) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "New Estimate", "Nueva Cotización"))
                        }
                        FilledTonalButton(
                            onClick = { onNavigate(AppTab.SCHEDULE) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.EventAvailable, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Schedule", "Agendar"))
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    title = tr(lang, "Total Invoiced", "Total Facturado"),
                    value = money.format(invoicedTotal),
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = tr(lang, "Open Quotes", "Cotizaciones Abiertas"),
                    value = pendingQuotes.size.toString(),
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = tr(lang, "Today's Jobs", "Citas de Hoy"),
                    value = todayAppts.size.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = tr(lang, "Today's Appointments (${todayAppts.size})", "Citas de Hoy (${todayAppts.size})"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (todayAppts.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = tr(lang, "No appointments scheduled for today.", "No hay citas programadas para hoy."),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(todayAppts) { appt ->
                val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }
                Card {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${timeFmt.format(Date(appt.scheduledAt))} · ${appt.clientName}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (appt.clientAddress.isNotBlank()) {
                                Text(
                                    text = formatAddressSuggestion(appt.clientAddress),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = appt.workSummary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        FilledTonalButton(onClick = { onStartQuoteFromAppt(appt) }) {
                            Text(tr(lang, "Quote", "Cotizar"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleScreen(
    db: AppDatabase,
    appointments: List<AppointmentEntity>,
    clients: List<ClientEntity>,
    quotes: List<QuoteEntity>,
    settings: AppSettingsEntity,
    lang: String,
    onCreateQuoteForAppt: (AppointmentEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var weekOffset by remember { mutableIntStateOf(0) }
    var showApptDialog by remember { mutableStateOf(false) }
    var editingAppt by remember { mutableStateOf<AppointmentEntity?>(null) }

    val dayAppointments = remember(appointments, selectedDateMillis) {
        appointments.filter { isSameDay(it.scheduledAt, selectedDateMillis) }.sortedBy { it.scheduledAt }
    }

    val twoWeekDays = remember(weekOffset) {
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            add(Calendar.WEEK_OF_YEAR, weekOffset * 2)
        }
        (0 until 14).map { offset ->
            val d = cal.clone() as Calendar
            d.add(Calendar.DAY_OF_YEAR, offset)
            d.timeInMillis
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = tr(lang, "2-Week Schedule", "Agenda de 2 Semanas"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                val completed = dayAppointments.count { it.status == "Completada" }
                Text(
                    text = tr(lang, "Completed stats: $completed / ${dayAppointments.size} jobs", "Completados: $completed / ${dayAppointments.size} trabajos"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Button(onClick = {
                editingAppt = null
                showApptDialog = true
            }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr(lang, "+ Appt", "+ Cita"))
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { weekOffset-- }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Previous")
                    }
                    val fullDateFmt = remember { SimpleDateFormat("EEEE dd MMM, yyyy", if (lang == "es") Locale("es") else Locale.US) }
                    Text(
                        text = fullDateFmt.format(Date(selectedDateMillis)),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                    IconButton(onClick = { weekOffset++ }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Next")
                    }
                }

                twoWeekDays.chunked(7).forEach { weekRow ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        weekRow.forEach { dayMs ->
                            val isSelected = isSameDay(dayMs, selectedDateMillis)
                            val count = appointments.count { isSameDay(it.scheduledAt, dayMs) }
                            val dowFmt = remember { SimpleDateFormat("EEE", Locale.US) }
                            val domFmt = remember { SimpleDateFormat("dd", Locale.US) }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedDateMillis = dayMs },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = dowFmt.format(Date(dayMs)).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = domFmt.format(Date(dayMs)),
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (count > 0) {
                                        Badge(
                                            containerColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                            contentColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary
                                        ) {
                                            Text(count.toString())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(lang, "Smart Daily Route Assistant", "Asistente Inteligente de Ruta Diaria"),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                val stops = dayAppointments.mapNotNull { it.clientAddress.takeIf { addr -> addr.isNotBlank() } }
                Button(
                    onClick = {
                        if (stops.isNotEmpty()) {
                            val origin = settings.defaultStartAddress.ifBlank { stops.first() }
                            val dest = stops.last()
                            val waypoints = if (stops.size > 2) stops.drop(1).dropLast(1).joinToString("|") else ""
                            val uriStr = buildString {
                                append("https://www.google.com/maps/dir/?api=1")
                                append("&origin=").append(URLEncoder.encode(origin, "UTF-8"))
                                append("&destination=").append(URLEncoder.encode(dest, "UTF-8"))
                                if (waypoints.isNotBlank()) {
                                    append("&waypoints=").append(URLEncoder.encode(waypoints, "UTF-8"))
                                }
                            }
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)))
                        } else {
                            Toast.makeText(context, tr(lang, "No addresses for selected day", "Sin direcciones para este día"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "Build Auto Route (${stops.size} stops)", "Generar Ruta (${stops.size} paradas)"))
                }
            }
        }

        dayAppointments.forEach { appt ->
            val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }
            val endMs = appt.scheduledAt + appt.durationMinutes * 60_000L
            val hrsLabel = if (appt.durationMinutes % 60 == 0) {
                "${appt.durationMinutes / 60} hr"
            } else {
                "${appt.durationMinutes} min"
            }

            Card {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${timeFmt.format(Date(appt.scheduledAt))} - ${timeFmt.format(Date(endMs))} ($hrsLabel)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                        Row {
                            IconButton(onClick = {
                                editingAppt = appt
                                showApptDialog = true
                            }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                scope.launch { db.appointmentDao().delete(appt) }
                            }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Text(appt.clientName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (appt.clientAddress.isNotBlank()) {
                        Text(
                            text = formatAddressSuggestion(appt.clientAddress),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(appt.workSummary, style = MaterialTheme.typography.bodyMedium)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "Programada" to tr(lang, "Scheduled", "Programada"),
                            "En Ruta" to tr(lang, "En Route", "En Ruta"),
                            "Completada" to tr(lang, "Completed", "Completada")
                        ).forEach { (code, label) ->
                            FilterChip(
                                selected = appt.status == code,
                                onClick = { scope.launch { db.appointmentDao().update(appt.copy(status = code)) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (appt.clientPhone.isNotBlank()) {
                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${appt.clientPhone}")))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Call", "Llamar"))
                        }
                        OutlinedButton(
                            onClick = {
                                if (appt.clientAddress.isNotBlank()) {
                                    val q = URLEncoder.encode(appt.clientAddress, "UTF-8")
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Map", "Mapa"))
                        }
                        FilledTonalButton(
                            onClick = { onCreateQuoteForAppt(appt) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "Quote", "Cotizar"))
                        }
                    }
                }
            }
        }
    }

    if (showApptDialog) {
        AppointmentEditorDialog(
            initial = editingAppt,
            defaultDateMillis = selectedDateMillis,
            clients = clients,
            quotes = quotes,
            lang = lang,
            onDismiss = { showApptDialog = false },
            onSave = { savedAppt ->
                scope.launch {
                    if (savedAppt.id == 0L) {
                        db.appointmentDao().insert(savedAppt)
                    } else {
                        db.appointmentDao().update(savedAppt)
                    }
                    showApptDialog = false
                }
            }
        )
    }
}

@Composable
private fun AppointmentEditorDialog(
    initial: AppointmentEntity?,
    defaultDateMillis: Long,
    clients: List<ClientEntity>,
    quotes: List<QuoteEntity>,
    lang: String,
    onDismiss: () -> Unit,
    onSave: (AppointmentEntity) -> Unit
) {
    val context = LocalContext.current
    var rawSms by remember { mutableStateOf("") }
    var clientName by remember { mutableStateOf(initial?.clientName ?: "") }
    var clientPhone by remember { mutableStateOf(initial?.clientPhone ?: "") }
    var clientAddress by remember { mutableStateOf(initial?.clientAddress ?: "") }
    var workSummary by remember { mutableStateOf(initial?.workSummary ?: "Electrical service visit") }
    var durationMinutes by remember { mutableIntStateOf(initial?.durationMinutes ?: 60) }
    var scheduledAt by remember { mutableLongStateOf(initial?.scheduledAt ?: defaultDateMillis) }

    val dateFmt = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US) }
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }
    val endTimePreview = remember(scheduledAt, durationMinutes) {
        timeFmt.format(Date(scheduledAt + durationMinutes * 60_000L))
    }

    val matchingAddresses = remember(clientAddress, clients) {
        val q = clientAddress.trim()
        if (q.length < 2) emptyList()
        else clients.mapNotNull { it.address.takeIf { a -> a.isNotBlank() && a.contains(q, ignoreCase = true) && !a.equals(q, ignoreCase = true) } }.distinct().take(3)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(lang, "Schedule Appointment", "Agendar Cita")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = rawSms,
                    onValueChange = { rawSms = it },
                    label = { Text(tr(lang, "Message text (SMS / WhatsApp)", "Texto del mensaje (SMS / WhatsApp)")) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            if (clip.isNotBlank()) rawSms = clip
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(tr(lang, "Paste", "Pegar")) }

                    FilledTonalButton(
                        onClick = {
                            val phoneMatch = Regex("""(\+?1?[-.\s]?\(?\d{3}\)?[-.\s]?\d{3}[-.\s]?\d{4})""").find(rawSms)
                            if (phoneMatch != null) clientPhone = phoneMatch.value.trim()
                            val addrMatch = Regex("""\d{2,6}\s+[A-Za-z0-9\s.#-]+(?:Ave|St|Rd|Dr|Blvd|Ln|Ct|Way|Pl|Ter|Cir)""", RegexOption.IGNORE_CASE).find(rawSms)
                            if (addrMatch != null) clientAddress = formatAddressSuggestion(addrMatch.value)
                            if (rawSms.isNotBlank()) workSummary = rawSms.lines().first().take(80)
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(tr(lang, "Extract Data", "Extraer Datos")) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val cal = Calendar.getInstance().apply { timeInMillis = scheduledAt }
                            android.app.DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    cal.set(y, m, d)
                                    scheduledAt = cal.timeInMillis
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(dateFmt.format(Date(scheduledAt))) }

                    OutlinedButton(
                        onClick = {
                            val cal = Calendar.getInstance().apply { timeInMillis = scheduledAt }
                            android.app.TimePickerDialog(
                                context,
                                { _, h, min ->
                                    cal.set(Calendar.HOUR_OF_DAY, h)
                                    cal.set(Calendar.MINUTE, min)
                                    scheduledAt = cal.timeInMillis
                                },
                                cal.get(Calendar.HOUR_OF_DAY),
                                cal.get(Calendar.MINUTE),
                                false
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(timeFmt.format(Date(scheduledAt))) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tr(lang, "Duration:", "Duración:"),
                        style = MaterialTheme.typography.labelMedium
                    )
                    listOf(30 to "30 min", 60 to "1 hr", 120 to "2 hrs").forEach { (mins, lbl) ->
                        FilterChip(
                            selected = durationMinutes == mins,
                            onClick = { durationMinutes = mins },
                            label = { Text(lbl) }
                        )
                    }
                }
                Text(
                    text = tr(lang, "Ends at: $endTimePreview", "Finaliza a las: $endTimePreview"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )

                OutlinedTextField(
                    value = clientName,
                    onValueChange = { clientName = it },
                    label = { Text(tr(lang, "Customer Name", "Nombre del Cliente")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = clientPhone,
                    onValueChange = { clientPhone = it },
                    label = { Text(tr(lang, "Phone (XXX) XXX-XXXX", "Teléfono (XXX) XXX-XXXX")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = clientAddress,
                    onValueChange = { clientAddress = it },
                    label = { Text(tr(lang, "Job Address (for GPS route)", "Dirección de Obra (para ruta GPS)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (matchingAddresses.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        matchingAddresses.forEach { addr ->
                            SuggestionChip(
                                onClick = { clientAddress = formatAddressSuggestion(addr) },
                                label = { Text(formatAddressSuggestion(addr), maxLines = 1) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = workSummary,
                    onValueChange = { workSummary = it },
                    label = { Text(tr(lang, "Scope of Work", "Trabajo a Realizar")) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (clientName.isNotBlank()) {
                        onSave(
                            AppointmentEntity(
                                id = initial?.id ?: 0L,
                                clientName = clientName.trim(),
                                clientPhone = clientPhone.trim(),
                                clientAddress = formatAddressSuggestion(clientAddress),
                                workSummary = workSummary.trim(),
                                scheduledAt = scheduledAt,
                                durationMinutes = durationMinutes,
                                status = initial?.status ?: "Programada"
                            )
                        )
                    }
                },
                enabled = clientName.isNotBlank()
            ) {
                Text(tr(lang, "Save Appointment", "Guardar Cita"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(lang, "Cancel", "Cancelar"))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EstimateScreen(
    db: AppDatabase,
    clients: List<ClientEntity>,
    settings: AppSettingsEntity,
    lang: String,
    prefillClient: ClientEntity?,
    prefillAppt: AppointmentEntity?,
    onClearPrefill: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }

    var clientName by remember { mutableStateOf("") }
    var clientPhone by remember { mutableStateOf("") }
    var clientEmail by remember { mutableStateOf("") }
    var clientAddress by remember { mutableStateOf("") }
    var selectedLines by remember { mutableStateOf<List<SelectedServiceLine>>(emptyList()) }
    var descEn by remember { mutableStateOf("") }
    var descEs by remember { mutableStateOf("") }
    var observations by remember { mutableStateOf("") }
    var globalMultiplierText by remember { mutableStateOf("1") }
    var extraMaterialsText by remember { mutableStateOf("0") }
    var taxOrPermitText by remember { mutableStateOf("0") }
    var showCatalogSheet by remember { mutableStateOf(false) }
    var showClientPicker by remember { mutableStateOf(false) }
    var catalogQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }

    LaunchedEffect(prefillClient) {
        prefillClient?.let {
            clientName = it.name
            clientPhone = it.phone
            clientEmail = it.email
            clientAddress = formatAddressSuggestion(it.address)
            onClearPrefill()
        }
    }

    LaunchedEffect(prefillAppt) {
        prefillAppt?.let {
            clientName = it.clientName
            clientPhone = it.clientPhone
            clientAddress = formatAddressSuggestion(it.clientAddress)
            observations = it.workSummary
            onClearPrefill()
        }
    }

    val crewHourlyCost = settings.leadRate + settings.helperRate + settings.overheadPerHour
    val marginFraction = (settings.targetMarginPercent / 100.0).coerceIn(0.0, 0.85)
    val reserveFactor = 1.0 + (settings.reservePercent / 100.0)
    val multiplier = globalMultiplierText.toDoubleOrNull()?.coerceAtLeast(0.1) ?: 1.0
    val extraMaterials = extraMaterialsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val taxOrPermit = taxOrPermitText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    val totalHours = selectedLines.sumOf { it.customHours * it.qty }
    val linesBaseCost = selectedLines.sumOf { line ->
        val rawLineCost = ((line.customHours * crewHourlyCost) + line.customMaterials) * line.qty * reserveFactor
        val pricedLine = (rawLineCost / (1.0 - marginFraction)) + line.customAdjustment
        pricedLine.coerceAtLeast(0.0)
    }
    val rawSubtotal = (linesBaseCost * multiplier) + extraMaterials
    val afterMinimum = if (settings.applyMinimumVisitCharge && selectedLines.isNotEmpty() && rawSubtotal < settings.minimumVisitCharge) {
        settings.minimumVisitCharge
    } else {
        rawSubtotal
    }
    val grandTotal = afterMinimum + taxOrPermit

    val addressSuggestions = remember(clientAddress, clients) {
        val q = clientAddress.trim()
        if (q.length < 2) emptyList()
        else clients.mapNotNull { it.address.takeIf { a -> a.isNotBlank() && a.contains(q, ignoreCase = true) && !a.equals(q, ignoreCase = true) } }.distinct().take(3)
    }

    fun regenerateScope(lines: List<SelectedServiceLine>) {
        if (lines.isEmpty()) return
        val bulletsEn = lines.joinToString("\n") { "• (x${formatNumberClean(it.qty)}) ${it.service.nameEn}" }
        val bulletsEs = lines.joinToString("\n") { "• (x${formatNumberClean(it.qty)}) ${it.service.nameEs}" }
        descEn = "General Scope of Electrical Work:\nSupply of UL-listed materials and professional installation/service of:\n$bulletsEn\nAll work performed in strict compliance with the National Electrical Code (NEC), including final voltage, continuity, and safety testing."
        descEs = "Descripción General del Trabajo Eléctrico:\nSuministro de materiales certificados UL e instalación/servicio profesional de:\n$bulletsEs\nTodo el trabajo se ejecutará conforme al Código Eléctrico Nacional (NEC), incluyendo pruebas finales de voltaje, continuidad y seguridad."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr(lang, "New Estimate", "Nueva Cotización"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(onClick = { showClientPicker = true }) {
                Icon(Icons.Default.PersonSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr(lang, "Link Saved Customer", "Vincular Cliente"))
            }
        }

        OutlinedTextField(
            value = clientName,
            onValueChange = { clientName = it },
            label = { Text(tr(lang, "Customer Name", "Nombre del Cliente")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = clientPhone,
                onValueChange = { clientPhone = it },
                label = { Text(tr(lang, "Phone (XXX) XXX-XXXX", "Teléfono (XXX) XXX-XXXX")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = clientEmail,
                onValueChange = { clientEmail = it },
                label = { Text("Email") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = clientAddress,
            onValueChange = { clientAddress = it },
            label = { Text(tr(lang, "Job Address", "Dirección de Obra")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (addressSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                addressSuggestions.forEach { addr ->
                    SuggestionChip(
                        onClick = { clientAddress = formatAddressSuggestion(addr) },
                        label = { Text(formatAddressSuggestion(addr), maxLines = 1) }
                    )
                }
            }
        }

        Button(
            onClick = { showCatalogSheet = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(tr(lang, "Browse & Add Services (${ServiceCatalog.all.size})", "Explorar y Agregar Servicios (${ServiceCatalog.all.size})"))
        }

        if (selectedLines.isNotEmpty()) {
            Text(
                text = tr(lang, "Selected Services & Competitive Price Tuning", "Servicios Seleccionados y Ajuste Fino de Precios"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            selectedLines.forEachIndexed { idx, line ->
                val rawLineCost = ((line.customHours * crewHourlyCost) + line.customMaterials) * line.qty * reserveFactor
                val linePrice = ((rawLineCost / (1.0 - marginFraction)) + line.customAdjustment).coerceAtLeast(0.0)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (lang == "es") line.service.nameEs else line.service.nameEn,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${tr(lang, "Line Price", "Precio Línea")}: ${money.format(linePrice)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(onClick = {
                                val updated = selectedLines.toMutableList().apply { removeAt(idx) }
                                selectedLines = updated
                                regenerateScope(updated)
                            }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove")
                            }
                        }

                        // Controles de Cantidad y Cuartos de Hora (0.25h)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(tr(lang, "Qty:", "Cant:"), style = MaterialTheme.typography.labelMedium)
                                OutlinedButton(
                                    onClick = {
                                        val nextQty = (line.qty - 1.0).coerceAtLeast(1.0)
                                        val updated = selectedLines.toMutableList().apply { this[idx] = line.copy(qty = nextQty) }
                                        selectedLines = updated
                                        regenerateScope(updated)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) { Text("-") }
                                Text(formatNumberClean(line.qty), fontWeight = FontWeight.Bold)
                                OutlinedButton(
                                    onClick = {
                                        val nextQty = line.qty + 1.0
                                        val updated = selectedLines.toMutableList().apply { this[idx] = line.copy(qty = nextQty) }
                                        selectedLines = updated
                                        regenerateScope(updated)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) { Text("+") }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(tr(lang, "Hrs (0.25):", "Hrs (0.25):"), style = MaterialTheme.typography.labelMedium)
                                OutlinedButton(
                                    onClick = {
                                        val nextH = stepQuarterHour(line.customHours, -0.25)
                                        selectedLines = selectedLines.toMutableList().apply { this[idx] = line.copy(customHours = nextH) }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) { Text("-0.25") }
                                Text(String.format(Locale.US, "%.2fh", line.customHours), fontWeight = FontWeight.Bold)
                                OutlinedButton(
                                    onClick = {
                                        val nextH = stepQuarterHour(line.customHours, 0.25)
                                        selectedLines = selectedLines.toMutableList().apply { this[idx] = line.copy(customHours = nextH) }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) { Text("+0.25") }
                            }
                        }

                        // Edición directa de Material Base ($) y Ajuste Competitivo ($) para mejorar precio al cliente
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = line.customMaterials.toString(),
                                onValueChange = { raw ->
                                    val mat = raw.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                                    selectedLines = selectedLines.toMutableList().apply { this[idx] = line.copy(customMaterials = mat) }
                                },
                                label = { Text(tr(lang, "Base Materials ($)", "Material Base ($)")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = if (line.customAdjustment == 0.0) "" else line.customAdjustment.toString(),
                                onValueChange = { raw ->
                                    val adj = raw.toDoubleOrNull() ?: 0.0
                                    selectedLines = selectedLines.toMutableList().apply { this[idx] = line.copy(customAdjustment = adj) }
                                },
                                label = { Text(tr(lang, "Price Adj / Disc ($)", "Ajuste / Desc. ($)")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = if (lang == "es") descEs else descEn,
            onValueChange = { if (lang == "es") descEs = it else descEn = it },
            label = { Text(tr(lang, "Scope of Work Description", "Descripción del Alcance")) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )

        OutlinedTextField(
            value = observations,
            onValueChange = { observations = it },
            label = { Text(tr(lang, "Job Notes / Observations", "Notas / Observaciones")) },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 2
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = globalMultiplierText,
                onValueChange = { globalMultiplierText = it },
                label = { Text(tr(lang, "Multiplier", "Multiplicador")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = extraMaterialsText,
                onValueChange = { extraMaterialsText = it },
                label = { Text(tr(lang, "Extra Materials $", "Material Extra $")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = taxOrPermitText,
                onValueChange = { taxOrPermitText = it },
                label = { Text(tr(lang, "Tax / Permits $", "Impuestos / Permisos $")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(lang, "Estimate Summary", "Resumen de Cotización"), fontWeight = FontWeight.Bold)
                Text("${tr(lang, "Estimated Hours", "Horas Estimadas")}: ${String.format(Locale.US, "%.2f", totalHours)} h")
                if (extraMaterials > 0.0) {
                    Text(
                        text = "${tr(lang, "Extra Materials (Shown on Invoice/PDF)", "Material Extra (Visible en Factura/PDF)")}: ${money.format(extraMaterials)}",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (taxOrPermit > 0.0) {
                    Text("${tr(lang, "Tax / Permits", "Impuestos / Permisos")}: ${money.format(taxOrPermit)}")
                }
                Text(
                    text = "TOTAL: ${money.format(grandTotal)}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Button(
            onClick = {
                if (clientName.isNotBlank() && selectedLines.isNotEmpty()) {
                    scope.launch {
                        val combinedNames = selectedLines.joinToString(" / ") { line ->
                            "(x${formatNumberClean(line.qty)}) ${line.service.nameEn} | ${line.service.nameEs}"
                        }
                        val quote = QuoteEntity(
                            clientName = clientName.trim(),
                            clientPhone = clientPhone.trim(),
                            clientEmail = clientEmail.trim(),
                            clientAddress = formatAddressSuggestion(clientAddress),
                            serviceName = combinedNames,
                            descriptionEn = descEn,
                            descriptionEs = descEs,
                            observations = observations.trim(),
                            quantity = selectedLines.sumOf { it.qty },
                            multiplier = multiplier,
                            extraMaterials = extraMaterials,
                            total = grandTotal,
                            status = "Pendiente"
                        )
                        db.quoteDao().insert(quote)
                        Toast.makeText(context, tr(lang, "Estimate saved", "Cotización guardada"), Toast.LENGTH_SHORT).show()
                        onSaved()
                    }
                }
            },
            enabled = clientName.isNotBlank() && selectedLines.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(tr(lang, "Save Estimate", "Guardar Cotización"), fontWeight = FontWeight.Bold)
        }
    }

    if (showCatalogSheet) {
        val filteredServices = remember(catalogQuery, selectedCategory) {
            ServiceCatalog.all.filter { item ->
                val matchesCat = selectedCategory == "ALL" || item.category == selectedCategory
                val matchesQuery = catalogQuery.isBlank() ||
                    item.nameEn.contains(catalogQuery, ignoreCase = true) ||
                    item.nameEs.contains(catalogQuery, ignoreCase = true)
                matchesCat && matchesQuery
            }
        }

        AlertDialog(
            onDismissRequest = { showCatalogSheet = false },
            title = { Text(tr(lang, "Electrical Service Catalog", "Catálogo de Servicios Eléctricos")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = catalogQuery,
                        onValueChange = { catalogQuery = it },
                        placeholder = { Text(tr(lang, "Search service...", "Buscar servicio...")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategory == "ALL",
                            onClick = { selectedCategory = "ALL" },
                            label = { Text(tr(lang, "All", "Todos")) }
                        )
                        ServiceCatalog.categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(filteredServices) { svc ->
                            ListItem(
                                headlineContent = { Text(if (lang == "es") svc.nameEs else svc.nameEn) },
                                supportingContent = {
                                    Text("${svc.hours}h · ${tr(lang, "Mat", "Mat")}: ${money.format(svc.materials)}")
                                },
                                trailingContent = {
                                    IconButton(onClick = {
                                        val existingIdx = selectedLines.indexOfFirst { it.service.id == svc.id }
                                        val updated = if (existingIdx >= 0) {
                                            selectedLines.toMutableList().apply {
                                                val cur = this[existingIdx]
                                                this[existingIdx] = cur.copy(qty = cur.qty + 1.0)
                                            }
                                        } else {
                                            selectedLines + SelectedServiceLine(service = svc)
                                        }
                                        selectedLines = updated
                                        regenerateScope(updated)
                                        Toast.makeText(context, tr(lang, "Added", "Agregado"), Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(Icons.Default.AddCircle, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCatalogSheet = false }) {
                    Text(tr(lang, "Done", "Listo"))
                }
            }
        )
    }

    if (showClientPicker) {
        AlertDialog(
            onDismissRequest = { showClientPicker = false },
            title = { Text(tr(lang, "Select Saved Customer", "Seleccionar Cliente Guardado")) },
            text = {
                if (clients.isEmpty()) {
                    Text(tr(lang, "No saved clients yet.", "Aún no hay clientes guardados."))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(clients) { c ->
                            ListItem(
                                headlineContent = { Text(c.name) },
                                supportingContent = { Text("${c.phone} · ${c.address}") },
                                modifier = Modifier.clickable {
                                    clientName = c.name
                                    clientPhone = c.phone
                                    clientEmail = c.email
                                    clientAddress = formatAddressSuggestion(c.address)
                                    showClientPicker = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showClientPicker = false }) {
                    Text(tr(lang, "Close", "Cerrar"))
                }
            }
        )
    }
}

@Composable
private fun QuotesHistoryScreen(
    db: AppDatabase,
    quotes: List<QuoteEntity>,
    settings: AppSettingsEntity,
    lang: String,
    invoicesOnly: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var previewQuote by remember { mutableStateOf<QuoteEntity?>(null) }
    var signingQuote by remember { mutableStateOf<QuoteEntity?>(null) }

    val filtered = remember(quotes, searchQuery, statusFilter, invoicesOnly) {
        quotes.filter { q ->
            val matchesFilter = if (invoicesOnly) true else when (statusFilter) {
                "PENDING" -> q.status == "Pendiente"
                "APPROVED" -> q.status == "Aprobada"
                "INVOICED" -> q.status == "Facturada"
                else -> true
            }
            val matchesQuery = searchQuery.isBlank() ||
                q.clientName.contains(searchQuery, ignoreCase = true) ||
                q.clientPhone.contains(searchQuery, ignoreCase = true) ||
                q.clientAddress.contains(searchQuery, ignoreCase = true) ||
                q.serviceName.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = if (invoicesOnly) {
                    tr(lang, "Invoices (${filtered.size})", "Facturas (${filtered.size})")
                } else {
                    tr(lang, "Quotes & Estimates (${filtered.size})", "Historial de Cotizaciones (${filtered.size})")
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text(tr(lang, "Search client, phone, address, service...", "Buscar cliente, teléfono, dirección, servicio...")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (invoicesOnly) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr(lang, "Total Billed / Invoiced", "Total Facturado"), fontWeight = FontWeight.Bold)
                        Text(
                            text = money.format(filtered.sumOf { it.total }),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "ALL" to tr(lang, "All", "Todas"),
                        "PENDING" to tr(lang, "Pending", "Pendientes"),
                        "APPROVED" to tr(lang, "Approved", "Aprobadas"),
                        "INVOICED" to tr(lang, "Invoiced", "Facturadas")
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = statusFilter == key,
                            onClick = { statusFilter = key },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        items(filtered) { quote ->
            val dateFmt = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US) }
            val isSigned = quote.signatureData.isNotBlank()
            val isLocked = quote.status == "Facturada"

            Card(
                modifier = Modifier.clickable { previewQuote = quote }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(quote.clientName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (quote.clientPhone.isNotBlank()) {
                                Text(quote.clientPhone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(dateFmt.format(Date(quote.createdAt)), style = MaterialTheme.typography.labelMedium)
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            onClick = { previewQuote = quote },
                            label = {
                                Text(
                                    when {
                                        isLocked -> tr(lang, "Invoiced · Locked", "Facturada · Bloqueada")
                                        quote.status == "Aprobada" -> tr(lang, "Approved", "Aprobada")
                                        else -> tr(lang, "Pending", "Pendiente")
                                    }
                                )
                            }
                        )
                        if (isSigned) {
                            AssistChip(
                                onClick = { previewQuote = quote },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Verified,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    val signedDate = if (quote.signedAt > 0L) " · ${dateFmt.format(Date(quote.signedAt))}" else ""
                                    Text(
                                        text = "${tr(lang, "Signed", "Firmada")}$signedDate",
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            )
                        }
                    }

                    Text(quote.serviceName, style = MaterialTheme.typography.bodyMedium)

                    if (quote.extraMaterials > 0.0) {
                        Text(
                            text = "${tr(lang, "Extra Materials Included", "Material Extra Incluido")}: ${money.format(quote.extraMaterials)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = money.format(quote.total),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { previewQuote = quote },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "Preview", "Vista previa"))
                            }
                            OutlinedButton(
                                onClick = { signingQuote = quote },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isSigned) tr(lang, "Signed", "Firmada") else tr(lang, "Sign", "Firmar"))
                            }
                        }
                    }

                    if (!isLocked) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (quote.status == "Pendiente") {
                                FilledTonalButton(
                                    onClick = { scope.launch { db.quoteDao().update(quote.copy(status = "Aprobada")) } },
                                    modifier = Modifier.weight(1f)
                                ) { Text(tr(lang, "Approve", "Aprobar")) }
                            }
                            Button(
                                onClick = { scope.launch { db.quoteDao().update(quote.copy(status = "Facturada")) } },
                                modifier = Modifier.weight(1f)
                            ) { Text(tr(lang, "Convert to Invoice", "Convertir a Factura")) }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val body = "${settings.businessName}: ${tr(lang, "Estimate", "Cotización")} #${quote.id.toString().padStart(4, '0')} - ${money.format(quote.total)}"
                                val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${quote.clientPhone}")).apply {
                                    putExtra("sms_body", body)
                                }
                                context.startActivity(smsIntent)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SMS")
                        }

                        OutlinedButton(
                            onClick = {
                                val emailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${quote.clientEmail}")).apply {
                                    putExtra(Intent.EXTRA_SUBJECT, "${settings.businessName} - #${quote.id.toString().padStart(4, '0')}")
                                    putExtra(Intent.EXTRA_TEXT, "${quote.serviceName}\nTotal: ${money.format(quote.total)}")
                                }
                                context.startActivity(emailIntent)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Email")
                        }

                        Button(
                            onClick = {
                                val pdf = QuotePdf.create(
                                    context = context,
                                    quote = quote,
                                    companyLicense = settings.electricalLicense,
                                    companyPhone = settings.companyPhone,
                                    brandName = settings.businessName,
                                    languageCode = lang
                                )
                                pdf.uri?.let { uri ->
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(share, pdf.fileName))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF")
                        }
                    }
                }
            }
        }
    }

    previewQuote?.let { q ->
        QuotePreviewDialog(
            quote = q,
            lang = lang,
            onDismiss = { previewQuote = null },
            onApprove = {
                scope.launch {
                    db.quoteDao().update(q.copy(status = "Aprobada"))
                    previewQuote = null
                }
            },
            onInvoice = {
                scope.launch {
                    db.quoteDao().update(q.copy(status = "Facturada"))
                    previewQuote = null
                }
            }
        )
    }

    signingQuote?.let { q ->
        SignatureCaptureDialog(
            quote = q,
            lang = lang,
            onDismiss = { signingQuote = null },
            onSaveSignature = { sigData ->
                scope.launch {
                    db.quoteDao().update(
                        q.copy(
                            signatureData = sigData,
                            signedAt = System.currentTimeMillis(),
                            status = if (q.status == "Pendiente") "Aprobada" else q.status
                        )
                    )
                    signingQuote = null
                }
            }
        )
    }
}

@Composable
private fun QuotePreviewDialog(
    quote: QuoteEntity,
    lang: String,
    onDismiss: () -> Unit,
    onApprove: () -> Unit,
    onInvoice: () -> Unit
) {
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
    val dateFmt = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US) }
    val isSigned = quote.signatureData.isNotBlank()
    val scopeText = if (lang == "es") {
        quote.descriptionEs.ifBlank { quote.descriptionEn }
    } else {
        quote.descriptionEn.ifBlank { quote.descriptionEs }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${if (quote.status == "Facturada") tr(lang, "Invoice", "Factura") else tr(lang, "Estimate", "Cotización")} #${quote.id.toString().padStart(4, '0')}",
                    fontWeight = FontWeight.Bold
                )
                if (isSigned) {
                    AssistChip(
                        onClick = {},
                        label = { Text(tr(lang, "Signed", "Firmada"), color = MaterialTheme.colorScheme.secondary) }
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${tr(lang, "Customer", "Cliente")}: ${quote.clientName}", fontWeight = FontWeight.Bold)
                if (quote.clientPhone.isNotBlank()) Text("${tr(lang, "Phone", "Teléfono")}: ${quote.clientPhone}")
                if (quote.clientAddress.isNotBlank()) Text("${tr(lang, "Address", "Dirección")}: ${formatAddressSuggestion(quote.clientAddress)}")
                Text("${tr(lang, "Date", "Fecha")}: ${dateFmt.format(Date(quote.createdAt))}")
                HorizontalDivider()
                Text(tr(lang, "Included Services:", "Servicios Incluidos:"), fontWeight = FontWeight.Bold)
                Text(quote.serviceName)
                if (quote.extraMaterials > 0.0) {
                    Text(
                        text = "${tr(lang, "Extra Materials", "Materiales Extra")}: ${money.format(quote.extraMaterials)}",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (scopeText.isNotBlank()) {
                    HorizontalDivider()
                    Text(scopeText, style = MaterialTheme.typography.bodySmall)
                }
                if (quote.observations.isNotBlank()) {
                    Text("${tr(lang, "Notes", "Notas")}: ${quote.observations}", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Text(
                    text = "TOTAL: ${money.format(quote.total)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            if (quote.status == "Pendiente") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onApprove) {
                        Text(tr(lang, "Approve", "Aprobar"))
                    }
                    Button(onClick = onInvoice) {
                        Text(tr(lang, "Invoice", "Facturar"))
                    }
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(tr(lang, "Close", "Cerrar"))
                }
            }
        },
        dismissButton = {
            if (quote.status == "Pendiente") {
                TextButton(onClick = onDismiss) {
                    Text(tr(lang, "Close", "Cerrar"))
                }
            }
        }
    )
}

@Composable
private fun SignatureCaptureDialog(
    quote: QuoteEntity,
    lang: String,
    onDismiss: () -> Unit,
    onSaveSignature: (String) -> Unit
) {
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    val strokeColor = MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(lang, "Customer Signature", "Firma del Cliente")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(lang, "Sign inside the box below to approve #${quote.id.toString().padStart(4, '0')}:", "Firme dentro del recuadro para aprobar #${quote.id.toString().padStart(4, '0')}:"),
                    style = MaterialTheme.typography.bodySmall
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                        .onSizeChanged { boxSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset -> currentStroke = listOf(offset) },
                                onDrag = { change, _ -> currentStroke = currentStroke + change.position },
                                onDragEnd = {
                                    if (currentStroke.size >= 2) strokes = strokes + listOf(currentStroke)
                                    currentStroke = emptyList()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        (strokes + listOf(currentStroke)).forEach { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts[0].x, pts[0].y)
                                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                }
                                drawPath(
                                    path = path,
                                    color = strokeColor,
                                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
                TextButton(onClick = { strokes = emptyList(); currentStroke = emptyList() }) {
                    Text(tr(lang, "Clear Signature", "Limpiar Firma"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val w = boxSize.width.coerceAtLeast(1).toFloat()
                    val h = boxSize.height.coerceAtLeast(1).toFloat()
                    val serialized = strokes.joinToString(";") { stroke ->
                        stroke.joinToString("|") { pt ->
                            val nx = (pt.x / w).coerceIn(0f, 1f)
                            val ny = (pt.y / h).coerceIn(0f, 1f)
                            String.format(Locale.US, "%.4f,%.4f", nx, ny)
                        }
                    }
                    onSaveSignature(serialized)
                },
                enabled = strokes.isNotEmpty()
            ) {
                Text(tr(lang, "Save Signature", "Guardar Firma"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(lang, "Cancel", "Cancelar"))
            }
        }
    )
}

@Composable
private fun ClientsScreen(
    db: AppDatabase,
    clients: List<ClientEntity>,
    lang: String,
    onNewEstimateForClient: (ClientEntity) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var editingId by remember { mutableLongStateOf(0L) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (editingId == 0L) tr(lang, "Add New Client", "Agregar Nuevo Cliente") else tr(lang, "Edit Client", "Editar Cliente"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(tr(lang, "Client Name", "Nombre del Cliente")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text(tr(lang, "Phone (XXX) XXX-XXXX", "Teléfono (XXX) XXX-XXXX")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(tr(lang, "Email (for PDF delivery)", "Email (para envío de PDF)")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text(tr(lang, "Job Address", "Dirección de Obra")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                if (name.isNotBlank()) {
                    scope.launch {
                        val entity = ClientEntity(
                            id = editingId,
                            name = name.trim(),
                            phone = phone.trim(),
                            email = email.trim(),
                            address = formatAddressSuggestion(address)
                        )
                        if (editingId == 0L) db.clientDao().insert(entity) else db.clientDao().update(entity)
                        editingId = 0L
                        name = ""
                        phone = ""
                        email = ""
                        address = ""
                    }
                }
            },
            enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(tr(lang, "Save Client", "Guardar Cliente"))
        }

        HorizontalDivider()

        Text(
            text = tr(lang, "Saved Clients (${clients.size})", "Clientes Guardados (${clients.size})"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        clients.forEach { c ->
            Card {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(c.name, fontWeight = FontWeight.Bold)
                        if (c.phone.isNotBlank()) Text(c.phone, style = MaterialTheme.typography.bodySmall)
                        if (c.address.isNotBlank()) Text(formatAddressSuggestion(c.address), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row {
                        IconButton(onClick = { onNewEstimateForClient(c) }) {
                            Icon(Icons.Default.Calculate, contentDescription = "Estimate", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            editingId = c.id
                            name = c.name
                            phone = c.phone
                            email = c.email
                            address = c.address
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = { scope.launch { db.clientDao().delete(c) } }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BusinessOverviewScreen(
    quotes: List<QuoteEntity>,
    appointments: List<AppointmentEntity>,
    settings: AppSettingsEntity,
    lang: String
) {
    val context = LocalContext.current
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
    var period by remember { mutableStateOf("MONTH") }

    val now = System.currentTimeMillis()
    val startMs = remember(period) {
        val cal = Calendar.getInstance()
        when (period) {
            "WEEK" -> cal.add(Calendar.DAY_OF_YEAR, -7)
            "MONTH" -> cal.set(Calendar.DAY_OF_MONTH, 1)
            "6M" -> cal.add(Calendar.MONTH, -6)
            else -> cal.timeInMillis = 0L
        }
        cal.timeInMillis
    }

    val filteredQuotes = remember(quotes, startMs) { quotes.filter { it.createdAt >= startMs } }
    val invoiced = filteredQuotes.filter { it.status == "Facturada" }.sumOf { it.total }
    val approved = filteredQuotes.filter { it.status == "Aprobada" }.sumOf { it.total }
    val pending = filteredQuotes.filter { it.status == "Pendiente" }.sumOf { it.total }
    val periodAppts = remember(appointments, startMs) { appointments.filter { it.scheduledAt >= startMs } }
    val completedJobs = periodAppts.count { it.status == "Completada" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr(lang, "Business Overview", "Resumen del Negocio"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Button(onClick = {
                val periodLabel = when (period) {
                    "WEEK" -> tr(lang, "This Week", "Esta Semana")
                    "MONTH" -> tr(lang, "This Month", "Este Mes")
                    "6M" -> tr(lang, "Last 6 Months", "Últimos 6 Meses")
                    else -> tr(lang, "All Time", "Histórico Total")
                }
                val pdf = BusinessReportPdf.create(
                    context = context,
                    periodLabel = periodLabel,
                    quotes = filteredQuotes,
                    appointments = periodAppts,
                    brandName = settings.businessName,
                    companyLicense = settings.electricalLicense,
                    companyPhone = settings.companyPhone,
                    languageCode = lang
                )
                pdf.uri?.let { uri ->
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(share, pdf.fileName))
                }
            }) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr(lang, "Export PDF", "Exportar PDF"))
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "WEEK" to tr(lang, "This Week", "Esta Semana"),
                "MONTH" to tr(lang, "This Month", "Este Mes"),
                "6M" to tr(lang, "Last 6 Months", "Últimos 6 Meses"),
                "ALL" to tr(lang, "All Time", "Todo")
            ).forEach { (key, label) ->
                FilterChip(
                    selected = period == key,
                    onClick = { period = key },
                    label = { Text(label) }
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(tr(lang, "Invoiced", "Facturado"), money.format(invoiced), Modifier.weight(1f))
            MetricTile(tr(lang, "Approved", "Aprobado"), money.format(approved), Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(tr(lang, "Pending", "Pendiente"), money.format(pending), Modifier.weight(1f))
            MetricTile(tr(lang, "Completed Jobs", "Trabajos Completados"), "$completedJobs / ${periodAppts.size}", Modifier.weight(1f))
        }
    }
}

@Composable
private fun SettingsScreen(
    db: AppDatabase,
    settings: AppSettingsEntity,
    quotes: List<QuoteEntity>,
    clients: List<ClientEntity>,
    appointments: List<AppointmentEntity>,
    lang: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var businessName by remember(settings) { mutableStateOf(settings.businessName) }
    var license by remember(settings) { mutableStateOf(settings.electricalLicense) }
    var phone by remember(settings) { mutableStateOf(settings.companyPhone) }
    var startAddress by remember(settings) { mutableStateOf(settings.defaultStartAddress) }
    var leadRate by remember(settings) { mutableStateOf(settings.leadRate.toString()) }
    var helperRate by remember(settings) { mutableStateOf(settings.helperRate.toString()) }
    var reservePct by remember(settings) { mutableStateOf(settings.reservePercent.toString()) }
    var overhead by remember(settings) { mutableStateOf(settings.overheadPerHour.toString()) }
    var marginPct by remember(settings) { mutableStateOf(settings.targetMarginPercent.toString()) }
    var minVisit by remember(settings) { mutableStateOf(settings.minimumVisitCharge.toString()) }
    var applyMin by remember(settings) { mutableStateOf(settings.applyMinimumVisitCharge) }

    val permissionList = remember {
        buildList {
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }
    var permTick by remember { mutableIntStateOf(0) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permTick++
    }

    val logoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val outFile = File(context.filesDir, "company_logo.png")
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, tr(lang, "Logo updated", "Logo actualizado"), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val root = JSONObject().apply {
                    put("quotes", JSONArray().apply {
                        quotes.forEach { q ->
                            put(JSONObject().apply {
                                put("clientName", q.clientName)
                                put("clientPhone", q.clientPhone)
                                put("clientEmail", q.clientEmail)
                                put("clientAddress", q.clientAddress)
                                put("serviceName", q.serviceName)
                                put("descriptionEn", q.descriptionEn)
                                put("descriptionEs", q.descriptionEs)
                                put("observations", q.observations)
                                put("quantity", q.quantity)
                                put("multiplier", q.multiplier)
                                put("extraMaterials", q.extraMaterials)
                                put("total", q.total)
                                put("status", q.status)
                                put("createdAt", q.createdAt)
                                put("signatureData", q.signatureData)
                                put("signedAt", q.signedAt)
                            })
                        }
                    })
                    put("clients", JSONArray().apply {
                        clients.forEach { c ->
                            put(JSONObject().apply {
                                put("name", c.name)
                                put("phone", c.phone)
                                put("email", c.email)
                                put("address", c.address)
                            })
                        }
                    })
                    put("appointments", JSONArray().apply {
                        appointments.forEach { a ->
                            put(JSONObject().apply {
                                put("clientName", a.clientName)
                                put("clientPhone", a.clientPhone)
                                put("clientAddress", a.clientAddress)
                                put("workSummary", a.workSummary)
                                put("scheduledAt", a.scheduledAt)
                                put("durationMinutes", a.durationMinutes)
                                put("status", a.status)
                            })
                        }
                    })
                }
                context.contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray()) }
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, tr(lang, "Backup exported", "Respaldo exportado"), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (raw.isNotBlank()) {
                    val root = JSONObject(raw)
                    root.optJSONArray("clients")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            db.clientDao().insert(
                                ClientEntity(
                                    name = o.optString("name"),
                                    phone = o.optString("phone"),
                                    email = o.optString("email"),
                                    address = o.optString("address")
                                )
                            )
                        }
                    }
                    root.optJSONArray("quotes")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            db.quoteDao().insert(
                                QuoteEntity(
                                    clientName = o.optString("clientName"),
                                    clientPhone = o.optString("clientPhone"),
                                    clientEmail = o.optString("clientEmail"),
                                    clientAddress = o.optString("clientAddress"),
                                    serviceName = o.optString("serviceName"),
                                    descriptionEn = o.optString("descriptionEn"),
                                    descriptionEs = o.optString("descriptionEs"),
                                    observations = o.optString("observations"),
                                    quantity = o.optDouble("quantity", 1.0),
                                    multiplier = o.optDouble("multiplier", 1.0),
                                    extraMaterials = o.optDouble("extraMaterials", 0.0),
                                    total = o.optDouble("total", 0.0),
                                    status = o.optString("status", "Pendiente"),
                                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                    signatureData = o.optString("signatureData"),
                                    signedAt = o.optLong("signedAt", 0L)
                                )
                            )
                        }
                    }
                    root.optJSONArray("appointments")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            db.appointmentDao().insert(
                                AppointmentEntity(
                                    clientName = o.optString("clientName"),
                                    clientPhone = o.optString("clientPhone"),
                                    clientAddress = o.optString("clientAddress"),
                                    workSummary = o.optString("workSummary"),
                                    scheduledAt = o.optLong("scheduledAt", System.currentTimeMillis()),
                                    durationMinutes = o.optInt("durationMinutes", 60),
                                    status = o.optString("status", "Programada")
                                )
                            )
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, tr(lang, "Backup restored", "Respaldo restaurado"), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(tr(lang, "Display & Contrast Theme", "Tema y Contraste de Pantalla"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "auto" to tr(lang, "Auto", "Auto"),
                "light" to tr(lang, "Light", "Claro"),
                "dark" to tr(lang, "Dark", "Oscuro")
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = settings.themeMode == mode,
                    onClick = { scope.launch { db.settingsDao().saveSettings(settings.copy(themeMode = mode)) } },
                    label = { Text(label) }
                )
            }
        }

        Text(tr(lang, "Brand Identity & Logo (PDF)", "Identidad de Marca y Logo (PDF)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(
                painter = painterResource(id = R.drawable.apexbid_icon),
                contentDescription = "Brand Logo",
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
            )
            OutlinedButton(onClick = { logoLauncher.launch("image/*") }) {
                Text(tr(lang, "Change Image", "Cambiar Imagen"))
            }
        }

        OutlinedTextField(value = businessName, onValueChange = { businessName = it }, label = { Text(tr(lang, "Business Name (App & PDF)", "Nombre Comercial (App y PDF)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = license, onValueChange = { license = it }, label = { Text(tr(lang, "Electrical License (optional on PDF)", "Licencia Eléctrica (opcional en PDF)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(tr(lang, "Company Phone (XXX) XXX-XXXX", "Teléfono de Empresa")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = startAddress, onValueChange = { startAddress = it }, label = { Text(tr(lang, "Default Starting Address (Daily Routes)", "Dirección Base de Salida (Rutas)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Text(tr(lang, "Device Permissions & Privacy", "Permisos del Dispositivo y Privacidad"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { permLauncher.launch(permissionList.toTypedArray()) }, modifier = Modifier.weight(1f)) {
                Text(tr(lang, "Enable Permissions", "Activar Permisos"))
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    context.startActivity(intent)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(tr(lang, "Android Settings", "Ajustes Android"))
            }
        }

        Text(tr(lang, "Pricing Configuration", "Configuración de Tarifas"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = leadRate, onValueChange = { leadRate = it }, label = { Text(tr(lang, "Lead Electrician $/hr", "Electricista Principal $/hr")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = helperRate, onValueChange = { helperRate = it }, label = { Text(tr(lang, "Helper $/hr", "Ayudante $/hr")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = reservePct, onValueChange = { reservePct = it }, label = { Text(tr(lang, "Additional Reserve (%)", "Reserva Adicional (%)")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = overhead, onValueChange = { overhead = it }, label = { Text(tr(lang, "Overhead $/hr", "Gastos Fijos $/hr")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = marginPct, onValueChange = { marginPct = it }, label = { Text(tr(lang, "Target Margin (%)", "Margen Objetivo (%)")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = minVisit, onValueChange = { minVisit = it }, label = { Text(tr(lang, "Minimum Visit Charge ($)", "Cargo Mínimo por Visita ($)")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr(lang, "Apply minimum visit charge automatically", "Aplicar cargo mínimo automáticamente"),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = applyMin, onCheckedChange = { applyMin = it })
        }

        val crewCost = (leadRate.toDoubleOrNull() ?: 0.0) + (helperRate.toDoubleOrNull() ?: 0.0) + (overhead.toDoubleOrNull() ?: 0.0)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(tr(lang, "Calculation Preview", "Vista Previa de Cálculo"), style = MaterialTheme.typography.labelMedium)
                Text(
                    text = "${tr(lang, "Crew Operating Cost", "Costo Operativo Cuadrilla")}: $${String.format(Locale.US, "%.2f", crewCost)}/hr",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Button(
            onClick = {
                scope.launch {
                    db.settingsDao().saveSettings(
                        settings.copy(
                            businessName = businessName.trim().ifBlank { "ApexBid" },
                            electricalLicense = license.trim(),
                            companyPhone = phone.trim(),
                            defaultStartAddress = formatAddressSuggestion(startAddress),
                            leadRate = leadRate.toDoubleOrNull() ?: settings.leadRate,
                            helperRate = helperRate.toDoubleOrNull() ?: settings.helperRate,
                            reservePercent = reservePct.toDoubleOrNull() ?: settings.reservePercent,
                            overheadPerHour = overhead.toDoubleOrNull() ?: settings.overheadPerHour,
                            targetMarginPercent = marginPct.toDoubleOrNull() ?: settings.targetMarginPercent,
                            minimumVisitCharge = minVisit.toDoubleOrNull() ?: settings.minimumVisitCharge,
                            applyMinimumVisitCharge = applyMin
                        )
                    )
                    Toast.makeText(context, tr(lang, "Settings saved", "Ajustes guardados"), Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(tr(lang, "Save Settings", "Guardar Ajustes"), fontWeight = FontWeight.Bold)
        }

        HorizontalDivider()

        Text(tr(lang, "Local Data Backup (JSON)", "Respaldo Local de Datos (JSON)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { exportLauncher.launch("ApexBid_Backup_${System.currentTimeMillis() % 100000}.json") },
                modifier = Modifier.weight(1f)
            ) {
                Text(tr(lang, "Export JSON", "Exportar JSON"))
            }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json")) },
                modifier = Modifier.weight(1f)
            ) {
                Text(tr(lang, "Import JSON", "Importar JSON"))
            }
        }
    }
}

private fun isSameDay(aMillis: Long, bMillis: Long): Boolean {
    val c1 = Calendar.getInstance().apply { timeInMillis = aMillis }
    val c2 = Calendar.getInstance().apply { timeInMillis = bMillis }
    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
        c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
}

private fun formatNumberClean(v: Double): String {
    val rounded = (v * 100.0).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}
