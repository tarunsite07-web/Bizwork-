package com.tss.bizwork

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val LEAD_STAGES = listOf("NEW", "CONTACTED", "QUOTED", "WON", "LOST")
val INTERACTION_KINDS = listOf("CALL", "WHATSAPP", "VISIT", "EMAIL", "NOTE")

fun stageLabel(s: String): String = when (s) {
    "NEW" -> "New"
    "CONTACTED" -> "Contacted"
    "QUOTED" -> "Quoted"
    "WON" -> "Won"
    "LOST" -> "Lost"
    else -> s
}

fun kindLabel(k: String): String = when (k) {
    "CALL" -> "Call"
    "WHATSAPP" -> "WhatsApp"
    "VISIT" -> "Visit"
    "EMAIL" -> "Email"
    "NOTE" -> "Note"
    "STAGE" -> "Stage change"
    else -> k
}

fun dialPhone(ctx: Context, phone: String) {
    ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Follow-up alarms for leads. Uses its own request-code range so it never clashes with job or AMC alarms. */
object FollowUps {
    private fun code(id: Long): Int = (700_000_000L + id).toInt()

    @SuppressLint("NewApi")
    fun schedule(ctx: Context, l: Lead) {
        cancel(ctx, l.id)
        if (l.followUpAt <= System.currentTimeMillis() || l.stage == "WON" || l.stage == "LOST") return
        val intent = Intent(ctx, ReminderReceiver::class.java)
            .putExtra("id", code(l.id).toLong())
            .putExtra("title", "Follow up: ${l.name}")
            .putExtra("text", "Call or WhatsApp ${l.name}" + if (l.phone.isNotBlank()) " (${l.phone})" else "")
        val pi = PendingIntent.getBroadcast(
            ctx, code(l.id), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = ctx.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, l.followUpAt, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, l.followUpAt, pi)
    }

    fun cancel(ctx: Context, id: Long) {
        val pi = PendingIntent.getBroadcast(
            ctx, code(id), Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }
}

fun ratingLabel(r: String): String = when (r) {
    "HOT" -> "Hot"
    "COLD" -> "Cold"
    else -> "Warm"
}

@Composable
fun CrmTab(vm: AppVm, user: Employee) {
    var section by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = section) {
            Tab(selected = section == 0, onClick = { section = 0 }, text = { Text("Pipeline") })
            Tab(selected = section == 1, onClick = { section = 1 }, text = { Text("Reports") })
            Tab(selected = section == 2, onClick = { section = 2 }, text = { Text("Quotes") })
            Tab(selected = section == 3, onClick = { section = 3 }, text = { Text("Customers") })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (section) {
                0 -> PipelineScreen(vm, user)
                1 -> ReportsScreen(vm)
                2 -> QuotesScreen(vm)
                else -> CustomersTab(vm, user)
            }
        }
    }
}

@Composable
fun PipelineScreen(vm: AppVm, user: Employee) {
    val leads by vm.leads.collectAsState()
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var query by remember { mutableStateOf("") }
    var board by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val open = leads.firstOrNull { it.id == openId }
    val now = System.currentTimeMillis()

    val openLeads = leads.filter { it.stage != "WON" && it.stage != "LOST" }
    val pipelineValue = openLeads.sumOf { it.value }
    val won = leads.count { it.stage == "WON" }
    val conversion = if (leads.isEmpty()) 0 else won * 100 / leads.size
    val followUps = openLeads.filter { it.followUpAt > 0 && it.followUpAt < now + DAY_MS }.sortedBy { it.followUpAt }
    val shown = leads.filter { l ->
        (filter == "ALL" || l.stage == filter) &&
            (query.isBlank() || l.name.contains(query, true) || l.phone.contains(query))
    }

    if (open != null) {
        LeadDetail(vm, user, open) { openId = null }
    } else {
        Scaffold(floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add lead")
            }
        }) { pad ->
            Column(
                Modifier.padding(pad).fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Open pipeline", style = MaterialTheme.typography.labelMedium)
                        Text(
                            "₹$pipelineValue",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text("${openLeads.size} open • $won won • $conversion% win rate")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !board, onClick = { board = false }, label = { Text("List") })
                    FilterChip(selected = board, onClick = { board = true }, label = { Text("Board") })
                }
                if (board) {
                    BoardView(leads, Modifier.weight(1f)) { openId = it }
                } else {
                    Field(query, { query = it }, "Search name or phone")
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = filter == "ALL",
                                    onClick = { filter = "ALL" },
                                    label = { Text("All ${leads.size}") }
                                )
                                LEAD_STAGES.forEach { s ->
                                    FilterChip(
                                        selected = filter == s,
                                        onClick = { filter = s },
                                        label = { Text("${stageLabel(s)} ${leads.count { it.stage == s }}") }
                                    )
                                }
                            }
                        }
                        if (followUps.isNotEmpty()) {
                            item {
                                Text(
                                    "Follow-ups due (${followUps.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            items(followUps, key = { "f${it.id}" }) { l ->
                                LeadRow(l, now) { openId = l.id }
                            }
                        }
                        item {
                            Text("Leads", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (shown.isEmpty()) item { Text("No leads here. Tap + to add one.") }
                        items(shown, key = { it.id }) { l ->
                            LeadRow(l, now) { openId = l.id }
                        }
                    }
                }
            }
        }
        if (adding) AddLeadDialog(vm) { adding = false }
    }
}

