package com.tss.bizwork

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

const val TYPE_JOB = "JOB"
const val TYPE_COMPLAINT = "COMPLAINT"
const val ST_PENDING = "PENDING"
const val ST_IN_PROGRESS = "IN_PROGRESS"
const val ST_DONE = "DONE"

@Entity(tableName = "employees")
data class Employee(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pinHash: String,
    val isAdmin: Boolean = false
)

/** A job or a complaint. Folder = project folder. Due = meeting / reminder time. */
@Entity(tableName = "work_items", indices = [Index("folder"), Index("status")])
data class WorkItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val number: String,
    val customer: String,
    val title: String,
    val folder: String,
    @ColumnInfo(defaultValue = "") val phone: String = "",
    @ColumnInfo(defaultValue = "NORMAL") val priority: String = "NORMAL",
    val status: String = ST_PENDING,
    val assignedTo: Long? = null,
    val dueAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val calendarEventId: Long? = null
)

@Entity(
    tableName = "work_notes",
    foreignKeys = [ForeignKey(
        entity = WorkItem::class,
        parentColumns = ["id"],
        childColumns = ["workId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("workId")]
)
data class WorkNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workId: Long,
    val authorId: Long,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "attendance", indices = [Index(value = ["employeeId", "date"], unique = true)])
data class Attendance(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val employeeId: Long,
    val date: String,        // yyyy-MM-dd
    val checkIn: Long? = null,
    val checkOut: Long? = null
)

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE work_items ADD COLUMN phone TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE work_items ADD COLUMN priority TEXT NOT NULL DEFAULT 'NORMAL'")
    }
}

@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val address: String,
    val createdAt: Long = System.currentTimeMillis()
)

