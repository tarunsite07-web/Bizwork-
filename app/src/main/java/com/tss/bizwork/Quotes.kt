package com.tss.bizwork

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class QuoteLine(val description: String, val qty: Int, val rate: Long)

val QUOTE_STATUSES = listOf("DRAFT", "SENT", "ACCEPTED", "REJECTED")

fun quoteStatusLabel(s: String): String = when (s) {
    "SENT" -> "Sent"
    "ACCEPTED" -> "Accepted"
    "REJECTED" -> "Rejected"
    else -> "Draft"
}

fun rupees(v: Long): String = "₹" + String.format(Locale.US, "%,d", v)

/** Subtotal, GST amount and grand total. */
fun quoteTotals(lines: List<QuoteLine>, gstPercent: Int): Triple<Long, Long, Long> {
    val sub = lines.sumOf { it.qty.toLong() * it.rate }
    val gst = sub * gstPercent / 100
    return Triple(sub, gst, sub + gst)
}

/** One-page quotation PDF in the app's cache exports folder. Shows up to 28 lines. */
fun writeQuotePdf(ctx: Context, q: Quote, lines: List<QuoteLine>): File {
    val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
    val file = File(dir, "${q.number}.pdf")
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val c = page.canvas
    val text = Paint().apply { isAntiAlias = true; textSize = 12f; color = android.graphics.Color.BLACK }
    val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
    val titlePaint = Paint(bold).apply { textSize = 20f }
    val heading = Paint(bold).apply { textSize = 16f }
    val right = Paint(text).apply { textAlign = Paint.Align.RIGHT }
    val rightBold = Paint(bold).apply { textAlign = Paint.Align.RIGHT }

    var y = 56f
    c.drawText("Tech Singh Solutions", 40f, y, titlePaint); y += 20f
    c.drawText("Security systems and IT services", 40f, y, text); y += 34f
    c.drawText("Quotation ${q.number}", 40f, y, heading); y += 22f
    c.drawText("To: ${q.customerName}", 40f, y, text); y += 16f
    if (q.customerPhone.isNotBlank()) { c.drawText("Phone: ${q.customerPhone}", 40f, y, text); y += 16f }
    if (q.customerAddress.isNotBlank()) { c.drawText("Address: ${q.customerAddress}", 40f, y, text); y += 16f }
    if (q.title.isNotBlank()) { c.drawText("Subject: ${q.title}", 40f, y, text); y += 16f }
    if (q.validUntil > 0) { c.drawText("Valid until: ${fmtDateTime(q.validUntil)}", 40f, y, text); y += 16f }
    y += 18f

    c.drawText("Item", 40f, y, bold)
    c.drawText("Qty", 340f, y, rightBold)
    c.drawText("Rate", 430f, y, rightBold)
    c.drawText("Amount", 555f, y, rightBold)
    y += 6f
    c.drawLine(40f, y, 555f, y, text); y += 16f

    lines.take(28).forEach { ln ->
        c.drawText(ln.description.take(60), 40f, y, text)
        c.drawText("${ln.qty}", 340f, y, right)
        c.drawText(rupees(ln.rate), 430f, y, right)
        c.drawText(rupees(ln.qty.toLong() * ln.rate), 555f, y, right)
        y += 18f
    }
    if (lines.size > 28) {
        c.drawText("${lines.size - 28} more item(s) not shown in this PDF", 40f, y, text)
        y += 18f
    }
    y += 6f
    c.drawLine(40f, y, 555f, y, text); y += 18f

    val (sub, gst, total) = quoteTotals(lines, q.gstPercent)
    c.drawText("Subtotal", 430f, y, right); c.drawText(rupees(sub), 555f, y, right); y += 16f
    c.drawText("GST ${q.gstPercent}%", 430f, y, right); c.drawText(rupees(gst), 555f, y, right); y += 18f
    c.drawText("Total", 430f, y, rightBold); c.drawText(rupees(total), 555f, y, rightBold); y += 40f
    c.drawText("Prices are in Indian rupees. Please confirm to proceed.", 40f, y, text)

    doc.finishPage(page)
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    return file
}

