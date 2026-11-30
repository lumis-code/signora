package com.signora.app.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Попытка ответа (см. domain/progress/Attempt). */
@Entity(tableName = "attempts", indices = [Index("language", "signId"), Index("timestampMs")])
data class AttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val language: String,
    val lessonId: String,
    val exerciseType: String,
    val signId: String?,
    val correct: Boolean,
    val score: Float?,
    val attemptNumber: Int,
)

/** Законченное прохождение урока (см. domain/progress/LessonRun). */
@Entity(
    tableName = "lesson_runs",
    // Уникальность (урок, начало) не даёт записать одно прохождение дважды (двойное XP).
    indices = [Index("lessonId"), Index("finishedAtMs"), Index(value = ["lessonId", "startedAtMs"], unique = true)],
)
data class LessonRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lessonId: String,
    val language: String,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val xp: Int,
    val correctFirstTry: Int,
    val graded: Int,
)

/** Покупка в магазине. [purchaseId] создаётся до покупки: повторная отправка не спишет XP дважды. */
@Entity(tableName = "xp_spends")
data class XpSpendEntity(
    @PrimaryKey val purchaseId: String,
    val itemId: String,
    val cost: Int,
    val atMs: Long,
    /** Календарный день покупки в поясе телефона (yyyy-MM-dd): для правил заморозки. */
    val day: String,
)

/** Купленный косметический предмет (инвентарь). */
@Entity(tableName = "inventory")
data class InventoryEntity(@PrimaryKey val itemId: String, val purchaseId: String, val acquiredAtMs: Long)

/** Надетый предмет: один на слот. */
@Entity(tableName = "equipped")
data class EquippedEntity(@PrimaryKey val slot: String, val itemId: String)

/** День, закрытый заморозкой. Ключ — день: одну дату нельзя заморозить дважды. */
@Entity(tableName = "freeze_uses")
data class FreezeUseEntity(@PrimaryKey val day: String, val usedAtMs: Long, val noticed: Boolean = false)

/**
 * Полученное достижение. Ключ — стабильный id из AchievementCatalog: одно достижение
 * нельзя получить (и наградить) дважды. [xpReward] — сколько XP начислено при получении.
 */
@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val id: String,
    val unlockedAtMs: Long,
    val xpReward: Int,
    /** Ученику уже показали уведомление о получении. */
    val noticed: Boolean = false,
)

/** Ошибки по жесту: для «слабых жестов» и будущего интервального повторения. */
data class SignStat(val signId: String, val wrong: Int, val total: Int)

@Dao
interface ProgressDao {
    @Insert suspend fun insertAttempt(attempt: AttemptEntity)
    /** Повтор того же прохождения игнорируется (см. уникальный индекс). */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertRun(run: LessonRunEntity): Long

    @Query("SELECT * FROM lesson_runs ORDER BY finishedAtMs DESC")
    fun runs(): Flow<List<LessonRunEntity>>

    @Query("SELECT * FROM lesson_runs")
    suspend fun runsNow(): List<LessonRunEntity>

    /**
     * Жесты, которые ученик тренировал перед камерой без ИИ-проверки.
     * Новые записи — тип [selfType]; старые версии писали «practice» без оценки (ИИ тогда не было).
     */
    @Query(
        """SELECT DISTINCT signId FROM attempts WHERE language = :language AND signId IS NOT NULL AND correct
           AND (exerciseType = :selfType OR (exerciseType = 'practice' AND score IS NULL))""",
    )
    fun practisedSigns(language: String, selfType: String): Flow<List<String>>

    /** Жесты, которые засчитал распознаватель: попытка «practice» с оценкой модели. */
    @Query("SELECT DISTINCT signId FROM attempts WHERE language = :language AND signId IS NOT NULL AND correct AND exerciseType = 'practice' AND score IS NOT NULL")
    fun aiVerifiedSigns(language: String): Flow<List<String>>

    @Query("SELECT DISTINCT signId FROM attempts WHERE language = :language AND signId IS NOT NULL AND correct AND exerciseType = 'practice' AND score IS NOT NULL")
    suspend fun aiVerifiedSignsNow(language: String): List<String>

    @Query(
        """SELECT signId, SUM(CASE WHEN correct THEN 0 ELSE 1 END) AS wrong, COUNT(*) AS total
           FROM attempts WHERE language = :language AND signId IS NOT NULL
           GROUP BY signId HAVING wrong > 0 ORDER BY wrong DESC, total ASC LIMIT :limit""",
    )
    fun weakSigns(language: String, limit: Int): Flow<List<SignStat>>
}

@Dao
interface EconomyDao {
    /** Заработано всего: XP за уроки + награды за достижения. Траты сюда не входят. */
    @Query("SELECT (SELECT COALESCE(SUM(xp), 0) FROM lesson_runs) + (SELECT COALESCE(SUM(xpReward), 0) FROM achievements)")
    fun earnedXp(): Flow<Int>
    @Query("SELECT (SELECT COALESCE(SUM(xp), 0) FROM lesson_runs) + (SELECT COALESCE(SUM(xpReward), 0) FROM achievements)")
    suspend fun earnedXpNow(): Int
    @Query("SELECT COALESCE(SUM(cost), 0) FROM xp_spends") fun spentXp(): Flow<Int>
    @Query("SELECT COALESCE(SUM(cost), 0) FROM xp_spends") suspend fun spentXpNow(): Int
    @Query("SELECT COUNT(*) FROM xp_spends WHERE itemId = :itemId") fun countBought(itemId: String): Flow<Int>
    @Query("SELECT day FROM xp_spends WHERE itemId = :itemId") suspend fun purchaseDays(itemId: String): List<String>
    @Query("SELECT COUNT(*) FROM xp_spends WHERE purchaseId = :purchaseId") suspend fun purchaseExists(purchaseId: String): Int
    @Insert suspend fun insertSpend(spend: XpSpendEntity)

