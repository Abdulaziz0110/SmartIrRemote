package com.smartir.remote.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Profiles that a saved remote still needs; they survive every clean-up of the database. */
private const val NOT_USED_BY_REMOTES =
    "id NOT IN (SELECT profileId FROM remotes) AND NOT EXISTS " +
        "(SELECT 1 FROM remotes WHERE instr(remotes.overrides, '\"' || profiles.id || '\"') > 0)"

private const val IN_CATEGORY = "(',' || categories || ',') LIKE ('%,' || :category || ',%')"

@Dao
interface ProfileDao {
    @Query(
        "SELECT id, brand, model, categories, protocol FROM profiles WHERE (brand || ' ' || model) LIKE '%' || :a || '%' " +
            "AND (brand || ' ' || model) LIKE '%' || :b || '%' AND (brand || ' ' || model) LIKE '%' || :c || '%' " +
            "ORDER BY brand COLLATE NOCASE, model COLLATE NOCASE LIMIT 300",
    )
    suspend fun search(a: String, b: String, c: String): List<ProfileHit>

    @Query("SELECT categories, COUNT(*) AS n FROM profiles GROUP BY categories")
    fun observeCategories(): Flow<List<CategoriesCount>>

    @Query("SELECT COUNT(*) FROM profiles") fun observeCount(): Flow<Int>
    @Query("SELECT COUNT(DISTINCT brand COLLATE NOCASE) FROM profiles") fun observeBrandCount(): Flow<Int>

    @Query("SELECT brand, COUNT(*) AS n FROM profiles WHERE $IN_CATEGORY GROUP BY brand COLLATE NOCASE ORDER BY brand COLLATE NOCASE")
    suspend fun brands(category: String): List<BrandCount>

    @Query(
        "SELECT id, brand, model, categories, protocol FROM profiles WHERE brand = :brand COLLATE NOCASE AND $IN_CATEGORY " +
            "ORDER BY model COLLATE NOCASE, id",
    )
    suspend fun models(category: String, brand: String): List<ProfileHit>

    @Query("SELECT * FROM profiles WHERE id = :id") suspend fun getById(id: String): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE $IN_CATEGORY AND id > :after ORDER BY id LIMIT :limit")
    suspend fun pageOfCategory(category: String, after: String, limit: Int): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id > :after ORDER BY id LIMIT :limit")
    suspend fun page(after: String, limit: Int): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE isUser = 1") suspend fun getUser(): List<ProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<ProfileEntity>)

    @Query("DELETE FROM profiles WHERE isUser = 0 AND source = :source AND $NOT_USED_BY_REMOTES")
    suspend fun deleteUnused(source: String)
}

@Dao
interface RemoteDao {
    @Query("SELECT * FROM remotes ORDER BY favorite DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<RemoteEntity>>

    @Query("SELECT * FROM remotes WHERE id = :id") fun observe(id: Long): Flow<RemoteEntity?>
    @Query("SELECT * FROM remotes WHERE id = :id") suspend fun get(id: Long): RemoteEntity?
    @Query("SELECT * FROM remotes") suspend fun getAll(): List<RemoteEntity>
    @Insert suspend fun insert(r: RemoteEntity): Long
    @Update suspend fun update(r: RemoteEntity)
    @Query("DELETE FROM remotes WHERE id = :id") suspend fun delete(id: Long)
    @Query("UPDATE remotes SET lastUsed = :t WHERE id = :id") suspend fun touch(id: Long, t: Long)
    @Query("UPDATE remotes SET favorite = :value WHERE id = :id") suspend fun setFavorite(id: Long, value: Boolean)
    @Query("UPDATE remotes SET name = :name WHERE id = :id") suspend fun rename(id: Long, name: String)
    @Query("UPDATE remotes SET hidden = :hidden WHERE id = :id") suspend fun setHidden(id: Long, hidden: String)
    @Query("UPDATE remotes SET overrides = :overrides WHERE id = :id") suspend fun setOverrides(id: Long, overrides: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM scan_history ORDER BY createdAt DESC LIMIT 100")
    fun observe(): Flow<List<ScanHistoryEntity>>
    @Insert suspend fun insert(h: ScanHistoryEntity)
    @Query("DELETE FROM scan_history") suspend fun clear()
}

@Dao
interface MacroDao {
    @Query("SELECT * FROM macros WHERE remoteId = :rid ORDER BY name COLLATE NOCASE")
    fun observe(rid: Long): Flow<List<MacroEntity>>
    @Query("SELECT * FROM macros WHERE remoteId = :rid") suspend fun get(rid: Long): List<MacroEntity>
    @Query("SELECT * FROM macros") suspend fun getAll(): List<MacroEntity>
    @Insert suspend fun insert(m: MacroEntity): Long
    @Query("DELETE FROM macros WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM macros WHERE remoteId = :rid") suspend fun deleteForRemote(rid: Long)
}

@Dao
interface TimerDao {
    @Query("SELECT * FROM timers WHERE remoteId = :rid ORDER BY fireAt") fun observe(rid: Long): Flow<List<TimerEntity>>
    @Query("SELECT * FROM timers WHERE remoteId = :rid") suspend fun getForRemote(rid: Long): List<TimerEntity>
    @Query("SELECT * FROM timers") suspend fun getAll(): List<TimerEntity>
    @Query("SELECT * FROM timers WHERE id = :id") suspend fun get(id: Long): TimerEntity?
    @Insert suspend fun insert(t: TimerEntity): Long
    @Query("DELETE FROM timers WHERE id = :id") suspend fun delete(id: Long): Int
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `macros` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `remoteId` INTEGER NOT NULL, `name` TEXT NOT NULL, `steps` TEXT NOT NULL, `delayMs` INTEGER NOT NULL)")
    }
}

/**
 * Adds timers and removes downloaded profiles, because versions before 1.3 stored many of them with a
 * wrong address. The corrected database comes with the app. Saved remotes and their profiles stay.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `timers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `remoteId` INTEGER NOT NULL, `command` TEXT NOT NULL, `fireAt` INTEGER NOT NULL)")
        db.execSQL("DELETE FROM profiles WHERE isUser = 0 AND $NOT_USED_BY_REMOTES")
    }
}

@Database(
    entities = [ProfileEntity::class, RemoteEntity::class, ScanHistoryEntity::class, MacroEntity::class, TimerEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profiles(): ProfileDao
    abstract fun remotes(): RemoteDao
    abstract fun history(): HistoryDao
    abstract fun macros(): MacroDao
    abstract fun timers(): TimerDao
}