/** Kanban board: one column per stage, cards sorted by follow-up date. Tap a card to open it. */
@Composable
fun BoardView(leads: List<Lead>, modifier: Modifier, onOpen: (Long) -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LEAD_STAGES.forEach { s ->
            val col = leads.filter { it.stage == s }
                .sortedBy { if (it.followUpAt > 0) it.followUpAt else Long.MAX_VALUE }
            Card(Modifier.width(190.dp).fillMaxHeight()) {
                Column(
                    Modifier.padding(8.dp).fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("${stageLabel(s)} (${col.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("₹${col.sumOf { it.value }}", style = MaterialTheme.typography.labelMedium)
                    col.forEach { l ->
                        Card(Modifier.fillMaxWidth().clickable { onOpen(l.id) }) {
                            Column(Modifier.padding(8.dp)) {
                                Text(l.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(
                                    l.interest.ifBlank { l.source },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                                Text(
                                    (if (l.value > 0) "₹${l.value} • " else "") + ratingLabel(l.rating),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportsScreen(vm: AppVm) {
    val leads by vm.leads.collectAsState()
    val won = leads.filter { it.stage == "WON" }
    val lost = leads.filter { it.stage == "LOST" }
    val open = leads.filter { it.stage != "WON" && it.stage != "LOST" }
    val closedCount = won.size + lost.size
    val rate = if (closedCount == 0) 0 else won.size * 100 / closedCount

    Column(
        Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("CRM reports", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox("Win rate", "$rate%", Modifier.weight(1f))
            StatBox("Won value", "₹${won.sumOf { it.value }}", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox("Open pipeline", "₹${open.sumOf { it.value }}", Modifier.weight(1f))
            StatBox("Total leads", "${leads.size}", Modifier.weight(1f))
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Leads by stage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                LEAD_STAGES.forEach { s ->
                    BarRow(stageLabel(s), leads.count { it.stage == s }, leads.size)
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Leads by source", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                leads.groupBy { it.source }.toList().sortedByDescending { it.second.size }.forEach { (src, list) ->
                    val wonHere = list.count { it.stage == "WON" }
                    BarRow("$src (${wonHere} won)", list.size, leads.size)
                }
                if (leads.isEmpty()) Text("No leads yet.")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Why leads were lost", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                lost.groupBy { it.lostReason.ifBlank { "Not given" } }.toList().sortedByDescending { it.second.size }
                    .forEach { (reason, list) -> BarRow(reason, list.size, lost.size) }
                if (lost.isEmpty()) Text("No lost leads yet.")
            }
        }
    }
}

@Composable
fun StatBox(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun BarRow(label: String, count: Int, total: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text(label, modifier = Modifier.weight(1f))
            Text("$count", fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { if (total == 0) 0f else count.toFloat() / total },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun LeadRow(l: Lead, now: Long, onClick: () -> Unit) {
    val active = l.stage != "WON" && l.stage != "LOST"
    val overdue = active && l.followUpAt > 0 && l.followUpAt < now
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    l.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                AssistChip(onClick = onClick, label = { Text(stageLabel(l.stage)) })
            }
            Text(
                "${l.interest.ifBlank { "No interest noted" }} • ${l.source} • ${ratingLabel(l.rating)}",
                style = MaterialTheme.typography.labelMedium
            )
            if (l.value > 0) {
                Text("Value ₹${l.value}", style = MaterialTheme.typography.labelMedium)
            }
            if (active && l.followUpAt > 0) {
                Text(
                    "Follow-up: ${fmtDateTime(l.followUpAt)}" + if (overdue) " • OVERDUE" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (overdue) MaterialTheme.colorScheme.error else Color.Unspecified
                )
            }
        }
    }
}

@Composable
fun AddLeadDialog(vm: AppVm, onDone: () -> Unit) {
    val existing by vm.leads.collectAsState()
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var interest by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("Walk-in") }
    var rating by remember { mutableStateOf("WARM") }
    var value by remember { mutableStateOf("") }
    var followUp by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val digits = phone.filter { it.isDigit() }.takeLast(10)
    val dup = if (digits.length == 10) {
        existing.firstOrNull { it.phone.filter { c -> c.isDigit() }.takeLast(10) == digits }
    } else null

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("New lead") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field(name, { name = it }, "Name")
                Field(phone, { phone = it.filter { c -> c.isDigit() || c == '+' } }, "WhatsApp / phone")
                dup?.let {
                    Text(
                        "Possible duplicate: ${it.name} is already a ${stageLabel(it.stage)} lead",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Field(interest, { interest = it }, "Interested in (e.g. 8 camera CCTV)", singleLine = false, minLines = 2)
                Text("Source", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Walk-in", "Call", "Referral", "Website", "IndiaMART", "Other").forEach { s ->
                        FilterChip(selected = source == s, onClick = { source = s }, label = { Text(s) })
                    }
                }
                Text("Rating", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("HOT", "WARM", "COLD").forEach { r ->
                        FilterChip(selected = rating == r, onClick = { rating = r }, label = { Text(ratingLabel(r)) })
                    }
                }
                Field(value, { value = it.filter(Char::isDigit) }, "Expected value ₹ (optional)", number = true)
                DateTimeField(followUp, { followUp = it }, "Follow-up date (optional)")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) {
                    error = "Name is required"
                    return@Button
                }
                val parsed = if (followUp.isBlank()) 0L else parseDateTime(followUp)
                if (parsed == null) {
                    error = "Pick a follow-up date and time, or leave it blank"
                    return@Button
                }
                vm.addLead(name, phone, source, interest, value.toLongOrNull() ?: 0L, parsed, rating)
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

@Composable
fun LeadDetail(vm: AppVm, user: Employee, l: Lead, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var editFollowUp by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var askLost by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text(l.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "${l.phone.ifBlank { "No phone" }} • ${l.source}" + if (l.value > 0) " • ₹${l.value}" else ""
        )
        if (l.interest.isNotBlank()) Text("Interested in: ${l.interest}")

        Text("Stage", style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LEAD_STAGES.forEach { s ->
                FilterChip(
                    selected = l.stage == s,
                    onClick = {
                        if (s == "LOST") askLost = true
                        else if (l.stage != s) vm.setStage(l, s)
                    },
                    label = { Text(stageLabel(s)) }
                )
            }
        }
        if (l.stage == "LOST" && l.lostReason.isNotBlank()) {
            Text("Lost because: ${l.lostReason}", color = MaterialTheme.colorScheme.error)
        }

        Text("Rating", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("HOT", "WARM", "COLD").forEach { r ->
                FilterChip(
                    selected = l.rating == r,
                    onClick = { if (l.rating != r) vm.setRating(l, r) },
                    label = { Text(ratingLabel(r)) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (l.phone.isNotBlank()) {
                Button(onClick = { dialPhone(ctx, l.phone) }) { Text("Call") }
                Button(
                    onClick = {
                        openWhatsAppTo(
                            ctx, l.phone,
                            "Hello ${l.name}, this is Tech Singh Solutions regarding ${l.interest.ifBlank { "your enquiry" }}."
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366))
                ) { Text("WhatsApp") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { editFollowUp = true }) { Text("Set follow-up") }
            OutlinedButton(onClick = { vm.convertLead(l) }) { Text("Make customer") }
        }

        HorizontalDivider()
        InteractionSection(vm, "LEAD", l.id)
        if (user.isAdmin) {
            TextButton(onClick = { confirmDelete = true }) { Text("Delete lead") }
        }
    }

    if (editFollowUp) FollowUpDialog(vm, l) { editFollowUp = false }

    if (askLost) {
        LostReasonDialog(
            name = l.name,
            onPick = { reason ->
                vm.setStage(l, "LOST", reason)
                askLost = false
            },
            onDismiss = { askLost = false }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${l.name}?") },
            text = { Text("This removes the lead and its activity log.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteLead(l); confirmDelete = false; onBack() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

/** Asks why a lead was lost (Zoho/Bitrix style closing reason). Feeds the lost-reasons report. */
@Composable
fun LostReasonDialog(name: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    val presets = listOf("Price too high", "Went with competitor", "No budget", "No response", "Not interested", "Other")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Why was $name lost?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { p ->
                    FilterChip(selected = reason == p, onClick = { reason = p }, label = { Text(p) })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onPick(reason.ifBlank { "Not given" }) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun FollowUpDialog(vm: AppVm, l: Lead, onDone: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Follow-up for ${l.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = { text = day.format(Date(System.currentTimeMillis() + DAY_MS)) + " 10:00" },
                        label = { Text("Tomorrow 10:00") }
                    )
                    AssistChip(
                        onClick = { text = day.format(Date(System.currentTimeMillis() + 7 * DAY_MS)) + " 10:00" },
                        label = { Text("In 1 week") }
                    )
                }
                DateTimeField(text, { text = it }, "Follow-up date and time")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val ms = parseDateTime(text)
                if (ms == null) {
                    error = "Use yyyy-MM-dd HH:mm, e.g. 2027-01-05 11:00"
                    return@Button
                }
                vm.setFollowUp(l, ms)
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

/** Activity timeline for a lead or a customer, with a Log button. */
@Composable
fun InteractionSection(vm: AppVm, refType: String, refId: Long) {
    val all by vm.interactions.collectAsState()
    val log = all.filter { it.refType == refType && it.refId == refId }
    var adding by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Activity (${log.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { adding = true }) { Text("Log") }
        }
        if (log.isEmpty()) Text("No activity yet. Log calls, WhatsApp chats and visits here.")
        log.take(40).forEach { a ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        "${kindLabel(a.kind)} • ${fmtDateTime(a.at)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (a.note.isNotBlank()) Text(a.note)
                }
            }
        }
    }

    if (adding) LogActivityDialog(vm, refType, refId) { adding = false }
}

@Composable
fun LogActivityDialog(vm: AppVm, refType: String, refId: Long, onDone: () -> Unit) {
    var kind by remember { mutableStateOf("CALL") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Log activity") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    INTERACTION_KINDS.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(kindLabel(k)) })
                    }
                }
                Field(note, { note = it }, "What happened? (optional)", singleLine = false, minLines = 2)
            }
        },
        confirmButton = {
            Button(onClick = {
                vm.logActivity(refType, refId, kind, note)
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

/** Home screen card: follow-ups due and money waiting on quotes. */
@Composable
fun CrmHomeCard(vm: AppVm) {
    val leads by vm.leads.collectAsState()
    val now = System.currentTimeMillis()
    val open = leads.filter { it.stage != "WON" && it.stage != "LOST" }
    val due = open.count { it.followUpAt > 0 && it.followUpAt < now + DAY_MS }
    val waiting = leads.filter { it.stage == "QUOTED" }.sumOf { it.value }
    if (due > 0 || waiting > 0) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("CRM", style = MaterialTheme.typography.labelMedium)
                if (due > 0) {
                    Text(
                        "$due follow-up(s) due today or overdue",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (waiting > 0) Text("₹$waiting quoted and waiting for a decision")
            }
        }
    }
}


/** Tap-to-pick date and time field. Opens Android's date and time pickers. Stores yyyy-MM-dd HH:mm. */
@Composable
fun DateTimeField(value: String, onValue: (String) -> Unit, label: String) {
    val ctx = LocalContext.current
    Box {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = { Text("Tap to pick") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { pickDateTime(ctx, value, onValue) })
    }
}

fun pickDateTime(ctx: Context, current: String, onValue: (String) -> Unit) {
    val cal = Calendar.getInstance()
    parseDateTime(current)?.let { cal.timeInMillis = it }
    android.app.DatePickerDialog(
        ctx,
        { _, y, m, d ->
            android.app.TimePickerDialog(
                ctx,
                { _, h, min ->
                    cal.set(y, m, d, h, min, 0)
                    onValue(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(cal.time))
                },
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                true
            ).show()
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}
