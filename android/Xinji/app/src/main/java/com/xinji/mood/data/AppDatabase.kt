package com.xinji.mood.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProfileEntity::class, SettingEntity::class, MoodEntity::class, PanicEntity::class,
        FearEntity::class, AssessmentEntity::class, ReportEntity::class, ThoughtEntity::class,
        PracticeEntity::class, DrugEntity::class, PlanEntity::class, MedLogEntity::class,
        SummaryEntity::class, CrisisEntity::class, ReminderEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): XinjiDao

    companion object {
        const val DB_NAME = "xinji.db"
        const val DB_VERSION = 3
        const val SQLITE_HEADER = "SQLite format 3\u0000"

        /** v2：方案记录录入时刻 createdAt，并清理被同日新方案取代的“零时长方案”的服药记录。 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE med_plan_version ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("DELETE FROM med_log WHERE planVersionId IN (SELECT id FROM med_plan_version WHERE endDate IS NOT NULL AND endDate < startDate)")
            }
        }

        /** v3：方案记录剂量单位 doseUnit；旧方案默认 mg。 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE med_plan_version ADD COLUMN doseUnit TEXT NOT NULL DEFAULT 'mg'")
            }
        }

        @Volatile
        private var inst: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            inst ?: synchronized(this) {
                inst ?: Room.databaseBuilder(
                    context.applicationContext, AppDatabase::class.java, DB_NAME
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { inst = it }
            }

        fun requireTables(): List<String> = listOf(
            "profile", "settings", "mood_entry", "panic_episode", "fear_event", "assessment",
            "report", "thought_record", "practice_log", "drug", "med_plan_version", "med_log",
            "visit_summary", "crisis_event", "reminder",
        )

        fun closeForReplace() {
            try { inst?.close() } catch (_: Exception) {}
            inst = null
        }
    }
}
