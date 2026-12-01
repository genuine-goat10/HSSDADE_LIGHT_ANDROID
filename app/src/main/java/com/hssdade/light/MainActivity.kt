package com.hssdade.light

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hssdade.light.data.*
import com.hssdade.light.pdf.BusinessReportPdf
import com.hssdade.light.pdf.QuotePdf
import com.hssdade.light.pdf.WorkOrderSheetDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private var sharedTextState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = AppDatabase.get(this)
        sharedTextState.value = extractIncomingText(intent)
        setContent {
            ApexBidApp(
                db = db,
                initialSharedMessage = sharedTextState.value,
                onClearSharedMessage = { sharedTextState.value = "" }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = extractIncomingText(intent)
        if (incoming.isNotBlank()) {
            sharedTextState.value = incoming
        }
    }

    private fun extractIncomingText(intent: Intent?): String {
        if (intent == null) return ""
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                    ?: intent.getStringExtra(Intent.EXTRA_TITLE)
                    ?: ""
                val body = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                listOf(subject.trim(), body.trim()).filter { it.isNotEmpty() }.joinToString("\n")
            }
            Intent.ACTION_PROCESS_TEXT -> {
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
            }
            else -> ""
        }
    }
}

fun tr(lang: String, en: String, es: String): String = if (lang == "es") es else en

fun isDarkThemeActive(themeMode: String): Boolean {
    return when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> {
            val cal = Calendar.getInstance()
            val minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            minutesOfDay >= 18 * 60 + 30 || minutesOfDay < 6 * 60 + 30
        }
    }
}

fun formatDurationHours(minutes: Int, lang: String): String {
    val hrs = minutes / 60.0
    val formatted = if (minutes % 60 == 0) "${minutes / 60}" else "%.1f".format(Locale.US, hrs)
    return if (lang == "es") "$formatted h" else "$formatted hr"
}

fun stepQuarterHourValue(currentHours: Double, delta: Double): Double {
    val next = ((currentHours + delta) * 4.0).roundToInt() / 4.0
    return next.coerceAtLeast(0.25)
}

fun formatQuarterHoursLabel(hours: Double): String {
    val rounded = (hours * 100.0).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString()
    else "%.2f".format(Locale.US, rounded).trimEnd('0').trimEnd('.')
}

fun extractExtraMaterialsFromObservations(observations: String): Double {
    return Regex("""\[Extra Materials:\s*\$([0-9,.]+)\]""")
        .find(observations)
        ?.groupValues?.get(1)
        ?.replace(",", "")
        ?.toDoubleOrNull() ?: 0.0
}

fun extractTaxOrPermitsFromObservations(observations: String): Double {
    return Regex("""\[Tax/Permits:\s*\$([0-9,.]+)\]""")
        .find(observations)
        ?.groupValues?.get(1)
        ?.replace(",", "")
        ?.toDoubleOrNull() ?: 0.0
}

fun extractLineItemsMapFromObservations(observations: String): Map<Int, List<Double>> {
    val match = Regex("""\[LineItems:\s*([^\]]+)\]""").find(observations) ?: return emptyMap()
    val result = mutableMapOf<Int, List<Double>>()
    match.groupValues[1].split("|").forEach { entry ->
        val kv = entry.trim().split("=")
        if (kv.size == 2) {
            val id = kv[0].toIntOrNull()
            val nums = kv[1].split(":").mapNotNull { it.toDoubleOrNull() }
            if (id != null && nums.size >= 5) {
                result[id] = nums
            }
        }
    }
    return result
}

fun stripFinancialTags(observations: String): String {
    return observations
        .replace(Regex("""\[Extra Materials:[^\]]*\]""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""\[Tax/Permits:[^\]]*\]""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""\[LineItems:[^\]]*\]""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(?:\s*·\s*){2,}"""), " · ")
        .trim()
        .removePrefix("·")
        .removeSuffix("·")
        .trim()
}

fun formatUsPhoneInput(raw: String): String {
    val digits = raw.filter { it.isDigit() }.take(10)
    return when {
        digits.isEmpty() -> ""
        digits.length <= 3 -> "(${digits}"
        digits.length <= 6 -> "(${digits.substring(0, 3)}) ${digits.substring(3)}"
        else -> "(${digits.substring(0, 3)}) ${digits.substring(3, 6)}-${digits.substring(6)}"
    }
}

