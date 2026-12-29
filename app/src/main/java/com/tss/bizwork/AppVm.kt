package com.tss.bizwork

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppVm(app: Application) : AndroidViewModel(app) {
    private val ctx = app
    private val dao = AppDb.get(app).dao()

    val employees: StateFlow<List<Employee>> =
        dao.employees().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val work: StateFlow<List<WorkItem>> =
        dao.workFlow().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val folders: StateFlow<List<String>> =
        dao.folders().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val attendanceToday: StateFlow<List<Attendance>> =
        dao.attendanceDay(todayKey()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _me = MutableStateFlow<Employee?>(null)
    val me: StateFlow<Employee?> = _me.asStateFlow()

    /** One-line messages shown as snackbars. */
    val message = MutableStateFlow<String?>(null)

    fun notes(workId: Long): Flow<List<WorkNote>> = dao.notes(workId)

    // ---- Login / users (user access) ----

    fun login(e: Employee, pin: String): Boolean {
        if (e.pinHash != hashPin(pin)) return false
        _me.value = e
        return true
    }

    fun logout() {
        _me.value = null
    }

    fun createEmployee(name: String, pin: String, admin: Boolean, autoLogin: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = dao.insertEmployee(Employee(name = name, pinHash = hashPin(pin), isAdmin = admin))
            if (autoLogin) _me.value = dao.employee(id)
            message.value = "Added $name"
        }
    }

    fun deleteEmployee(e: Employee) {
        if (e.id == _me.value?.id) return
        viewModelScope.launch(Dispatchers.IO) { dao.deleteEmployee(e) }
    }

    // ---- Work: jobs and complaints ----

    fun addWork(
        type: String,
        number: String,
        customer: String,
        title: String,
        folder: String,
        assignee: Long?,
        due: Long?,
        firstNote: String,
        remind: Boolean,
        useCalendar: Boolean,
        phone: String = "",
        priority: String = "NORMAL"
    ) {
        val creator = _me.value?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val prefix = if (type == TYPE_JOB) "JOB" else "CMP"
            val num = number.trim().ifBlank { nextNumber(prefix, dao.countType(type)) }
            val base = WorkItem(
                type = type,
                number = num,
                customer = customer.trim(),
                title = title.trim(),
                folder = folder.trim().ifBlank { "General" },
                phone = phone.filter { it.isDigit() || it == '+' },
                priority = priority,
                assignedTo = assignee,
                dueAt = due
            )
            val id = dao.insertWork(base)
            val item = base.copy(id = id)
            if (firstNote.isNotBlank()) {
                dao.insertNote(WorkNote(workId = id, authorId = creator, text = firstNote.trim()))
            }
            var msg = "Saved $num"
            if (due != null) {
                if (remind) ReminderScheduler.schedule(ctx, item)
                if (useCalendar) {
                    val ev = CalendarSync.add(ctx, item)
                    if (ev != null) dao.updateWork(item.copy(calendarEventId = ev))
                    else msg += " (calendar not available)"
                }
            }
            message.value = msg
        }
    }

    fun setStatus(w: WorkItem, status: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = w.copy(status = status)
            dao.updateWork(updated)
            if (status == ST_DONE) ReminderScheduler.cancel(ctx, w.id)
            else ReminderScheduler.schedule(ctx, updated)
        }
    }

    fun addNote(w: WorkItem, text: String) {
        val authorId = _me.value?.id ?: return
        if (text.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertNote(WorkNote(workId = w.id, authorId = authorId, text = text.trim()))
        }
    }

    fun deleteWork(w: WorkItem) {
        if (_me.value?.isAdmin != true) return
        viewModelScope.launch(Dispatchers.IO) {
            ReminderScheduler.cancel(ctx, w.id)
            w.calendarEventId?.let { CalendarSync.remove(ctx, it) }
            dao.deleteWork(w.id)
        }
    }

    // ---- Attendance ----

    fun punch(checkIn: Boolean) {
        val e = _me.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val day = todayKey()
            val now = System.currentTimeMillis()
            val a = dao.attendance(e.id, day)
            when {
                a == null && checkIn -> dao.insertAttendance(Attendance(employeeId = e.id, date = day, checkIn = now))
                a != null && checkIn && a.checkIn == null -> dao.updateAttendance(a.copy(checkIn = now))
                a != null && !checkIn && a.checkIn != null && a.checkOut == null ->
                    dao.updateAttendance(a.copy(checkOut = now))
                else -> message.value = if (checkIn) "Already checked in" else "Check in first"
            }
        }
    }

    // ---- Reports ----

    fun export(p: Period, fmt: Fmt, onReady: (File) -> Unit) {
        val me = _me.value ?: return
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val r = Exporter.range(p)
                val names = employees.value.associate { it.id to it.name }
                val work = dao.workRange(r.startMs, r.endMs)
                    .filter { me.isAdmin || it.assignedTo == me.id }
                val att = dao.attendanceRange(r.startKey, r.endKey)
                    .filter { me.isAdmin || it.employeeId == me.id }
                Exporter.write(
                    ctx,
                    "report_${p.name.lowercase()}_${todayKey()}",
                    "${p.label} report (${r.startKey} to ${r.endKey})",
                    listOf(
                        Section(
                            "Jobs and complaints",
                            listOf("Type", "No.", "Customer", "Work", "Folder", "Status", "Assigned", "Due", "Created"),
                            work.map { w ->
                                listOf(
                                    if (w.type == TYPE_JOB) "Job" else "Complaint",
                                    w.number, w.customer, w.title, w.folder,
                                    statusLabel(w.status), nameOf(names, w.assignedTo),
                                    fmtDateTime(w.dueAt), fmtDateTime(w.createdAt)
                                )
                            }
                        ),
                        Section(
                            "Attendance",
                            listOf("Date", "Employee", "In", "Out", "Hours"),
                            att.map { a ->
                                listOf(a.date, names[a.employeeId] ?: "-", fmtTime(a.checkIn), fmtTime(a.checkOut), Exporter.hours(a))
                            }
                        )
                    ),
                    fmt
                )
            }
            onReady(file)
        }
    }
}