/** Annual maintenance / service contract. Reminder fires on nextDueAt. */
@Entity(tableName = "amc_contracts", indices = [Index("customerId")])
data class AmcContract(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val title: String,
    val frequencyMonths: Int,
    val nextDueAt: Long,
    val active: Boolean = true
)

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `customers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `address` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `amc_contracts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER NOT NULL, `title` TEXT NOT NULL, `frequencyMonths` INTEGER NOT NULL, `nextDueAt` INTEGER NOT NULL, `active` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_amc_contracts_customerId` ON `amc_contracts` (`customerId`)")
    }
}

@Entity(tableName = "leads", indices = [Index("stage")])
data class Lead(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val source: String = "Walk-in",
    val interest: String = "",
    val stage: String = "NEW",
    val value: Long = 0L,
    val followUpAt: Long = 0L,
    @ColumnInfo(defaultValue = "WARM") val rating: String = "WARM",
    @ColumnInfo(defaultValue = "") val lostReason: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** Activity log entry. refType is "LEAD" or "CUSTOMER". */
@Entity(tableName = "interactions", indices = [Index(value = ["refType", "refId"])])
data class Interaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val refType: String,
    val refId: Long,
    val kind: String,
    val note: String = "",
    val at: Long = System.currentTimeMillis()
)

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `leads` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `source` TEXT NOT NULL, `interest` TEXT NOT NULL, `stage` TEXT NOT NULL, `value` INTEGER NOT NULL, `followUpAt` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_leads_stage` ON `leads` (`stage`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `interactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `refType` TEXT NOT NULL, `refId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `note` TEXT NOT NULL, `at` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_interactions_refType_refId` ON `interactions` (`refType`, `refId`)")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `leads` ADD COLUMN `rating` TEXT NOT NULL DEFAULT 'WARM'")
        db.execSQL("ALTER TABLE `leads` ADD COLUMN `lostReason` TEXT NOT NULL DEFAULT ''")
    }
}

@Entity(tableName = "quotes", indices = [Index("status")])
data class Quote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String,
    val customerName: String,
    val customerPhone: String = "",
    val customerAddress: String = "",
    val title: String = "",
    val gstPercent: Int = 18,
    val status: String = "DRAFT",
    val validUntil: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "quote_items", indices = [Index("quoteId")])
data class QuoteItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val quoteId: Long,
    val description: String,
    val qty: Int,
    val rate: Long
)

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `quotes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `number` TEXT NOT NULL, `customerName` TEXT NOT NULL, `customerPhone` TEXT NOT NULL, `customerAddress` TEXT NOT NULL, `title` TEXT NOT NULL, `gstPercent` INTEGER NOT NULL, `status` TEXT NOT NULL, `validUntil` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_quotes_status` ON `quotes` (`status`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `quote_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `quoteId` INTEGER NOT NULL, `description` TEXT NOT NULL, `qty` INTEGER NOT NULL, `rate` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_quote_items_quoteId` ON `quote_items` (`quoteId`)")
    }
}

@Entity(tableName = "site_projects")
data class SiteProject(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val totalDays: Int = 30,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "site_days", indices = [Index("projectId")])
data class SiteDay(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val dayNo: Int,
    val date: String = "",
    val workDone: String = "",
    val workers: String = "",
    val notes: String = ""
)

@Entity(tableName = "site_materials", indices = [Index("projectId")])
data class SiteMaterial(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val dayNo: Int,
    val name: String,
    val unit: String = "",
    val qtyNeeded: Long = 0L,
    val qtyDelivered: Long = 0L,
    val deliveredOn: String = ""
)

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `site_projects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `totalDays` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `site_days` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `projectId` INTEGER NOT NULL, `dayNo` INTEGER NOT NULL, `date` TEXT NOT NULL, `workDone` TEXT NOT NULL, `workers` TEXT NOT NULL, `notes` TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_site_days_projectId` ON `site_days` (`projectId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `site_materials` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `projectId` INTEGER NOT NULL, `dayNo` INTEGER NOT NULL, `name` TEXT NOT NULL, `unit` TEXT NOT NULL, `qtyNeeded` INTEGER NOT NULL, `qtyDelivered` INTEGER NOT NULL, `deliveredOn` TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_site_materials_projectId` ON `site_materials` (`projectId`)")
    }
}

@Dao
interface AppDao {
    @Query("SELECT * FROM employees ORDER BY name")
    fun employees(): Flow<List<Employee>>

    @Query("SELECT * FROM employees WHERE id = :id")
    suspend fun employee(id: Long): Employee?

    @Insert
    suspend fun insertEmployee(e: Employee): Long

    @Delete
    suspend fun deleteEmployee(e: Employee)

    @Query("SELECT * FROM work_items ORDER BY COALESCE(dueAt, createdAt) ASC")
    fun workFlow(): Flow<List<WorkItem>>

    @Query("SELECT * FROM work_items")
    suspend fun allWork(): List<WorkItem>

    @Insert
    suspend fun insertWork(w: WorkItem): Long

    @Update
    suspend fun updateWork(w: WorkItem)

    @Query("DELETE FROM work_items WHERE id = :id")
    suspend fun deleteWork(id: Long)

    @Query("SELECT DISTINCT folder FROM work_items ORDER BY folder")
    fun folders(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM work_items WHERE type = :type")
    suspend fun countType(type: String): Int

    @Query("SELECT * FROM work_items WHERE createdAt BETWEEN :from AND :to OR (dueAt BETWEEN :from AND :to) ORDER BY createdAt")
    suspend fun workRange(from: Long, to: Long): List<WorkItem>

    @Query("SELECT * FROM work_notes WHERE workId = :workId ORDER BY createdAt")
    fun notes(workId: Long): Flow<List<WorkNote>>

    @Insert
    suspend fun insertNote(n: WorkNote)

    @Query("SELECT * FROM attendance WHERE employeeId = :employeeId AND date = :date LIMIT 1")
    suspend fun attendance(employeeId: Long, date: String): Attendance?

    @Query("SELECT * FROM attendance WHERE date = :date")
    fun attendanceDay(date: String): Flow<List<Attendance>>

    @Insert
    suspend fun insertAttendance(a: Attendance): Long

    @Update
    suspend fun updateAttendance(a: Attendance)

    @Query("SELECT * FROM attendance WHERE date BETWEEN :from AND :to ORDER BY date, employeeId")
    suspend fun attendanceRange(from: String, to: String): List<Attendance>

    @Query("SELECT * FROM customers ORDER BY name")
    fun customers(): Flow<List<Customer>>

    @Insert
    suspend fun insertCustomer(c: Customer): Long

    @Update
    suspend fun updateCustomer(c: Customer)

    @Delete
    suspend fun deleteCustomer(c: Customer)

    @Query("SELECT * FROM amc_contracts ORDER BY nextDueAt")
    fun amcFlow(): Flow<List<AmcContract>>

    @Query("SELECT * FROM amc_contracts")
    suspend fun allAmc(): List<AmcContract>

    @Insert
    suspend fun insertAmc(a: AmcContract): Long

    @Update
    suspend fun updateAmc(a: AmcContract)

    @Delete
    suspend fun deleteAmc(a: AmcContract)

    @Query("SELECT * FROM customers")
    suspend fun allCustomers(): List<Customer>

    @Query("SELECT * FROM leads ORDER BY createdAt DESC")
    fun leads(): Flow<List<Lead>>

    @Query("SELECT * FROM leads")
    suspend fun allLeads(): List<Lead>

    @Insert
    suspend fun insertLead(l: Lead): Long

    @Update
    suspend fun updateLead(l: Lead)

    @Delete
    suspend fun deleteLead(l: Lead)

    @Query("SELECT * FROM interactions ORDER BY at DESC")
    fun interactions(): Flow<List<Interaction>>

    @Insert
    suspend fun insertInteraction(i: Interaction): Long

    @Query("DELETE FROM interactions WHERE refType = :type AND refId = :refId")
    suspend fun deleteInteractionsFor(type: String, refId: Long)

    @Query("SELECT * FROM quotes ORDER BY createdAt DESC")
    fun quotes(): Flow<List<Quote>>

    @Query("SELECT * FROM quote_items")
    fun quoteItems(): Flow<List<QuoteItem>>

    @Query("SELECT COUNT(*) FROM quotes")
    suspend fun quoteCount(): Int

    @Insert
    suspend fun insertQuote(q: Quote): Long

    @Update
    suspend fun updateQuote(q: Quote)

    @Insert
    suspend fun insertQuoteItem(i: QuoteItem): Long

    @Query("DELETE FROM quote_items WHERE quoteId = :id")
    suspend fun deleteItemsFor(id: Long)

    @Delete
    suspend fun deleteQuote(q: Quote)

    @Query("SELECT * FROM site_projects ORDER BY createdAt DESC")
    fun siteProjects(): Flow<List<SiteProject>>

    @Insert
    suspend fun insertProject(p: SiteProject): Long

    @Delete
    suspend fun deleteProject(p: SiteProject)

    @Query("SELECT * FROM site_days ORDER BY dayNo")
    fun siteDays(): Flow<List<SiteDay>>

    @Insert
    suspend fun insertSiteDays(days: List<SiteDay>)

    @Update
    suspend fun updateSiteDay(d: SiteDay)

    @Query("DELETE FROM site_days WHERE projectId = :id")
    suspend fun deleteDaysFor(id: Long)

    @Query("SELECT * FROM site_materials")
    fun siteMaterials(): Flow<List<SiteMaterial>>

    @Insert
    suspend fun insertSiteMaterial(m: SiteMaterial): Long

    @Update
    suspend fun updateSiteMaterial(m: SiteMaterial)

    @Delete
    suspend fun deleteSiteMaterial(m: SiteMaterial)

    @Query("DELETE FROM site_materials WHERE projectId = :id")
    suspend fun deleteMaterialsFor(id: Long)
}

@Database(
    entities = [Employee::class, WorkItem::class, WorkNote::class, Attendance::class, Customer::class, AmcContract::class, Lead::class, Interaction::class, Quote::class, QuoteItem::class, SiteProject::class, SiteDay::class, SiteMaterial::class],
    version = 7,
    exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile
        private var instance: AppDb? = null

        fun get(context: Context): AppDb =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext, AppDb::class.java, "bizwork.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7).build().also { instance = it }
            }
    }
}
