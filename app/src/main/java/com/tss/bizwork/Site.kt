package com.tss.bizwork

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun materialStatus(needed: Long, delivered: Long): String = when {
    needed > 0 && delivered >= needed -> "Delivered"
    delivered > 0 -> "Partly delivered"
    else -> "Pending"
}

fun workerNames(text: String): List<String> =
    text.split(",").map { it.trim() }.filter { it.isNotEmpty() }

fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

@Composable
fun SiteTab(vm: AppVm, user: Employee) {
    val projects by vm.siteProjects.collectAsState()
    val days by vm.siteDays.collectAsState()
    val mats by vm.siteMaterials.collectAsState()
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var section by rememberSaveable { mutableStateOf(0) }
    var openDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val project = projects.firstOrNull { it.id == selected } ?: projects.firstOrNull()
    val projDays = days.filter { it.projectId == project?.id }
    val projMats = mats.filter { it.projectId == project?.id }
    val dayOpen = projDays.firstOrNull { it.id == openDay }

    if (dayOpen != null) {
        SiteDayDetail(vm, dayOpen, projMats.filter { it.dayNo == dayOpen.dayNo }) { openDay = null }
    } else {
        Column(
            Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                projects.forEach { p ->
                    FilterChip(
                        selected = project?.id == p.id,
                        onClick = { selected = p.id; openDay = null },
                        label = { Text(p.name) }
                    )
                }
                AssistChip(onClick = { creating = true }, label = { Text("New project") })
            }

            if (project == null) {
                Text("No site project yet. Tap New project to start a daily log.")
            } else {
                val doneDays = projDays.count { it.workDone.isNotBlank() }
                val lines = projMats.size
                val doneLines = projMats.count { materialStatus(it.qtyNeeded, it.qtyDelivered) == "Delivered" }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(project.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${project.totalDays} days • $doneDays logged • $doneLines of $lines material lines delivered")
                        if (user.isAdmin) {
                            TextButton(onClick = { confirmDelete = true }) { Text("Delete project") }
                        }
                    }
                }
                TabRow(selectedTabIndex = section) {
                    Tab(selected = section == 0, onClick = { section = 0 }, text = { Text("Days") })
                    Tab(selected = section == 1, onClick = { section = 1 }, text = { Text("Materials") })
                    Tab(selected = section == 2, onClick = { section = 2 }, text = { Text("Workers") })
                }
                when (section) {
                    0 -> SiteDaysList(projDays, projMats, Modifier.weight(1f)) { openDay = it }
                    1 -> SiteMaterialSummary(projMats, Modifier.weight(1f))
                    else -> SiteWorkersSummary(projDays, Modifier.weight(1f))
                }
            }
        }
    }

    if (creating) CreateSiteProjectDialog(vm) { creating = false }

    if (confirmDelete && project != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${project.name}?") },
            text = { Text("This removes all its days and material lines. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSiteProject(project)
                    selected = null
                    confirmDelete = false
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CreateSiteProjectDialog(vm: AppVm, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("30") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("New project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(name, { name = it }, "Project or site name")
                Field(days, { days = it.filter(Char::isDigit).take(3) }, "Number of days", number = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val n = days.toIntOrNull()
                if (name.isBlank() || n == null || n < 1) {
                    error = "Enter a name and the number of days"
                    return@Button
                }
                vm.createSiteProject(name, n)
                onDone()
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

@Composable
fun SiteDaysList(
    days: List<SiteDay>,
    mats: List<SiteMaterial>,
    modifier: Modifier,
    onOpen: (Long) -> Unit
) {
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(days, key = { it.id }) { d ->
            val ms = mats.filter { it.dayNo == d.dayNo }
            val pending = ms.count { materialStatus(it.qtyNeeded, it.qtyDelivered) != "Delivered" }
            Card(Modifier.fillMaxWidth().clickable { onOpen(d.id) }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Day ${d.dayNo}" + if (d.date.isNotBlank()) " • ${d.date}" else "",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (d.workDone.isBlank()) "No work logged yet" else d.workDone,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2
                    )
                    Text(
                        "Workers: ${d.workers.ifBlank { "none" }}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        "Materials: ${ms.size} line(s), $pending not fully delivered",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
fun SiteMaterialSummary(mats: List<SiteMaterial>, modifier: Modifier) {
    val groups = mats.groupBy { it.name.trim().lowercase(Locale.ROOT) }.values.toList()
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (groups.isEmpty()) item { Text("No materials yet. Add them from a day in the Days tab.") }
        items(groups, key = { it.first().name.trim().lowercase(Locale.ROOT) }) { g ->
            val name = g.first().name
            val unit = g.first().unit
            val need = g.sumOf { it.qtyNeeded }
            val got = g.sumOf { it.qtyDelivered }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(materialStatus(need, got), style = MaterialTheme.typography.labelMedium)
                    }
                    Text(
                        "Needed $need $unit • Delivered $got • Balance ${(need - got).coerceAtLeast(0)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    LinearProgressIndicator(
                        progress = { if (need <= 0L) 0f else (got.toFloat() / need).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun SiteWorkersSummary(days: List<SiteDay>, modifier: Modifier) {
    val counts = days
        .flatMap { d -> workerNames(d.workers).map { it to d.dayNo } }
        .groupBy({ it.first }, { it.second })
        .mapValues { it.value.distinct().size }
        .toList()
        .sortedByDescending { it.second }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (counts.isEmpty()) item { Text("No workers logged yet. Type names in a day's Workers field.") }
        items(counts, key = { it.first }) { (name, n) ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp)) {
                    Text(name, modifier = Modifier.weight(1f))
                    Text("$n day(s)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SiteDayDetail(vm: AppVm, d: SiteDay, mats: List<SiteMaterial>, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var date by remember(d.id) { mutableStateOf(d.date) }
    var work by remember(d.id) { mutableStateOf(d.workDone) }
    var workers by remember(d.id) { mutableStateOf(d.workers) }
    var notes by remember(d.id) { mutableStateOf(d.notes) }
    var adding by remember { mutableStateOf(false) }
    var savedNote by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Day ${d.dayNo}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Field(date, { date = it }, "Date (yyyy-MM-dd)")
        Field(work, { work = it }, "Work done today", singleLine = false, minLines = 2)
        Field(workers, { workers = it }, "Workers on site (names, comma separated)", singleLine = false, minLines = 2)
        Field(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
        Button(onClick = {
            vm.updateSiteDay(d.copy(date = date.trim(), workDone = work.trim(), workers = workers.trim(), notes = notes.trim()))
            savedNote = true
        }) { Text("Save day") }
        if (savedNote) Text("Saved", color = MaterialTheme.colorScheme.secondary)

        HorizontalDivider()
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Materials (${mats.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Button(onClick = { adding = true }) { Text("Add") }
        }
        if (mats.isEmpty()) Text("No materials for this day.")
        mats.forEach { m ->
            val status = materialStatus(m.qtyNeeded, m.qtyDelivered)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${m.name}: ${m.qtyDelivered} of ${m.qtyNeeded} ${m.unit}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        status + if (m.deliveredOn.isNotBlank()) " • delivered ${m.deliveredOn}" else "",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (status != "Delivered") {
                            OutlinedButton(onClick = {
                                vm.updateSiteMaterial(m.copy(qtyDelivered = m.qtyNeeded, deliveredOn = todayIso()))
                            }) { Text("Mark delivered") }
                        }
                        TextButton(onClick = { vm.deleteSiteMaterial(m) }) { Text("Remove") }
                    }
                }
            }
        }
    }

    if (adding) AddSiteMaterialDialog(vm, d.projectId, d.dayNo) { adding = false }
}

@Composable
fun AddSiteMaterialDialog(vm: AppVm, projectId: Long, dayNo: Int, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var needed by remember { mutableStateOf("") }
    var delivered by remember { mutableStateOf("0") }
    var deliveredOn by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Material for day $dayNo") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field(name, { name = it }, "Material (e.g. 1.5 sq mm cable)")
                Field(unit, { unit = it }, "Unit (e.g. metre, nos, bag)")
                Field(needed, { needed = it.filter(Char::isDigit).take(9) }, "Qty needed", number = true)
                Field(delivered, { delivered = it.filter(Char::isDigit).take(9) }, "Qty delivered so far", number = true)
                Field(deliveredOn, { deliveredOn = it }, "Delivered on (yyyy-MM-dd, optional)")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val need = needed.toLongOrNull()
                val got = delivered.toLongOrNull() ?: 0L
                if (name.isBlank() || need == null || need < 0L) {
                    error = "Enter the material name and quantity needed"
                    return@Button
                }
                vm.addSiteMaterial(
                    SiteMaterial(
                        projectId = projectId,
                        dayNo = dayNo,
                        name = name.trim(),
                        unit = unit.trim(),
                        qtyNeeded = need,
                        qtyDelivered = got,
                        deliveredOn = deliveredOn.trim()
                    )
                )
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}
