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
}

@Database(
    entities = [Employee::class, WorkItem::class, WorkNote::class, Attendance::class],
    version = 2,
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
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
    }
}
