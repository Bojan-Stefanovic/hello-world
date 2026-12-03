package com.phoneguard.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.phoneguard.risk.Reason
import com.phoneguard.risk.RiskLevel
import com.phoneguard.scanner.AppInfo
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "app_results", primaryKeys = ["packageName"])
data class AppResult(
    @Embedded val info: AppInfo,
    val score: Int,
    val level: RiskLevel,
    val reasons: List<Reason>,
    val iocName: String?,
    val scannedAt: Long,
)

enum class SensorType(val label: String) { CAMERA("Kamera"), MICROPHONE("Mikrofon") }

@Entity(tableName = "sensor_events")
data class SensorEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sensor: SensorType,
    val detail: String?,
    val startTime: Long,
    val endTime: Long?,
    val screenOff: Boolean,
    val locked: Boolean,
    val foregroundPackage: String?,
    val foregroundLabel: String?,
    val launcherInForeground: Boolean,
    val suspicious: Boolean,
)

class Converters {
    @TypeConverter fun fromList(v: List<String>): String = JSONArray(v).toString()
    @TypeConverter fun toList(v: String): List<String> {
        val a = JSONArray(v); return List(a.length()) { a.getString(it) }
    }
    @TypeConverter fun fromReasons(v: List<Reason>): String =
        JSONArray(v.map { JSONObject().put("t", it.text).put("p", it.points) }).toString()
    @TypeConverter fun toReasons(v: String): List<Reason> {
        val a = JSONArray(v)
        return List(a.length()) { a.getJSONObject(it).let { o -> Reason(o.getString("t"), o.getInt("p")) } }
    }
}

@Dao
interface AppResultDao {
    @Query("SELECT * FROM app_results ORDER BY score DESC, label COLLATE NOCASE")
    fun observeAll(): Flow<List<AppResult>>

    @Query("SELECT * FROM app_results ORDER BY score DESC, label COLLATE NOCASE")
    suspend fun all(): List<AppResult>

    @Query("SELECT * FROM app_results WHERE packageName = :pkg")
    fun observe(pkg: String): Flow<AppResult?>

    @Query("DELETE FROM app_results") suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(list: List<AppResult>)

    @Transaction suspend fun replaceAll(list: List<AppResult>) { clear(); insertAll(list) }
}

@Dao
interface SensorEventDao {
    @Query("SELECT * FROM sensor_events ORDER BY startTime DESC LIMIT 500")
    fun observeRecent(): Flow<List<SensorEvent>>

    @Query("SELECT * FROM sensor_events ORDER BY startTime DESC")
    suspend fun all(): List<SensorEvent>

    @Insert suspend fun insert(e: SensorEvent): Long

    @Query("UPDATE sensor_events SET endTime = :end WHERE id = :id") suspend fun close(id: Long, end: Long)

    @Query("UPDATE sensor_events SET endTime = startTime WHERE endTime IS NULL") suspend fun closeDangling()

    @Query("DELETE FROM sensor_events") suspend fun clear()
}

@Database(entities = [AppResult::class, SensorEvent::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun apps(): AppResultDao
    abstract fun events(): SensorEventDao

    companion object {
        fun create(context: Context) =
            Room.databaseBuilder(context, AppDatabase::class.java, "phoneguard.db")
                .fallbackToDestructiveMigration(true)
                .build()
    }
}
