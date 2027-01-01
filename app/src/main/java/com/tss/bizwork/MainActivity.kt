package com.tss.bizwork

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder
import androidx.compose.animation.*
import androidx.compose.animation.core.*

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.tss.bizwork.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

val BizColors = lightColorScheme(
    primary = Color(0xFF0E3A5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E8F7),
    onPrimaryContainer = Color(0xFF0A2A44),
    secondary = Color(0xFF1F7BC4),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDEBF8),
    surface = Color(0xFFF7F9FB),
    background = Color(0xFFF7F9FB)
)

val BizDark = darkColorScheme(
    primary = Color(0xFF8CC7F0),
    onPrimary = Color(0xFF0A2A44),
    primaryContainer = Color(0xFF1B4D73),
    onPrimaryContainer = Color(0xFFD6E8F7),
    secondary = Color(0xFF4DA3E6),
    onSecondary = Color(0xFF0A2A44),
    secondaryContainer = Color(0xFF1B3A52),
    background = Color(0xFF0E1620),
    surface = Color(0xFF16222E)
)

@Composable
fun BrandHeader(subtitle: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(
            painter = painterResource(R.drawable.ic_logo),
            contentDescription = "Tech Singh Solutions logo",
            modifier = Modifier.size(44.dp)
        )
        Column {
            Text("Tech Singh Solutions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium)
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.createChannel(this)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) BizDark else BizColors) { BizApp() }
        }
    }
}

@Composable
fun BizApp(vm: AppVm = viewModel()) {
    val me by vm.me.collectAsState()
    val employees by vm.employees.collectAsState()
    val message by vm.message.collectAsState()
    val snack = remember { SnackbarHostState() }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }

    // Notifications (reminders with sound), calendar read/write for Google Calendar sync.
    val permissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }
    LaunchedEffect(Unit) {
        permissions.launch(
            arrayOf(
                Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR
            )
        )
    }

    LaunchedEffect(message) {
        message?.let {
            snack.showSnackbar(it)
            vm.message.value = null
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snack) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val user = me
            val id = openId
            when {
                user == null -> LoginScreen(vm, employees)
                id != null -> WorkDetail(vm, user, id, employees) { openId = null }
                else -> MainTabs(vm, user, employees) { openId = it }
            }
        }
    }
}

@Composable
fun LoginScreen(vm: AppVm, employees: List<Employee>) {
    var selected by remember { mutableStateOf<Employee?>(null) }
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center) {
        if (employees.isEmpty()) {
            BrandHeader("Set up your workspace")
            Spacer(Modifier.height(8.dp))
            Text("Create the admin account first. You can add staff afterwards.")
            Spacer(Modifier.height(12.dp))
            Field(name, { name = it }, "Your name")
            Spacer(Modifier.height(8.dp))
            Field(pin, { pin = it.filter(Char::isDigit).take(6) }, "Set PIN (4 to 6 digits)", number = true)
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { vm.createEmployee(name.trim(), pin, admin = true, autoLogin = true) },
                enabled = name.isNotBlank() && pin.length >= 4
            ) { Text("Create admin and start") }
        } else {
            BrandHeader("Sign in")
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(employees) { e ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { selected = e }) {
                        Column(Modifier.padding(14.dp)) {
                            Text(e.name, style = MaterialTheme.typography.titleMedium)
                            Text(if (e.isAdmin) "Admin" else "Staff", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    selected?.let { e ->
        var wrong by remember(e) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { selected = null; pin = "" },
            title = { Text("PIN for ${e.name}") },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    singleLine = true,
                    isError = wrong,
                    supportingText = { if (wrong) Text("Wrong PIN") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (vm.login(e, pin)) {
                    selected = null
                    pin = ""
                } else {
                    wrong = true
                }
                }) { Text("Login") }
            },
            dismissButton = {
                TextButton(onClick = { selected = null; pin = "" }) { Text("Cancel") }
            }
        )
    }
}

enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    WORK("Work", Icons.Filled.Build),
    CAL("Calendar", Icons.Filled.DateRange),
    CUST("CRM", Icons.Filled.Star),
    ATT("Attendance", Icons.Filled.Person),
    SITE("Site", Icons.Filled.Edit),
    REPORT("Reports", Icons.Filled.Share)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTabs(vm: AppVm, user: Employee, employees: List<Employee>, onOpen: (Long) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Scaffold(topBar = { TopAppBar(title = { BrandHeader() }) }, bottomBar = {
        NavigationBar {
            MainTab.entries.forEachIndexed { i, t ->
                NavigationBarItem(
                    selected = i == tab,
                    onClick = { tab = i },
                    icon = { Icon(t.icon, contentDescription = t.label) },
                    label = { Text(t.label) }
                )
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            AnimatedContent(
                targetState = MainTab.entries[tab],
                label = "tab",
                transitionSpec = {
                    (fadeIn(tween(250)) + slideInHorizontally(tween(250)) { it / 6 }) togetherWith fadeOut(tween(150))
                }
            ) { t -> when (t) {
                MainTab.HOME -> HomeTab(vm, user, employees, onOpen)
                MainTab.WORK -> WorkTab(vm, user, employees, onOpen)
                MainTab.CAL -> CalendarTab(vm, user, employees, onOpen)
                MainTab.ATT -> AttendanceTab(vm, user, employees)
                MainTab.CUST -> CrmTab(vm, user)
                MainTab.SITE -> SiteTab(vm, user)
                MainTab.REPORT -> ReportsTab(vm, user)
            } }
        }
    }
}

@Composable
fun HomeTab(vm: AppVm, user: Employee, employees: List<Employee>, onOpen: (Long) -> Unit) {
    val work by vm.work.collectAsState()
    val amc by vm.amc.collectAsState()
    var showStaff by remember { mutableStateOf(false) }
    val names = employees.associate { it.id to it.name }
    val start = startOfToday()

    val mine = work.filter { user.isAdmin || it.assignedTo == user.id }
    val open = mine.filter { it.status != ST_DONE }
    val todayPlan = open.filter { inDay(it.dueAt, start) || inDay(it.createdAt, start) }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)))
                    .padding(18.dp)
            ) {
                Column {
                    Text("Hello, ${user.name}", style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
                    Text("${if (user.isAdmin) "Admin" else "Staff"} • ${todayKey()}", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("Open", open.size.toString(), Modifier.weight(1f))
                StatCard("Today", todayPlan.size.toString(), Modifier.weight(1f))
                StatCard("Done", mine.count { it.status == ST_DONE }.toString(), Modifier.weight(1f))
            }
        }
        item { DashboardProgress(mine) }
        item { CrmHomeCard(vm) }
        item {
            val due = amc.count { it.active && it.nextDueAt < System.currentTimeMillis() + 30L * DAY_MS }
            if (due > 0) {
                Card(Modifier.fillMaxWidth()) {
                    Text(
                        "$due service contract(s) due in the next 30 days. Open Customers to review.",
                        modifier = Modifier.padding(14.dp),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        item { Text("Today's plan", style = MaterialTheme.typography.titleMedium) }
        if (todayPlan.isEmpty()) item { Text("Nothing planned for today.") }
        items(todayPlan, key = { it.id }) { w -> WorkRow(w, names) { onOpen(w.id) } }

        item {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (user.isAdmin) OutlinedButton(onClick = { showStaff = true }) { Text("Staff and access") }
                OutlinedButton(onClick = { vm.logout() }) { Text("Switch user") }
            }
        }
    }

    if (showStaff) StaffDialog(vm, employees, user) { showStaff = false }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun WorkRow(w: WorkItem, names: Map<Long, String>, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text("${w.number} • ${w.customer}", fontWeight = FontWeight.Bold)
            Text(w.title)
            Text(
                "${w.folder} • ${statusLabel(w.status)} • ${nameOf(names, w.assignedTo)}",
                style = MaterialTheme.typography.labelMedium
            )
            if (w.dueAt != null) {
                val overdue = w.status != ST_DONE && w.dueAt < System.currentTimeMillis()
                Text(
                    if (overdue) "OVERDUE • due ${fmtDateTime(w.dueAt)}" else "Due ${fmtDateTime(w.dueAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (overdue) MaterialTheme.colorScheme.error else Color.Unspecified
                )
            }
        }
    }
}

@Composable
fun WorkTab(vm: AppVm, user: Employee, employees: List<Employee>, onOpen: (Long) -> Unit) {
    val work by vm.work.collectAsState()
    val folders by vm.folders.collectAsState()
    val names = employees.associate { it.id to it.name }
    var view by remember { mutableStateOf("Daily") }
    var kind by remember { mutableStateOf("ALL") }
    var folder by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    val start = startOfToday()

    val list = work
        .filter { user.isAdmin || it.assignedTo == user.id }
        .filter {
            when (view) {
                "Daily" -> inDay(it.dueAt, start) || inDay(it.createdAt, start)
                "Pending" -> it.status != ST_DONE
                "Done" -> it.status == ST_DONE
                else -> true
            }
        }
        .filter { kind == "ALL" || it.type == kind }
        .filter { folder == null || it.folder == folder }
        .filter { query.isBlank() || listOf(it.number, it.customer, it.title).any { s -> s.contains(query, true) } }

    Scaffold(floatingActionButton = {
        FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = "Add work") }
    }) { pad ->
        Column(Modifier.padding(pad).padding(12.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Daily", "Pending", "Done", "All").forEach { v ->
                    FilterChip(selected = view == v, onClick = { view = v }, label = { Text(v) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "All", "JOB" to "Jobs", "COMPLAINT" to "Complaints").forEach { (k, label) ->
                    FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(label) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = folder == null, onClick = { folder = null }, label = { Text("All folders") })
                folders.forEach { f ->
                    FilterChip(selected = folder == f, onClick = { folder = f }, label = { Text(f) })
                }
            }
            Field(query, { query = it }, "Search no. or customer")
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (list.isEmpty()) item { Text("No work here.") }
                items(list, key = { it.id }) { w -> WorkRow(w, names) { onOpen(w.id) } }
            }
        }
    }

    if (adding) AddWorkDialog(vm, user, employees) { adding = false }
}

