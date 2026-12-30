package com.tss.bizwork

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

const val DAY_MS = 24L * 60 * 60 * 1000

fun hashPin(pin: String): String =
    MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        .joinToString("") { "%02x".format(it) }

fun dayKey(ms: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

fun todayKey(): String = dayKey()

fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

fun inDay(ms: Long?, dayStart: Long): Boolean =
    ms != null && ms >= dayStart && ms < dayStart + DAY_MS

fun fmtDateTime(ms: Long?): String =
    ms?.let { SimpleDateFormat("dd-MMM-yyyy HH:mm", Locale.getDefault()).format(Date(it)) } ?: "-"

fun fmtTime(ms: Long?): String =
    ms?.let { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it)) } ?: "--"

/** Accepts "yyyy-MM-dd HH:mm" (24-hour). Returns null if invalid. */
fun parseDateTime(s: String): Long? = try {
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
        .parse(s.trim())?.time
} catch (e: Exception) {
    null
}

fun nextNumber(prefix: String, count: Int): String = "%s-%04d".format(prefix, count + 1)

fun statusLabel(s: String): String = when (s) {
    ST_DONE -> "Done"
    ST_IN_PROGRESS -> "In progress"
    else -> "Pending"
}

fun nameOf(names: Map<Long, String>, id: Long?): String =
    id?.let { names[it] } ?: "Unassigned"

fun addMonths(ms: Long, months: Int): Long =
    Calendar.getInstance().apply { timeInMillis = ms; add(Calendar.MONTH, months) }.timeInMillis
