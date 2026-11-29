package app.stop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "habits")
data class HabitEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val name: String, val kind: String = "CUSTOM", val enabled: Boolean = true, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "motivations")
data class MotivationEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val text: String, val stage: String = "GENTLE", val habitId: String? = null, val enabled: Boolean = true, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "alternatives")
data class AlternativeEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val title: String, val category: String, val minutes: Int? = null, val habitId: String? = null, val enabled: Boolean = true, val completedAt: Long? = null, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "supporters")
data class SupporterEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val name: String, val phone: String, val message: String, val enabled: Boolean = true, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "support_history")
data class SupportHistoryEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val supporterName: String, val channel: String, val createdAt: Long = System.currentTimeMillis())

@Dao
interface StopDao {
    @Query("SELECT * FROM habits ORDER BY createdAt") fun habits(): Flow<List<HabitEntity>>
    @Query("SELECT * FROM motivations WHERE enabled = 1 ORDER BY createdAt DESC") fun motivations(): Flow<List<MotivationEntity>>
    @Query("SELECT * FROM alternatives WHERE enabled = 1 ORDER BY createdAt DESC") fun alternatives(): Flow<List<AlternativeEntity>>
    @Query("SELECT * FROM alternatives WHERE completedAt IS NOT NULL ORDER BY completedAt DESC") fun completed(): Flow<List<AlternativeEntity>>
    @Query("SELECT * FROM supporters WHERE enabled = 1 ORDER BY createdAt") fun supporters(): Flow<List<SupporterEntity>>
    @Query("SELECT * FROM support_history ORDER BY createdAt DESC") fun history(): Flow<List<SupportHistoryEntity>>
    @Upsert suspend fun saveHabit(item: HabitEntity)
    @Upsert suspend fun saveMotivation(item: MotivationEntity)
    @Upsert suspend fun saveAlternative(item: AlternativeEntity)
    @Upsert suspend fun saveSupporter(item: SupporterEntity)
    @Upsert suspend fun saveHistory(item: SupportHistoryEntity)
    @Query("UPDATE alternatives SET completedAt = :time WHERE id = :id") suspend fun complete(id: String, time: Long)
    @Query("DELETE FROM alternatives WHERE id = :id") suspend fun deleteAlternative(id: String)
}

@Database(entities = [HabitEntity::class, MotivationEntity::class, AlternativeEntity::class, SupporterEntity::class, SupportHistoryEntity::class], version = 1, exportSchema = false)
abstract class StopDatabase : RoomDatabase() {
    abstract fun stopDao(): StopDao
    companion object {
        @Volatile private var instance: StopDatabase? = null
        fun get(context: Context): StopDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, StopDatabase::class.java, "stop.db").build().also { instance = it }
        }
    }
}

class StopRepository(private val dao: StopDao) {
    val habits = dao.habits()
    val motivations = dao.motivations()
    val alternatives = dao.alternatives()
    val completed = dao.completed()
    val supporters = dao.supporters()
    val history = dao.history()
    suspend fun addHabit(name: String, kind: String) = dao.saveHabit(HabitEntity(name = name.trim(), kind = kind))
    suspend fun addWhy(text: String, stage: String) = dao.saveMotivation(MotivationEntity(text = text.trim(), stage = stage))
    suspend fun addActivity(title: String, category: String, minutes: Int?) = dao.saveAlternative(AlternativeEntity(title = title.trim(), category = category, minutes = minutes))
    suspend fun addSupporter(name: String, phone: String, message: String) = dao.saveSupporter(SupporterEntity(name = name.trim(), phone = phone.trim(), message = message.trim()))
    suspend fun complete(id: String) = dao.complete(id, System.currentTimeMillis())
    suspend fun deleteActivity(id: String) = dao.deleteAlternative(id)
    suspend fun recordSupport(name: String, channel: String) = dao.saveHistory(SupportHistoryEntity(supporterName = name, channel = channel))
}