@Composable
fun CalendarTab(vm: AppVm, user: Employee, employees: List<Employee>, onOpen: (Long) -> Unit) {
    val work by vm.work.collectAsState()
    val names = employees.associate { it.id to it.name }
    var showDone by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }

    val upcoming = work
        .filter { user.isAdmin || it.assignedTo == user.id }
        .filter { it.dueAt != null && (showDone || it.status != ST_DONE) }
        .sortedBy { it.dueAt }

    Scaffold(floatingActionButton = {
        FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = "Add meeting") }
    }) { pad ->
        Column(Modifier.padding(pad).padding(12.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Meetings and reminders", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                FilterChip(selected = showDone, onClick = { showDone = !showDone }, label = { Text("Show done") })
            }
            Text(
                "Items with a date and time sound a reminder and are added to your Google Calendar.",
                style = MaterialTheme.typography.labelSmall
            )
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (upcoming.isEmpty()) item { Text("No upcoming items.") }
                items(upcoming, key = { it.id }) { w -> WorkRow(w, names) { onOpen(w.id) } }
            }
        }
    }

    if (adding) AddWorkDialog(vm, user, employees) { adding = false }
}

@Composable
fun AttendanceTab(vm: AppVm, user: Employee, employees: List<Employee>) {
    val att by vm.attendanceToday.collectAsState()
    val mine = att.firstOrNull { it.employeeId == user.id }
    val shown = if (user.isAdmin) employees else listOf(user)

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Attendance • ${todayKey()}", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${user.name}: in ${fmtTime(mine?.checkIn)} • out ${fmtTime(mine?.checkOut)}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.punch(true) }, enabled = mine?.checkIn == null) { Text("Check in") }
                    OutlinedButton(
                        onClick = { vm.punch(false) },
                        enabled = mine?.checkIn != null && mine.checkOut == null
                    ) { Text("Check out") }
                }
            }
        }
        Text(if (user.isAdmin) "Staff today" else "Your record", style = MaterialTheme.typography.titleMedium)
        shown.forEach { e ->
            val a = att.firstOrNull { it.employeeId == e.id }
            val hrs = if (a != null) Exporter.hours(a) else "-"
            Text("${e.name}: in ${fmtTime(a?.checkIn)} • out ${fmtTime(a?.checkOut)} • hours $hrs")
        }
    }
}