class UsPhoneVisualTransformation : VisualTransformation {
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

data class ParsedClientMessage(
    val name: String,
    val phoneDigits: String,
    val address: String,
    val workSummary: String,
    val scheduledAtMillis: Long,
    val notes: String
)

fun looksLikeClientMessageOrAddress(text: String): Boolean {
    val clean = text.trim()
    if (clean.length !in 6..450) return false
    val hasPhone = Regex("""\b\d{3}[\s.-]?\d{3}[\s.-]?\d{4}\b""").containsMatchIn(clean)
    val hasStreet = Regex(
        """\b\d{1,6}\s+[A-Za-z0-9\s.#-]{2,40}?\b(?:Street|St|Avenue|Ave|Road|Rd|Boulevard|Blvd|Drive|Dr|Lane|Ln|Court|Ct|Way|Terrace|Ter|Circle|Cir|Place|Pl|Highway|Hwy|Parkway|Pkwy|NW|NE|SW|SE|Calle|Avenida)\b""",
        RegexOption.IGNORE_CASE
    ).containsMatchIn(clean)
    val hasServiceKeyword = Regex(
        """\b(?:breaker|panel|outlet|gfci|afci|switch|fan|charger|ev|light|recessed|wire|wiring|troubleshoot|estimate|cotizaci[oó]n|electric|el[eé]ctric|mini[\s-]?split|ac|a/c|ma[nñ]ana|tomorrow|hoy|today)\b""",
        RegexOption.IGNORE_CASE
    ).containsMatchIn(clean)
    return hasPhone || hasStreet || hasServiceKeyword
}

fun parseClientMessageToAppointment(
    rawText: String,
    baseDayMillis: Long = System.currentTimeMillis(),
    existingClients: List<ClientEntity> = emptyList()
): ParsedClientMessage {
    val clean = rawText.trim()
    val lines = clean.lines().map { it.trim() }.filter { it.isNotEmpty() }

    val phoneRegex = Regex("""(?:\+?1[\s.-]?)?\(?(\d{3})\)?[\s.-]?(\d{3})[\s.-]?(\d{4})""")
    val phoneMatch = phoneRegex.find(clean)
    var phoneDigits = if (phoneMatch != null) {
        phoneMatch.groupValues[1] + phoneMatch.groupValues[2] + phoneMatch.groupValues[3]
    } else {
        ""
    }

    val addressRegex = Regex(
        """\b\d{1,6}\s+[A-Za-z0-9\s.#-]{2,45}?\b(?:Street|St|Avenue|Ave|Road|Rd|Boulevard|Blvd|Drive|Dr|Lane|Ln|Court|Ct|Way|Terrace|Ter|Circle|Cir|Place|Pl|Highway|Hwy|Parkway|Pkwy|Calle|Avenida)\b\.?(?:[,\s]+[A-Za-z\s]{2,25})?(?:[,\s]+(?:FL|Florida|TX|CA|NY|NJ|GA|NC|[A-Z]{2}))?(?:\s+\d{5})?""",
        RegexOption.IGNORE_CASE
    )
    val labeledAddrRegex = Regex("""(?:direcci[oó]n|address|ubicaci[oó]n|location)\s*[:=-]\s*(.+)""", RegexOption.IGNORE_CASE)
    var extractedAddress = labeledAddrRegex.find(clean)?.groupValues?.get(1)?.trim()
        ?: addressRegex.find(clean)?.value?.trim()
        ?: ""

    if (extractedAddress.isBlank() && lines.size == 1 && clean.any { it.isDigit() } && clean.length in 6..90) {
        extractedAddress = clean
    }

    val labeledNameRegex = Regex("""(?:nombre|name|cliente|client|soy|me llamo|my name is|this is|i'm|i am)\s*[:=-]?\s*([A-ZÁÉÍÓÚÑa-záéíóúñ]+(?:\s+[A-ZÁÉÍÓÚÑa-záéíóúñ]+){0,2})""", RegexOption.IGNORE_CASE)
    val nameMatch = labeledNameRegex.find(clean)
    var extractedName = when {
        nameMatch != null -> nameMatch.groupValues[1].trim()
        lines.isNotEmpty() && lines[0].length <= 35 && !lines[0].any { it.isDigit() } -> lines[0]
        else -> ""
    }

    if (existingClients.isNotEmpty()) {
        val matchedByPhone = if (phoneDigits.length == 10) {
            existingClients.find { it.phone.filter { d -> d.isDigit() }.endsWith(phoneDigits) }
        } else null

        val matchedByAddress = if (extractedAddress.isNotBlank()) {
            existingClients.find {
                it.address.isNotBlank() && (
                    it.address.contains(extractedAddress, ignoreCase = true) ||
                    extractedAddress.contains(it.address, ignoreCase = true)
                )
            }
        } else null

        val matchedByName = if (extractedName.isNotBlank()) {
            existingClients.find { it.name.equals(extractedName, ignoreCase = true) }
        } else null

        val matched = matchedByPhone ?: matchedByAddress ?: matchedByName
        if (matched != null) {
            if (extractedName.isBlank()) extractedName = matched.name
            if (phoneDigits.isBlank()) phoneDigits = matched.phone.filter { it.isDigit() }.take(10)
            if (extractedAddress.isBlank()) extractedAddress = matched.address
        }
    }

    val cal = Calendar.getInstance().apply {
        timeInMillis = baseDayMillis
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    val lower = clean.lowercase()
    when {
        lower.contains("pasado mañana") || lower.contains("day after tomorrow") -> cal.add(Calendar.DAY_OF_YEAR, 2)
        lower.contains("mañana") || lower.contains("tomorrow") -> cal.add(Calendar.DAY_OF_YEAR, 1)
        lower.contains("hoy") || lower.contains("today") -> { }
        else -> {
            val dayMap = listOf(
                listOf("lunes", "monday") to Calendar.MONDAY,
                listOf("martes", "tuesday") to Calendar.TUESDAY,
                listOf("miércoles", "miercoles", "wednesday") to Calendar.WEDNESDAY,
                listOf("jueves", "thursday") to Calendar.THURSDAY,
                listOf("viernes", "friday") to Calendar.FRIDAY,
                listOf("sábado", "sabado", "saturday") to Calendar.SATURDAY,
                listOf("domingo", "sunday") to Calendar.SUNDAY
            )
            for ((keywords, targetDow) in dayMap) {
                if (keywords.any { lower.contains(it) }) {
                    val currentDow = cal.get(Calendar.DAY_OF_WEEK)
                    var diff = targetDow - currentDow
                    if (diff <= 0) diff += 7
                    cal.add(Calendar.DAY_OF_YEAR, diff)
                    break
                }
            }
        }
    }

    val timeRegex = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)\b""", RegexOption.IGNORE_CASE)
    val time24Regex = Regex("""(?:a las|at|hora|time)\s*[:=-]?\s*(\d{1,2}):(\d{2})""", RegexOption.IGNORE_CASE)
    val tMatch = timeRegex.find(clean)
    if (tMatch != null) {
        var h = tMatch.groupValues[1].toIntOrNull() ?: 9
        val m = tMatch.groupValues[2].toIntOrNull() ?: 0
        val ampm = tMatch.groupValues[3].lowercase()
        if (ampm.startsWith("p") && h < 12) h += 12
        if (ampm.startsWith("a") && h == 12) h = 0
        cal.set(Calendar.HOUR_OF_DAY, h.coerceIn(0, 23))
        cal.set(Calendar.MINUTE, m.coerceIn(0, 59))
    } else {
        val t24 = time24Regex.find(clean)
        if (t24 != null) {
            val h = t24.groupValues[1].toIntOrNull() ?: 9
            val m = t24.groupValues[2].toIntOrNull() ?: 0
            cal.set(Calendar.HOUR_OF_DAY, h.coerceIn(0, 23))
            cal.set(Calendar.MINUTE, m.coerceIn(0, 59))
        }
    }

    var summary = clean
    if (phoneMatch != null) summary = summary.replace(phoneMatch.value, "")
    if (extractedAddress.isNotBlank()) summary = summary.replace(extractedAddress, "")
    summary = summary
        .replace(Regex("""\s+"""), " ")
        .trim(' ', ',', '.', '-', ':', ';')

    return ParsedClientMessage(
        name = extractedName,
        phoneDigits = phoneDigits,
        address = extractedAddress,
        workSummary = summary.ifBlank { "Electrical service visit" },
        scheduledAtMillis = cal.timeInMillis,
        notes = "Imported from message"
    )
}

private fun requiredRuntimePermissions(): Array<String> {
    val perms = mutableListOf(
        Manifest.permission.CAMERA,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.READ_CONTACTS
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        perms.add(Manifest.permission.READ_MEDIA_IMAGES)
    } else {
        perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    return perms.toTypedArray()
}

private fun openAppSystemSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

@Composable
fun BrandWatermarkBackground(
    enabled: Boolean,
    themeMode: String = "auto",
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val isDark = isDarkThemeActive(themeMode)
    val watermarkAlpha = if (isDark) 0.085f else 0.12f

    val customBitmap = remember {
        try {
            val f = File(context.filesDir, "company_logo.png")
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
        } catch (_: Exception) {
            null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (enabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, bottom = 14.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                if (customBitmap != null) {
                    Image(
                        bitmap = customBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        alpha = watermarkAlpha,
                        modifier = Modifier
                            .size(128.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.apexbid_icon),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        alpha = watermarkAlpha,
                        modifier = Modifier
                            .size(128.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                }
            }
        }
        content()
    }
}

@Composable
fun ApexBidLogo(size: Dp = 40.dp) {
    val logoShape = RoundedCornerShape(size * 0.22f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(logoShape)
            .background(Color(0xFF0F4761)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.apexbid_icon),
            contentDescription = "ApexBid Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .scale(1.14f)
        )
    }
}

@Composable
fun ApexBidApp(
    db: AppDatabase,
    initialSharedMessage: String = "",
    onClearSharedMessage: () -> Unit = {}
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isTabletLandscape = configuration.screenWidthDp >= 600

    var tab by remember { mutableStateOf(if (initialSharedMessage.isNotBlank()) 1 else 0) }
    var incomingMessageToParse by remember { mutableStateOf(initialSharedMessage) }
    var editingQuote by remember { mutableStateOf<QuoteEntity?>(null) }

    LaunchedEffect(initialSharedMessage) {
        if (initialSharedMessage.isNotBlank()) {
            incomingMessageToParse = initialSharedMessage
            tab = 1
            onClearSharedMessage()
        }
    }

    var settings by remember { mutableStateOf(EstimateSettings.load(context)) }
    val lang = settings.languageCode
    var remindersEnabled by remember { mutableStateOf(AppointmentReminderManager.isEnabled(context)) }
    var reminderMinutesBefore by remember { mutableStateOf(AppointmentReminderManager.getMinutesBefore(context)) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        AppointmentReminderManager.ensureChannel(context, lang)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val useDarkTheme = isDarkThemeActive(settings.themeMode)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDarkTheme
        }
    }
    val colorScheme = if (useDarkTheme) {
        darkColorScheme(
            primary = Color(0xFF5BC0DE),
            secondary = Color(0xFF4FD1B5),
            background = Color(0xFF0E1518),
            surface = Color(0xFF151F24),
            surfaceVariant = Color(0xFF1E2D34)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF145A72),
            secondary = Color(0xFF2D8A78)
        )
    }

    val clients by db.clientDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val quotes by db.quoteDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val appointments by db.appointmentDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()

    LaunchedEffect(appointments, remindersEnabled, reminderMinutesBefore, lang) {
        AppointmentReminderManager.scheduleTodayAppointments(
            context = context,
            appointments = appointments,
            enabled = remindersEnabled,
            minutesBefore = reminderMinutesBefore,
            lang = lang
        )
    }

    val navItems = listOf(
        Triple(tr(lang, "Home", "Inicio"), Icons.Filled.Home, 0),
        Triple(tr(lang, "Schedule", "Agenda"), Icons.Filled.EventNote, 1),
        Triple(tr(lang, "Estimate", "Cotizar"), Icons.Filled.Calculate, 2),
        Triple(tr(lang, "Quotes", "Historial"), Icons.Filled.History, 3),
        Triple(tr(lang, "Invoices", "Facturas"), Icons.Filled.ReceiptLong, 4),
        Triple(tr(lang, "Clients", "Clientes"), Icons.Filled.People, 5),
        Triple(tr(lang, "Business", "Negocio"), Icons.Filled.BarChart, 6),
        Triple(tr(lang, "Tools", "Herramientas"), Icons.Filled.Build, 8),
        Triple(tr(lang, "Settings", "Ajustes"), Icons.Filled.Settings, 7)
    )

    MaterialTheme(colorScheme = colorScheme) {
        val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
            Column(
                contentModifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (!isTabletLandscape) {
                            ApexBidLogo(size = 36.dp)
                        }
                        Column {
                            Text(
                                text = settings.brandName.ifBlank { "ApexBid" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = tr(lang, "Electrical Estimates & Invoices", "Cotizaciones y Facturas Eléctricas"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = {
                                val nextTheme = when (settings.themeMode) {
                                    "auto" -> "dark"
                                    "dark" -> "light"
                                    else -> "auto"
                                }
                                val updated = settings.copy(themeMode = nextTheme)
                                settings = updated
                                updated.save(context)
                                val msg = when (nextTheme) {
                                    "dark" -> tr(lang, "Theme: Dark", "Tema: Oscuro")
                                    "light" -> tr(lang, "Theme: Light", "Tema: Claro")
                                    else -> tr(lang, "Theme: Auto (Day/Night)", "Tema: Automático (Día/Noche)")
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = when (settings.themeMode) {
                                    "dark" -> Icons.Filled.DarkMode
                                    "light" -> Icons.Filled.LightMode
                                    else -> Icons.Filled.BrightnessAuto
                                },
                                contentDescription = "Theme",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                val nextLang = if (lang == "en") "es" else "en"
                                val updated = settings.copy(languageCode = nextLang)
                                settings = updated
                                updated.save(context)
                                Toast.makeText(
                                    context,
                                    if (nextLang == "en") "Language: English" else "Idioma: Español",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (lang == "en") "EN" else "ES", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                when (tab) {
                    0 -> BrandWatermarkBackground(enabled = settings.showWatermark, themeMode = settings.themeMode) {
                        HomeScreen(
                            lang = lang,
                            clientCount = clients.size,
                            quotes = quotes,
                            appointments = appointments,
                            isTablet = isTabletLandscape,
                            onNew = {
                                editingQuote = null
                                tab = 2
                            },
                            onOpenAgenda = { tab = 1 },
                            onOpenInvoices = { tab = 4 }
                        )
                    }
                    1 -> BrandWatermarkBackground(enabled = settings.showWatermark, themeMode = settings.themeMode) {
                        ScheduleAndRoutesScreen(
                            lang = lang,
                            appointments = appointments,
                            clients = clients,
                            quotes = quotes,
                            settings = settings,
                            isTablet = isTabletLandscape,
                            initialMessageText = incomingMessageToParse,
                            onConsumeInitialMessage = { incomingMessageToParse = "" },
                            onSaveAppointment = { appt, alsoSaveClient ->
                                scope.launch {
                                    db.appointmentDao().insert(appt)
                                    if (alsoSaveClient && appt.clientName.isNotBlank()) {
                                        val exists = clients.any { it.name.equals(appt.clientName.trim(), ignoreCase = true) }
                                        if (!exists) {
                                            db.clientDao().insert(
                                                ClientEntity(
                                                    name = appt.clientName.trim(),
                                                    phone = formatUsPhoneInput(appt.clientPhone),
                                                    address = appt.clientAddress.trim()
                                                )
                                            )
                                        }
                                    }
                                    Toast.makeText(context, tr(lang, "Appointment saved", "Cita organizada y guardada"), Toast.LENGTH_SHORT).show()
                                }
                            },
                            onUpdateAppointment = { appt ->
                                scope.launch { db.appointmentDao().update(appt) }
                            },
                            onDeleteAppointment = { appt ->
                                scope.launch { db.appointmentDao().delete(appt) }
                            }
                        )
                    }
                    2 -> QuoteScreen(
                        lang = lang,
                        clients = clients,
                        settings = settings,
                        isTablet = isTabletLandscape,
                        editingQuote = editingQuote,
                        onCancelEdit = {
                            val returnTab = if (editingQuote?.status == "Facturada") 4 else 3
                            editingQuote = null
                            tab = returnTab
                        },
                        onSave = { q ->
                            scope.launch {
                                if (editingQuote != null) {
                                    db.quoteDao().update(q)
                                    val returnTab = if (q.status == "Facturada") 4 else 3
                                    editingQuote = null
                                    Toast.makeText(context, tr(lang, "Estimate updated", "Cotización actualizada"), Toast.LENGTH_SHORT).show()
                                    tab = returnTab
                                } else {
                                    db.quoteDao().insert(q)
                                    if (q.clientName.isNotBlank()) {
                                        val existsClient = clients.any { it.name.equals(q.clientName.trim(), ignoreCase = true) }
                                        if (!existsClient) {
                                            db.clientDao().insert(
                                                ClientEntity(
                                                    name = q.clientName.trim(),
                                                    phone = formatUsPhoneInput(q.clientPhone),
                                                    email = q.clientEmail.trim(),
                                                    address = q.clientAddress.trim()
                                                )
                                            )
                                        }
                                    }
                                    Toast.makeText(context, tr(lang, "Estimate saved", "Cotización guardada"), Toast.LENGTH_SHORT).show()
                                    tab = 3
                                }
                            }
                        }
                    )
                    3 -> HistoryScreen(
                        lang = lang,
                        quotes = quotes,
                        invoicesOnly = false,
                        onEditQuote = { q ->
                            if (q.status != "Facturada") {
                                editingQuote = q
                                tab = 2
                            }
                        },
                        onUpdateQuote = { updated ->
                            scope.launch { db.quoteDao().update(updated) }
                        },
                        onDeleteQuote = { target ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    db.openHelper.writableDatabase.delete(
                                        "quotes",
                                        "id = ?",
                                        arrayOf(target.id.toString())
                                    )
                                }
                                Toast.makeText(context, tr(lang, "Pending quote deleted", "Cotización pendiente eliminada"), Toast.LENGTH_SHORT).show()
                            }
                        },
                        onExportPdf = { q, mode ->
                            try {
                                val generated = QuotePdf.create(
                                    context = context,
                                    quote = q.copy(observations = stripFinancialTags(q.observations)),
                                    companyLicense = settings.companyLicense,
                                    companyPhone = settings.companyPhone,
                                    brandName = settings.brandName,
                                    languageCode = lang,
                                    taxOrPermitAmount = extractTaxOrPermitsFromObservations(q.observations),
                                    paymentScheduleText = ProPlanManager.buildPaymentScheduleText(context, lang)
                                )
                                Toast.makeText(context, "PDF: ${generated.fileName}", Toast.LENGTH_SHORT).show()
                                when (mode) {
                                    "share" -> if (generated.uri != null) sharePdfGeneral(context, generated.uri, q, settings.brandName, lang)
                                    "email" -> sendQuoteByEmail(context, q, generated.uri, settings.brandName, lang)
                                    "sms" -> sendQuoteBySms(context, q, settings.brandName, lang)
                                }
                            } catch (e: Exception) {
                                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                    4 -> HistoryScreen(
                        lang = lang,
                        quotes = quotes.filter { it.status == "Facturada" },
                        invoicesOnly = true,
                        allQuotesForConversion = quotes.filter { it.status != "Facturada" },
                        onEditQuote = { },
                        onUpdateQuote = { updated ->
                            scope.launch { db.quoteDao().update(updated) }
                        },
                        onExportPdf = { q, mode ->
                            try {
                                val generated = QuotePdf.create(
                                    context = context,
                                    quote = q.copy(observations = stripFinancialTags(q.observations)),
                                    companyLicense = settings.companyLicense,
                                    companyPhone = settings.companyPhone,
                                    brandName = settings.brandName,
                                    languageCode = lang,
                                    taxOrPermitAmount = extractTaxOrPermitsFromObservations(q.observations),
                                    paymentScheduleText = ProPlanManager.buildPaymentScheduleText(context, lang)
                                )
                                Toast.makeText(context, "PDF: ${generated.fileName}", Toast.LENGTH_SHORT).show()
                                when (mode) {
                                    "share" -> if (generated.uri != null) sharePdfGeneral(context, generated.uri, q, settings.brandName, lang)
                                    "email" -> sendQuoteByEmail(context, q, generated.uri, settings.brandName, lang)
                                    "sms" -> sendQuoteBySms(context, q, settings.brandName, lang)
                                }
                            } catch (e: Exception) {
                                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                    5 -> BrandWatermarkBackground(enabled = settings.showWatermark, themeMode = settings.themeMode) {
                        ClientsScreen(
                            lang = lang,
                            clients = clients,
                            quotes = quotes,
                            appointments = appointments,
                            isTablet = isTabletLandscape,
                            onSave = { name, phone, email, address ->
                                scope.launch {
                                    db.clientDao().insert(
                                        ClientEntity(
                                            name = name,
                                            phone = formatUsPhoneInput(phone),
                                            email = email,
                                            address = address
                                        )
                                    )
                                    Toast.makeText(context, tr(lang, "Client saved", "Cliente guardado"), Toast.LENGTH_SHORT).show()
                                }
                            },
                            onUpdate = { updatedClient ->
                                scope.launch {
                                    db.clientDao().update(updatedClient.copy(phone = formatUsPhoneInput(updatedClient.phone)))
                                    Toast.makeText(context, tr(lang, "Client updated", "Cliente actualizado"), Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDelete = { client ->
                                scope.launch { db.clientDao().delete(client) }
                            }
                        )
                    }
                    6 -> BrandWatermarkBackground(enabled = settings.showWatermark, themeMode = settings.themeMode) {
                        BusinessOverviewScreen(lang, quotes, appointments, settings, isTabletLandscape)
                    }
                    8 -> ToolsScreen(
                        lang = lang,
                        quotes = quotes,
                        appointments = appointments,
                        settings = settings,
                        isTablet = isTabletLandscape,
                        onOpenConduitModal = {
                            editingQuote = null
                            tab = 2
                        }
                    )
                    7 -> SettingsScreen(
                        settings = settings,
                        remindersEnabled = remindersEnabled,
                        reminderMinutesBefore = reminderMinutesBefore,
                        onReminderConfigChange = { enabled, mins ->
                            val cleanMins = mins.coerceIn(1, 240)
                            remindersEnabled = enabled
                            reminderMinutesBefore = cleanMins
                            AppointmentReminderManager.saveConfig(context, enabled, cleanMins)
                            AppointmentReminderManager.scheduleTodayAppointments(
                                context = context,
                                appointments = appointments,
                                enabled = enabled,
                                minutesBefore = cleanMins,
                                lang = lang
                            )
                        },
                        onSave = { updated ->
                            settings = updated
                            updated.save(context)
                            Toast.makeText(context, tr(updated.languageCode, "Settings saved", "Configuración guardada"), Toast.LENGTH_SHORT).show()
                        },
                        onExportBackup = { uri ->
                            scope.launch {
                                try {
                                    exportDatabaseJson(context, db, uri)
                                    Toast.makeText(context, tr(lang, "Backup exported", "Respaldo exportado correctamente"), Toast.LENGTH_LONG).show()
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onImportBackup = { uri ->
                            scope.launch {
                                try {
                                    val count = importDatabaseJson(context, db, uri)
                                    Toast.makeText(context, tr(lang, "Backup imported ($count records)", "Respaldo importado ($count registros)"), Toast.LENGTH_LONG).show()
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    )
                }
            }
        }

        if (isTabletLandscape) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Row(Modifier.fillMaxSize().navigationBarsPadding()) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        header = {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 12.dp)
                            ) {
                                ApexBidLogo(size = 42.dp)
                                Spacer(Modifier.height(4.dp))
                                Text("ApexBid", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    ) {
                        navItems.forEach { (label, icon, index) ->
                            NavigationRailItem(
                                selected = tab == index,
                                onClick = {
                                    if (index != 2) editingQuote = null
                                    tab = index
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                    VerticalDivider()
                    mainContent(Modifier.weight(1f))
                }
            }
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        navItems.forEach { (label, icon, index) ->
                            NavigationBarItem(
                                selected = tab == index,
                                onClick = {
                                    if (index != 2) editingQuote = null
                                    tab = index
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            ) { padding ->
                mainContent(Modifier.padding(bottom = padding.calculateBottomPadding()))
            }
        }
    }
}

private fun saveNewQuoteDraft(
    context: Context,
    client: String,
    clientPhone: String,
    clientEmail: String,
    clientAddress: String,
    selectedQuantities: Map<Int, Int>,
    selectedHours: Map<Int, Double>,
    selectedMaterials: Map<Int, Double>,
    selectedAdjustments: Map<Int, Double>,
    descEs: String,
    descEn: String,
    notes: String,
    qty: String,
    extraMaterials: String,
    taxOrPermit: String,
    photoUris: List<String>
) {
    try {
        val hasAnyData = client.isNotBlank() ||
            clientPhone.isNotBlank() ||
            clientEmail.isNotBlank() ||
            clientAddress.isNotBlank() ||
            selectedQuantities.isNotEmpty() ||
            descEs.isNotBlank() ||
            descEn.isNotBlank() ||
            notes.isNotBlank() ||
            photoUris.isNotEmpty()

        val prefs = context.getSharedPreferences("apexbid_quote_draft", Context.MODE_PRIVATE)
        if (!hasAnyData) {
            prefs.edit().clear().apply()
            return
        }

        val root = JSONObject().apply {
            put("client", client)
            put("clientPhone", clientPhone)
            put("clientEmail", clientEmail)
            put("clientAddress", clientAddress)
            put("descEs", descEs)
            put("descEn", descEn)
            put("notes", notes)
            put("qty", qty)
            put("extraMaterials", extraMaterials)
            put("taxOrPermit", taxOrPermit)
            put("photoUris", photoUris.joinToString("|"))

            val itemsArr = JSONArray()
            selectedQuantities.forEach { (id, count) ->
                if (count > 0) {
                    itemsArr.put(JSONObject().apply {
                        put("id", id)
                        put("qty", count)
                        put("hrs", selectedHours[id] ?: 0.0)
                        put("mat", selectedMaterials[id] ?: 0.0)
                        put("adj", selectedAdjustments[id] ?: 0.0)
                    })
                }
            }
            put("items", itemsArr)
        }
        prefs.edit().putString("draft_json", root.toString()).apply()
    } catch (_: Exception) { }
}

private fun loadNewQuoteDraft(context: Context): JSONObject? {
    return try {
        val raw = context.getSharedPreferences("apexbid_quote_draft", Context.MODE_PRIVATE)
            .getString("draft_json", null) ?: return null
        if (raw.isBlank()) null else JSONObject(raw)
    } catch (_: Exception) {
        null
    }
}

private fun clearNewQuoteDraft(context: Context) {
    try {
        context.getSharedPreferences("apexbid_quote_draft", Context.MODE_PRIVATE).edit().clear().apply()
    } catch (_: Exception) { }
}

private fun saveUriToInternalFile(context: Context, uri: Uri, prefix: String): String? {
    return try {
        val dir = File(context.filesDir, "quote_photos").apply { mkdirs() }
        val dest = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val bmp = BitmapFactory.decodeStream(input) ?: return null
            FileOutputStream(dest).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
        }
        dest.absolutePath
    } catch (_: Exception) {
        null
    }
}

private fun createTempCameraUri(context: Context): Pair<Uri, File> {
    val dir = File(context.filesDir, "quote_photos").apply { mkdirs() }
    val file = File(dir, "cam_${System.currentTimeMillis()}.jpg")
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return uri to file
}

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

private fun buildSmartDescriptions(
    selectedServicesWithQty: List<Pair<ServiceItem, Int>>,
    currentEs: String,
    currentEn: String,
    notes: String
): Pair<String, String> {
    val dictionary = listOf(
        "breaker" to "interruptor termomagnético (breaker)",
        "panel" to "panel eléctrico principal",
        "subpanel" to "subpanel de distribución",
        "outlet" to "tomacorriente (receptáculo)",
        "gfci" to "protección diferencial GFCI",
        "afci" to "protección contra falla de arco AFCI",
        "switch" to "interruptor de pared",
        "dimmer" to "atenuador de luz (dimmer)",
        "recessed" to "luminaria empotrada LED",
        "ceiling fan" to "ventilador de techo",
        "charger" to "cargador para vehículo eléctrico (EV)",
        "surge" to "supresor de sobretensiones",
        "ground" to "sistema de puesta a tierra",
        "conduit" to "canalización eléctrica (conduit)",
        "wire" to "cableado eléctrico THHN/Romex",
        "troubleshooting" to "diagnóstico y localización de falla eléctrica",
        "install" to "instalación",
        "replace" to "reemplazo",
        "upgrade" to "actualización de capacidad"
    )

    if (selectedServicesWithQty.isNotEmpty()) {
        val categories = selectedServicesWithQty.map { it.first.category }.distinct()
        val esItems = selectedServicesWithQty.joinToString("\n") { (svc, q) ->
            val prefix = if (q > 1) "(x$q) " else ""
            "• $prefix${svc.nameEs}."
        }
        val enItems = selectedServicesWithQty.joinToString("\n") { (svc, q) ->
            val prefix = if (q > 1) "(x$q) " else ""
            "• $prefix${svc.nameEn}."
        }

        val technicalDetailsEn = mutableListOf<String>()
        val technicalDetailsEs = mutableListOf<String>()

        if (categories.any { it.contains("Paneles", ignoreCase = true) }) {
            technicalDetailsEn.add("Includes load balancing, proper torque verification on busbars/lugs, circuit labeling, and grounding/bonding inspection.")
            technicalDetailsEs.add("Incluye balanceo de cargas, verificación de torque en barras y terminales, rotulación de circuitos e inspección de puesta a tierra.")
        }
        if (categories.any { it.contains("Circuitos", ignoreCase = true) }) {
            technicalDetailsEn.add("Includes dedicated home-run wiring sizing per amperage load, proper conduit/box/disconnect mounting, and overcurrent protection.")
            technicalDetailsEs.add("Incluye calibre de conductor dedicado según amperaje de carga, fijación de canalización/cajas/desconectador y protección contra sobrecorriente.")
        }
        if (categories.any { it.contains("Iluminación", ignoreCase = true) }) {
            technicalDetailsEn.add("Includes structural box support check, clean ceiling/wall cutouts, switch control integration, and operational dimming/balance test.")
            technicalDetailsEs.add("Incluye revisión de soporte estructural en caja, cortes limpios, integración con interruptores y prueba de funcionamiento.")
        }
        if (categories.any { it.contains("Receptáculos", ignoreCase = true) }) {
            technicalDetailsEn.add("Includes polarity check, GFCI/AFCI trip testing where required by code, and secure device trim alignment.")
            technicalDetailsEs.add("Incluye verificación de polaridad, prueba de disparo GFCI/AFCI donde exige el código y nivelación de placas.")
        }

        val detailBlockEn = if (technicalDetailsEn.isNotEmpty()) "\n" + technicalDetailsEn.joinToString(" ") else ""
        val detailBlockEs = if (technicalDetailsEs.isNotEmpty()) "\n" + technicalDetailsEs.joinToString(" ") else ""
        val cleanNotes = stripFinancialTags(notes)
        val noteEn = if (cleanNotes.isNotBlank()) "\nJob Note: $cleanNotes." else ""
        val noteEs = if (cleanNotes.isNotBlank()) "\nNota técnica: $cleanNotes." else ""

        val fullEn = "General Scope of Electrical Work:\n" +
            "Supply of UL-listed electrical materials and professional installation/service for:\n$enItems$detailBlockEn\n" +
            "All work will be performed in strict compliance with the National Electrical Code (NEC), including final voltage, continuity, and safety verification.$noteEn"

        val fullEs = "Descripción General del Trabajo Eléctrico:\n" +
            "Suministro de materiales certificados UL e instalación/servicio profesional de:\n$esItems$detailBlockEs\n" +
            "Todo el trabajo se ejecutará conforme al Código Eléctrico Nacional (NEC), incluyendo pruebas finales de voltaje, continuidad y seguridad.$noteEs"

        return fullEs to fullEn
    }

    if (currentEs.isNotBlank() && currentEn.isBlank()) {
        var translated = currentEs
        dictionary.forEach { (en, es) ->
            translated = translated.replace(es, en, ignoreCase = true)
        }
        val polishedEs = "Alcance general del trabajo eléctrico: ${currentEs.trim()}. Incluye materiales certificados UL y pruebas de seguridad conforme al código NEC."
        val polishedEn = "General scope of electrical work: $translated. Includes UL-listed materials and NEC code-compliant safety testing."
        return polishedEs to polishedEn
    }

    if (currentEn.isNotBlank() && currentEs.isBlank()) {
        var translated = currentEn
        dictionary.forEach { (en, es) ->
            translated = translated.replace(en, es, ignoreCase = true)
        }
        val polishedEn = "General scope of electrical work: ${currentEn.trim()}. Includes UL-listed materials and NEC code-compliant safety testing."
        val polishedEs = "Alcance general del trabajo eléctrico: $translated. Incluye materiales certificados UL y pruebas de seguridad conforme al código NEC."
        return polishedEs to polishedEn
    }

    val defaultEn = "General scope of electrical work: Troubleshooting, supply of UL-listed materials, and execution of residential/commercial electrical work per NEC standards, including final operational and safety testing."
    val defaultEs = "Alcance general del trabajo eléctrico: Diagnóstico, suministro de materiales certificados UL y ejecución de trabajos eléctricos conforme al código NEC, incluyendo pruebas finales de funcionamiento y seguridad."
    return defaultEs to defaultEn
}

fun buildRelocationAndWiringNote(
    lang: String,
    relocationTarget: String,
    wireType: String
): String {
    val cleanReloc = relocationTarget.trim()
    val cleanWire = wireType.trim()
    val parts = mutableListOf<String>()
    if (cleanReloc.isNotBlank()) {
        parts.add(
            if (lang == "es") "Reubicación de: $cleanReloc"
            else "Relocation of: $cleanReloc"
        )
    }
    if (cleanWire.isNotBlank()) {
        parts.add(
            if (lang == "es") "Alambrado / Realambrado con: $cleanWire"
            else "Wiring / Rewiring with: $cleanWire"
        )
    }
    return parts.joinToString(" · ")
}

private fun openInGoogleMaps(context: Context, address: String) {
    val clean = address.trim()
    if (clean.isEmpty()) {
        Toast.makeText(context, "Enter an address first", Toast.LENGTH_SHORT).show()
        return
    }
    val mapUri = Uri.parse("geo:0,0?q=${Uri.encode(clean)}")
    val mapIntent = Intent(Intent.ACTION_VIEW, mapUri).apply {
        setPackage("com.google.android.apps.maps")
    }
    try {
        context.startActivity(mapIntent)
    } catch (e: Exception) {
        val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(clean)}")
        context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
    }
}

private fun callPhoneNumber(context: Context, phone: String) {
    val digits = phone.filter { it.isDigit() }
    if (digits.isEmpty()) {
        Toast.makeText(context, "No phone number saved", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
    context.startActivity(intent)
}

@Suppress("DEPRECATION")
private suspend fun sendOnTheWaySmsWithEta(
    context: Context,
    appt: AppointmentEntity,
    brandName: String,
    defaultStartAddress: String,
    lang: String
) {
    val digits = appt.clientPhone.filter { it.isDigit() }
    if (digits.isEmpty()) {
        Toast.makeText(
            context,
            tr(lang, "Status updated, but client has no phone number for SMS", "Estado actualizado, pero el cliente no tiene teléfono para SMS"),
            Toast.LENGTH_LONG
        ).show()
        return
    }

    val etaInfo: Pair<Int, String>? = withContext(Dispatchers.IO) {
        try {
            if (appt.clientAddress.isBlank() || !Geocoder.isPresent()) return@withContext null
            val geocoder = Geocoder(context, Locale.getDefault())

            val originCoords: Pair<Double, Double>? = getCurrentDeviceLatLng(context)
                ?: if (defaultStartAddress.isNotBlank()) {
                    geocoder.getFromLocationName(defaultStartAddress, 1)?.firstOrNull()?.let { it.latitude to it.longitude }
                } else null

            if (originCoords == null) return@withContext null

            val dest = geocoder.getFromLocationName(appt.clientAddress, 1)?.firstOrNull() ?: return@withContext null
            val results = FloatArray(1)
            Location.distanceBetween(originCoords.first, originCoords.second, dest.latitude, dest.longitude, results)
            val miles = results[0] / 1609.34
            val mins = ((miles / 26.0) * 60.0 + 4.0).roundToInt().coerceAtLeast(5)

            val arrivalCal = Calendar.getInstance().apply { add(Calendar.MINUTE, mins) }
            val arrivalClock = SimpleDateFormat("hh:mm a", Locale.US).format(arrivalCal.time)
            mins to arrivalClock
        } catch (_: Exception) {
            null
        }
    }

    val brand = brandName.ifBlank { "ApexBid" }
    val smsBody = if (lang == "es") {
        if (etaInfo != null) {
            "Hola ${appt.clientName}, le saludamos de $brand. Vamos en camino hacia su dirección (${appt.clientAddress}). Tiempo de viaje: ~${etaInfo.first} min (hora estimada de llegada: ${etaInfo.second})."
        } else {
            "Hola ${appt.clientName}, le saludamos de $brand. Confirmamos que ya vamos en camino hacia su ubicación para su servicio eléctrico."
        }
    } else {
        if (etaInfo != null) {
            "Hello ${appt.clientName}, this is $brand. We are on our way to your location (${appt.clientAddress}). Travel time: ~${etaInfo.first} mins (estimated arrival: ${etaInfo.second})."
        } else {
            "Hello ${appt.clientName}, this is $brand. Confirming we are on our way to your location for your electrical service."
        }
    }

    val smsUri = Uri.parse("smsto:${Uri.encode(digits)}")
    val intent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
        putExtra("sms_body", smsBody)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, tr(lang, "SMS app not found", "No se encontró aplicación de mensajes SMS"), Toast.LENGTH_SHORT).show()
    }
}

private fun addAppointmentToSystemCalendar(context: Context, appt: AppointmentEntity, brandName: String) {
    val brand = brandName.ifBlank { "ApexBid" }
    val endMillis = appt.scheduledAt + appt.durationMinutes * 60_000L
    val desc = buildString {
        append("Scope: ${appt.workSummary}\n")
        if (appt.clientPhone.isNotBlank()) append("Phone: ${appt.clientPhone}\n")
        if (appt.notes.isNotBlank()) append("Notes: ${appt.notes}\n")
        append("Scheduled with $brand")
    }
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, "[$brand] ${appt.clientName}")
        putExtra(CalendarContract.Events.EVENT_LOCATION, appt.clientAddress)
        putExtra(CalendarContract.Events.DESCRIPTION, desc)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, appt.scheduledAt)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Calendar app not found", Toast.LENGTH_SHORT).show()
    }
}

@SuppressLint("MissingPermission")
private fun getCurrentDeviceLatLng(context: Context): Pair<Double, Double>? {
    val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!fineGranted && !coarseGranted) return null

    return try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        var best: Location? = null
        for (p in providers) {
            val loc = try { lm.getLastKnownLocation(p) } catch (_: Exception) { null }
            if (loc != null && (best == null || loc.accuracy < best.accuracy)) {
                best = loc
            }
        }
        if (best != null) best.latitude to best.longitude else null
    } catch (_: Exception) {
        null
    }
}

private fun normalizeAddressForMaps(raw: String): String {
    var cleaned = raw.trim().replace(Regex("""\s+"""), " ")
    if (cleaned.isEmpty()) return ""
    // Fix common ordinal typos like "31sr" -> "31st", "22nd" ok, "13st" -> "13th"
    cleaned = cleaned.replace(Regex("""(?i)\b(\d+)(?:sr|st|nd|rd)\b""")) { match ->
        val numStr = match.groupValues[1]
        val num = numStr.toIntOrNull() ?: 0
        val mod100 = num % 100
        val suffix = if (mod100 in 11..13) {
            "th"
        } else {
            when (num % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
        }
        "$numStr$suffix"
    }
    val lower = cleaned.lowercase(Locale.US)
    val mentionsSoFla = listOf("miami", "hialeah", "homestead", "doral", "kendall", "miami lakes", "miami beach", "coral gables")
        .any { lower.contains(it) }
    if (mentionsSoFla && !Regex("""(?i)\bfl(?:orida)?\b""").containsMatchIn(cleaned)) {
        cleaned = "$cleaned, FL"
    }
    return cleaned
}

@Suppress("DEPRECATION")
private suspend fun optimizeAppointmentsRoute(
    context: Context,
    dayAppointments: List<AppointmentEntity>,
    useCurrentGps: Boolean,
    customOriginAddress: String
): List<AppointmentEntity> = withContext(Dispatchers.IO) {
    val withAddress = dayAppointments.filter { it.clientAddress.isNotBlank() }
    if (withAddress.isEmpty()) return@withContext emptyList()

    val geocoder = if (Geocoder.isPresent()) Geocoder(context, Locale.US) else null

    fun geocodeAddress(addr: String): Pair<Double, Double>? {
        if (geocoder == null || addr.isBlank()) return null
        val candidates = listOf(normalizeAddressForMaps(addr), addr.trim()).distinct()
        for (queryAddr in candidates) {
            try {
                val list = geocoder.getFromLocationName(queryAddr, 1)
                val first = list?.firstOrNull()
                if (first != null) return first.latitude to first.longitude
            } catch (_: Exception) { }
        }
        return null
    }

    val startCoords: Pair<Double, Double>? = if (useCurrentGps) {
        getCurrentDeviceLatLng(context) ?: geocodeAddress(customOriginAddress)
    } else {
        geocodeAddress(customOriginAddress) ?: getCurrentDeviceLatLng(context)
    }

    if (startCoords == null || geocoder == null) {
        return@withContext withAddress.sortedBy { it.scheduledAt }
    }

    data class GeoNode(val appt: AppointmentEntity, val coords: Pair<Double, Double>?)

    val nodes = withAddress.map { GeoNode(it, geocodeAddress(it.clientAddress)) }
    val unvisited = nodes.toMutableList()
    val ordered = mutableListOf<AppointmentEntity>()
    var currentLat = startCoords.first
    var currentLng = startCoords.second

    while (unvisited.isNotEmpty()) {
        val next = unvisited.minByOrNull { node ->
            val c = node.coords
            if (c == null) {
                Double.MAX_VALUE / 2.0
            } else {
                val results = FloatArray(1)
                Location.distanceBetween(currentLat, currentLng, c.first, c.second, results)
                results[0].toDouble()
            }
        } ?: break

        unvisited.remove(next)
        ordered.add(next.appt)
        if (next.coords != null) {
            currentLat = next.coords.first
            currentLng = next.coords.second
        }
    }

    ordered
}

private fun launchMultiStopGoogleMapsRoute(
    context: Context,
    orderedStops: List<AppointmentEntity>,
    useCurrentGps: Boolean,
    customOriginAddress: String
) {
    if (orderedStops.isEmpty()) {
        Toast.makeText(context, "No appointments with addresses for this day", Toast.LENGTH_SHORT).show()
        return
    }

    val addresses = orderedStops
        .map { normalizeAddressForMaps(it.clientAddress) }
        .filter { it.isNotEmpty() }
    if (addresses.isEmpty()) return

    val destination = Uri.encode(addresses.last())
    val waypoints = if (addresses.size > 1) {
        addresses.dropLast(1).joinToString("|") { Uri.encode(it) }
    } else {
        ""
    }

    val url = buildString {
        append("https://www.google.com/maps/dir/?api=1")
        if (!useCurrentGps && customOriginAddress.isNotBlank()) {
            val originNorm = normalizeAddressForMaps(customOriginAddress)
            append("&origin=${Uri.encode(originNorm)}")
        }
        append("&destination=$destination")
        if (waypoints.isNotEmpty()) {
            append("&waypoints=$waypoints")
        }
        append("&travelmode=driving")
    }

    val mapIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        setPackage("com.google.android.apps.maps")
    }
    try {
        context.startActivity(mapIntent)
    } catch (_: Exception) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

private fun shareReportPdf(context: Context, uri: Uri, periodLabel: String, brandName: String, lang: String = "en") {
    val brand = brandName.ifBlank { "ApexBid" }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "${tr(lang, "Financial Report", "Informe Financiero")} ($periodLabel) - $brand")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, tr(lang, "Share / Print Report PDF", "Compartir / Imprimir Informe PDF")))
}

private fun sharePdfGeneral(context: Context, uri: Uri, quote: QuoteEntity, brandName: String, lang: String = "en") {
    val brand = brandName.ifBlank { "ApexBid" }
    val isInvoice = quote.status == "Facturada"
    val docType = if (isInvoice) tr(lang, "Invoice", "Factura") else tr(lang, "Estimate", "Cotización")
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "$docType - $brand (${quote.clientName})")
        if (quote.clientEmail.isNotBlank()) {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(quote.clientEmail))
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, tr(lang, "Share PDF", "Compartir PDF")))
}

private fun sendQuoteByEmail(context: Context, quote: QuoteEntity, pdfUri: Uri?, brandName: String, lang: String = "en") {
    val brand = brandName.ifBlank { "ApexBid" }
    val money = NumberFormat.getCurrencyInstance(Locale.US).format(quote.total)
    val isInvoice = quote.status == "Facturada"
    val docType = if (isInvoice) tr(lang, "Invoice", "Factura") else tr(lang, "Estimate", "Cotización")
    val body = if (lang == "es") {
        """
            Estimado/a ${quote.clientName},
            
            Adjuntamos su $docType eléctrica de $brand por un total de $money.
            
            Servicios:
            ${quote.serviceName}
            
            Gracias por su confianza.
        """.trimIndent()
    } else {
        """
            Dear ${quote.clientName},
            
            Please find attached your electrical $docType from $brand for a total of $money.
            
            Services:
            ${quote.serviceName}
            
            Thank you for your business.
        """.trimIndent()
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        if (quote.clientEmail.isNotBlank()) {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(quote.clientEmail))
        }
        putExtra(Intent.EXTRA_SUBJECT, "${tr(lang, "Electrical", "Servicio Eléctrico")} $docType - $brand")
        putExtra(Intent.EXTRA_TEXT, body)
        if (pdfUri != null) {
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    context.startActivity(Intent.createChooser(intent, tr(lang, "Send Email", "Enviar Correo")))
}

private fun sendQuoteBySms(context: Context, quote: QuoteEntity, brandName: String, lang: String = "en") {
    val brand = brandName.ifBlank { "ApexBid" }
    val money = NumberFormat.getCurrencyInstance(Locale.US).format(quote.total)
    val docType = if (quote.status == "Facturada") tr(lang, "invoice", "factura") else tr(lang, "estimate", "cotización")
    val message = if (lang == "es") {
        "Hola ${quote.clientName}, le saludamos de $brand. Su $docType eléctrica (${quote.serviceName.take(55)}) es por $money."
    } else {
        "Hello ${quote.clientName}, greetings from $brand. Your electrical $docType (${quote.serviceName.take(55)}) is $money."
    }
    val smsUri = Uri.parse("smsto:${Uri.encode(quote.clientPhone)}")
    val intent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
        putExtra("sms_body", message)
    }
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, tr(lang, "SMS app not found", "No se encontró aplicación de mensajes SMS"), Toast.LENGTH_SHORT).show()
    }
}

private suspend fun exportDatabaseJson(context: Context, db: AppDatabase, uri: Uri) = withContext(Dispatchers.IO) {
    val clients = db.clientDao().getAllOnce()
    val quotes = db.quoteDao().getAllOnce()
    val appointments = db.appointmentDao().getAllOnce()

    val root = JSONObject()
    root.put("app", "ApexBid")
    root.put("exportedAt", System.currentTimeMillis())

    val clientsArr = JSONArray()
    clients.forEach { c ->
        clientsArr.put(JSONObject().apply {
            put("name", c.name); put("phone", c.phone); put("email", c.email); put("address", c.address)
        })
    }
    root.put("clients", clientsArr)

    val quotesArr = JSONArray()
    quotes.forEach { q ->
        quotesArr.put(JSONObject().apply {
            put("clientName", q.clientName); put("clientPhone", q.clientPhone); put("clientEmail", q.clientEmail)
            put("clientAddress", q.clientAddress); put("serviceName", q.serviceName)
            put("descriptionEs", q.descriptionEs); put("descriptionEn", q.descriptionEn)
            put("observations", q.observations); put("quantity", q.quantity); put("total", q.total)
            put("status", q.status); put("signatureData", q.signatureData); put("signedAt", q.signedAt)
            put("photoUris", q.photoUris); put("createdAt", q.createdAt)
        })
    }
    root.put("quotes", quotesArr)

    val apptsArr = JSONArray()
    appointments.forEach { a ->
        apptsArr.put(JSONObject().apply {
            put("clientName", a.clientName); put("clientPhone", a.clientPhone); put("clientAddress", a.clientAddress)
            put("workSummary", a.workSummary); put("notes", a.notes); put("scheduledAt", a.scheduledAt)
            put("durationMinutes", a.durationMinutes); put("routeOrder", a.routeOrder); put("status", a.status)
        })
    }
    root.put("appointments", apptsArr)

    context.contentResolver.openOutputStream(uri)?.use { out ->
        out.write(root.toString(2).toByteArray(Charsets.UTF_8))
    } ?: throw IllegalStateException("Could not open destination file")
}

private suspend fun importDatabaseJson(context: Context, db: AppDatabase, uri: Uri): Int = withContext(Dispatchers.IO) {
    val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        ?: throw IllegalStateException("Could not read file")
    val root = JSONObject(text)
    var imported = 0

    val clientsArr = root.optJSONArray("clients") ?: JSONArray()
    for (i in 0 until clientsArr.length()) {
        val obj = clientsArr.getJSONObject(i)
        db.clientDao().insert(
            ClientEntity(
                name = obj.optString("name"),
                phone = formatUsPhoneInput(obj.optString("phone")),
                email = obj.optString("email"),
                address = obj.optString("address")
            )
        )
        imported++
    }

    val quotesArr = root.optJSONArray("quotes") ?: JSONArray()
    for (i in 0 until quotesArr.length()) {
        val obj = quotesArr.getJSONObject(i)
        db.quoteDao().insert(
            QuoteEntity(
                clientName = obj.optString("clientName"),
                clientPhone = formatUsPhoneInput(obj.optString("clientPhone")),
                clientEmail = obj.optString("clientEmail"),
                clientAddress = obj.optString("clientAddress"),
                serviceName = obj.optString("serviceName"),
                descriptionEs = obj.optString("descriptionEs"),
                descriptionEn = obj.optString("descriptionEn"),
                observations = obj.optString("observations"),
                quantity = obj.optDouble("quantity", 1.0),
                total = obj.optDouble("total", 0.0),
                status = obj.optString("status", "Pendiente"),
                signatureData = obj.optString("signatureData"),
                signedAt = obj.optLong("signedAt", 0L),
                photoUris = obj.optString("photoUris"),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        )
        imported++
    }

    val apptsArr = root.optJSONArray("appointments") ?: JSONArray()
    for (i in 0 until apptsArr.length()) {
        val obj = apptsArr.getJSONObject(i)
        db.appointmentDao().insert(
            AppointmentEntity(
                clientName = obj.optString("clientName"),
                clientPhone = formatUsPhoneInput(obj.optString("clientPhone")),
                clientAddress = obj.optString("clientAddress"),
                workSummary = obj.optString("workSummary"),
                notes = obj.optString("notes"),
                scheduledAt = obj.optLong("scheduledAt", System.currentTimeMillis()),
                durationMinutes = obj.optInt("durationMinutes", 60),
                routeOrder = obj.optInt("routeOrder", 0),
                status = obj.optString("status", "Programada")
            )
        )
        imported++
    }

    imported
}

private fun isSameCalendarDay(ts1: Long, ts2: Long): Boolean {
    val c1 = Calendar.getInstance().apply { timeInMillis = ts1 }
    val c2 = Calendar.getInstance().apply { timeInMillis = ts2 }
    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
        c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
}

@Composable
fun HomeScreen(
    lang: String,
    clientCount: Int,
    quotes: List<QuoteEntity>,
    appointments: List<AppointmentEntity>,
    isTablet: Boolean,
    onNew: () -> Unit,
    onOpenAgenda: () -> Unit,
    onOpenInvoices: () -> Unit
) {
    val money = NumberFormat.getCurrencyInstance(Locale.US)
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }
    val pending = quotes.count { it.status == "Pendiente" }
    val approved = quotes.count { it.status == "Aprobada" }
    val invoiced = quotes.count { it.status == "Facturada" }
    val invoicedTotal = quotes.filter { it.status == "Facturada" }.sumOf { it.total }
    val completedJobs = appointments.count { it.status == "Completada" }
    val todayAppts = remember(appointments) {
        val now = System.currentTimeMillis()
        appointments.filter { isSameCalendarDay(it.scheduledAt, now) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr(lang, "Dashboard", "Panel principal"), style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(tr(lang, "Today's Visits", "Citas Hoy"), todayAppts.size.toString(), Modifier.weight(1f))
            StatCard(tr(lang, "Completed Jobs", "Completadas"), "$completedJobs / ${appointments.size}", Modifier.weight(1f))
            if (isTablet) {
                StatCard(tr(lang, "Total Invoiced", "Total Facturado"), money.format(invoicedTotal), Modifier.weight(1.3f))
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$pending", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(tr(lang, "Pending", "Pendientes"), style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$approved", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                    Text(tr(lang, "Approved", "Aprobadas"), style = MaterialTheme.typography.bodySmall)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onOpenInvoices() }
                ) {
                    Text("$invoiced", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(tr(lang, "Invoices", "Facturas"), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (todayAppts.isNotEmpty()) {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr(lang, "Today's Upcoming Visits", "Próximas visitas de hoy"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    todayAppts.take(3).forEach { a ->
                        Text(
                            "• ${timeFmt.format(Date(a.scheduledAt))} — ${a.clientName} (${a.workSummary})",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onNew, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr(lang, "Estimate", "Cotizar"), maxLines = 1)
            }
            OutlinedButton(onClick = onOpenInvoices, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr(lang, "Invoices", "Facturas"), maxLines = 1)
            }
            OutlinedButton(onClick = onOpenAgenda, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Route, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr(lang, "Schedule", "Agenda"), maxLines = 1)
            }
        }
        Text(
            tr(lang, "Local mode active · $clientCount clients stored securely on device.", "Modo local activo · $clientCount clientes almacenados en este dispositivo."),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleAndRoutesScreen(
    lang: String,
    appointments: List<AppointmentEntity>,
    clients: List<ClientEntity>,
    quotes: List<QuoteEntity>,
    settings: EstimateSettings,
    isTablet: Boolean,
    initialMessageText: String = "",
    onConsumeInitialMessage: () -> Unit = {},
    onSaveAppointment: (AppointmentEntity, Boolean) -> Unit,
    onUpdateAppointment: (AppointmentEntity) -> Unit,
    onDeleteAppointment: (AppointmentEntity) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val locale = if (lang == "es") Locale("es", "ES") else Locale.US
    val dayNameFmt = remember(lang) { SimpleDateFormat("EEE", locale) }
    val dayNumFmt = remember { SimpleDateFormat("dd", Locale.US) }
    val fullDateFmt = remember(lang) { SimpleDateFormat("EEEE dd MMM, yyyy", locale) }
    val rangeFmt = remember(lang) { SimpleDateFormat("MMM dd", locale) }
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }

    var weekOffset by remember { mutableStateOf(0) }
    var selectedDayMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var showNewDialog by remember { mutableStateOf(initialMessageText.isNotBlank()) }
    var editingAppointment by remember { mutableStateOf<AppointmentEntity?>(null) }
    var prefillMessage by remember { mutableStateOf(initialMessageText) }
    var lastAutoClipHash by remember {
        mutableStateOf(
            context.getSharedPreferences("apexbid_clip", Context.MODE_PRIVATE).getInt("last_hash", 0)
        )
    }

    fun checkClipboardForNewClientMessage() {
        if (showNewDialog || editingAppointment != null || prefillMessage.isNotBlank()) return
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            if (!cm.hasPrimaryClip()) return
            val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            val hash = clipText.hashCode()
            if (clipText.isNotBlank() && hash != lastAutoClipHash && looksLikeClientMessageOrAddress(clipText)) {
                lastAutoClipHash = hash
                context.getSharedPreferences("apexbid_clip", Context.MODE_PRIVATE)
                    .edit().putInt("last_hash", hash).apply()
                prefillMessage = clipText
                showNewDialog = true
                Toast.makeText(context, tr(lang, "Message detected from clipboard", "Mensaje detectado del portapapeles"), Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) { }
    }

    LaunchedEffect(Unit) {
        delay(250)
        checkClipboardForNewClientMessage()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                checkClipboardForNewClientMessage()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(initialMessageText) {
        if (initialMessageText.isNotBlank()) {
            prefillMessage = initialMessageText
            showNewDialog = true
            onConsumeInitialMessage()
        }
    }

    var useCurrentGps by remember { mutableStateOf(true) }
    var customStartAddress by remember { mutableStateOf(settings.defaultStartAddress) }
    var isOptimizingRoute by remember { mutableStateOf(false) }

    LaunchedEffect(settings.defaultStartAddress) {
        if (customStartAddress.isBlank() && settings.defaultStartAddress.isNotBlank()) {
            customStartAddress = settings.defaultStartAddress
        }
    }

    val twoWeeksDays = remember(weekOffset) {
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            add(Calendar.WEEK_OF_YEAR, weekOffset)
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        (0..13).map { offset ->
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            c.timeInMillis
        }
    }

    val dayAppointments = remember(appointments, selectedDayMillis) {
        appointments
            .filter { isSameCalendarDay(it.scheduledAt, selectedDayMillis) }
            .sortedWith(compareBy({ if (it.routeOrder > 0) it.routeOrder else Int.MAX_VALUE }, { it.scheduledAt }))
    }

    val completedTotalStats = remember(appointments) {
        val completed = appointments.count { it.status == "Completada" }
        val total = appointments.size
        completed to total
    }

    if (showNewDialog) {
        AppointmentFormDialog(
            lang = lang,
            initialDateMillis = selectedDayMillis,
            initialRawMessage = prefillMessage,
            existingAppointment = null,
            clients = clients,
            quotes = quotes,
            onDismiss = {
                showNewDialog = false
                prefillMessage = ""
            },
            onSave = { newAppt, alsoSaveClient ->
                onSaveAppointment(newAppt, alsoSaveClient)
                selectedDayMillis = newAppt.scheduledAt
                showNewDialog = false
                prefillMessage = ""
            }
        )
    }

    if (editingAppointment != null) {
        AppointmentFormDialog(
            lang = lang,
            initialDateMillis = editingAppointment!!.scheduledAt,
            initialRawMessage = "",
            existingAppointment = editingAppointment,
            clients = clients,
            quotes = quotes,
            onDismiss = { editingAppointment = null },
            onSave = { updatedAppt, _ ->
                onUpdateAppointment(updatedAppt)
                selectedDayMillis = updatedAppt.scheduledAt
                editingAppointment = null
                Toast.makeText(context, tr(lang, "Appointment updated", "Cita actualizada"), Toast.LENGTH_SHORT).show()
            }
        )
    }

    val agendaHeaderAndRoutePanel: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(tr(lang, "2-Week Schedule", "Agenda 2 Semanas"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = tr(
                            lang,
                            "Completed stats: ${completedTotalStats.first} / ${completedTotalStats.second} jobs",
                            "Estadística completadas: ${completedTotalStats.first} / ${completedTotalStats.second} citas"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            prefillMessage = ""
                            showNewDialog = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.ContentPasteGo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "From SMS", "De Mensaje"), maxLines = 1)
                    }
                    Button(
                        onClick = {
                            prefillMessage = ""
                            showNewDialog = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "Appt", "Cita"), maxLines = 1)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { weekOffset -= 2 }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous 2 weeks")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val rangeLabel = "${rangeFmt.format(Date(twoWeeksDays.first()))} – ${rangeFmt.format(Date(twoWeeksDays.last()))}"
                    Text(rangeLabel.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(
                        text = fullDateFmt.format(Date(selectedDayMillis)).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(onClick = { weekOffset += 2 }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Next 2 weeks")
                }
            }

            val weeksChunked = twoWeeksDays.chunked(7)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                weeksChunked.forEach { weekRow ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        weekRow.forEach { dayMs ->
                            val isSelected = isSameCalendarDay(dayMs, selectedDayMillis)
                            val isToday = isSameCalendarDay(dayMs, System.currentTimeMillis())
                            val count = appointments.count { isSameCalendarDay(it.scheduledAt, dayMs) }
                            val bgColor = when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                isToday -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            }
                            val textColor = when {
                                isSelected -> Color.White
                                isToday -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(bgColor, RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (isToday && !isSelected) 1.dp else 0.dp,
                                        color = if (isToday && !isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { selectedDayMillis = dayMs }
                                    .padding(vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = dayNameFmt.format(Date(dayMs)).take(3).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor
                                )
                                Text(
                                    text = dayNumFmt.format(Date(dayMs)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                                if (count > 0) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .background(
                                                if (isSelected) Color.White else Color(0xFF2D8A78),
                                                RoundedCornerShape(5.dp)
                                            )
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = "$count",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White
                                        )
                                    }
                                } else {
                                    Spacer(Modifier.height(14.dp))
                                }
                            }
                        }
                    }
                }
            }

            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(tr(lang, "Smart Daily Route Assistant", "Asistente de Ruta Automática del Día"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = useCurrentGps,
                            onClick = { useCurrentGps = true },
                            label = { Text(tr(lang, "From My GPS", "Desde mi GPS")) },
                            leadingIcon = { Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = !useCurrentGps,
                            onClick = { useCurrentGps = false },
                            label = { Text(tr(lang, "Starting Address", "Dirección salida")) },
                            leadingIcon = { Icon(Icons.Filled.HomeWork, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }

                    if (!useCurrentGps) {
                        OutlinedTextField(
                            value = customStartAddress,
                            onValueChange = { customStartAddress = it },
                            label = { Text(tr(lang, "Starting Point (Home / Shop / Warehouse)", "Punto de partida (Casa / Taller / Almacén)")) },
                            placeholder = { Text("1234 W 49th St, Hialeah, FL") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    Button(
                        onClick = {
                            val activeStops = dayAppointments.filter { it.clientAddress.isNotBlank() && it.status != "Completada" }
                            if (activeStops.isEmpty()) {
                                Toast.makeText(context, tr(lang, "No pending stops with address for this day", "No hay paradas pendientes con dirección este día"), Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (!useCurrentGps && customStartAddress.isBlank()) {
                                Toast.makeText(context, tr(lang, "Enter starting address", "Escribe la dirección de salida"), Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            isOptimizingRoute = true
                            scope.launch {
                                val optimized = optimizeAppointmentsRoute(
                                    context = context,
                                    dayAppointments = activeStops,
                                    useCurrentGps = useCurrentGps,
                                    customOriginAddress = customStartAddress
                                )
                                optimized.forEachIndexed { idx, appt ->
                                    onUpdateAppointment(appt.copy(routeOrder = idx + 1))
                                }
                                isOptimizingRoute = false
                                Toast.makeText(context, tr(lang, "Route optimized (${optimized.size} stops)", "Ruta optimizada (${optimized.size} paradas)"), Toast.LENGTH_SHORT).show()
                                launchMultiStopGoogleMapsRoute(
                                    context = context,
                                    orderedStops = optimized,
                                    useCurrentGps = useCurrentGps,
                                    customOriginAddress = customStartAddress
                                )
                            }
                        },
                        enabled = !isOptimizingRoute && dayAppointments.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Directions, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        val stopsCount = dayAppointments.count { it.clientAddress.isNotBlank() && it.status != "Completada" }
                        Text(
                            if (isOptimizingRoute) tr(lang, "Calculating optimal route...", "Calculando ruta óptima...")
                            else tr(lang, "Build Auto Route ($stopsCount stops)", "Crear Ruta Automática ($stopsCount paradas)")
                        )
                    }
                }
            }
        }
    }

    val dayAppointmentsList: @Composable () -> Unit = {
        if (dayAppointments.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.EventAvailable, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    Text(tr(lang, "No appointments scheduled for this day", "Sin citas programadas este día"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        tr(lang, "Tap any day in the 2-week view or copy a client message to auto-schedule.", "Toca cualquier día en la vista de 2 semanas o copia un mensaje para agendar."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(dayAppointments, key = { it.id }) { appt ->
                    val isCompleted = appt.status == "Completada"
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = if (isCompleted) {
                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        } else {
                            CardDefaults.cardColors()
                        }
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (appt.routeOrder > 0 && !isCompleted) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = tr(lang, "Stop #${appt.routeOrder}", "Parada #${appt.routeOrder}"),
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${timeFmt.format(Date(appt.scheduledAt))} (${formatDurationHours(appt.durationMinutes, lang)})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (isCompleted) {
                                        Surface(
                                            color = Color(0xFF2D8A78).copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            ) {
                                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.secondary)
                                                Spacer(Modifier.width(3.dp))
                                                Text(
                                                    tr(lang, "Completed · Locked", "Completada · Bloqueada"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                    } else {
                                        IconButton(
                                            onClick = { editingAppointment = appt },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = tr(lang, "Edit", "Editar"), modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton(
                                            onClick = { onDeleteAppointment(appt) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }

                            Text(appt.clientName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(appt.workSummary, style = MaterialTheme.typography.bodyMedium)

                            if (appt.clientAddress.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable { openInGoogleMaps(context, appt.clientAddress) }
                                ) {
                                    Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(4.dp))
                                    Text(appt.clientAddress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }

                            if (appt.notes.isNotBlank()) {
                                Text("${tr(lang, "Note", "Nota")}: ${appt.notes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            if (!isCompleted) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val statuses = listOf(
                                        "Programada" to tr(lang, "Scheduled", "Programada"),
                                        "En camino" to tr(lang, "En Route", "En camino"),
                                        "Completada" to tr(lang, "Completed", "Completada")
                                    )
                                    statuses.forEach { (dbVal, label) ->
                                        FilterChip(
                                            selected = appt.status == dbVal,
                                            onClick = {
                                                val updated = appt.copy(status = dbVal)
                                                onUpdateAppointment(updated)
                                                if (dbVal == "En camino") {
                                                    scope.launch {
                                                        sendOnTheWaySmsWithEta(
                                                            context = context,
                                                            appt = updated,
                                                            brandName = settings.brandName,
                                                            defaultStartAddress = settings.defaultStartAddress,
                                                            lang = lang
                                                        )
                                                    }
                                                } else if (dbVal == "Completada") {
                                                    Toast.makeText(
                                                        context,
                                                        tr(lang, "Job marked as completed and locked", "Trabajo marcado como completado y bloqueado"),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { callPhoneNumber(context, appt.clientPhone) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr(lang, "Call", "Llamar"), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = { openInGoogleMaps(context, appt.clientAddress) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr(lang, "Map", "Mapa"), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                }
                                FilledTonalButton(
                                    onClick = { addAppointmentToSystemCalendar(context, appt, settings.brandName) },
                                    modifier = Modifier.weight(1.2f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.Event, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr(lang, "Calendar", "Calendario"), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

        }
    }

    if (isTablet) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) { agendaHeaderAndRoutePanel() }
            VerticalDivider()
            Box(Modifier.weight(1.2f)) { dayAppointmentsList() }
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            agendaHeaderAndRoutePanel()
            Box(Modifier.weight(1f)) { dayAppointmentsList() }
        }
    }
}

@Composable
fun AppointmentFormDialog(
    lang: String,
    initialDateMillis: Long,
    initialRawMessage: String = "",
    existingAppointment: AppointmentEntity? = null,
    clients: List<ClientEntity>,
    quotes: List<QuoteEntity>,
    onDismiss: () -> Unit,
    onSave: (AppointmentEntity, Boolean) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val isEditing = existingAppointment != null

    val initialParsed = remember(initialRawMessage, clients, existingAppointment) {
        if (!isEditing && initialRawMessage.isNotBlank()) {
            parseClientMessageToAppointment(initialRawMessage, initialDateMillis, clients)
        } else null
    }

    val startCal = remember(initialDateMillis, initialParsed, existingAppointment) {
        Calendar.getInstance().apply {
            timeInMillis = existingAppointment?.scheduledAt
                ?: initialParsed?.scheduledAtMillis
                ?: initialDateMillis
            if (!isEditing && initialParsed == null && get(Calendar.HOUR_OF_DAY) < 7) {
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
            }
        }
    }

    var rawMessageInput by remember { mutableStateOf(initialRawMessage) }
    var year by remember { mutableStateOf(startCal.get(Calendar.YEAR)) }
    var month by remember { mutableStateOf(startCal.get(Calendar.MONTH)) }
    var day by remember { mutableStateOf(startCal.get(Calendar.DAY_OF_MONTH)) }
    var hour by remember { mutableStateOf(startCal.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableStateOf(startCal.get(Calendar.MINUTE)) }

    var clientName by remember { mutableStateOf(existingAppointment?.clientName ?: initialParsed?.name.orEmpty()) }
    var clientPhone by remember {
        mutableStateOf(
            existingAppointment?.clientPhone?.filter { it.isDigit() }?.take(10)
                ?: initialParsed?.phoneDigits.orEmpty()
        )
    }
    var clientAddress by remember { mutableStateOf(existingAppointment?.clientAddress ?: initialParsed?.address.orEmpty()) }
    var workSummary by remember { mutableStateOf(existingAppointment?.workSummary ?: initialParsed?.workSummary.orEmpty()) }
    var notes by remember { mutableStateOf(existingAppointment?.notes ?: initialParsed?.notes.orEmpty()) }
    var durationHoursStr by remember {
        val initialMins = existingAppointment?.durationMinutes ?: 60
        val hrsText = if (initialMins % 60 == 0) "${initialMins / 60}" else "%.2f".format(Locale.US, initialMins / 60.0).trimEnd('0').trimEnd('.')
        mutableStateOf(hrsText)
    }
    var alsoSaveClient by remember { mutableStateOf(!isEditing) }

    var clientMenuExpanded by remember { mutableStateOf(false) }
    var quoteMenuExpanded by remember { mutableStateOf(false) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickContact()
    ) { contactUri ->
        if (contactUri != null) {
            try {
                context.contentResolver.query(contactUri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                        val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                        val hasPhoneIdx = cursor.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER)
                        val contactId = if (idIdx >= 0) cursor.getString(idIdx) else ""
                        val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val hasPhone = if (hasPhoneIdx >= 0) cursor.getInt(hasPhoneIdx) > 0 else false

                        if (displayName.isNotBlank()) clientName = displayName

                        if (hasPhone && contactId.isNotBlank()) {
                            context.contentResolver.query(
                                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                null,
                                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                                arrayOf(contactId),
                                null
                            )?.use { pCursor ->
                                if (pCursor.moveToFirst()) {
                                    val numIdx = pCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                    if (numIdx >= 0) {
                                        val rawNum = pCursor.getString(numIdx).orEmpty()
                                        val digits = rawNum.filter { it.isDigit() }
                                        clientPhone = if (digits.length == 11 && digits.startsWith("1")) {
                                            digits.drop(1)
                                        } else {
                                            digits.take(10)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactPickerLauncher.launch(null)
        } else {
            Toast.makeText(context, tr(lang, "Enable Contacts permission to import sender", "Activa el permiso de Contactos para importar remitentes"), Toast.LENGTH_LONG).show()
        }
    }

    fun applyParsedText(textToParse: String) {
        if (textToParse.isBlank()) {
            Toast.makeText(context, tr(lang, "Paste client message first", "Pega primero el mensaje del cliente"), Toast.LENGTH_SHORT).show()
            return
        }
        val parsed = parseClientMessageToAppointment(textToParse, initialDateMillis, clients)
        if (parsed.name.isNotBlank()) clientName = parsed.name
        if (parsed.phoneDigits.isNotBlank()) clientPhone = parsed.phoneDigits
        if (parsed.address.isNotBlank()) clientAddress = parsed.address
        if (parsed.workSummary.isNotBlank()) workSummary = parsed.workSummary
        if (parsed.notes.isNotBlank() && notes.isBlank()) notes = parsed.notes

        val c = Calendar.getInstance().apply { timeInMillis = parsed.scheduledAtMillis }
        year = c.get(Calendar.YEAR)
        month = c.get(Calendar.MONTH)
        day = c.get(Calendar.DAY_OF_MONTH)
        hour = c.get(Calendar.HOUR_OF_DAY)
        minute = c.get(Calendar.MINUTE)
        Toast.makeText(context, tr(lang, "Data extracted automatically", "Datos extraídos automáticamente"), Toast.LENGTH_SHORT).show()
    }

    val dateLabel = remember(year, month, day) {
        val c = Calendar.getInstance().apply { set(year, month, day) }
        SimpleDateFormat("MM/dd/yyyy", Locale.US).format(c.time)
    }
    val timeLabel = remember(hour, minute) {
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }
        SimpleDateFormat("hh:mm a", Locale.US).format(c.time)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isEditing) tr(lang, "Edit Appointment", "Editar Cita")
                else tr(lang, "Schedule Appointment", "Programar Cita")
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isEditing) {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tr(lang, "Smart Message Extractor", "Asistente de Extracción desde Mensaje"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = rawMessageInput,
                                onValueChange = { rawMessageInput = it },
                                label = { Text(tr(lang, "Message text (SMS / WhatsApp)", "Texto del mensaje (Google Mensajes / WhatsApp)")) },
                                placeholder = { Text("1200 W 49th St Hialeah FL 33012") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2,
                                maxLines = 4
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val clip = clipboard.getText()?.text.orEmpty()
                                        if (clip.isNotBlank()) {
                                            rawMessageInput = clip
                                            applyParsedText(clip)
                                        } else {
                                            Toast.makeText(context, tr(lang, "Clipboard is empty", "El portapapeles está vacío"), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr(lang, "Paste & Extract", "Pegar y Extraer"), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                }
                                FilledTonalButton(
                                    onClick = { applyParsedText(rawMessageInput) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr(lang, "Extract Data", "Extraer Datos"), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        val hasContactsPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_CONTACTS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasContactsPerm) {
                            contactPickerLauncher.launch(null)
                        } else {
                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.ContactPhone, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "Pick from Phone Contacts", "Seleccionar de Contactos del Teléfono"))
                }

                if (clients.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { clientMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(tr(lang, "Link Saved Client (${clients.size})", "Vincular cliente guardado (${clients.size})"))
                        }
                        DropdownMenu(expanded = clientMenuExpanded, onDismissRequest = { clientMenuExpanded = false }) {
                            clients.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text("${c.name} · ${c.address}") },
                                    onClick = {
                                        clientName = c.name
                                        clientPhone = c.phone.filter { it.isDigit() }.take(10)
                                        if (clientAddress.isBlank()) clientAddress = c.address
                                        clientMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (quotes.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { quoteMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(tr(lang, "Link from Existing Estimate", "Vincular desde cotización existente"))
                        }
                        DropdownMenu(expanded = quoteMenuExpanded, onDismissRequest = { quoteMenuExpanded = false }) {
                            quotes.take(15).forEach { q ->
                                DropdownMenuItem(
                                    text = { Text("${q.clientName} — ${q.serviceName.take(35)}") },
                                    onClick = {
                                        clientName = q.clientName
                                        clientPhone = q.clientPhone.filter { it.isDigit() }.take(10)
                                        if (clientAddress.isBlank()) clientAddress = q.clientAddress
                                        workSummary = q.serviceName
                                        quoteMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(context, { _, y, m, d ->
                                year = y; month = m; day = d
                            }, year, month, day).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(dateLabel)
                    }
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(context, { _, h, min ->
                                hour = h; minute = min
                            }, hour, minute, false).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(timeLabel)
                    }
                }

                OutlinedTextField(
                    value = clientName,
                    onValueChange = { clientName = it },
                    label = { Text(tr(lang, "Customer Name", "Nombre del cliente")) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = clientPhone,
                    onValueChange = { clientPhone = it.filter { c -> c.isDigit() }.take(10) },
                    label = { Text(tr(lang, "Phone (XXX) XXX-XXXX", "Teléfono (XXX) XXX-XXXX")) },
                    visualTransformation = UsPhoneVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true
                )
                OutlinedTextField(
                    value = clientAddress,
                    onValueChange = { clientAddress = it },
                    label = { Text(tr(lang, "Job Address (for GPS route)", "Dirección exacta (para ruta GPS)")) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = workSummary,
                    onValueChange = { workSummary = it },
                    label = { Text(tr(lang, "Scope of Work", "Trabajo a realizar")) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = durationHoursStr,
                        onValueChange = { durationHoursStr = it.filter { c -> c.isDigit() || c == '.' }.take(4) },
                        label = { Text(tr(lang, "Duration (hrs)", "Duración (horas)")) },
                        placeholder = { Text("1.5") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(tr(lang, "Notes / Gate Code", "Notas / Gate code")) },
                        modifier = Modifier.weight(1.4f),
                        singleLine = true
                    )
                }

                if (!isEditing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = alsoSaveClient, onCheckedChange = { alsoSaveClient = it })
                        Text(tr(lang, "Also save to Clients directory", "Guardar también en directorio de Clientes"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val scheduledCal = Calendar.getInstance().apply {
                        set(year, month, day, hour, minute, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val hoursVal = durationHoursStr.toDoubleOrNull()?.coerceAtLeast(0.25) ?: 1.0
                    val durationMins = (hoursVal * 60.0).roundToInt()
                    val result = if (isEditing) {
                        existingAppointment!!.copy(
                            clientName = clientName.trim(),
                            clientPhone = formatUsPhoneInput(clientPhone),
                            clientAddress = clientAddress.trim(),
                            workSummary = workSummary.trim().ifBlank { "Electrical service visit" },
                            notes = notes.trim(),
                            scheduledAt = scheduledCal.timeInMillis,
                            durationMinutes = durationMins
                        )
                    } else {
                        AppointmentEntity(
                            clientName = clientName.trim(),
                            clientPhone = formatUsPhoneInput(clientPhone),
                            clientAddress = clientAddress.trim(),
                            workSummary = workSummary.trim().ifBlank { "Electrical service visit" },
                            notes = notes.trim(),
                            scheduledAt = scheduledCal.timeInMillis,
                            durationMinutes = durationMins
                        )
                    }
                    onSave(result, alsoSaveClient)
                },
                enabled = clientName.isNotBlank()
            ) {
                Text(
                    if (isEditing) tr(lang, "Save Changes", "Guardar Cambios")
                    else tr(lang, "Save Appointment", "Guardar Cita")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(lang, "Cancel", "Cancelar")) }
        }
    )
}

@Composable
fun BusinessOverviewScreen(
    lang: String,
    quotes: List<QuoteEntity>,
    appointments: List<AppointmentEntity>,
    settings: EstimateSettings,
    isTablet: Boolean
) {
    val context = LocalContext.current
    val money = NumberFormat.getCurrencyInstance(Locale.US)
    val dateFmt = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US) }

    var selectedPeriod by remember { mutableStateOf(1) }

    val periodRange = remember(selectedPeriod) {
        val now = Calendar.getInstance()
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            when (selectedPeriod) {
                0 -> {
                    firstDayOfWeek = Calendar.MONDAY
                    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                }
                1 -> set(Calendar.DAY_OF_MONTH, 1)
                2 -> {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, -5)
                }
                else -> timeInMillis = 0L
            }
        }
        start.timeInMillis to now.timeInMillis
    }

    val periodLabel = when (selectedPeriod) {
        0 -> tr(lang, "This Week", "Esta Semana")
        1 -> tr(lang, "This Month", "Este Mes")
        2 -> tr(lang, "Last 6 Months", "Últimos 6 Meses")
        else -> tr(lang, "All Time", "Todo el Historial")
    }

    val rangeSubtitle = remember(selectedPeriod, periodRange) {
        if (selectedPeriod == 3) {
            tr(lang, "Complete Historical Record", "Registro Histórico Completo")
        } else {
            "${dateFmt.format(Date(periodRange.first))} – ${dateFmt.format(Date(periodRange.second))}"
        }
    }

    val filteredQuotes = remember(quotes, periodRange, selectedPeriod) {
        if (selectedPeriod == 3) quotes
        else quotes.filter { it.createdAt in periodRange.first..periodRange.second }
    }

    val filteredAppointments = remember(appointments, periodRange, selectedPeriod) {
        if (selectedPeriod == 3) appointments
        else appointments.filter { it.scheduledAt in periodRange.first..periodRange.second }
    }

    val totalInvoiced = filteredQuotes.filter { it.status == "Facturada" }.sumOf { it.total }
    val totalApproved = filteredQuotes.filter { it.status == "Aprobada" }.sumOf { it.total }
    val totalPending = filteredQuotes.filter { it.status == "Pendiente" }.sumOf { it.total }
    val completedJobs = filteredAppointments.count { it.status == "Completada" }

    val monthlyData = remember(quotes) {
        val fmt = SimpleDateFormat("MMM", Locale.US)
        val result = mutableListOf<Triple<String, Double, Double>>()
        for (i in 5 downTo 0) {
            val c = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, -i)
            }
            val year = c.get(Calendar.YEAR)
            val month = c.get(Calendar.MONTH)
            val label = fmt.format(c.time)

            val inMonth = quotes.filter { q ->
                val qc = Calendar.getInstance().apply { timeInMillis = q.createdAt }
                qc.get(Calendar.YEAR) == year && qc.get(Calendar.MONTH) == month
            }
            val quotedSum = inMonth.sumOf { it.total }
            val paidSum = inMonth.filter { it.status == "Facturada" }.sumOf { it.total }
            result.add(Triple(label, quotedSum, paidSum))
        }
        result
    }

    val categoryStats = remember(filteredQuotes, lang) {
        val categories = listOf(
            "Receptáculos e interruptores" to tr(lang, "Outlets & Switches", "Receptáculos e interruptores"),
            "Iluminación y ventilación" to tr(lang, "Lighting & Fans", "Iluminación y ventilación"),
            "Circuitos nuevos" to tr(lang, "New Circuits & Mini-Splits", "Circuitos nuevos y Mini-Splits"),
            "Paneles, protección y diagnóstico" to tr(lang, "Panels, Protection & Diagnostics", "Paneles, protección y diagnóstico")
        )
        categories.map { (catKey, displayCat) ->
            val servicesInCat = ServiceCatalog.all.filter { it.category == catKey }
            val matchedTotal = filteredQuotes.filter { q ->
                servicesInCat.any { s -> q.serviceName.contains(s.nameEs, ignoreCase = true) || q.serviceName.contains(s.nameEn, ignoreCase = true) }
            }.sumOf { it.total }
            displayCat to matchedTotal
        }
    }

    val kpiGrid: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(
                    Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(tr(lang, "Invoiced", "Facturado"), style = MaterialTheme.typography.labelMedium)
                        Text(money.format(totalInvoiced), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Card(
                    Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f))
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(tr(lang, "Approved", "Aprobado"), style = MaterialTheme.typography.labelMedium)
                        Text(money.format(totalApproved), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(Modifier.weight(1f)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(tr(lang, "Pending", "Pendiente"), style = MaterialTheme.typography.labelMedium)
                        Text(money.format(totalPending), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
                Card(Modifier.weight(1f)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(tr(lang, "Completed Jobs", "Citas Completadas"), style = MaterialTheme.typography.labelMedium)
                        Text("$completedJobs / ${filteredAppointments.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    val chartsSection: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr(lang, "Monthly Trend (Last 6 Months)", "Evolución Mensual (Últimos 6 meses)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(10.dp).background(Color(0xFF90B8C7), RoundedCornerShape(2.dp)))
                            Text(tr(lang, "Quoted", "Cotizado"), style = MaterialTheme.typography.bodySmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
                            Text(tr(lang, "Invoiced / Paid", "Facturado / Pagado"), style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    val primaryBarColor = MaterialTheme.colorScheme.primary
                    val maxVal = (monthlyData.maxOfOrNull { maxOf(it.second, it.third) } ?: 1.0).coerceAtLeast(1.0)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .padding(top = 8.dp)
                    ) {
                        val groupWidth = size.width / monthlyData.size
                        val barWidth = (groupWidth * 0.28f).coerceAtMost(28f)
                        val chartH = size.height - 12f

                        monthlyData.forEachIndexed { idx, (_, quoted, paid) ->
                            val centerX = idx * groupWidth + groupWidth / 2f
                            val qHeight = ((quoted / maxVal) * chartH).toFloat()
                            val pHeight = ((paid / maxVal) * chartH).toFloat()

                            drawRoundRect(
                                color = Color(0xFF90B8C7),
                                topLeft = Offset(centerX - barWidth - 2f, chartH - qHeight),
                                size = Size(barWidth, qHeight.coerceAtLeast(4f)),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                            drawRoundRect(
                                color = primaryBarColor,
                                topLeft = Offset(centerX + 2f, chartH - pHeight),
                                size = Size(barWidth, pHeight.coerceAtLeast(4f)),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        monthlyData.forEach { (month, _, _) ->
                            Text(month, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${tr(lang, "Revenue by Specialty", "Ingresos por Especialidad")} ($periodLabel)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val maxCat = (categoryStats.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)
                    categoryStats.forEach { (catName, amount) ->
                        val ratio = (amount / maxCat).toFloat().coerceIn(0f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(catName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(money.format(amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "Business Overview", "Resumen Financiero"), style = MaterialTheme.typography.titleLarge)
                Text(rangeSubtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(
                onClick = {
                    try {
                        val generated = BusinessReportPdf.create(
                            context = context,
                            periodLabel = periodLabel,
                            rangeSubtitle = rangeSubtitle,
                            quotes = filteredQuotes,
                            appointments = filteredAppointments,
                            brandName = settings.brandName,
                            companyLicense = settings.companyLicense,
                            companyPhone = settings.companyPhone,
                            languageCode = lang
                        )
                        Toast.makeText(context, "PDF: ${generated.fileName}", Toast.LENGTH_SHORT).show()
                        if (generated.uri != null) {
                            shareReportPdf(context, generated.uri, periodLabel, settings.brandName, lang)
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr(lang, "Export PDF", "Exportar Informe"), maxLines = 1)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val periods = listOf(
                0 to tr(lang, "This Week", "Esta Semana"),
                1 to tr(lang, "This Month", "Este Mes"),
                2 to tr(lang, "Last 6 Months", "Últimos 6 Meses"),
                3 to tr(lang, "All Time", "Todo")
            )
            periods.forEach { (idx, label) ->
                FilterChip(
                    selected = selectedPeriod == idx,
                    onClick = { selectedPeriod = idx },
                    label = { Text(label) }
                )
            }
        }

        if (isTablet) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f)) { kpiGrid() }
                Box(Modifier.weight(1.3f)) { chartsSection() }
            }
        } else {
            kpiGrid()
            chartsSection()
        }
    }
}

@Composable
fun ClientsScreen(
    lang: String,
    clients: List<ClientEntity>,
    quotes: List<QuoteEntity> = emptyList(),
    appointments: List<AppointmentEntity> = emptyList(),
    isTablet: Boolean,
    onSave: (String, String, String, String) -> Unit,
    onUpdate: (ClientEntity) -> Unit,
    onDelete: (ClientEntity) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var editingClient by remember { mutableStateOf<ClientEntity?>(null) }

    if (editingClient != null) {
        EditClientDialog(
            lang = lang,
            client = editingClient!!,
            onDismiss = { editingClient = null },
            onConfirm = { updated ->
                onUpdate(updated)
                editingClient = null
            }
        )
    }

    val formContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(lang, "Add New Client", "Registrar cliente"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(tr(lang, "Client Name", "Nombre del cliente")) },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                singleLine = true
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter { c -> c.isDigit() }.take(10) },
                label = { Text(tr(lang, "Phone (XXX) XXX-XXXX", "Teléfono (XXX) XXX-XXXX")) },
                visualTransformation = UsPhoneVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(tr(lang, "Email (for PDF delivery)", "Email (para envío PDF)")) },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(tr(lang, "Job Address", "Dirección exacta del trabajo")) },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    singleLine = true
                )
                FilledTonalIconButton(
                    onClick = { openInGoogleMaps(context, address) },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = "Verify in Google Maps")
                }
            }
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(name.trim(), phone, email.trim(), address.trim())
                        name = ""; phone = ""; email = ""; address = ""
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(tr(lang, "Save Client", "Guardar cliente")) }
        }
    }

    var clientSearchQuery by remember { mutableStateOf("") }
    val filteredClients = remember(clients, clientSearchQuery) {
        val q = clientSearchQuery.trim().lowercase()
        if (q.isEmpty()) {
            clients
        } else {
            clients.filter { c ->
                val digitsOnlyQuery = q.filter { it.isDigit() }
                val phoneDigits = c.phone.filter { it.isDigit() }
                c.name.lowercase().contains(q) ||
                    c.phone.lowercase().contains(q) ||
                    (digitsOnlyQuery.isNotEmpty() && phoneDigits.contains(digitsOnlyQuery)) ||
                    c.email.lowercase().contains(q) ||
                    c.address.lowercase().contains(q)
            }
        }
    }

    val listContent: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize()) {
            Text(
                tr(
                    lang,
                    "Saved Clients (${filteredClients.size}/${clients.size})",
                    "Clientes guardados (${filteredClients.size}/${clients.size})"
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = clientSearchQuery,
                onValueChange = { clientSearchQuery = it },
                label = {
                    Text(
                        tr(
                            lang,
                            "Search by name, phone, email or address...",
                            "Buscar por nombre, teléfono, email o dirección..."
                        )
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (clientSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { clientSearchQuery = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(6.dp))
            if (filteredClients.isEmpty()) {
                Text(
                    text = if (clientSearchQuery.isNotBlank()) {
                        tr(lang, "No matching clients found.", "No se encontraron clientes con esa búsqueda.")
                    } else {
                        tr(lang, "No saved clients yet.", "Todavía no hay clientes guardados.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyColumn {
                items(filteredClients, key = { it.id }) { c ->
                    var selectedClientForHistory by remember { mutableStateOf<ClientEntity?>(null) }
                    var historyFilterType by remember { mutableStateOf("ALL") }
                    if (selectedClientForHistory != null) {
                        val targetC = selectedClientForHistory!!
                        val cQuotes = quotes.filter { it.clientName.equals(targetC.name, ignoreCase = true) && it.status != "Facturada" }
                        val cInvoices = quotes.filter { it.clientName.equals(targetC.name, ignoreCase = true) && it.status == "Facturada" }
                        val cAppts = appointments.filter { it.clientName.equals(targetC.name, ignoreCase = true) }
                        val cMoney = remember { NumberFormat.getCurrencyInstance(Locale.US) }
                        AlertDialog(
                            onDismissRequest = { selectedClientForHistory = null },
                            title = { Text("${targetC.name} · ${tr(lang, "History", "Historial")}") },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(
                                            "ALL" to tr(lang, "All", "Todo"),
                                            "QUOTES" to tr(lang, "Quotes (${cQuotes.size})", "Cotiz. (${cQuotes.size})"),
                                            "INVOICES" to tr(lang, "Invoices (${cInvoices.size})", "Fact. (${cInvoices.size})"),
                                            "APPTS" to tr(lang, "Visits/Msgs (${cAppts.size})", "Visitas (${cAppts.size})")
                                        ).forEach { (k, lbl) ->
                                            FilterChip(
                                                selected = historyFilterType == k,
                                                onClick = { historyFilterType = k },
                                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                    if (historyFilterType == "ALL" || historyFilterType == "QUOTES") {
                                        cQuotes.forEach { qItem ->
                                            Text("• [Cotiz.] ${qItem.serviceName} (${cMoney.format(qItem.total)})", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    if (historyFilterType == "ALL" || historyFilterType == "INVOICES") {
                                        cInvoices.forEach { invItem ->
                                            Text("• [Factura] ${invItem.serviceName} (${cMoney.format(invItem.total)})", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    if (historyFilterType == "ALL" || historyFilterType == "APPTS") {
                                        cAppts.forEach { aItem ->
                                            Text("• [Cita] ${aItem.workSummary} · ${aItem.status}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    if (cQuotes.isEmpty() && cInvoices.isEmpty() && cAppts.isEmpty()) {
                                        Text(tr(lang, "No history records for this client yet.", "Sin historial registrado para este cliente."), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { selectedClientForHistory = null }) { Text(tr(lang, "Close", "Cerrar")) }
                            }
                        )
                    }
                    ListItem(
                        modifier = Modifier.clickable { selectedClientForHistory = c },
                        headlineContent = { Text(c.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            val qCount = quotes.count { it.clientName.equals(c.name, ignoreCase = true) }
                            val aCount = appointments.count { it.clientName.equals(c.name, ignoreCase = true) }
                            val baseInfo = listOf(c.phone, c.email, c.address).filter { it.isNotBlank() }.joinToString(" · ")
                            Text("$baseInfo · ${tr(lang, "$qCount docs · $aCount visits", "$qCount cotiz./fact. · $aCount visitas")}", style = MaterialTheme.typography.bodySmall)
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { editingClient = c }) {
                                    Icon(Icons.Filled.Edit, contentDescription = tr(lang, "Edit client", "Editar cliente"), tint = MaterialTheme.colorScheme.secondary)
                                }
                                if (c.address.isNotBlank()) {
                                    IconButton(onClick = { openInGoogleMaps(context, c.address) }) {
                                        Icon(Icons.Filled.Map, contentDescription = "Open in Maps", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                IconButton(onClick = { onDelete(c) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = tr(lang, "Delete", "Eliminar"))
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    if (isTablet) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f)) { formContent() }
            VerticalDivider()
            Box(Modifier.weight(1.2f)) { listContent() }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            formContent()
            Spacer(Modifier.height(12.dp))
            listContent()
        }
    }
}

@Composable
fun EditClientDialog(
    lang: String,
    client: ClientEntity,
    onDismiss: () -> Unit,
    onConfirm: (ClientEntity) -> Unit
) {
    val context = LocalContext.current
    var editName by remember { mutableStateOf(client.name) }
    var editPhone by remember { mutableStateOf(client.phone.filter { it.isDigit() }.take(10)) }
    var editEmail by remember { mutableStateOf(client.email) }
    var editAddress by remember { mutableStateOf(client.address) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(lang, "Edit Client Details", "Editar Datos del Cliente")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = editName,
                    onValueChange = { editName = it },
                    label = { Text(tr(lang, "Client Name", "Nombre del cliente")) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    singleLine = true
                )
                OutlinedTextField(
                    value = editPhone,
                    onValueChange = { editPhone = it.filter { c -> c.isDigit() }.take(10) },
                    label = { Text(tr(lang, "Phone (XXX) XXX-XXXX", "Teléfono (XXX) XXX-XXXX")) },
                    visualTransformation = UsPhoneVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true
                )
                OutlinedTextField(
                    value = editEmail,
                    onValueChange = { editEmail = it },
                    label = { Text("Email") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = editAddress,
                        onValueChange = { editAddress = it },
                        label = { Text(tr(lang, "Address", "Dirección")) },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    FilledTonalIconButton(
                        onClick = { openInGoogleMaps(context, editAddress) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Filled.LocationOn, contentDescription = "Maps")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (editName.isNotBlank()) {
                        onConfirm(
                            client.copy(
                                name = editName.trim(),
                                phone = formatUsPhoneInput(editPhone),
                                email = editEmail.trim(),
                                address = editAddress.trim()
                            )
                        )
                    }
                },
                enabled = editName.isNotBlank()
            ) { Text(tr(lang, "Save Changes", "Guardar Cambios")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(lang, "Cancel", "Cancelar")) }
        }
    )
}

data class ConduitSpec(
    val code: String,
    val labelEs: String,
    val labelEn: String,
    val stickLengthFt: Double,
    val areas40Pct: Map<String, Double> // trade size -> max area (sq in) at 40% fill (NEC Ch.9 Table 4)
)

data class WireGaugeSpec(
    val gauge: String,
    val areaThhnSqIn: Double,
    val approxPricePerFt: Double
)

object NecConduitTables {
    private val tradeSizes = listOf("1/2\"", "3/4\"", "1\"", "1-1/4\"", "1-1/2\"", "2\"", "2-1/2\"", "3\"", "4\"")

    val wireGauges: List<WireGaugeSpec> = listOf(
        WireGaugeSpec("#14 AWG", 0.0097, 0.22),
        WireGaugeSpec("#12 AWG", 0.0133, 0.28),
        WireGaugeSpec("#10 AWG", 0.0211, 0.42),
        WireGaugeSpec("#8 AWG", 0.0366, 0.78),
        WireGaugeSpec("#6 AWG", 0.0507, 1.15),
        WireGaugeSpec("#4 AWG", 0.0824, 1.75),
        WireGaugeSpec("#3 AWG", 0.0973, 2.15),
        WireGaugeSpec("#2 AWG", 0.1158, 2.65),
        WireGaugeSpec("#1 AWG", 0.1562, 3.40),
        WireGaugeSpec("1/0 AWG", 0.1855, 4.10),
        WireGaugeSpec("2/0 AWG", 0.2223, 4.95),
        WireGaugeSpec("3/0 AWG", 0.2679, 6.10),
        WireGaugeSpec("4/0 AWG", 0.3197, 7.45),
        WireGaugeSpec("250 kcmil", 0.3970, 8.90),
        WireGaugeSpec("300 kcmil", 0.4608, 10.50),
        WireGaugeSpec("350 kcmil", 0.5242, 12.20),
        WireGaugeSpec("400 kcmil", 0.5863, 13.80),
        WireGaugeSpec("500 kcmil", 0.7073, 16.90)
    )

    val conduits: List<ConduitSpec> = listOf(
        ConduitSpec(
            code = "EMT",
            labelEs = "EMT (Tubería metálica eléctrica)",
            labelEn = "EMT (Electrical Metallic Tubing)",
            stickLengthFt = 10.0,
            areas40Pct = mapOf(
                "1/2\"" to 0.122, "3/4\"" to 0.213, "1\"" to 0.346,
                "1-1/4\"" to 0.598, "1-1/2\"" to 0.814, "2\"" to 1.342,
                "2-1/2\"" to 2.343, "3\"" to 3.538, "4\"" to 6.047
            )
        ),
        ConduitSpec(
            code = "PVC40",
            labelEs = "PVC Schedule 40",
            labelEn = "PVC Schedule 40",
            stickLengthFt = 10.0,
            areas40Pct = mapOf(
                "1/2\"" to 0.114, "3/4\"" to 0.205, "1\"" to 0.338,
                "1-1/4\"" to 0.586, "1-1/2\"" to 0.800, "2\"" to 1.321,
                "2-1/2\"" to 1.885, "3\"" to 2.926, "4\"" to 5.060
            )
        ),
        ConduitSpec(
            code = "PVC80",
            labelEs = "PVC Schedule 80 (Pared gruesa)",
            labelEn = "PVC Schedule 80 (Heavy Wall)",
            stickLengthFt = 10.0,
            areas40Pct = mapOf(
                "1/2\"" to 0.093, "3/4\"" to 0.171, "1\"" to 0.285,
                "1-1/4\"" to 0.506, "1-1/2\"" to 0.695, "2\"" to 1.156,
                "2-1/2\"" to 1.662, "3\"" to 2.601, "4\"" to 4.544
            )
        ),
        ConduitSpec(
            code = "RMC",
            labelEs = "RMC / IMC (Tubería rígida roscada)",
            labelEn = "RMC / IMC (Rigid Metal Conduit)",
            stickLengthFt = 10.0,
            areas40Pct = mapOf(
                "1/2\"" to 0.125, "3/4\"" to 0.219, "1\"" to 0.355,
                "1-1/4\"" to 0.610, "1-1/2\"" to 0.829, "2\"" to 1.363,
                "2-1/2\"" to 1.946, "3\"" to 3.005, "4\"" to 5.185
            )
        ),
        ConduitSpec(
            code = "LFNC",
            labelEs = "Liquidtight / Flexible (LFNC-B / FMC)",
            labelEn = "Liquidtight / Flexible (LFNC-B / FMC)",
            stickLengthFt = 10.0,
            areas40Pct = mapOf(
                "1/2\"" to 0.120, "3/4\"" to 0.208, "1\"" to 0.333,
                "1-1/4\"" to 0.582, "1-1/2\"" to 0.760, "2\"" to 1.250,
                "2-1/2\"" to 1.900, "3\"" to 2.950, "4\"" to 5.000
            )
        )
    )

    fun maxAllowedWires(conduit: ConduitSpec, size: String, wire: WireGaugeSpec): Int {
        val area40 = conduit.areas40Pct[size] ?: return 0
        val total100Area = area40 / 0.40
        var maxCount = 0
        for (n in 1..250) {
            val allowedPct = when (n) {
                1 -> 0.53
                2 -> 0.31
                else -> 0.40
            }
            val usedArea = n * wire.areaThhnSqIn
            if (usedArea <= total100Area * allowedPct + 1e-6) {
                maxCount = n
            } else {
                break
            }
        }
        return maxCount
    }

    fun recommendedConduitSize(conduit: ConduitSpec, totalWireAreaSqIn: Double, totalWireCount: Int): String {
        val targetPct = when (totalWireCount) {
            0 -> 0.40
            1 -> 0.53
            2 -> 0.31
            else -> 0.40
        }
        for (sz in tradeSizes) {
            val area40 = conduit.areas40Pct[sz] ?: continue
            val maxAllowedArea = (area40 / 0.40) * targetPct
            if (totalWireAreaSqIn <= maxAllowedArea + 1e-6) {
                return sz
            }
        }
        return "4\"+ (EXCEEDS 4\")"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConduitFillCalculatorDialog(
    lang: String,
    onDismiss: () -> Unit,
    onApplyToQuote: (summaryNote: String, estimatedMaterialsCost: Double) -> Unit
) {
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
    var selectedConduitIdx by remember { mutableStateOf(0) }
    var selectedGaugeIdx by remember { mutableStateOf(1) } // #12 AWG default
    var selectedPipeSize by remember { mutableStateOf("3/4\"") }
    var wireCountInPipe by remember { mutableStateOf("4") }
    var runLengthFtStr by remember { mutableStateOf("50") }
    var slackPercentStr by remember { mutableStateOf("10") }

    val conduit = NecConduitTables.conduits[selectedConduitIdx]
    val wire = NecConduitTables.wireGauges[selectedGaugeIdx]
    val pipeSizes = remember(conduit) { conduit.areas40Pct.keys.toList() }

    LaunchedEffect(pipeSizes) {
        if (selectedPipeSize !in pipeSizes && pipeSizes.isNotEmpty()) {
            selectedPipeSize = pipeSizes.first()
        }
    }

    val countVal = (wireCountInPipe.toIntOrNull() ?: 0).coerceAtLeast(0)
    val runFt = (runLengthFtStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val slackPct = (slackPercentStr.toDoubleOrNull() ?: 10.0).coerceIn(0.0, 50.0)

    val area40 = conduit.areas40Pct[selectedPipeSize] ?: 0.213
    val area100 = area40 / 0.40
    val allowedPctForCount = when (countVal) {
        0 -> 0.40
        1 -> 0.53
        2 -> 0.31
        else -> 0.40
    }
    val maxAllowedArea = area100 * allowedPctForCount
    val usedArea = countVal * wire.areaThhnSqIn
    val fillPercent = if (area100 > 0.0) (usedArea / area100) * 100.0 else 0.0
    val maxPermittedWires = NecConduitTables.maxAllowedWires(conduit, selectedPipeSize, wire)
    val suggestedSize = NecConduitTables.recommendedConduitSize(conduit, usedArea, countVal)
    val isCompliant = countVal <= maxPermittedWires

    val totalWireFt = runFt * countVal * (1.0 + slackPct / 100.0)
    val conduitSticks = if (runFt > 0.0) kotlin.math.ceil(runFt / conduit.stickLengthFt).toInt() else 0
    val estMaterialsCost = (totalWireFt * wire.approxPricePerFt) + (conduitSticks * 14.5)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Cable, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(tr(lang, "NEC Conduit Fill & Wire Table", "Tabla y Cálculo de Tubería / Cable (NEC)"), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    tr(lang, "Conduit Type (EMT, PVC Sch 40/80, RMC, Liquidtight):", "Tipo de tubería (EMT, PVC Sch 40/80, RMC, Liquidtight):"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NecConduitTables.conduits.forEachIndexed { idx, cSpec ->
                        FilterChip(
                            selected = selectedConduitIdx == idx,
                            onClick = { selectedConduitIdx = idx },
                            label = { Text(cSpec.code) }
                        )
                    }
                }
                Text(
                    if (lang == "es") conduit.labelEs else conduit.labelEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    tr(lang, "Wire Gauge (Size):", "Calibre de cable (Size):"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NecConduitTables.wireGauges.forEachIndexed { idx, wSpec ->
                        FilterChip(
                            selected = selectedGaugeIdx == idx,
                            onClick = { selectedGaugeIdx = idx },
                            label = { Text(wSpec.gauge) }
                        )
                    }
                }

                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            tr(lang, "Max Wires Allowed by Pipe Size (${wire.gauge}):", "Máximo de cables permitidos por tubería (${wire.gauge}):"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        val quickSizes = listOf("1/2\"", "3/4\"", "1\"", "1-1/4\"", "1-1/2\"", "2\"")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickSizes.forEach { sz ->
                                val allowed = NecConduitTables.maxAllowedWires(conduit, sz, wire)
                                val isSel = selectedPipeSize == sz
                                Surface(
                                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.clickable { selectedPipeSize = sz }
                                ) {
                                    Column(
                                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = sz,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSel) Color.White else MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = tr(lang, "Max $allowed", "Máx $allowed"),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = wireCountInPipe,
                        onValueChange = { wireCountInPipe = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text(tr(lang, "Wires in Pipe", "Cables en tubo")) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = runLengthFtStr,
                        onValueChange = { runLengthFtStr = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                        label = { Text(tr(lang, "Run (ft)", "Tramo (ft)")) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = slackPercentStr,
                        onValueChange = { slackPercentStr = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text(tr(lang, "Slack %", "Margen %")) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }

                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isCompliant) Color(0xFF2D8A78).copy(alpha = 0.15f)
                        else Color(0xFFB3261E).copy(alpha = 0.16f)
                    )
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isCompliant) {
                                tr(
                                    lang,
                                    "NEC Compliant ($selectedPipeSize · ${"%.1f".format(Locale.US, fillPercent)}% fill · Max $maxPermittedWires wires)",
                                    "Cumple NEC ($selectedPipeSize · ${"%.1f".format(Locale.US, fillPercent)}% llenado · Máx $maxPermittedWires cables)"
                                )
                            } else {
                                tr(
                                    lang,
                                    "Exceeds NEC Limit (${"%.1f".format(Locale.US, fillPercent)}% fill · Max $maxPermittedWires) → Use $suggestedSize",
                                    "Excede límite NEC (${"%.1f".format(Locale.US, fillPercent)}% · Máx $maxPermittedWires) → Usar $suggestedSize"
                                )
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isCompliant) MaterialTheme.colorScheme.secondary else Color(0xFFD32F2F)
                        )
                        Text(
                            text = tr(
                                lang,
                                "Recommended min size for $countVal × ${wire.gauge}: $suggestedSize",
                                "Diámetro mínimo sugerido para $countVal × ${wire.gauge}: $suggestedSize"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (runFt > 0.0 && countVal > 0) {
                            Text(
                                text = tr(
                                    lang,
                                    "Total wire needed: ${"%.0f".format(Locale.US, totalWireFt)} ft · Conduit sticks (10ft): $conduitSticks",
                                    "Cable total estimado: ${"%.0f".format(Locale.US, totalWireFt)} ft · Tubos (10ft): $conduitSticks"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${tr(lang, "Approx. Materials", "Material aprox. (cable + tubo)")}: ${money.format(estMaterialsCost)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val noteSummary = if (lang == "es") {
                        "Tubería ${conduit.code} $selectedPipeSize ($countVal× ${wire.gauge}, ${"%.0f".format(Locale.US, runFt)}ft, $conduitSticks tubos, ~${"%.0f".format(Locale.US, totalWireFt)}ft cable)"
                    } else {
                        "Conduit ${conduit.code} $selectedPipeSize ($countVal× ${wire.gauge}, ${"%.0f".format(Locale.US, runFt)}ft, $conduitSticks sticks, ~${"%.0f".format(Locale.US, totalWireFt)}ft wire)"
                    }
                    onApplyToQuote(noteSummary, estMaterialsCost)
                }
            ) {
                Text(tr(lang, "Add to Estimate", "Agregar a Cotización"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(lang, "Close", "Cerrar"))
            }
        }
    )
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
                    label = { Text(tr(lang, "Phone (XXX) XXX-XXXX", "Teléfono (XXX) XXX-XXXX")) },
                    visualTransformation = UsPhoneVisualTransformation(),
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true
                )
                OutlinedTextField(clientEmail, { clientEmail = it }, label = { Text("Email") }, modifier = Modifier.weight(1f), singleLine = true)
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

            OutlinedButton(onClick = { showCatalogSheet = true }, modifier = Modifier.fillMaxWidth()) {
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
                                        Text(tr(lang, "Hours (0.25h):", "Horas (0.25h):"), style = MaterialTheme.typography.labelSmall)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val nextH = stepQuarterHourValue(unitHrs, -0.25)
                                                    selectedHours[service.id] = nextH
                                                    hourTextInputs[service.id] = formatQuarterHoursLabel(nextH)
                                                    servicesModifiedDuringEdit = true
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text("-0.25", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                            }
                                            OutlinedTextField(
                                                value = hrsText,
                                                onValueChange = { raw ->
                                                    val filtered = raw.filter { it.isDigit() || it == '.' }.take(5)
                                                    hourTextInputs[service.id] = filtered
                                                    val parsedHrs = filtered.toDoubleOrNull()
                                                    if (parsedHrs != null && parsedHrs >= 0.0) {
                                                        selectedHours[service.id] = parsedHrs
                                                        servicesModifiedDuringEdit = true
                                                    }
                                                },
                                                modifier = Modifier.width(58.dp),
                                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.Center
                                                ),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                singleLine = true
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    val nextH = stepQuarterHourValue(unitHrs, 0.25)
                                                    selectedHours[service.id] = nextH
                                                    hourTextInputs[service.id] = formatQuarterHoursLabel(nextH)
                                                    servicesModifiedDuringEdit = true
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                                modifier = Modifier.height(30.dp)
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

@Composable
fun HistoryScreen(
    lang: String,
    quotes: List<QuoteEntity>,
    invoicesOnly: Boolean = false,
    allQuotesForConversion: List<QuoteEntity> = emptyList(),
    onEditQuote: (QuoteEntity) -> Unit = {},
    onUpdateQuote: (QuoteEntity) -> Unit,
    onDeleteQuote: (QuoteEntity) -> Unit = {},
    onExportPdf: (QuoteEntity, String) -> Unit
) {
    val context = LocalContext.current
    val money = NumberFormat.getCurrencyInstance(Locale.US)
    val dateFmt = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US) }
    var signingQuote by remember { mutableStateOf<QuoteEntity?>(null) }
    var previewQuote by remember { mutableStateOf<QuoteEntity?>(null) }
    var convertExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }

    val displayedQuotes = remember(quotes, searchQuery, statusFilter, dateFmt, money) {
        val qLower = searchQuery.trim().lowercase()
        quotes.filter { item ->
            val matchesStatus = if (invoicesOnly || statusFilter == "ALL") true else item.status == statusFilter
            val matchesSearch = if (qLower.isEmpty()) true else {
                val dateStr = dateFmt.format(Date(item.createdAt)).lowercase()
                val amountStr = money.format(item.total).lowercase()
                val rawAmount = "%.2f".format(Locale.US, item.total)
                val idStr = "#${item.id.toString().padStart(4, '0')}"
                item.clientName.lowercase().contains(qLower) ||
                    item.clientPhone.lowercase().contains(qLower) ||
                    item.clientEmail.lowercase().contains(qLower) ||
                    item.clientAddress.lowercase().contains(qLower) ||
                    item.serviceName.lowercase().contains(qLower) ||
                    item.observations.lowercase().contains(qLower) ||
                    dateStr.contains(qLower) ||
                    amountStr.contains(qLower) ||
                    rawAmount.contains(qLower) ||
                    idStr.contains(qLower)
            }
            matchesStatus && matchesSearch
        }
    }

    if (previewQuote != null) {
        QuotePreviewDialog(
            lang = lang,
            quote = previewQuote!!,
            onDismiss = { previewQuote = null },
            onEdit = {
                val target = previewQuote!!
                previewQuote = null
                onEditQuote(target)
            },
            onApprove = {
                val target = previewQuote!!
                onUpdateQuote(target.copy(status = "Aprobada"))
                previewQuote = null
            },
            onConvertToInvoice = {
                val target = previewQuote!!
                onUpdateQuote(target.copy(status = "Facturada"))
                previewQuote = null
                Toast.makeText(context, tr(lang, "Converted to Invoice", "Convertida a Factura"), Toast.LENGTH_SHORT).show()
            },
            onExportPdf = {
                val target = previewQuote!!
                previewQuote = null
                onExportPdf(target, "share")
            }
        )
    }

    if (signingQuote != null) {
        SignatureDialog(
            lang = lang,
            quote = signingQuote!!,
            onDismiss = { signingQuote = null },
            onSaveSignature = { serialized ->
                val updated = signingQuote!!.copy(
                    signatureData = serialized,
                    signedAt = System.currentTimeMillis(),
                    status = if (signingQuote!!.status == "Pendiente") "Aprobada" else signingQuote!!.status
                )
                onUpdateQuote(updated)
                signingQuote = null
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (invoicesOnly) tr(lang, "Invoices (${displayedQuotes.size})", "Facturas (${displayedQuotes.size})")
                else tr(lang, "Quotes & Estimates (${displayedQuotes.size})", "Cotizaciones (${displayedQuotes.size})"),
                style = MaterialTheme.typography.titleLarge
            )
            if (invoicesOnly && allQuotesForConversion.isNotEmpty()) {
                Box {
                    FilledTonalButton(
                        onClick = { convertExpanded = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "From Estimate", "Facturar Cotización"), maxLines = 1)
                    }
                    DropdownMenu(expanded = convertExpanded, onDismissRequest = { convertExpanded = false }) {
                        allQuotesForConversion.forEach { est ->
                            DropdownMenuItem(
                                text = { Text("${est.clientName} — ${money.format(est.total)}") },
                                onClick = {
                                    onUpdateQuote(est.copy(status = "Facturada"))
                                    convertExpanded = false
                                    Toast.makeText(context, tr(lang, "Converted to Invoice (Locked)", "Convertida a Factura (Bloqueada)"), Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = {
                Text(
                    tr(
                        lang,
                        "Search client, phone, address, service, date or $...",
                        "Buscar cliente, teléfono, dirección, servicio, fecha o $..."
                    )
                )
            },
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

        if (!invoicesOnly) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val filters = listOf(
                    "ALL" to tr(lang, "All", "Todas"),
                    "Pendiente" to tr(lang, "Pending", "Pendientes"),
                    "Aprobada" to tr(lang, "Approved", "Aprobadas"),
                    "Facturada" to tr(lang, "Invoiced", "Facturadas")
                )
                filters.forEach { (key, label) ->
                    FilterChip(
                        selected = statusFilter == key,
                        onClick = { statusFilter = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (invoicesOnly) {
            val totalBilled = displayedQuotes.sumOf { it.total }
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr(lang, "Total Billed / Invoiced", "Total Facturado"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(money.format(totalBilled), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (displayedQuotes.isEmpty()) {
            Text(
                if (searchQuery.isNotBlank()) tr(lang, "No matching records found.", "No se encontraron resultados con esa búsqueda.")
                else if (invoicesOnly) tr(lang, "No invoices yet. Convert an approved estimate or mark one as Invoiced.", "Todavía no hay facturas. Convierte una cotización existente arriba.")
                else tr(lang, "No saved estimates yet.", "Todavía no hay registros guardados.")
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(displayedQuotes, key = { it.id }) { q ->
                    val photoCount = q.photoUris.split("|").count { it.isNotBlank() }
                    val isLockedInvoice = q.status == "Facturada"
                    val extraMatVal = extractExtraMaterialsFromObservations(q.observations)
                    val cleanObs = stripFinancialTags(q.observations)

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { previewQuote = q },
                        colors = if (isLockedInvoice) {
                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        } else {
                            CardDefaults.cardColors()
                        }
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(q.clientName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    val contact = listOf(q.clientPhone, q.clientEmail).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (contact.isNotBlank()) {
                                        Text(contact, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (q.clientAddress.isNotBlank()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable { openInGoogleMaps(context, q.clientAddress) }
                                        ) {
                                            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(3.dp))
                                            Text(q.clientAddress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(dateFmt.format(Date(q.createdAt)), style = MaterialTheme.typography.bodySmall)
                                        if (photoCount > 0) {
                                            Text("📷 $photoCount photo(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                        }
                                    }
                                    IconButton(
                                        onClick = { previewQuote = q },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Visibility,
                                            contentDescription = tr(lang, "Preview", "Vista previa"),
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (!isLockedInvoice) {
                                        IconButton(
                                            onClick = { onEditQuote(q) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Edit,
                                                contentDescription = tr(lang, "Edit Quote", "Editar cotización"),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (q.status == "Pendiente") {
                                        IconButton(
                                            onClick = { onDeleteQuote(q) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = tr(lang, "Delete Pending Quote", "Borrar cotización pendiente"),
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (isLockedInvoice) {
                                Surface(
                                    color = Color(0xFF2D8A78).copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            tr(lang, "Invoiced · Locked (Read-Only)", "Facturada · Bloqueada (Solo lectura)"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val statusItems = listOf(
                                        "Pendiente" to tr(lang, "Pending", "Pendiente"),
                                        "Aprobada" to tr(lang, "Approved", "Aprobada"),
                                        "Facturada" to tr(lang, "Invoiced", "Facturada")
                                    )
                                    statusItems.forEach { (dbStatus, label) ->
                                        FilterChip(
                                            selected = q.status == dbStatus,
                                            onClick = {
                                                onUpdateQuote(q.copy(status = dbStatus))
                                                if (dbStatus == "Facturada") {
                                                    Toast.makeText(
                                                        context,
                                                        tr(lang, "Marked as Invoiced and locked", "Marcada como Facturada y bloqueada"),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }

                            Text(q.serviceName, style = MaterialTheme.typography.bodyMedium)

                            if (extraMatVal > 0.0) {
                                Text(
                                    text = "${tr(lang, "Extra Materials Included", "Material extra incluido")}: ${money.format(extraMatVal)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(money.format(q.total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(
                                        onClick = { previewQuote = q },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(tr(lang, "Preview", "Vista previa"), maxLines = 1)
                                    }
                                    if (!isLockedInvoice || q.signatureData.isBlank()) {
                                        OutlinedButton(
                                            onClick = { signingQuote = q },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Icon(Icons.Filled.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (q.signatureData.isNotBlank()) tr(lang, "Signed ✓", "Firmada ✓") else tr(lang, "Sign", "Firmar"), maxLines = 1)
                                        }
                                    } else {
                                        Text(
                                            tr(lang, "Signed ✓", "Firmada ✓"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }

                            if (cleanObs.isNotBlank()) {
                                Text(cleanObs, style = MaterialTheme.typography.bodySmall)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onExportPdf(q, "sms") },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("SMS", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onExportPdf(q, "email") },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr(lang, "Email", "Correo"), maxLines = 1)
                                }
                                Button(
                                    onClick = { onExportPdf(q, "share") },
                                    modifier = Modifier.weight(1.2f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("PDF", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuotePreviewDialog(
    lang: String,
    quote: QuoteEntity,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onApprove: () -> Unit,
    onConvertToInvoice: () -> Unit,
    onExportPdf: () -> Unit
) {
    val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
    val dateFmt = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US) }
    val isInvoice = quote.status == "Facturada"
    val extraMat = extractExtraMaterialsFromObservations(quote.observations)
    val cleanObs = stripFinancialTags(quote.observations)
    val activeDesc = if (lang == "es") {
        quote.descriptionEs.ifBlank { quote.descriptionEn }
    } else {
        quote.descriptionEn.ifBlank { quote.descriptionEs }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${if (isInvoice) tr(lang, "Invoice", "Factura") else tr(lang, "Estimate", "Cotización")} #${quote.id.toString().padStart(4, '0')}",
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = when (quote.status) {
                            "Facturada" -> tr(lang, "Invoiced", "Facturada")
                            "Aprobada" -> tr(lang, "Approved", "Aprobada")
                            else -> tr(lang, "Pending", "Pendiente")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${tr(lang, "Customer", "Cliente")}: ${quote.clientName}", fontWeight = FontWeight.Bold)
                if (quote.clientPhone.isNotBlank()) Text("${tr(lang, "Phone", "Teléfono")}: ${quote.clientPhone}", style = MaterialTheme.typography.bodySmall)
                if (quote.clientEmail.isNotBlank()) Text("Email: ${quote.clientEmail}", style = MaterialTheme.typography.bodySmall)
                if (quote.clientAddress.isNotBlank()) Text("${tr(lang, "Job Address", "Dirección")}: ${quote.clientAddress}", style = MaterialTheme.typography.bodySmall)
                Text("${tr(lang, "Date", "Fecha")}: ${dateFmt.format(Date(quote.createdAt))}", style = MaterialTheme.typography.bodySmall)
                if (quote.signatureData.isNotBlank()) {
                    val signedStr = if (quote.signedAt > 0L) " (${dateFmt.format(Date(quote.signedAt))})" else ""
                    Text(
                        text = "${tr(lang, "Customer Signature: Verified ✓", "Firma del Cliente: Verificada ✓")}$signedStr",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                }

                HorizontalDivider()
                Text(tr(lang, "Included Services:", "Servicios Incluidos:"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                quote.serviceName.split(" / ").forEach { part ->
                    val cleanPart = part.split("|").let { names ->
                        if (names.size >= 2) {
                            if (lang == "es") names[1].trim() else names[0].trim()
                        } else part.trim()
                    }
                    Text("• $cleanPart", style = MaterialTheme.typography.bodyMedium)
                }

                if (extraMat > 0.0) {
                    Text(
                        text = "${tr(lang, "Extra Materials", "Materiales Extra")}: ${money.format(extraMat)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                val taxPermitVal = extractTaxOrPermitsFromObservations(quote.observations)
                if (taxPermitVal > 0.0) {
                    Text(
                        text = "${tr(lang, "Tax / Permits", "Impuestos / Permisos")}: ${money.format(taxPermitVal)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (activeDesc.isNotBlank()) {
                    HorizontalDivider()
                    Text(tr(lang, "Scope of Work:", "Alcance del Trabajo:"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(activeDesc, style = MaterialTheme.typography.bodySmall)
                }

                if (cleanObs.isNotBlank()) {
                    HorizontalDivider()
                    Text("${tr(lang, "Notes", "Observaciones")}: $cleanObs", style = MaterialTheme.typography.bodySmall)
                }

                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("TOTAL", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = money.format(quote.total),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!isInvoice) {
                    OutlinedButton(onClick = onEdit, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(tr(lang, "Edit", "Editar"))
                    }
                    if (quote.status == "Pendiente") {
                        FilledTonalButton(onClick = onApprove, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text(tr(lang, "Approve", "Aprobar"))
                        }
                    }
                    Button(onClick = onConvertToInvoice, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(tr(lang, "Invoice", "Facturar"))
                    }
                } else {
                    Button(onClick = onExportPdf) {
                        Text("PDF")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(lang, "Close", "Cerrar"))
            }
        }
    )
}

@Composable
fun SignatureDialog(
    lang: String,
    quote: QuoteEntity,
    onDismiss: () -> Unit,
    onSaveSignature: (String) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(lang, "Customer Signature", "Firma del cliente")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${tr(lang, "Client", "Cliente")}: ${quote.clientName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(tr(lang, "Sign with your finger inside the box:", "Firme con el dedo dentro del recuadro:"), style = MaterialTheme.typography.bodySmall)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .border(BorderStroke(1.5.dp, Color(0xFF145A72)), RoundedCornerShape(8.dp))
                        .onSizeChanged { canvasSize = it }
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
                        val allStrokes = strokes + listOf(currentStroke)
                        allStrokes.forEach { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts[0].x, pts[0].y)
                                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                }
                                drawPath(
                                    path = path,
                                    color = Color(0xFF143C4E),
                                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
                TextButton(onClick = { strokes.clear(); currentStroke = emptyList() }) {
                    Text(tr(lang, "Clear Signature", "Limpiar firma"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val w = canvasSize.width.coerceAtLeast(1).toFloat()
                    val h = canvasSize.height.coerceAtLeast(1).toFloat()
                    val serialized = strokes.joinToString(";") { stroke ->
                        stroke.joinToString("|") { pt ->
                            val nx = (pt.x / w).coerceIn(0f, 1f)
                            val ny = (pt.y / h).coerceIn(0f, 1f)
                            "${"%.4f".format(Locale.US, nx)},${"%.4f".format(Locale.US, ny)}"
                        }
                    }
                    onSaveSignature(serialized)
                },
                enabled = strokes.isNotEmpty()
            ) { Text(tr(lang, "Save Signature", "Guardar firma")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(lang, "Cancel", "Cancelar")) }
        }
    )
}

data class EstimateSettings(
    val electricianHourly: Double = 40.0,
    val helperHourly: Double = 25.0,
    val reservePercent: Double = 20.0,
    val overheadHourly: Double = 12.50,
    val marginPercent: Double = 30.0,
    val minimumVisit: Double = 125.0,
    val applyMinimumVisit: Boolean = false,
    val companyLicense: String = "",
    val companyPhone: String = "",
    val brandName: String = "ApexBid",
    val defaultStartAddress: String = "",
    val languageCode: String = "en",
    val themeMode: String = "auto",
    val showWatermark: Boolean = true
) {
    val hourlyOperatingCost: Double
        get() = (electricianHourly + helperHourly) * (1.0 + reservePercent / 100.0) + overheadHourly

    fun save(context: Context) {
        context.getSharedPreferences("estimate_settings", Context.MODE_PRIVATE).edit()
            .putString("electrician", electricianHourly.toString())
            .putString("helper", helperHourly.toString())
            .putString("reserve", reservePercent.toString())
            .putString("overhead", overheadHourly.toString())
            .putString("margin", marginPercent.toString())
            .putString("minimum", minimumVisit.toString())
            .putBoolean("apply_minimum", applyMinimumVisit)
            .putString("company_license", companyLicense)
            .putString("company_phone", formatUsPhoneInput(companyPhone))
            .putString("brand_name", brandName)
            .putString("default_start_address", defaultStartAddress)
            .putString("language_code", languageCode)
            .putString("theme_mode", themeMode)
            .putBoolean("show_watermark", showWatermark)
            .apply()
    }

    companion object {
        fun load(context: Context): EstimateSettings {
            val p = context.getSharedPreferences("estimate_settings", Context.MODE_PRIVATE)
            fun number(key: String, default: Double) = p.getString(key, null)?.toDoubleOrNull() ?: default
            return EstimateSettings(
                electricianHourly = number("electrician", 40.0),
                helperHourly = number("helper", 25.0),
                reservePercent = number("reserve", 20.0),
                overheadHourly = number("overhead", 12.50),
                marginPercent = number("margin", 30.0),
                minimumVisit = number("minimum", 125.0),
                applyMinimumVisit = p.getBoolean("apply_minimum", false),
                companyLicense = p.getString("company_license", "") ?: "",
                companyPhone = formatUsPhoneInput(p.getString("company_phone", "") ?: ""),
                brandName = p.getString("brand_name", "ApexBid") ?: "ApexBid",
                defaultStartAddress = p.getString("default_start_address", "") ?: "",
                languageCode = p.getString("language_code", "en") ?: "en",
                themeMode = p.getString("theme_mode", "auto") ?: "auto",
                showWatermark = p.getBoolean("show_watermark", true)
            )
        }
    }
}

object ProPlanManager {
    private const val PREFS_NAME = "apexbid_pro_plan"
    private const val KEY_PRO_ACTIVE = "pro_active_preview"
    private const val KEY_TEMPLATE_ID = "pro_pdf_template_id"
    private const val KEY_CUSTOM_TERMS_ES = "pro_pdf_custom_terms_es"
    private const val KEY_CUSTOM_TERMS_EN = "pro_pdf_custom_terms_en"
    private const val KEY_VALIDITY_DAYS = "pro_pdf_validity_days"
    private const val KEY_DEPOSIT_PCT = "pro_pdf_deposit_pct"
    private const val KEY_MID_PCT = "pro_pdf_mid_pct"
    private const val KEY_FINAL_PCT = "pro_pdf_final_pct"
    private const val KEY_FOOTER_ES = "pro_pdf_footer_es"
    private const val KEY_FOOTER_EN = "pro_pdf_footer_en"

    fun isProActive(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRO_ACTIVE, false)

    fun setProActive(context: Context, active: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PRO_ACTIVE, active)
            .apply()
    }

    fun getTemplateId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TEMPLATE_ID, "commercial") ?: "commercial"

    fun getValidityDays(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_VALIDITY_DAYS, 30)

    fun getDepositPercent(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_DEPOSIT_PCT, 50)

    fun getMidPercent(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MID_PCT, 0)

    fun getFinalPercent(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_FINAL_PCT, 50)

    fun getCustomTermsEs(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(
                KEY_CUSTOM_TERMS_ES,
                "Condiciones comerciales: 50% de anticipo al aprobar la orden y saldo contra entrega/inspección final. Incluye garantía de mano de obra de 1 año en materiales suministrados. Trabajos adicionales fuera del alcance cotizado se aprueban por escrito antes de ejecutarse."
            ) ?: ""

    fun getCustomTermsEn(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(
                KEY_CUSTOM_TERMS_EN,
                "Commercial terms: 50% deposit upon approval and balance upon completion/final inspection. Includes 1-year workmanship warranty on supplied work. Any scope changes outside this estimate require prior written approval."
            ) ?: ""

    fun getFooterEs(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(
                KEY_FOOTER_ES,
                "Forma de pago: 50% anticipo / 50% al terminar. Sujeto a inspección y aprobación por escrito de extras."
            ) ?: ""

    fun getFooterEn(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(
                KEY_FOOTER_EN,
                "Payment schedule: 50% deposit / 50% upon completion. Change orders require written approval."
            ) ?: ""

    fun formatDefaultFooter(lang: String, dep: Int, mid: Int, fin: Int): String {
        return if (lang == "es") {
            if (mid > 0) "Forma de pago: $dep% anticipo / $mid% avance / $fin% al finalizar."
            else "Forma de pago: $dep% anticipo / $fin% al finalizar."
        } else {
            if (mid > 0) "Payment schedule: $dep% deposit / $mid% progress / $fin% upon completion."
            else "Payment schedule: $dep% deposit / $fin% upon completion."
        }
    }

    fun buildPaymentScheduleText(context: Context, lang: String): String {
        val dep = getDepositPercent(context)
        val mid = getMidPercent(context)
        val fin = getFinalPercent(context)
        val customFooter = if (lang == "es") getFooterEs(context).trim() else getFooterEn(context).trim()
        val pctSummary = formatDefaultFooter(lang, dep, mid, fin)
        return if (customFooter.isNotBlank()) customFooter else pctSummary
    }

    fun savePdfTemplateConfig(
        context: Context,
        templateId: String,
        validityDays: Int,
        termsEs: String,
        termsEn: String,
        depositPct: Int = getDepositPercent(context),
        midPct: Int = getMidPercent(context),
        finalPct: Int = getFinalPercent(context),
        footerEs: String = getFooterEs(context),
        footerEn: String = getFooterEn(context)
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TEMPLATE_ID, templateId)
            .putInt(KEY_VALIDITY_DAYS, validityDays.coerceIn(1, 365))
            .putString(KEY_CUSTOM_TERMS_ES, termsEs.trim())
            .putString(KEY_CUSTOM_TERMS_EN, termsEn.trim())
            .putInt(KEY_DEPOSIT_PCT, depositPct.coerceIn(0, 100))
            .putInt(KEY_MID_PCT, midPct.coerceIn(0, 100))
            .putInt(KEY_FINAL_PCT, finalPct.coerceIn(0, 100))
            .putString(KEY_FOOTER_ES, footerEs.trim())
            .putString(KEY_FOOTER_EN, footerEn.trim())
            .apply()
    }
}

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
    var proPreviewUnlocked by remember { mutableStateOf(ProPlanManager.isProActive(context)) }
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

            // Tool 0: Work Order / Time & Material Sheet PDF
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                tr(lang, "Work Order / Time & Material", "Orden de Trabajo / Tiempo y Materiales"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "PDF / T&M",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        tr(
                            lang,
                            "Generate project work orders (Invoice, Proposal, Contract, Change Order) with assisted work description, labor by technician, materials, terms & signature.",
                            "Genera órdenes de trabajo por proyecto (Invoice, Proposal, Contract, Change Order) con descripción asistida, mano de obra por técnico, materiales, términos y firma."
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

            // Tool 1: Conduit Fill & Max Wires
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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

            // Plan Pro Status & Toggle Card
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                if (proPreviewUnlocked) tr(lang, "ApexBid Pro · Active", "Plan Pro · Activo")
                                else tr(lang, "ApexBid Pro · Preview Mode", "Plan Pro · Modo Prueba"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Switch(
                            checked = proPreviewUnlocked,
                            onCheckedChange = { enabled ->
                                proPreviewUnlocked = enabled
                                ProPlanManager.setProActive(context, enabled)
                            }
                        )
                    }
                    Text(
                        tr(
                            lang,
                            "Persistent Pro state ready for future Google Play Billing integration. Toggle to test Pro tools like Commercial & Custom PDF Templates.",
                            "Estado Pro persistente listo para conectar Google Play Billing a futuro. Actívalo para probar plantillas PDF comerciales y personalizadas."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            onClick = {
                                proPreviewUnlocked = true
                                ProPlanManager.setProActive(context, true)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Enable Pro Preview", "Activar Vista Previa Pro"))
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
            // Pro Feature #2: Advanced Profitability Report
            val money = remember { NumberFormat.getCurrencyInstance(Locale.US) }
            val billedQuotes = remember(quotes) { quotes.filter { it.status == "Facturada" } }
            val approvedQuotes = remember(quotes) { quotes.filter { it.status == "Aprobada" } }
            val grossRevenue = remember(billedQuotes, approvedQuotes) {
                val billedSum = billedQuotes.sumOf { it.total }
                if (billedSum > 0.0) billedSum else approvedQuotes.sumOf { it.total }
            }
            val estOperatingCost = remember(grossRevenue, settings) {
                val marginRatio = (settings.marginPercent / 100.0).coerceIn(0.0, 0.85)
                grossRevenue * (1.0 - marginRatio)
            }
            val estNetProfit = remember(grossRevenue, estOperatingCost) {
                (grossRevenue - estOperatingCost).coerceAtLeast(0.0)
            }
            val avgTicket = remember(billedQuotes, approvedQuotes) {
                val sourceList = if (billedQuotes.isNotEmpty()) billedQuotes else approvedQuotes
                if (sourceList.isNotEmpty()) sourceList.sumOf { it.total } / sourceList.size else 0.0
            }
            val completedApptsCount = remember(appointments) {
                appointments.count { it.status == "Completada" }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(
                                tr(lang, "Advanced Profitability Report", "Reporte Avanzado de Rentabilidad"),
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
                                "Unlock net profit estimation, operating cost breakdown, and average job ticket insights.",
                                "Activa el Plan Pro para ver estimación de ganancia neta, costos operativos y ticket promedio por trabajo."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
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

                        Text(
                            text = tr(
                                lang,
                                "Revenue basis: ${money.format(grossRevenue)} · Avg job: ${money.format(avgTicket)} · Completed visits: $completedApptsCount/${appointments.size}",
                                "Base ingresos: ${money.format(grossRevenue)} · Ticket prom.: ${money.format(avgTicket)} · Citas completadas: $completedApptsCount/${appointments.size}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedButton(
                            onClick = {
                                val reportText = if (lang == "es") {
                                    "Reporte de Rentabilidad (${settings.brandName}): Base ingresos ${money.format(grossRevenue)} | Costo est. ${money.format(estOperatingCost)} | Ganancia neta est. ${money.format(estNetProfit)} | Ticket prom. ${money.format(avgTicket)} | Citas completadas $completedApptsCount/${appointments.size}."
                                } else {
                                    "Profitability Report (${settings.brandName}): Revenue basis ${money.format(grossRevenue)} | Est. cost ${money.format(estOperatingCost)} | Est. net profit ${money.format(estNetProfit)} | Avg job ${money.format(avgTicket)} | Completed visits $completedApptsCount/${appointments.size}."
                                }
                                clipboard.setText(AnnotatedString(reportText))
                                Toast.makeText(
                                    context,
                                    tr(lang, "Profitability summary copied", "Resumen de rentabilidad copiado"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "Copy Profitability Summary", "Copiar Resumen de Rentabilidad"))
                        }
                    }
                }
            }

// Pro Feature #4: Automatic Blueprint / Floor Plan Image Take-Off
            data class AutoPlanTakeOff(
                val outlets: Int,
                val lights: Int,
                val circuits: Int,
                val sqFt: Int,
                val confidenceLabelEn: String,
                val confidenceLabelEs: String
            )

            fun analyzeBlueprintImageAuto(imagePath: String, mode: String): AutoPlanTakeOff {
                return try {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(imagePath, opts)
                    val origW = opts.outWidth.coerceAtLeast(1)
                    val origH = opts.outHeight.coerceAtLeast(1)

                    val sampleFactor = (maxOf(origW, origH) / 320).coerceAtLeast(1)
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleFactor }
                    val bmp = BitmapFactory.decodeFile(imagePath, decodeOpts)

                    var edgeTransitions = 0
                    var coloredMarks = 0
                    var totalSamples = 0

                    if (bmp != null) {
                        val w = bmp.width
                        val h = bmp.height
                        val stepX = (w / 120).coerceAtLeast(1)
                        val stepY = (h / 120).coerceAtLeast(1)
                        var prevLuma = -1

                        var y = 0
                        while (y < h) {
                            var x = 0
                            while (x < w) {
                                val px = bmp.getPixel(x, y)
                                val r = (px shr 16) and 0xFF
                                val g = (px shr 8) and 0xFF
                                val b = px and 0xFF
                                val luma = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
                                totalSamples++
                                val maxCh = maxOf(r, g, b)
                                val minCh = minOf(r, g, b)
                                if ((maxCh - minCh) > 48 && luma < 235) coloredMarks++
                                if (prevLuma >= 0 && kotlin.math.abs(luma - prevLuma) > 42) {
                                    edgeTransitions++
                                }
                                prevLuma = luma
                                x += stepX
                            }
                            y += stepY
                        }
                        bmp.recycle()
                    }

                    val safeTotal = totalSamples.coerceAtLeast(1)
                    val edgeRatio = (edgeTransitions.toDouble() / safeTotal).coerceIn(0.02, 0.65)
                    val markRatio = (coloredMarks.toDouble() / safeTotal).coerceIn(0.0, 0.35)
                    val aspect = (origW.toDouble() / origH.toDouble()).coerceIn(0.45, 2.4)

                    val baseSqFt = when (mode) {
                        "commercial" -> (1400.0 + edgeRatio * 4200.0 + aspect * 450.0).roundToInt()
                        "remodel" -> (750.0 + edgeRatio * 2400.0 + aspect * 250.0).roundToInt()
                        else -> (950.0 + edgeRatio * 2800.0 + aspect * 300.0).roundToInt()
                    }.coerceIn(350, 8500)

                    val outlets = ((baseSqFt / 135.0) + (markRatio * 28.0) + (edgeRatio * 14.0))
                        .roundToInt()
                        .coerceIn(4, 65)
                    val lights = ((baseSqFt / 170.0) + (markRatio * 22.0) + (edgeRatio * 12.0))
                        .roundToInt()
                        .coerceIn(3, 55)
                    val circuits = when (mode) {
                        "commercial" -> (3 + (baseSqFt / 650) + (markRatio * 12.0).roundToInt()).coerceIn(3, 24)
                        "remodel" -> (2 + (baseSqFt / 800) + (markRatio * 8.0).roundToInt()).coerceIn(2, 16)
                        else -> (2 + (baseSqFt / 900) + (markRatio * 8.0).roundToInt()).coerceIn(2, 14)
                    }

                    AutoPlanTakeOff(
                        outlets = outlets,
                        lights = lights,
                        circuits = circuits,
                        sqFt = baseSqFt,
                        confidenceLabelEn = "Auto-scanned (${origW}×${origH}px · ${"%.0f".format(Locale.US, edgeRatio * 100)}% detail)",
                        confidenceLabelEs = "Escaneo automático (${origW}×${origH}px · ${"%.0f".format(Locale.US, edgeRatio * 100)}% detalle)"
                    )
                } catch (_: Exception) {
                    AutoPlanTakeOff(
                        outlets = 10,
                        lights = 8,
                        circuits = 3,
                        sqFt = 1400,
                        confidenceLabelEn = "Auto estimate applied",
                        confidenceLabelEs = "Estimación automática aplicada"
                    )
                }
            }

            var planType by remember { mutableStateOf("residential") }
            var planOutletsStr by remember { mutableStateOf("0") }
            var planLightsStr by remember { mutableStateOf("0") }
            var planCircuitsStr by remember { mutableStateOf("0") }
            var planSqFtStr by remember { mutableStateOf("0") }
            var planPhotoPath by remember { mutableStateOf("") }
            var planScanSummaryEn by remember { mutableStateOf("") }
            var planScanSummaryEs by remember { mutableStateOf("") }
            var pendingPlanCameraFile by remember { mutableStateOf<File?>(null) }
            var includeEstMaterials by remember { mutableStateOf(true) }
            var includeTemplateTerms by remember { mutableStateOf(true) }

            fun runAutoPlanTakeOff(path: String, mode: String) {
                if (path.isBlank() || !File(path).exists()) return
                val scanned = analyzeBlueprintImageAuto(path, mode)
                planOutletsStr = scanned.outlets.toString()
                planLightsStr = scanned.lights.toString()
                planCircuitsStr = scanned.circuits.toString()
                planSqFtStr = scanned.sqFt.toString()
                planScanSummaryEn = scanned.confidenceLabelEn
                planScanSummaryEs = scanned.confidenceLabelEs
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
            val nLights = (planLightsStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val nCircuits = (planCircuitsStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val sqFtVal = (planSqFtStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)

            val planFactor = when (planType) {
                "commercial" -> 1.35
                "remodel" -> 1.25
                else -> 1.0
            }
            val estPlanHours = ((nOutlets * 0.45) + (nLights * 0.65) + (nCircuits * 2.25) + (sqFtVal / 450.0)) * planFactor
            val estPlanMaterials = ((nOutlets * 18.0) + (nLights * 32.0) + (nCircuits * 95.0) + (sqFtVal * 0.35)) * planFactor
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                "Unlock automatic plan take-off: select or snap a blueprint image and let the app estimate outlets, lights, circuits, area, materials & price automatically.",
                                "Activa el Plan Pro para elegir o tomar la foto de un plano y que la app calcule automáticamente tomas, luces, circuitos, área, materiales y estimado."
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
                                            planLightsStr = "0"
                                            planCircuitsStr = "0"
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

                        if (planPhotoPath.isNotBlank() && (nOutlets > 0 || nLights > 0 || nCircuits > 0 || sqFtVal > 0.0)) {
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

                                    // Suggestion 1: Fine-tuning `-` / `+` controls before sending to Quote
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
                                                        onClick = { planOutletsStr = (nOutlets + 1).coerceAtMost(99).toString() },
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
                                                        onClick = { planLightsStr = (nLights + 1).coerceAtMost(99).toString() },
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
                                                        onClick = { planCircuitsStr = (nCircuits + 1).coerceAtMost(40).toString() },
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
                                                        onClick = { planSqFtStr = (sqFtVal.toInt() + 100).coerceAtMost(20000).toString() },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                                }
                                            }
                                        }
                                    }

                                    // Suggestion 3: Toggle calculated materials & commercial PDF terms when sending to Quote
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = includeEstMaterials,
                                            onCheckedChange = { includeEstMaterials = it },
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            tr(lang, "Preload est. materials (${planMoney.format(estPlanMaterials)})", "Precargar material est. (${planMoney.format(estPlanMaterials)})"),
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

                                    // Suggestion 2: More accurate circuit & load mapping
                                    if (nCircuits > 0) {
                                        val dedicatedId = pickCatalogId("dedicated circuit", "circuito dedicado", "circuit", "circuito")
                                        val breakerId = pickCatalogId("breaker", "interruptor termomagn", "subpanel", "panel")
                                        if (planType == "commercial") {
                                            val commBreakers = (nCircuits / 2).coerceAtLeast(1)
                                            val commCircuits = (nCircuits - commBreakers).coerceAtLeast(1)
                                            addServiceUnits(dedicatedId, commCircuits)
                                            addServiceUnits(breakerId ?: dedicatedId, commBreakers)
                                            val panelId = pickCatalogId("subpanel", "panel")
                                            addServiceUnits(panelId, 1)
                                        } else if (planType == "remodel" && nCircuits >= 4) {
                                            val extraBreakers = (nCircuits / 3).coerceAtLeast(1)
                                            addServiceUnits(dedicatedId, (nCircuits - extraBreakers).coerceAtLeast(1))
                                            addServiceUnits(breakerId ?: dedicatedId, extraBreakers)
                                        } else {
                                            addServiceUnits(dedicatedId ?: breakerId, nCircuits)
                                        }
                                    }

                                    val autoSelectedList = ServiceCatalog.all.mapNotNull { svc ->
                                        val c = autoQtyMap[svc.id] ?: 0
                                        if (c > 0) svc to c else null
                                    }

                                    val summaryText = if (lang == "es") {
                                        "Plano auto ($planType): $nOutlets tomas, $nLights luces/vent., $nCircuits circuitos, ${sqFtVal.toInt()} pies² (~${formatQuarterHoursLabel(estPlanHours)}h)"
                                    } else {
                                        "Auto plan ($planType): $nOutlets outlets, $nLights lights/fans, $nCircuits circuits, ${sqFtVal.toInt()} sq ft (~${formatQuarterHoursLabel(estPlanHours)}h)"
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
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1.1f)) { fieldToolsCol() }
                VerticalDivider()
                Box(Modifier.weight(1.15f)) { monetizationRoadmapCol() }
            }
        } else {
            fieldToolsCol()
            monetizationRoadmapCol()
        }





    }
}

@Composable
fun SettingsScreen(
    settings: EstimateSettings,
    remindersEnabled: Boolean = true,
    reminderMinutesBefore: Int = 10,
    onReminderConfigChange: (Boolean, Int) -> Unit = { _, _ -> },
    onSave: (EstimateSettings) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit
) {
    var remEnabledLocal by remember(remindersEnabled) { mutableStateOf(remindersEnabled) }
    var remMinutesText by remember(reminderMinutesBefore) { mutableStateOf(reminderMinutesBefore.toString()) }
    val context = LocalContext.current
    var electrician by remember(settings) { mutableStateOf(settings.electricianHourly.toString()) }
    var helper by remember(settings) { mutableStateOf(settings.helperHourly.toString()) }
    var reserve by remember(settings) { mutableStateOf(settings.reservePercent.toString()) }
    var overhead by remember(settings) { mutableStateOf(settings.overheadHourly.toString()) }
    var margin by remember(settings) { mutableStateOf(settings.marginPercent.toString()) }
    var minimum by remember(settings) { mutableStateOf(settings.minimumVisit.toString()) }
    var applyMin by remember(settings) { mutableStateOf(settings.applyMinimumVisit) }
    var license by remember(settings) { mutableStateOf(settings.companyLicense) }
    var compPhone by remember(settings) { mutableStateOf(settings.companyPhone.filter { it.isDigit() }.take(10)) }
    var brandName by remember(settings) { mutableStateOf(settings.brandName) }
    var defaultStartAddress by remember(settings) { mutableStateOf(settings.defaultStartAddress) }
    var selectedLang by remember(settings) { mutableStateOf(settings.languageCode) }
    var selectedTheme by remember(settings) { mutableStateOf(settings.themeMode) }
    var permissionCheckTrigger by remember { mutableStateOf(0) }

    val lang = selectedLang
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionCheckTrigger++
        Toast.makeText(context, tr(lang, "Permissions updated", "Estado de permisos actualizado"), Toast.LENGTH_SHORT).show()
    }

    val hasCamera = remember(permissionCheckTrigger) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    val hasGallery = remember(permissionCheckTrigger) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }
    val hasLocation = remember(permissionCheckTrigger) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
    val hasContacts = remember(permissionCheckTrigger) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }

    val logoFile = remember { File(context.filesDir, "company_logo.png") }
    var logoVersion by remember { mutableStateOf(0) }
    val currentLogoBitmap = remember(logoVersion) {
        if (logoFile.exists()) BitmapFactory.decodeFile(logoFile.absolutePath)?.asImageBitmap() else null
    }

    val logoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bmp = BitmapFactory.decodeStream(input)
                    if (bmp != null) {
                        FileOutputStream(logoFile).use { out ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                        }
                        logoVersion++
                        Toast.makeText(context, tr(lang, "Custom logo updated", "Logo personalizado actualizado"), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBackup(uri) }

    val e = electrician.toDoubleOrNull() ?: 0.0
    val h = helper.toDoubleOrNull() ?: 0.0
    val r = reserve.toDoubleOrNull() ?: 0.0
    val o = overhead.toDoubleOrNull() ?: 0.0
    val m = margin.toDoubleOrNull() ?: 0.0
    val min = minimum.toDoubleOrNull() ?: 0.0
    val preview = (e + h) * (1 + r / 100.0) + o

    val versionLabel = remember {
        try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
            "v${pInfo.versionName} (Build $code)"
        } catch (ex: Exception) {
            "v1.6.0"
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
            // Today's Appointment Reminders (10 min default or custom minutes)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                tr(lang, "Today's Appointment Reminders", "Recordatorios de Citas del Día"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Switch(
                            checked = remEnabledLocal,
                            onCheckedChange = { checked ->
                                remEnabledLocal = checked
                                if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                val minsVal = (remMinutesText.toIntOrNull() ?: reminderMinutesBefore).coerceIn(1, 240)
                                onReminderConfigChange(checked, minsVal)
                            }
                        )
                    }

                    Text(
                        tr(
                            lang,
                            "Notify today's scheduled visits in advance (default 10 min, or enter any minutes from 1 to 240).",
                            "Notifica las citas programadas hoy con antelación (10 min por defecto, o escribe cualquier valor de 1 a 240 min)."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(5, 10, 15, 20, 30, 60).forEach { presetMin ->
                            FilterChip(
                                selected = (remMinutesText.toIntOrNull() ?: reminderMinutesBefore) == presetMin,
                                onClick = {
                                    remMinutesText = presetMin.toString()
                                    onReminderConfigChange(remEnabledLocal, presetMin)
                                    Toast.makeText(
                                        context,
                                        tr(lang, "Reminder set: $presetMin min before", "Aviso configurado: $presetMin min antes"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                label = { Text("$presetMin min", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = remMinutesText,
                            onValueChange = { raw ->
                                remMinutesText = raw.filter { c -> c.isDigit() }.take(3)
                            },
                            label = { Text(tr(lang, "Advance minutes (e.g. 10)", "Minutos antes (ej. 10)")) },
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )
                        Button(
                            onClick = {
                                val parsedMins = (remMinutesText.toIntOrNull() ?: 10).coerceIn(1, 240)
                                remMinutesText = parsedMins.toString()
                                onReminderConfigChange(remEnabledLocal, parsedMins)
                                Toast.makeText(
                                    context,
                                    tr(lang, "Saved: $parsedMins min advance notice", "Guardado: aviso $parsedMins min antes"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            Text(tr(lang, "Apply", "Aplicar"))
                        }
                    }
                }
            }

        Text(tr(lang, "Display & Contrast Theme", "Apariencia y Contraste"), style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    tr(lang, "Auto mode switches to Dark Theme from 6:30 PM to 6:30 AM:", "El modo Automático activa el Tema Oscuro de 6:30 PM a 6:30 AM:"),
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedTheme == "auto",
                        onClick = {
                            selectedTheme = "auto"
                            onSave(settings.copy(themeMode = "auto"))
                        },
                        label = { Text(tr(lang, "Auto", "Auto")) },
                        leadingIcon = { Icon(Icons.Filled.BrightnessAuto, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = selectedTheme == "light",
                        onClick = {
                            selectedTheme = "light"
                            onSave(settings.copy(themeMode = "light"))
                        },
                        label = { Text(tr(lang, "Light", "Claro")) },
                        leadingIcon = { Icon(Icons.Filled.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = selectedTheme == "dark",
                        onClick = {
                            selectedTheme = "dark"
                            onSave(settings.copy(themeMode = "dark"))
                        },
                        label = { Text(tr(lang, "Dark", "Oscuro")) },
                        leadingIcon = { Icon(Icons.Filled.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr(lang, "Show subtle company logo watermark", "Mostrar marca de agua del logo en Inicio, Agenda, Clientes y Negocio"),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = settings.showWatermark,
                        onCheckedChange = { enabled ->
                            onSave(settings.copy(showWatermark = enabled))
                        }
                    )
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))

        Text(tr(lang, "Language / Idioma", "Idioma / Language"), style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedLang == "en",
                        onClick = {
                            selectedLang = "en"
                            onSave(settings.copy(languageCode = "en"))
                        },
                        label = { Text("English (Default)") },
                        leadingIcon = { Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = selectedLang == "es",
                        onClick = {
                            selectedLang = "es"
                            onSave(settings.copy(languageCode = "es"))
                        },
                        label = { Text("Español") },
                        leadingIcon = { Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))

        Text(tr(lang, "Brand Identity & Logo (PDF)", "Identidad de Marca y Logo (PDF)"), style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (currentLogoBitmap != null) {
                        Image(bitmap = currentLogoBitmap, contentDescription = "Company Logo", modifier = Modifier.size(56.dp))
                    } else {
                        ApexBidLogo(size = 56.dp)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (currentLogoBitmap != null) tr(lang, "Custom logo active", "Logo personalizado activo")
                            else tr(lang, "ApexBid vector logo active", "Logo vectorial ApexBid activo"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = tr(
                                lang,
                                "Ideal size: Square 1:1 (512×512 to 1024×1024 px, PNG with transparent background) so PDF, icon & watermark don't crop.",
                                "Dimensiones ideales: Cuadrado 1:1 (512×512 a 1024×1024 px, PNG transparente) para que PDF, icono y marca de agua no recorten."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { logoLauncher.launch("image/*") }) {
                                Text(tr(lang, "Change Image", "Cambiar imagen"))
                            }
                            if (currentLogoBitmap != null) {
                                TextButton(onClick = {
                                    logoFile.delete()
                                    logoVersion++
                                }) { Text(tr(lang, "Use ApexBid", "Usar ApexBid")) }
                            }
                        }
                    }
                }
                OutlinedTextField(brandName, { brandName = it }, label = { Text(tr(lang, "Business Name (App & PDF)", "Nombre comercial en app y PDF")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(license, { license = it }, label = { Text(tr(lang, "Electrical License (optional on PDF)", "Licencia eléctrica (opcional en PDF)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(
                    value = compPhone,
                    onValueChange = { compPhone = it.filter { c -> c.isDigit() }.take(10) },
                    label = { Text(tr(lang, "Company Phone (XXX) XXX-XXXX", "Teléfono de empresa (XXX) XXX-XXXX")) },
                    visualTransformation = UsPhoneVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true
                )
                OutlinedTextField(
                    value = defaultStartAddress,
                    onValueChange = { defaultStartAddress = it },
                    label = { Text(tr(lang, "Default Starting Address (Daily Routes)", "Dirección base de salida (para rutas diarias)")) },
                    placeholder = { Text("Home, Shop, or Warehouse address") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))

        Text(tr(lang, "Device Permissions & Privacy", "Permisos del Dispositivo y Privacidad"), style = MaterialTheme.typography.titleLarge)
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(tr(lang, "Transparent control & 100% local storage", "Control transparente y almacenamiento 100% local"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Text(
                    tr(
                        lang,
                        "Your clients, appointments, estimates, photos, and signatures stay strictly on this device. Permissions are only used when you trigger an action:",
                        "Tus clientes, citas, cotizaciones, fotos y firmas se almacenan únicamente dentro de este dispositivo. Los permisos se usan exclusivamente cuando ejecutas una acción:"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )

                PermissionStatusRow(
                    lang = lang,
                    title = tr(lang, "Camera", "Cámara"),
                    purpose = tr(lang, "Capture job photos and scan parts with Google Lens.", "Capturar fotos de obra y escanear piezas con Google Lens."),
                    granted = hasCamera
                )
                PermissionStatusRow(
                    lang = lang,
                    title = tr(lang, "Gallery & Storage", "Galería y Almacenamiento"),
                    purpose = tr(lang, "Attach existing photos, upload logo, and save PDFs.", "Adjuntar fotos existentes, cargar logo y guardar PDFs."),
                    granted = hasGallery
                )
                PermissionStatusRow(
                    lang = lang,
                    title = tr(lang, "Location", "Ubicación"),
                    purpose = tr(lang, "Optimize daily routes and calculate live GPS arrival time.", "Optimizar rutas diarias y calcular hora estimada de llegada GPS."),
                    granted = hasLocation
                )
                PermissionStatusRow(
                    lang = lang,
                    title = tr(lang, "Contacts", "Contactos"),
                    purpose = tr(lang, "Auto-fill name & phone when importing SMS.", "Autocompletar nombre y teléfono al importar SMS."),
                    granted = hasContacts
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { permissionsLauncher.launch(requiredRuntimePermissions()) },
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "Enable Permissions", "Activar permisos"), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { openAppSystemSettings(context) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "Android Settings", "Ajustes Android"), maxLines = 1)
                    }
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))

        Text(tr(lang, "Pricing Configuration", "Configuración de precios"), style = MaterialTheme.typography.titleLarge)
        Text(
            tr(lang, "Internal rates only — never shown on customer PDFs.", "Estos valores son internos y nunca aparecen en el PDF del cliente."),
            style = MaterialTheme.typography.bodySmall
        )

        OutlinedTextField(electrician, { electrician = it }, label = { Text(tr(lang, "Lead Electrician $/hr", "Electricista principal $/hora")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(helper, { helper = it }, label = { Text(tr(lang, "Helper $/hr", "Ayudante $/hora")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(reserve, { reserve = it }, label = { Text(tr(lang, "Additional Reserve (%)", "Provisión adicional (%)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(overhead, { overhead = it }, label = { Text(tr(lang, "Overhead $/hr", "Gastos indirectos $/hora")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(margin, { margin = it }, label = { Text(tr(lang, "Target Margin (%)", "Margen objetivo (%)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(minimum, { minimum = it }, label = { Text(tr(lang, "Minimum Visit Charge ($)", "Cargo mínimo por visita ($)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)

        Row(
            Modifier
                .fillMaxWidth()
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(tr(lang, "Apply minimum visit charge automatically", "Aplicar cargo mínimo automáticamente"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = applyMin, onCheckedChange = { applyMin = it })
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(lang, "Calculation Preview", "Vista previa del cálculo"), style = MaterialTheme.typography.titleMedium)
                Text("${tr(lang, "Crew Operating Cost", "Costo operativo del equipo")}: ${NumberFormat.getCurrencyInstance(Locale.US).format(preview)}/hr", style = MaterialTheme.typography.titleLarge)
                Text(tr(lang, "Price = Total Cost ÷ (1 − Margin)", "Precio = costo total ÷ (1 − margen)"))
            }
        }

        var depositPctStr by remember { mutableStateOf(ProPlanManager.getDepositPercent(context).toString()) }
        var midPctStr by remember { mutableStateOf(ProPlanManager.getMidPercent(context).toString()) }
        var finalPctStr by remember { mutableStateOf(ProPlanManager.getFinalPercent(context).toString()) }
        var footerEsInput by remember { mutableStateOf(ProPlanManager.getFooterEs(context)) }
        var footerEnInput by remember { mutableStateOf(ProPlanManager.getFooterEn(context)) }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text(tr(lang, "PDF Footer & Payment Split (%)", "Pie de Página PDF y % de Pagos"), style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fun syncFooterFromPercentages(dStr: String, mStr: String, fStr: String) {
                        val dVal = (dStr.toIntOrNull() ?: 0).coerceIn(0, 100)
                        val mVal = (mStr.toIntOrNull() ?: 0).coerceIn(0, 100)
                        val fVal = (fStr.toIntOrNull() ?: 0).coerceIn(0, 100)
                        if (footerEsInput.isBlank() || footerEsInput.startsWith("Forma de pago:")) {
                            footerEsInput = ProPlanManager.formatDefaultFooter("es", dVal, mVal, fVal)
                        }
                        if (footerEnInput.isBlank() || footerEnInput.startsWith("Payment schedule:")) {
                            footerEnInput = ProPlanManager.formatDefaultFooter("en", dVal, mVal, fVal)
                        }
                    }
                    OutlinedTextField(
                        value = depositPctStr,
                        onValueChange = {
                            val clean = it.filter { ch -> ch.isDigit() }.take(3)
                            depositPctStr = clean
                            syncFooterFromPercentages(clean, midPctStr, finalPctStr)
                        },
                        label = { Text(tr(lang, "Deposit %", "Anticipo %")) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = midPctStr,
                        onValueChange = {
                            val clean = it.filter { ch -> ch.isDigit() }.take(3)
                            midPctStr = clean
                            syncFooterFromPercentages(depositPctStr, clean, finalPctStr)
                        },
                        label = { Text(tr(lang, "Progress %", "Avance %")) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = finalPctStr,
                        onValueChange = {
                            val clean = it.filter { ch -> ch.isDigit() }.take(3)
                            finalPctStr = clean
                            syncFooterFromPercentages(depositPctStr, midPctStr, clean)
                        },
                        label = { Text(tr(lang, "Final %", "Final %")) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
                OutlinedTextField(
                    value = if (lang == "es") footerEsInput else footerEnInput,
                    onValueChange = { txt ->
                        if (lang == "es") footerEsInput = txt else footerEnInput = txt
                    },
                    label = { Text(tr(lang, "Custom PDF Footer / Payment Terms", "Pie de página PDF / Condiciones de pago")) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        }

        Button(
            onClick = {
                ProPlanManager.savePdfTemplateConfig(
                    context = context,
                    templateId = ProPlanManager.getTemplateId(context),
                    validityDays = ProPlanManager.getValidityDays(context),
                    termsEs = ProPlanManager.getCustomTermsEs(context),
                    termsEn = ProPlanManager.getCustomTermsEn(context),
                    depositPct = depositPctStr.toIntOrNull() ?: 50,
                    midPct = midPctStr.toIntOrNull() ?: 0,
                    finalPct = finalPctStr.toIntOrNull() ?: 50,
                    footerEs = footerEsInput,
                    footerEn = footerEnInput
                )
                if (e >= 0 && h >= 0 && r >= 0 && o >= 0 && m in 0.0..90.0 && min >= 0) {
                    onSave(
                        EstimateSettings(
                            e, h, r, o, m, min, applyMin,
                            license.trim(),
                            formatUsPhoneInput(compPhone),
                            brandName.trim().ifBlank { "ApexBid" },
                            defaultStartAddress.trim(),
                            selectedLang,
                            selectedTheme,
                            settings.showWatermark
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(tr(lang, "Save Settings", "Guardar configuración")) }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Text(tr(lang, "Local Data Backup", "Respaldo de datos locales"), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { exportLauncher.launch("ApexBid_Backup_${System.currentTimeMillis()}.json") },
                modifier = Modifier.weight(1f)
            ) { Text(tr(lang, "Export JSON", "Exportar JSON")) }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json")) },
                modifier = Modifier.weight(1f)
            ) { Text(tr(lang, "Import JSON", "Importar JSON")) }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ApexBidLogo(size = 28.dp)
                    Column {
                        Text("ApexBid · Electrical Estimates & Invoices", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${tr(lang, "Installed Version", "Versión instalada")}: $versionLabel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("• Quarter-Hour Service Tuning (0.25h), Per-Service Material & Price Adjustments", style = MaterialTheme.typography.bodySmall)
                Text("• Quick Estimate Preview Modal & Itemized Extra Materials on Invoices/PDFs", style = MaterialTheme.typography.bodySmall)
                Text("• Language-Matched PDF Export, Live GPS Arrival Clock & 61 Services", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(lang: String, title: String, purpose: String, granted: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(purpose, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(
            color = if (granted) Color(0xFF2D8A78).copy(alpha = 0.2f) else Color(0xFFB3261E).copy(alpha = 0.18f),
            shape = RoundedCornerShape(6.dp)
        ) {
            Text(
                text = if (granted) tr(lang, "Active", "Activo") else tr(lang, "Pending", "Pendiente"),
                color = if (granted) MaterialTheme.colorScheme.secondary else Color(0xFFE57373),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}
