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

    val customers: StateFlow<List<Customer>> =
        dao.customers().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val amc: StateFlow<List<AmcContract>> =
        dao.amcFlow().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val leads: StateFlow<List<Lead>> =
        dao.leads().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val interactions: StateFlow<List<Interaction>> =
        dao.interactions().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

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

    // ---- Customers and service contracts (AMC) ----

    fun addCustomer(name: String, phone: String, address: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertCustomer(
                Customer(
                    name = name.trim(),
                    phone = phone.filter { it.isDigit() || it == '+' },
                    address = address.trim()
                )
            )
            message.value = "Customer saved"
        }
    }

    fun deleteCustomer(c: Customer) {
        if (_me.value?.isAdmin != true) return
        viewModelScope.launch(Dispatchers.IO) {
            amc.value.filter { it.customerId == c.id }.forEach {
                ReminderScheduler.cancelAmc(ctx, it.id)
                dao.deleteAmc(it)
            }
            dao.deleteCustomer(c)
        }
    }

    fun addAmc(c: Customer, title: String, months: Int, firstDue: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val base = AmcContract(customerId = c.id, title = title.trim(), frequencyMonths = months, nextDueAt = firstDue)
            val id = dao.insertAmc(base)
            ReminderScheduler.scheduleAmc(ctx, base.copy(id = id), c.name)
            message.value = "Service contract added"
        }
    }

    fun markServiced(a: AmcContract, customerName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = a.copy(nextDueAt = addMonths(System.currentTimeMillis(), a.frequencyMonths))
            dao.updateAmc(updated)
            ReminderScheduler.scheduleAmc(ctx, updated, customerName)
            message.value = "Next service: ${fmtDateTime(updated.nextDueAt)}"
        }
    }

    fun deleteAmc(a: AmcContract) {
        viewModelScope.launch(Dispatchers.IO) {
            ReminderScheduler.cancelAmc(ctx, a.id)
            dao.deleteAmc(a)
        }
    }

    // ---- CRM: leads, pipeline, follow-ups, activity log ----

    fun addLead(name: String, phone: String, source: String, interest: String, value: Long, followUpAt: Long, rating: String = "WARM") {
        viewModelScope.launch(Dispatchers.IO) {
            val lead = Lead(
                name = name.trim(),
                phone = phone,
                source = source,
                interest = interest.trim(),
                value = value,
                followUpAt = followUpAt,
                rating = rating
            )
            val id = dao.insertLead(lead)
            FollowUps.schedule(ctx, lead.copy(id = id))
            message.value = "Lead added"
        }
    }

    fun setStage(l: Lead, stage: String, lostReason: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val closed = stage == "WON" || stage == "LOST"
            val updated = l.copy(
                stage = stage,
                followUpAt = if (closed) 0L else l.followUpAt,
                lostReason = if (stage == "LOST") lostReason else ""
            )
            dao.updateLead(updated)
            FollowUps.schedule(ctx, updated)
            dao.insertInteraction(Interaction(refType = "LEAD", refId = l.id, kind = "STAGE", note = "Moved to ${stageLabel(stage)}"))
            if (stage == "WON") {
                makeCustomer(updated)
                message.value = "Won. Customer record is ready."
            }
        }
    }

    fun setRating(l: Lead, rating: String) {
        viewModelScope.launch(Dispatchers.IO) { dao.updateLead(l.copy(rating = rating)) }
    }

    fun setFollowUp(l: Lead, at: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val u = l.copy(followUpAt = at)
            dao.updateLead(u)
            FollowUps.schedule(ctx, u)
            dao.insertInteraction(Interaction(refType = "LEAD", refId = l.id, kind = "NOTE", note = "Follow-up set for ${fmtDateTime(at)}"))
        }
    }

    fun convertLead(l: Lead) {
        viewModelScope.launch(Dispatchers.IO) {
            val cid = makeCustomer(l)
            dao.insertInteraction(Interaction(refType = "CUSTOMER", refId = cid, kind = "NOTE", note = "Created from lead ${l.name}"))
            message.value = "Customer record ready"
        }
    }

    fun logActivity(refType: String, refId: Long, kind: String, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertInteraction(Interaction(refType = refType, refId = refId, kind = kind, note = note.trim()))
        }
    }

    fun deleteLead(l: Lead) {
        if (_me.value?.isAdmin != true) return
        viewModelScope.launch(Dispatchers.IO) {
            FollowUps.cancel(ctx, l.id)
            dao.deleteInteractionsFor("LEAD", l.id)
            dao.deleteLead(l)
        }
    }

    /** Returns the existing customer with the same phone or name, or creates one. */
    private suspend fun makeCustomer(l: Lead): Long {
        val existing = dao.allCustomers().firstOrNull {
            (l.phone.isNotBlank() && it.phone == l.phone) || it.name.equals(l.name, ignoreCase = true)
        }
        return existing?.id ?: dao.insertCustomer(Customer(name = l.name, phone = l.phone, address = ""))
    }

    // ---- Quotes ----

    val quotes: StateFlow<List<Quote>> =
        dao.quotes().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val quoteItems: StateFlow<List<QuoteItem>> =
        dao.quoteItems().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveQuote(
        editing: Quote?,
        customerName: String,
        phone: String,
        address: String,
        subject: String,
        gstPercent: Int,
        validUntil: Long,
        lines: List<QuoteLine>
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val base = editing ?: Quote(number = "Q-%04d".format(dao.quoteCount() + 1), customerName = "")
            val q = base.copy(
                customerName = customerName.trim(),
                customerPhone = phone,
                customerAddress = address.trim(),
                title = subject.trim(),
                gstPercent = gstPercent,
                validUntil = validUntil
            )
            val id = if (editing == null) dao.insertQuote(q) else {
                dao.updateQuote(q)
                q.id
            }
            dao.deleteItemsFor(id)
            lines.forEach {
                dao.insertQuoteItem(QuoteItem(quoteId = id, description = it.description, qty = it.qty, rate = it.rate))
            }
            message.value = "Quote saved"
        }
    }

    fun setQuoteStatus(q: Quote, status: String) {
        viewModelScope.launch(Dispatchers.IO) { dao.updateQuote(q.copy(status = status)) }
    }

    fun deleteQuote(q: Quote) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteItemsFor(q.id)
            dao.deleteQuote(q)
        }
    }

    // ---- Site log: projects, daily work, workers, materials ----

    val siteProjects: StateFlow<List<SiteProject>> =
        dao.siteProjects().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val siteDays: StateFlow<List<SiteDay>> =
        dao.siteDays().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val siteMaterials: StateFlow<List<SiteMaterial>> =
        dao.siteMaterials().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun createSiteProject(name: String, days: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val count = days.coerceIn(1, 120)
            val id = dao.insertProject(SiteProject(name = name.trim(), totalDays = count))
            dao.insertSiteDays((1..count).map { SiteDay(projectId = id, dayNo = it) })
            message.value = "Project created"
        }
    }

    fun updateSiteDay(d: SiteDay) {
        viewModelScope.launch(Dispatchers.IO) { dao.updateSiteDay(d) }
    }

    fun addSiteMaterial(m: SiteMaterial) {
        viewModelScope.launch(Dispatchers.IO) { dao.insertSiteMaterial(m) }
    }

    fun updateSiteMaterial(m: SiteMaterial) {
        viewModelScope.launch(Dispatchers.IO) { dao.updateSiteMaterial(m) }
    }

    fun deleteSiteMaterial(m: SiteMaterial) {
        viewModelScope.launch(Dispatchers.IO) { dao.deleteSiteMaterial(m) }
    }

    fun deleteSiteProject(p: SiteProject) {
        if (_me.value?.isAdmin != true) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteMaterialsFor(p.id)
            dao.deleteDaysFor(p.id)
            dao.deleteProject(p)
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