@Composable
fun ReportsTab(vm: AppVm, user: Employee) {
    val ctx = LocalContext.current
    var period by remember { mutableStateOf(Period.DAILY) }
    var format by remember { mutableStateOf(Fmt.CSV) }
    var status by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Reports", style = MaterialTheme.typography.headlineSmall)
        Text("Period", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Period.entries.forEach { p ->
                FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p.label) })
            }
        }
        Text("Format", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Fmt.entries.forEach { f ->
                FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) })
            }
        }
        Button(onClick = {
            status = "Building report..."
            vm.export(period, format) { file ->
                Exporter.share(ctx, file)
                status = "Ready: ${file.name}"
            }
        }) { Text("Export and share") }
        Button(
            onClick = {
                status = "Preparing WhatsApp..."
                vm.export(period, format) { file ->
                    Exporter.share(ctx, file, "com.whatsapp")
                    status = "Opened WhatsApp with ${file.name}"
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366))
        ) { Text("Send report on WhatsApp") }
        if (status.isNotBlank()) Text(status)
        Text(
            if (user.isAdmin) "Admin reports include all staff."
            else "Your reports include only your own work and attendance.",
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
fun StaffDialog(vm: AppVm, employees: List<Employee>, me: Employee, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var admin by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Staff and access") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                employees.forEach { e ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${e.name}${if (e.isAdmin) " (admin)" else ""}",
                            modifier = Modifier.weight(1f)
                        )
                        if (e.id != me.id) TextButton(onClick = { vm.deleteEmployee(e) }) { Text("Remove") }
                    }
                }
                HorizontalDivider()
                Text("Add employee", style = MaterialTheme.typography.titleSmall)
                Field(name, { name = it }, "Name")
                Field(pin, { pin = it.filter(Char::isDigit).take(6) }, "PIN (4 to 6 digits)", number = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = admin, onCheckedChange = { admin = it })
                    Text("Admin access (sees all work, can delete)")
                }
                Button(
                    onClick = {
                        vm.createEmployee(name.trim(), pin, admin)
                        name = ""; pin = ""; admin = false
                    },
                    enabled = name.isNotBlank() && pin.length >= 4
                ) { Text("Add employee") }
            }
        }
    )
}

@Composable
fun AddWorkDialog(
    vm: AppVm,
    user: Employee,
    employees: List<Employee>,
    onDone: () -> Unit
) {
    var type by remember { mutableStateOf(TYPE_JOB) }
    var number by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("General") }
    var assignee by remember { mutableStateOf<Long?>(user.id) }
    var due by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("NORMAL") }
    var remind by remember { mutableStateOf(true) }
    var calendar by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val staffChoices = if (user.isAdmin) employees else employees.filter { it.id == user.id }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("New work") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = type == TYPE_JOB, onClick = { type = TYPE_JOB }, label = { Text("Job") })
                    FilterChip(selected = type == TYPE_COMPLAINT, onClick = { type = TYPE_COMPLAINT }, label = { Text("Complaint") })
                }
                Field(number, { number = it }, "Job / complaint no. (blank = auto)")
                Field(customer, { customer = it }, "Customer")
                Field(title, { title = it }, "Work description")
                Field(folder, { folder = it }, "Folder / project")
                Field(phone, { phone = it }, "Customer WhatsApp number (optional)")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("LOW" to "Low", "NORMAL" to "Normal", "HIGH" to "High", "URGENT" to "Urgent").forEach { (k, label) ->
                        FilterChip(selected = priority == k, onClick = { priority = k }, label = { Text(label) })
                    }
                }
                Text("Assign to", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    staffChoices.forEach { e ->
                        FilterChip(selected = assignee == e.id, onClick = { assignee = e.id }, label = { Text(e.name) })
                    }
                }
                DateTimeField(due, { due = it }, "Due date and time")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = remind, onCheckedChange = { remind = it })
                    Text("Reminder with sound")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = calendar, onCheckedChange = { calendar = it })
                    Text("Add to Google Calendar")
                }
                Field(note, { note = it }, "First note (optional)", singleLine = false, minLines = 2)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val dueMs = if (due.isBlank()) null else parseDateTime(due)
                if (due.isNotBlank() && dueMs == null) {
                    error = "Use the format yyyy-MM-dd HH:mm"
                    return@Button
                }
                if (customer.isBlank() || title.isBlank()) {
                    error = "Customer and work description are required"
                    return@Button
                }
                vm.addWork(
                    type = type,
                    number = number,
                    customer = customer,
                    title = title,
                    folder = folder,
                    phone = phone,
                    priority = priority,
                    assignee = assignee,
                    due = dueMs,
                    firstNote = note,
                    remind = remind,
                    useCalendar = calendar
                )
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

