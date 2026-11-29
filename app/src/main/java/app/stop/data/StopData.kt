package app.stop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Index
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Insert
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

@Entity(tableName = "reset_collections", indices = [Index("name", unique = true)])
data class ResetCollectionEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val name: String, val kind: String, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "reset_media", indices = [Index("type"), Index("collectionId")])
data class ResetMediaEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val title: String, val uri: String, val type: String, val collectionId: String? = null, val isFavourite: Boolean = false, val sortOrder: Int = 0, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "blocked_apps")
data class BlockedAppEntity(@PrimaryKey val packageName: String, val label: String, val selected: Boolean = true, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "commitment_sessions")
data class CommitmentSessionEntity(
    @PrimaryKey val id: String = "active",
    val startedAtMillis: Long,
    val expiresAtMillis: Long,
    val startedElapsedMillis: Long,
    val durationMillis: Long,
    val bootCount: Int
)

@Entity(tableName = "session_reflections", indices = [Index("createdAt"), Index("habitId")])
data class SessionReflectionEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val feeling: String, val habitId: String? = null, val createdAt: Long = System.currentTimeMillis())

@Dao
interface StopDao {
    @Query("SELECT * FROM habits ORDER BY createdAt") fun habits(): Flow<List<HabitEntity>>
    @Query("SELECT * FROM motivations WHERE enabled = 1 ORDER BY createdAt DESC") fun motivations(): Flow<List<MotivationEntity>>
    @Query("SELECT * FROM alternatives WHERE enabled = 1 ORDER BY createdAt DESC") fun alternatives(): Flow<List<AlternativeEntity>>
    @Query("SELECT * FROM alternatives WHERE completedAt IS NOT NULL ORDER BY completedAt DESC") fun completed(): Flow<List<AlternativeEntity>>
    @Query("SELECT * FROM supporters WHERE enabled = 1 ORDER BY createdAt") fun supporters(): Flow<List<SupporterEntity>>
    @Query("SELECT * FROM support_history ORDER BY createdAt DESC") fun history(): Flow<List<SupportHistoryEntity>>
    @Query("SELECT * FROM reset_media ORDER BY isFavourite DESC, sortOrder, createdAt DESC") fun resetMedia(): Flow<List<ResetMediaEntity>>
    @Query("SELECT * FROM reset_collections ORDER BY name") fun collections(): Flow<List<ResetCollectionEntity>>
    @Query("SELECT * FROM blocked_apps WHERE selected = 1 ORDER BY label COLLATE NOCASE") fun selectedBlockedApps(): Flow<List<BlockedAppEntity>>
    @Query("SELECT * FROM blocked_apps WHERE selected = 1") suspend fun selectedBlockedAppsOnce(): List<BlockedAppEntity>
    @Query("SELECT * FROM commitment_sessions WHERE id = 'active' LIMIT 1") fun activeSession(): Flow<CommitmentSessionEntity?>
    @Query("SELECT * FROM commitment_sessions WHERE id = 'active' LIMIT 1") suspend fun activeSessionOnce(): CommitmentSessionEntity?
    @Query("SELECT * FROM session_reflections ORDER BY createdAt DESC") fun sessionReflections(): Flow<List<SessionReflectionEntity>>
    @Upsert suspend fun saveHabit(item: HabitEntity)
    @Query("UPDATE habits SET enabled = :enabled WHERE id = :id") suspend fun setHabitEnabled(id: String, enabled: Boolean)
    @Upsert suspend fun saveMotivation(item: MotivationEntity)
    @Upsert suspend fun saveAlternative(item: AlternativeEntity)
    @Upsert suspend fun saveSupporter(item: SupporterEntity)
    @Upsert suspend fun saveHistory(item: SupportHistoryEntity)
    @Upsert suspend fun saveMedia(item: ResetMediaEntity)
    @Upsert suspend fun saveCollection(item: ResetCollectionEntity)
    @Upsert suspend fun saveBlockedApp(item: BlockedAppEntity)
    @Upsert suspend fun saveSession(item: CommitmentSessionEntity)
    @Query("DELETE FROM commitment_sessions WHERE id = 'active'") suspend fun clearSession()
    @Insert suspend fun insertSessionReflection(item: SessionReflectionEntity)
    @Transaction
    suspend fun finishSession(reflection: String?, habitId: String?, endedAt: Long) {
        if (!reflection.isNullOrBlank()) insertSessionReflection(SessionReflectionEntity(feeling = reflection.trim(), habitId = habitId, createdAt = endedAt))
        clearSession()
    }
    @Query("UPDATE reset_media SET isFavourite = :favourite WHERE id = :id") suspend fun setFavourite(id: String, favourite: Boolean)
    @Query("UPDATE reset_media SET collectionId = :collectionId WHERE id = :id") suspend fun assignCollection(id: String, collectionId: String?)
    @Query("DELETE FROM reset_media WHERE id = :id") suspend fun deleteMedia(id: String)
    @Query("UPDATE alternatives SET completedAt = :time WHERE id = :id") suspend fun complete(id: String, time: Long)
    @Query("DELETE FROM alternatives WHERE id = :id") suspend fun deleteAlternative(id: String)
}

