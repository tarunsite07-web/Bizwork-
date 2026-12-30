package com.tss.bizwork

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import java.net.URLEncoder

/** Opens WhatsApp with a message to a phone number. The user taps Send. */
fun openWhatsAppTo(ctx: Context, phone: String, message: String) {
    val digits = phone.filter { it.isDigit() }.let { if (it.length == 10) "91$it" else it }
    val url = "https://wa.me/$digits?text=" + URLEncoder.encode(message, "UTF-8").replace("+", "%20")
    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun CustomersTab(vm: AppVm, user: Employee) {
    val customers by vm.customers.collectAsState()
    val amc by vm.amc.collectAsState()
    val work by vm.work.collectAsState()
    var query by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val open = customers.firstOrNull { it.id == openId }

    if (open != null) {
        CustomerDetail(vm, user, open, amc.filter { it.customerId == open.id }, work) { openId = null }
    } else {
        val shown = customers.filter {
            query.isBlank() || it.name.contains(query, true) || it.phone.contains(query)
        }
        Scaffold(floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add customer")
            }
        }) { pad ->
            Column(
                Modifier.padding(pad).padding(12.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Customers", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Field(query, { query = it }, "Search name or phone")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (shown.isEmpty()) item { Text("No customers yet. Tap + to add one.") }
                    items(shown, key = { it.id }) { c ->
                        val jobs = work.count {
                            it.customer.equals(c.name, true) || (c.phone.isNotBlank() && it.phone == c.phone)
                        }
                        val due = amc.count { it.customerId == c.id && it.nextDueAt < System.currentTimeMillis() + 30L * DAY_MS }
                        Card(Modifier.fillMaxWidth().clickable { openId = c.id }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${c.phone.ifBlank { "No phone" }} • $jobs job(s)",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                if (due > 0) {
                                    Text(
                                        "$due service(s) due within 30 days",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (adding) AddCustomerDialog(vm) { adding = false }
    }
}

@Composable
fun AddCustomerDialog(vm: AppVm, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("New customer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(name, { name = it }, "Customer name")
                Field(phone, { phone = it }, "WhatsApp / phone number")
                Field(address, { address = it }, "Address", singleLine = false, minLines = 2)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) {
                    error = "Name is required"
                    return@Button
                }
                vm.addCustomer(name, phone, address)
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

@Composable
fun CustomerDetail(
    vm: AppVm,
    user: Employee,
    c: Customer,
    contracts: List<AmcContract>,
    work: List<WorkItem>,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var addingAmc by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val jobs = work.filter { it.customer.equals(c.name, true) || (c.phone.isNotBlank() && it.phone == c.phone) }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text(c.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("${c.phone.ifBlank { "No phone" }}  •  ${c.address.ifBlank { "No address" }}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (c.phone.isNotBlank()) {
                Button(
                    onClick = { openWhatsAppTo(ctx, c.phone, "Dear ${c.name}, this is Tech Singh Solutions.") },
                    colors = ButtonDefaults.buttonColors(containerColor = androidx.compose.ui.graphics.Color(0xFF25D366))
                ) { Text("WhatsApp") }
            }
            if (user.isAdmin) OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete") }
        }

        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Service contracts (AMC)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Button(onClick = { addingAmc = true }) { Text("Add") }
        }
        if (contracts.isEmpty()) Text("No service contracts yet.")
        contracts.forEach { a ->
            val overdue = a.nextDueAt < System.currentTimeMillis()
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(a.title, fontWeight = FontWeight.Bold)
                    Text(
                        "Every ${a.frequencyMonths} month(s) • next: ${fmtDateTime(a.nextDueAt)}" + if (overdue) " • OVERDUE" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (overdue) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.markServiced(a, c.name) }) { Text("Mark serviced") }
                        TextButton(onClick = { vm.deleteAmc(a) }) { Text("Remove") }
                    }
                }
            }
        }

        HorizontalDivider()
        Text("Jobs and complaints (${jobs.size})", style = MaterialTheme.typography.titleMedium)
        if (jobs.isEmpty()) Text("No jobs for this customer yet.")
        jobs.forEach { w ->
            Text("${w.number} • ${w.title} • ${statusLabel(w.status)}")
        }
        HorizontalDivider()
        InteractionSection(vm, "CUSTOMER", c.id)
    }

    if (addingAmc) AddAmcDialog(vm, c) { addingAmc = false }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${c.name}?") },
            text = { Text("This also removes their service contracts. Jobs stay in the work list.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteCustomer(c); confirmDelete = false; onBack() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AddAmcDialog(vm: AppVm, c: Customer, onDone: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var months by remember { mutableStateOf("12") }
    var first by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Service contract for ${c.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(title, { title = it }, "Service (e.g. CCTV maintenance)")
                Field(months, { months = it.filter(Char::isDigit) }, "Repeat every (months)")
                DateTimeField(first, { first = it }, "First service date")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val ms = parseDateTime(first)
                val m = months.toIntOrNull()
                if (title.isBlank() || m == null || m < 1 || ms == null) {
                    error = "Fill the service, months (1 or more) and date as yyyy-MM-dd HH:mm"
                    return@Button
                }
                vm.addAmc(c, title, m, ms)
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}