@Composable
fun WorkDetail(vm: AppVm, user: Employee, id: Long, employees: List<Employee>, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val work by vm.work.collectAsState()
    val w = work.firstOrNull { it.id == id }
    val notesFlow = remember(id) { vm.notes(id) }
    val notes by notesFlow.collectAsState(initial = emptyList())
    val names = employees.associate { it.id to it.name }
    var noteText by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        if (w == null) {
            Text("This item was deleted.")
        } else {
            Text(
                "${if (w.type == TYPE_JOB) "Job" else "Complaint"} ${w.number}",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(w.customer, style = MaterialTheme.typography.titleMedium)
            Text(w.title)
            Text("Folder: ${w.folder}")
            Text("Status: ${statusLabel(w.status)}")
            Text("Assigned to: ${nameOf(names, w.assignedTo)}")
            Text("Due: ${fmtDateTime(w.dueAt)}")
            Text("Created: ${fmtDateTime(w.createdAt)}")
            Text("Customer phone: ${w.phone.ifBlank { "-" }}   •   Priority: ${w.priority}")
            if (w.phone.isNotBlank()) {
                Button(
                    onClick = { openWhatsApp(ctx, w) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366))
                ) { Text("WhatsApp customer") }
            }
            if (w.calendarEventId != null) Text("Added to calendar")

            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.setStatus(w, ST_IN_PROGRESS) },
                    enabled = w.status != ST_IN_PROGRESS && w.status != ST_DONE
                ) { Text("Start") }
                Button(onClick = { vm.setStatus(w, ST_DONE) }, enabled = w.status != ST_DONE) { Text("Mark done") }
                if (w.status == ST_DONE) {
                    OutlinedButton(onClick = { vm.setStatus(w, ST_PENDING) }) { Text("Reopen") }
                }
            }

            HorizontalDivider()
            Text("Notes", style = MaterialTheme.typography.titleMedium)
            notes.forEach { n ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text("${nameOf(names, n.authorId)} • ${fmtDateTime(n.createdAt)}", style = MaterialTheme.typography.labelSmall)
                        Text(n.text)
                    }
                }
            }
            Field(noteText, { noteText = it }, "Add a note", singleLine = false, minLines = 2)
            Button(onClick = { vm.addNote(w, noteText); noteText = "" }, enabled = noteText.isNotBlank()) {
                Text("Add note")
            }

            if (user.isAdmin) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete") }
            }
        }
    }

    if (confirmDelete && w != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${w.number}?") },
            text = { Text("This removes the item, its notes and its reminder. It cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteWork(w); confirmDelete = false; onBack() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

/** Labelled text field used across the forms. */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    singleLine: Boolean = true,
    number: Boolean = false,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.NumberPassword else KeyboardType.Text
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Opens WhatsApp with a prepared message to the customer. The user taps Send. */
fun openWhatsApp(ctx: Context, w: WorkItem) {
    val digits = w.phone.filter { it.isDigit() }.let { if (it.length == 10) "91$it" else it }
    val kind = if (w.type == TYPE_JOB) "job" else "complaint"
    val msg = "Dear ${w.customer}, your $kind ${w.number} (${w.title}) is now ${statusLabel(w.status).lowercase()}. - Tech Singh Solutions"
    val url = "https://wa.me/$digits?text=" + URLEncoder.encode(msg, "UTF-8").replace("+", "%20")
    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Home dashboard: animated overall completion and per-folder progress bars. */
@Composable
fun DashboardProgress(items: List<WorkItem>) {
    val total = items.size
    val done = items.count { it.status == ST_DONE }
    val pct = if (total == 0) 0f else done.toFloat() / total
    val animated by animateFloatAsState(targetValue = pct, animationSpec = tween(900), label = "overall")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Completion: ${(animated * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
            LinearProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
            items.groupBy { it.folder }.entries.take(4).forEach { (folder, list) ->
                val fp = list.count { it.status == ST_DONE }.toFloat() / list.size
                val fa by animateFloatAsState(targetValue = fp, animationSpec = tween(900), label = folder)
                Text("$folder: ${list.count { it.status == ST_DONE }}/${list.size} done", style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(progress = { fa }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