@Database(entities = [HabitEntity::class, MotivationEntity::class, AlternativeEntity::class, SupporterEntity::class, SupportHistoryEntity::class, ResetMediaEntity::class, ResetCollectionEntity::class, BlockedAppEntity::class, CommitmentSessionEntity::class, SessionReflectionEntity::class], version = 5, exportSchema = false)
abstract class StopDatabase : RoomDatabase() {
    abstract fun stopDao(): StopDao
    companion object {
        @Volatile private var instance: StopDatabase? = null
        fun get(context: Context): StopDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, StopDatabase::class.java, "stop.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { instance = it }
        }
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS reset_collections (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_reset_collections_name ON reset_collections(name)")
                db.execSQL("CREATE TABLE IF NOT EXISTS reset_media (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, uri TEXT NOT NULL, type TEXT NOT NULL, collectionId TEXT, isFavourite INTEGER NOT NULL, sortOrder INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reset_media_type ON reset_media(type)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reset_media_collectionId ON reset_media(collectionId)")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS blocked_apps (packageName TEXT NOT NULL PRIMARY KEY, label TEXT NOT NULL, selected INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS commitment_sessions (id TEXT NOT NULL PRIMARY KEY, startedAtMillis INTEGER NOT NULL, expiresAtMillis INTEGER NOT NULL, startedElapsedMillis INTEGER NOT NULL, durationMillis INTEGER NOT NULL, bootCount INTEGER NOT NULL)")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS session_reflections (id TEXT NOT NULL PRIMARY KEY, feeling TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_session_reflections_createdAt ON session_reflections(createdAt)")
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE session_reflections ADD COLUMN habitId TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_session_reflections_habitId ON session_reflections(habitId)")
            }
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
    val resetMedia = dao.resetMedia()
    val collections = dao.collections()
    val selectedBlockedApps = dao.selectedBlockedApps()
    val activeSession = dao.activeSession()
    val sessionReflections = dao.sessionReflections()
    suspend fun addHabit(name: String, kind: String) = dao.saveHabit(HabitEntity(name = name.trim(), kind = kind))
    suspend fun updateHabit(item: HabitEntity, name: String, kind: String) = dao.saveHabit(item.copy(name = name.trim(), kind = kind))
    suspend fun setHabitEnabled(id: String, enabled: Boolean) = dao.setHabitEnabled(id, enabled)
    suspend fun addWhy(text: String, stage: String, habitId: String?) = dao.saveMotivation(MotivationEntity(text = text.trim(), stage = stage, habitId = habitId))
    suspend fun addActivity(title: String, category: String, minutes: Int?) = dao.saveAlternative(AlternativeEntity(title = title.trim(), category = category, minutes = minutes))
    suspend fun addSupporter(name: String, phone: String, message: String) = dao.saveSupporter(SupporterEntity(name = name.trim(), phone = phone.trim(), message = message.trim()))
    suspend fun complete(id: String) = dao.complete(id, System.currentTimeMillis())
    suspend fun deleteActivity(id: String) = dao.deleteAlternative(id)
    suspend fun recordSupport(name: String, channel: String) = dao.saveHistory(SupportHistoryEntity(supporterName = name, channel = channel))
    suspend fun addMedia(title: String, uri: String, type: String) = dao.saveMedia(ResetMediaEntity(title = title, uri = uri, type = type))
    suspend fun addCollection(name: String, kind: String) = dao.saveCollection(ResetCollectionEntity(name = name.trim(), kind = kind))
    suspend fun setFavourite(id: String, favourite: Boolean) = dao.setFavourite(id, favourite)
    suspend fun assignCollection(id: String, collectionId: String?) = dao.assignCollection(id, collectionId)
    suspend fun deleteMedia(id: String) = dao.deleteMedia(id)
    suspend fun saveSessionReflection(feeling: String, habitId: String?) = dao.insertSessionReflection(SessionReflectionEntity(feeling = feeling.trim(), habitId = habitId))
    suspend fun saveBlockedApp(item: BlockedAppEntity) = dao.saveBlockedApp(item)
    suspend fun startSession(item: CommitmentSessionEntity) = dao.saveSession(item)
    suspend fun endSession(reflection: String? = null, habitId: String? = null) = dao.finishSession(reflection, habitId, System.currentTimeMillis())
}
