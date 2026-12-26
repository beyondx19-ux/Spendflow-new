package com.spendflow.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = SpendDatabaseHelper(applicationContext)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF4F46E5),
                    onPrimary = Color.White,
                    background = Color(0xFFF8FAFC),
                    surface = Color.White,
                    onSurface = Color(0xFF0F172A)
                )
            ) {
                SpendFlowScreen(db = db)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpendFlowScreen(db: SpendDatabaseHelper) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var hasSmsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var allSpends by remember { mutableStateOf<List<SpendTransaction>>(emptyList()) }
    var isSyncing by remember { mutableStateOf(false) }

    // Time period state
    var periodMode by remember { mutableStateOf(PeriodMode.MONTH) }
    var selectedDay by remember { mutableStateOf(LocalDate.now()) }
    var selectedMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedYear by remember { mutableStateOf(LocalDate.now().year) }
    var customStart by remember { mutableStateOf(LocalDate.now().minusDays(29)) }
    var customEnd by remember { mutableStateOf(LocalDate.now()) }

    // Category & Search state
    var selectedCategories by remember { mutableStateOf<Set<String>>(emptySet()) }
    var searchQuery by remember { mutableStateOf("") }

    // Dialog states
    var editingTx by remember { mutableStateOf<SpendTransaction?>(null) }
    var pickingDateFor by remember { mutableStateOf<String?>(null) } // "day" | "start" | "end"

    fun refreshAndSync(scanInbox: Boolean) {
        scope.launch {
            isSyncing = true
            val importedCount = if (scanInbox && hasSmsPermission) {
                withContext(Dispatchers.IO) { SmsInboxScanner.syncInbox(context, db) }
            } else 0
            val loaded = withContext(Dispatchers.IO) { db.getAllSpends() }
            allSpends = loaded
            isSyncing = false
            if (scanInbox && importedCount > 0) {
                snackbarHostState.showSnackbar("Synced $importedCount new spends from SMS")
            } else if (scanInbox) {
                snackbarHostState.showSnackbar("SMS inbox is up to date")
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.READ_SMS] == true
        hasSmsPermission = granted
        if (granted) {
            refreshAndSync(scanInbox = true)
        }
    }

    LaunchedEffect(hasSmsPermission) {
        refreshAndSync(scanInbox = hasSmsPermission)
    }

    // Filter by period
    val periodSpends = remember(allSpends, periodMode, selectedDay, selectedMonth, selectedYear, customStart, customEnd) {
        allSpends.filter { tx ->
            val d = tx.localDate
            when (periodMode) {
                PeriodMode.DAY -> d == selectedDay
                PeriodMode.MONTH -> YearMonth.from(d) == selectedMonth
                PeriodMode.YEAR -> d.year == selectedYear
                PeriodMode.CUSTOM -> {
                    val s = if (customStart <= customEnd) customStart else customEnd
                    val e = if (customStart <= customEnd) customEnd else customStart
                    !d.isBefore(s) && !d.isAfter(e)
                }
                PeriodMode.ALL -> true
            }
        }
    }

    // Filter by category & search
    val filteredSpends = remember(periodSpends, selectedCategories, searchQuery) {
        val q = searchQuery.trim().lowercase()
        periodSpends.filter { tx ->
            val catOk = selectedCategories.isEmpty() || selectedCategories.contains(tx.category)
            val searchOk = q.isEmpty() ||
                tx.merchant.lowercase().contains(q) ||
                tx.category.lowercase().contains(q) ||
                tx.rawSms.lowercase().contains(q)
            catOk && searchOk
        }
    }

    val totalSpent = remember(filteredSpends) { filteredSpends.sumOf { it.amount } }
    val categoryTotals = remember(filteredSpends) {
        filteredSpends.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries.sortedByDescending { it.value }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("SpendFlow", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(
                            "Auto SMS Spend Tracker",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (hasSmsPermission) {
                                refreshAndSync(scanInbox = true)
                            } else {
                                permissionLauncher.launch(
                                    arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)
                                )
                            }
                        }
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = "Sync SMS")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF8FAFC))
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Permission Banner
            if (!hasSmsPermission) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFEEF2FF)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Enable Automatic SMS Reading",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF312E81)
                            )
                            Text(
                                "Grant SMS permission so SpendFlow can read your bank & UPI debit messages automatically without manual entry. All data stays 100% offline on your phone.",
                                fontSize = 13.sp,
                                color = Color(0xFF4338CA)
                            )
                            Button(
                                onClick = {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_SMS,
                                            Manifest.permission.RECEIVE_SMS
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Allow SMS Access")
                            }
                        }
                    }
                }
            }

            // Period Mode Switcher + Contextual Date Controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PeriodMode.entries) { mode ->
                                FilterChip(
                                    selected = periodMode == mode,
                                    onClick = { periodMode = mode },
                                    label = { Text(mode.label, fontWeight = FontWeight.Medium) }
                                )
                            }
                        }

                        when (periodMode) {
                            PeriodMode.DAY -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { selectedDay = selectedDay.minusDays(1) }) {
                                        Icon(Icons.Default.ChevronLeft, contentDescription = "Previous day")
                                    }
                                    OutlinedButton(onClick = { pickingDateFor = "day" }) {
                                        Text(selectedDay.format(DateTimeFormatter.ofPattern("dd MMM yyyy")))
                                    }
                                    IconButton(onClick = { selectedDay = selectedDay.plusDays(1) }) {
                                        Icon(Icons.Default.ChevronRight, contentDescription = "Next day")
                                    }
                                }
                            }
                            PeriodMode.MONTH -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { selectedMonth = selectedMonth.minusMonths(1) }) {
                                        Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month")
                                    }
                                    Text(
                                        selectedMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                    IconButton(onClick = { selectedMonth = selectedMonth.plusMonths(1) }) {
                                        Icon(Icons.Default.ChevronRight, contentDescription = "Next month")
                                    }
                                }
                            }
                            PeriodMode.YEAR -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { selectedYear -= 1 }) {
                                        Icon(Icons.Default.ChevronLeft, contentDescription = "Previous year")
                                    }
                                    Text(
                                        "Year $selectedYear",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                    IconButton(onClick = { selectedYear += 1 }) {
                                        Icon(Icons.Default.ChevronRight, contentDescription = "Next year")
                                    }
                                }
                            }
                            PeriodMode.CUSTOM -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { pickingDateFor = "start" },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("From: ${customStart.format(DateTimeFormatter.ofPattern("dd MMM yy"))}", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { pickingDateFor = "end" },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("To: ${customEnd.format(DateTimeFormatter.ofPattern("dd MMM yy"))}", fontSize = 12.sp)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        AssistChip(
                                            onClick = {
                                                customEnd = LocalDate.now()
                                                customStart = customEnd.minusDays(6)
                                            },
                                            label = { Text("Last 7D") }
                                        )
                                        AssistChip(
                                            onClick = {
                                                customEnd = LocalDate.now()
                                                customStart = customEnd.minusDays(29)
                                            },
                                            label = { Text("Last 30D") }
                                        )
                                        AssistChip(
                                            onClick = {
                                                customEnd = LocalDate.now()
                                                customStart = customEnd.minusDays(89)
                                            },
                                            label = { Text("Last 90D") }
                                        )
                                    }
                                }
                            }
                            PeriodMode.ALL -> {
                                Text(
                                    "Showing all synced bank & UPI spends",
                                    fontSize = 13.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }
                    }
                }
            }

            // Summary KPI Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF4F46E5)),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            if (selectedCategories.isEmpty()) "Total Spend"
                            else "Filtered Spend (${selectedCategories.joinToString(", ")})",
                            color = Color(0xFFE0E7FF),
                            fontSize = 13.sp
                        )
                        Text(
                            formatInr(totalSpent),
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${filteredSpends.size} transactions",
                                color = Color(0xFFC7D2FE),
                                fontSize = 12.sp
                            )
                            val topCat = categoryTotals.firstOrNull()
                            if (topCat != null) {
                                Text(
                                    "Top: ${topCat.key} (${formatInr(topCat.value)})",
                                    color = Color(0xFFC7D2FE),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            // Category Segregation Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "SEGREGATE BY CATEGORY",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF64748B)
                        )
                        if (selectedCategories.isNotEmpty()) {
                            Text(
                                "Reset",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF4F46E5),
                                modifier = Modifier.clickable { selectedCategories = emptySet() }
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategories.isEmpty(),
                                onClick = { selectedCategories = emptySet() },
                                label = { Text("All (${periodSpends.size})") }
                            )
                        }
                        items(SpendCategories.DEFAULT_LIST) { cat ->
                            val count = periodSpends.count { it.category == cat }
                            val isSelected = selectedCategories.contains(cat)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedCategories = if (isSelected) {
                                        selectedCategories - cat
                                    } else {
                                        selectedCategories + cat
                                    }
                                },
                                label = {
                                    Text(if (count > 0) "$cat ($count)" else cat)
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(SpendCategories.colorFor(cat))
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search merchant, UPI ID, or SMS text...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White
                    )
                )
            }

            // Category Breakdown Bars (when multiple categories exist)
            if (categoryTotals.isNotEmpty() && totalSpent > 0) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Category Breakdown",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            categoryTotals.take(5).forEach { (cat, sum) ->
                                val ratio = (sum / totalSpent).toFloat().coerceIn(0f, 1f)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(cat, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${formatInr(sum)} (${(ratio * 100).toInt()}%)",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { ratio },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = SpendCategories.colorFor(cat),
                                        trackColor = Color(0xFFF1F5F9)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Transactions List
            if (filteredSpends.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(36.dp)
                            )
                            Text("No matching spends found", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Try switching the date period, clearing category filters, or tapping Sync in the top bar.",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
            } else {
                items(filteredSpends, key = { it.id }) { tx ->
                    SpendRowCard(
                        tx = tx,
                        onClick = { editingTx = tx }
                    )
                }
            }
        }
    }

    // Recategorize / Inspect SMS Dialog
    editingTx?.let { tx ->
        AlertDialog(
            onDismissRequest = { editingTx = null },
            title = { Text(tx.merchant, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${formatInr(tx.amount)} • ${tx.paymentMethod} • ${
                            tx.localDate.format(DateTimeFormatter.ofPattern("dd MMM yyyy"))
                        }",
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF4F46E5)
                    )
                    Text(
                        tx.rawSms,
                        fontSize = 12.sp,
                        color = Color(0xFF475569)
                    )
                    Text("Change Category:", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(SpendCategories.DEFAULT_LIST) { cat ->
                            FilterChip(
                                selected = tx.category == cat,
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { db.updateCategory(tx.id, cat) }
                                        allSpends = withContext(Dispatchers.IO) { db.getAllSpends() }
                                        editingTx = null
                                    }
                                },
                                label = { Text(cat) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingTx = null }) { Text("Close") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { db.deleteSpend(tx.id) }
                            allSpends = withContext(Dispatchers.IO) { db.getAllSpends() }
                            editingTx = null
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFEF4444))
                ) {
                    Text("Delete")
                }
            }
        )
    }

    // Material 3 Date Picker Dialog
    if (pickingDateFor != null) {
        val initialDate = when (pickingDateFor) {
            "start" -> customStart
            "end" -> customEnd
            else -> selectedDay
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDate
                .atStartOfDay(ZoneId.of("UTC"))
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickingDateFor = null },
            confirmButton = {
                TextButton(onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        val picked = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.of("UTC"))
                            .toLocalDate()
                        when (pickingDateFor) {
                            "day" -> selectedDay = picked
                            "start" -> customStart = picked
                            "end" -> customEnd = picked
                        }
                    }
                    pickingDateFor = null
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { pickingDateFor = null }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
fun SpendRowCard(tx: SpendTransaction, onClick: () -> Unit) {
    val catColor = SpendCategories.colorFor(tx.category)
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(catColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    tx.category.take(1).uppercase(),
                    color = catColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    tx.merchant,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${tx.localDate.format(DateTimeFormatter.ofPattern("dd MMM yyyy"))} • ${tx.category} • ${tx.paymentMethod}",
                    fontSize = 11.sp,
                    color = Color(0xFF64748B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                formatInr(tx.amount),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF0F172A)
            )
        }
    }
}

private fun formatInr(amount: Double): String {
    val nf = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
    nf.maximumFractionDigits = if (amount % 1.0 == 0.0) 0 else 2
    return nf.format(amount)
}