@Composable
fun QuotesScreen(vm: AppVm) {
    val quotes by vm.quotes.collectAsState()
    val allItems by vm.quoteItems.collectAsState()
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val open = quotes.firstOrNull { it.id == openId }

    if (editing) {
        QuoteEditor(vm, open, allItems.filter { it.quoteId == open?.id }) { editing = false }
    } else if (open != null) {
        QuoteDetail(vm, open, allItems.filter { it.quoteId == open.id }, onEdit = { editing = true }) { openId = null }
    } else {
        Scaffold(floatingActionButton = {
            FloatingActionButton(onClick = { openId = null; editing = true }) {
                Icon(Icons.Filled.Add, contentDescription = "New quote")
            }
        }) { pad ->
            LazyColumn(
                Modifier.padding(pad).fillMaxSize().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Text("Quotes (${quotes.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (quotes.isEmpty()) item { Text("No quotes yet. Tap + to make one.") }
                items(quotes, key = { it.id }) { q ->
                    val lines = allItems.filter { it.quoteId == q.id }.map { QuoteLine(it.description, it.qty, it.rate) }
                    val total = quoteTotals(lines, q.gstPercent).third
                    Card(Modifier.fillMaxWidth().clickable { openId = q.id }) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(q.number, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                AssistChip(onClick = { openId = q.id }, label = { Text(quoteStatusLabel(q.status)) })
                            }
                            Text(q.customerName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${rupees(total)} incl. GST ${q.gstPercent}%",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuoteEditor(vm: AppVm, existing: Quote?, existingItems: List<QuoteItem>, onDone: () -> Unit) {
    var customer by remember { mutableStateOf(existing?.customerName ?: "") }
    var phone by remember { mutableStateOf(existing?.customerPhone ?: "") }
    var address by remember { mutableStateOf(existing?.customerAddress ?: "") }
    var subject by remember { mutableStateOf(existing?.title ?: "") }
    var gst by remember { mutableStateOf((existing?.gstPercent ?: 18).toString()) }
    var validUntil by remember {
        mutableStateOf(
            existing?.validUntil?.takeIf { it > 0 }
                ?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it)) } ?: ""
        )
    }
    val lines = remember {
        mutableStateListOf<QuoteLine>().apply {
            addAll(existingItems.map { QuoteLine(it.description, it.qty, it.rate) })
        }
    }
    var desc by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var rate by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val gstValue = gst.toIntOrNull() ?: 18
    val totals = quoteTotals(lines.toList(), gstValue)

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onDone) { Text("Back") }
        Text(
            if (existing == null) "New quote" else "Edit ${existing.number}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Field(customer, { customer = it }, "Customer name")
        Field(phone, { phone = it.filter { c -> c.isDigit() || c == '+' } }, "WhatsApp / phone")
        Field(address, { address = it }, "Address", singleLine = false, minLines = 2)
        Field(subject, { subject = it }, "Subject (e.g. CCTV installation)")
        Field(gst, { gst = it.filter(Char::isDigit).take(2) }, "GST %", number = true)
        DateTimeField(validUntil, { validUntil = it }, "Valid until (optional)")

        HorizontalDivider()
        Text("Items", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        lines.forEachIndexed { i, ln ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ln.description, fontWeight = FontWeight.Bold)
                        Text(
                            "${ln.qty} × ${rupees(ln.rate)} = ${rupees(ln.qty.toLong() * ln.rate)}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    TextButton(onClick = { lines.removeAt(i) }) { Text("Remove") }
                }
            }
        }
        Field(desc, { desc = it }, "Item description")
        Field(qty, { qty = it.filter(Char::isDigit).take(4) }, "Quantity", number = true)
        Field(rate, { rate = it.filter(Char::isDigit).take(9) }, "Rate ₹ per unit", number = true)
        OutlinedButton(onClick = {
            val q = qty.toIntOrNull()
            val r = rate.toLongOrNull()
            if (desc.isBlank() || q == null || q < 1 || r == null) {
                error = "Enter a description, quantity (1 or more) and rate"
                return@OutlinedButton
            }
            lines.add(QuoteLine(desc.trim(), q, r))
            desc = ""
            qty = "1"
            rate = ""
            error = null
        }) { Text("Add item") }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text("Subtotal ${rupees(totals.first)}  •  GST $gstValue% ${rupees(totals.second)}")
        Text(
            "Total ${rupees(totals.third)}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Button(onClick = {
            if (customer.isBlank() || lines.isEmpty()) {
                error = "Add a customer name and at least one item"
                return@Button
            }
            val valid = if (validUntil.isBlank()) 0L else (parseDateTime(validUntil) ?: 0L)
            vm.saveQuote(existing, customer, phone, address, subject, gstValue, valid, lines.toList())
            onDone()
        }) { Text("Save quote") }
    }
}

@Composable
fun QuoteDetail(vm: AppVm, q: Quote, items: List<QuoteItem>, onEdit: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val lines = items.map { QuoteLine(it.description, it.qty, it.rate) }
    val totals = quoteTotals(lines, q.gstPercent)
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("${q.number} • ${quoteStatusLabel(q.status)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(q.customerName, style = MaterialTheme.typography.titleMedium)
        if (q.customerPhone.isNotBlank()) Text(q.customerPhone)
        if (q.title.isNotBlank()) Text("Subject: ${q.title}")

        Text("Status", style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            QUOTE_STATUSES.forEach { s ->
                FilterChip(
                    selected = q.status == s,
                    onClick = { if (q.status != s) vm.setQuoteStatus(q, s) },
                    label = { Text(quoteStatusLabel(s)) }
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { ln ->
                    Text("${ln.description}   ${ln.qty} × ${rupees(ln.rate)} = ${rupees(ln.qty.toLong() * ln.rate)}")
                }
                HorizontalDivider()
                Text("Subtotal ${rupees(totals.first)}")
                Text("GST ${q.gstPercent}%  ${rupees(totals.second)}")
                Text("Total ${rupees(totals.third)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEdit) { Text("Edit") }
            OutlinedButton(onClick = { Exporter.share(ctx, writeQuotePdf(ctx, q, lines), null) }) { Text("Share PDF") }
        }
        if (q.customerPhone.isNotBlank()) {
            Button(
                onClick = {
                    openWhatsAppTo(
                        ctx, q.customerPhone,
                        "Dear ${q.customerName}, quotation ${q.number} from Tech Singh Solutions. Total ${rupees(totals.third)} incl. GST. Please confirm to proceed."
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366))
            ) { Text("Send message on WhatsApp") }
        }
        TextButton(onClick = { confirmDelete = true }) { Text("Delete quote") }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${q.number}?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteQuote(q); confirmDelete = false; onBack() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}