    @Query("SELECT * FROM inventory") fun inventory(): Flow<List<InventoryEntity>>
    @Query("SELECT COUNT(*) FROM inventory WHERE itemId = :itemId") suspend fun owns(itemId: String): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertInventory(item: InventoryEntity)

    @Query("SELECT * FROM equipped") fun equipped(): Flow<List<EquippedEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun equip(e: EquippedEntity)
    @Query("DELETE FROM equipped WHERE slot = :slot") suspend fun unequip(slot: String)

    @Query("SELECT * FROM freeze_uses ORDER BY day") fun freezeUses(): Flow<List<FreezeUseEntity>>
    @Query("SELECT * FROM freeze_uses") suspend fun freezeUsesNow(): List<FreezeUseEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertFreezeUse(use: FreezeUseEntity)
    @Query("UPDATE freeze_uses SET noticed = 1") suspend fun markFreezesNoticed()

    @Query("SELECT finishedAtMs FROM lesson_runs") suspend fun runFinishTimes(): List<Long>
}

@Dao
interface AchievementDao {
    @Query("SELECT * FROM achievements") fun all(): Flow<List<AchievementEntity>>
    @Query("SELECT * FROM achievements") suspend fun allNow(): List<AchievementEntity>
    /** Повторная вставка того же id игнорируется: награда только один раз. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(a: AchievementEntity): Long
    @Query("SELECT * FROM achievements WHERE noticed = 0 ORDER BY unlockedAtMs, id") fun unnoticed(): Flow<List<AchievementEntity>>
    @Query("UPDATE achievements SET noticed = 1 WHERE id IN (:ids)") suspend fun markNoticed(ids: List<String>)
    @Query("SELECT * FROM lesson_runs") suspend fun runsNow(): List<LessonRunEntity>
    @Query("SELECT * FROM lesson_runs") fun runs(): Flow<List<LessonRunEntity>>
    @Query("SELECT * FROM freeze_uses") fun freezeUses(): Flow<List<FreezeUseEntity>>
    @Query("SELECT * FROM freeze_uses") suspend fun freezeUsesNow(): List<FreezeUseEntity>
}

@Database(
    entities = [
        AttemptEntity::class, LessonRunEntity::class,
        XpSpendEntity::class, InventoryEntity::class, EquippedEntity::class, FreezeUseEntity::class,
        AchievementEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class SignoraDatabase : RoomDatabase() {
    abstract fun progressDao(): ProgressDao
    abstract fun economyDao(): EconomyDao
    abstract fun achievementDao(): AchievementDao

    companion object {
        fun create(context: Context, name: String = "signora.db"): SignoraDatabase =
            Room.databaseBuilder(context.applicationContext, SignoraDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()

        /**
         * v1 → v2: магазин и заморозки. Прогресс не трогаем, только убираем точные дубли
         * прохождений (одно и то же прохождение, записанное дважды из-за двойного нажатия).
         */
        /** v2 → v3: достижения. Только новая таблица, существующие данные не меняются. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS achievements (id TEXT NOT NULL, unlockedAtMs INTEGER NOT NULL, xpReward INTEGER NOT NULL, noticed INTEGER NOT NULL, PRIMARY KEY(id))")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "DELETE FROM lesson_runs WHERE id NOT IN (SELECT MIN(id) FROM lesson_runs GROUP BY lessonId, startedAtMs)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_lesson_runs_lessonId_startedAtMs ON lesson_runs (lessonId, startedAtMs)")
                db.execSQL("CREATE TABLE IF NOT EXISTS xp_spends (purchaseId TEXT NOT NULL, itemId TEXT NOT NULL, cost INTEGER NOT NULL, atMs INTEGER NOT NULL, day TEXT NOT NULL, PRIMARY KEY(purchaseId))")
                db.execSQL("CREATE TABLE IF NOT EXISTS inventory (itemId TEXT NOT NULL, purchaseId TEXT NOT NULL, acquiredAtMs INTEGER NOT NULL, PRIMARY KEY(itemId))")
                db.execSQL("CREATE TABLE IF NOT EXISTS equipped (slot TEXT NOT NULL, itemId TEXT NOT NULL, PRIMARY KEY(slot))")
                db.execSQL("CREATE TABLE IF NOT EXISTS freeze_uses (day TEXT NOT NULL, usedAtMs INTEGER NOT NULL, noticed INTEGER NOT NULL, PRIMARY KEY(day))")
            }
        }

        fun inMemory(context: Context): SignoraDatabase =
            Room.inMemoryDatabaseBuilder(context.applicationContext, SignoraDatabase::class.java).build()
    }
}
