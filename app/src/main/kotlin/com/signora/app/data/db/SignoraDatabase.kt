package com.signora.app.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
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
@Entity(tableName = "lesson_runs", indices = [Index("lessonId"), Index("finishedAtMs")])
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

/** Ошибки по жесту: для «слабых жестов» и будущего интервального повторения. */
data class SignStat(val signId: String, val wrong: Int, val total: Int)

@Dao
interface ProgressDao {
    @Insert suspend fun insertAttempt(attempt: AttemptEntity)
    @Insert suspend fun insertRun(run: LessonRunEntity)

    @Query("SELECT * FROM lesson_runs ORDER BY finishedAtMs DESC")
    fun runs(): Flow<List<LessonRunEntity>>

    @Query(
        """SELECT signId, SUM(CASE WHEN correct THEN 0 ELSE 1 END) AS wrong, COUNT(*) AS total
           FROM attempts WHERE language = :language AND signId IS NOT NULL
           GROUP BY signId HAVING wrong > 0 ORDER BY wrong DESC, total ASC LIMIT :limit""",
    )
    fun weakSigns(language: String, limit: Int): Flow<List<SignStat>>
}

@Database(entities = [AttemptEntity::class, LessonRunEntity::class], version = 1, exportSchema = false)
abstract class SignoraDatabase : RoomDatabase() {
    abstract fun progressDao(): ProgressDao

    companion object {
        fun create(context: Context): SignoraDatabase =
            Room.databaseBuilder(context.applicationContext, SignoraDatabase::class.java, "signora.db").build()

        fun inMemory(context: Context): SignoraDatabase =
            Room.inMemoryDatabaseBuilder(context.applicationContext, SignoraDatabase::class.java).build()
    }
}
