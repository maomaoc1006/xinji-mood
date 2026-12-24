package com.xinji.mood.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface XinjiDao {
    // profile & settings
    @Query("SELECT * FROM profile WHERE id = 1")
    fun profileFlow(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = 1")
    suspend fun profile(): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putProfile(p: ProfileEntity)

    @Query("SELECT * FROM settings")
    fun settingsFlow(): Flow<List<SettingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSetting(s: SettingEntity)

    // mood
    @Query("SELECT * FROM mood_entry ORDER BY occurredAt DESC")
    fun moodsFlow(): Flow<List<MoodEntity>>

    @Query("SELECT * FROM mood_entry ORDER BY occurredAt DESC")
    suspend fun moods(): List<MoodEntity>

    @Insert
    suspend fun insertMood(m: MoodEntity): Long

    @Update
    suspend fun updateMood(m: MoodEntity)

    @Query("DELETE FROM mood_entry WHERE id = :id")
    suspend fun deleteMood(id: Long)

    // panic
    @Query("SELECT * FROM panic_episode ORDER BY startedAt DESC")
    fun panicsFlow(): Flow<List<PanicEntity>>

    @Query("SELECT * FROM panic_episode ORDER BY startedAt DESC")
    suspend fun panics(): List<PanicEntity>

    @Insert
    suspend fun insertPanic(p: PanicEntity): Long

    @Update
    suspend fun updatePanic(p: PanicEntity)

    @Query("DELETE FROM panic_episode WHERE id = :id")
    suspend fun deletePanic(id: Long)

    @Query("SELECT * FROM panic_episode WHERE id = :id")
    suspend fun panic(id: Long): PanicEntity?

    // fear
    @Query("SELECT * FROM fear_event ORDER BY occurredAt DESC")
    fun fearsFlow(): Flow<List<FearEntity>>

    @Query("SELECT * FROM fear_event ORDER BY occurredAt DESC")
    suspend fun fears(): List<FearEntity>

    @Insert
    suspend fun insertFear(f: FearEntity): Long

    // assessment
    @Query("SELECT * FROM assessment ORDER BY takenAt DESC")
    fun assessmentsFlow(): Flow<List<AssessmentEntity>>

    @Query("SELECT * FROM assessment ORDER BY takenAt DESC")
    suspend fun assessments(): List<AssessmentEntity>

    @Query("SELECT * FROM assessment WHERE id = :id")
    suspend fun assessment(id: Long): AssessmentEntity?

    @Insert
    suspend fun insertAssessment(a: AssessmentEntity): Long

    // report
    @Query("SELECT * FROM report ORDER BY generatedAt DESC")
    fun reportsFlow(): Flow<List<ReportEntity>>

    @Query("SELECT * FROM report ORDER BY generatedAt DESC")
    suspend fun reports(): List<ReportEntity>

    @Query("SELECT * FROM report WHERE id = :id")
    suspend fun report(id: Long): ReportEntity?

    @Insert
    suspend fun insertReport(r: ReportEntity): Long

    @Update
    suspend fun updateReport(r: ReportEntity)

    @Query("DELETE FROM report WHERE id = :id")
    suspend fun deleteReport(id: Long)

    // thought & practice
    @Query("SELECT * FROM thought_record ORDER BY updatedAt DESC")
    fun thoughtsFlow(): Flow<List<ThoughtEntity>>

    @Query("SELECT * FROM thought_record WHERE id = :id")
    suspend fun thought(id: Long): ThoughtEntity?

    @Insert
    suspend fun insertThought(t: ThoughtEntity): Long

    @Update
    suspend fun updateThought(t: ThoughtEntity)

    @Query("SELECT * FROM practice_log ORDER BY startedAt DESC")
    fun practicesFlow(): Flow<List<PracticeEntity>>

    @Query("SELECT * FROM practice_log ORDER BY startedAt DESC")
    suspend fun practices(): List<PracticeEntity>

    @Insert
    suspend fun insertPractice(p: PracticeEntity)

    // meds
    @Query("SELECT * FROM drug ORDER BY id")
    fun drugsFlow(): Flow<List<DrugEntity>>

    @Query("SELECT * FROM drug ORDER BY id")
    suspend fun drugs(): List<DrugEntity>

    @Insert
    suspend fun insertDrug(d: DrugEntity): Long

    @Query("UPDATE drug SET active = :active WHERE id = :id")
    suspend fun setDrugActive(id: Long, active: Boolean)

    @Query("DELETE FROM drug WHERE id = :id")
    suspend fun deleteDrug(id: Long)

    @Query("DELETE FROM med_log WHERE planVersionId IN (SELECT id FROM med_plan_version WHERE drugId = :drugId)")
    suspend fun deleteLogsForDrug(drugId: Long)

    @Query("DELETE FROM med_plan_version WHERE drugId = :drugId")
    suspend fun deletePlansForDrug(drugId: Long)

    @Query("DELETE FROM med_log WHERE planVersionId = :planId")
    suspend fun deleteLogsByPlan(planId: Long)

    @Query("DELETE FROM med_log WHERE planVersionId = :planId AND scheduledAt >= :from")
    suspend fun deleteLogsFrom(planId: Long, from: Long)

    /** 清理「生效当天就被替换」（endDate < startDate）的零时长方案留下的服药记录。 */
    @Query("DELETE FROM med_log WHERE planVersionId IN (SELECT id FROM med_plan_version WHERE endDate IS NOT NULL AND endDate < startDate)")
    suspend fun deleteLogsOfZeroLengthPlans()

    /** 删除生效当天就被替换掉的零时长方案行（原地调整方案后不再需要保留）。 */
    @Query("DELETE FROM med_plan_version WHERE endDate IS NOT NULL AND endDate < startDate")
    suspend fun deleteZeroLengthPlans()

    @Query("SELECT * FROM med_plan_version ORDER BY startDate DESC, id DESC")
    fun plansFlow(): Flow<List<PlanEntity>>

    @Query("SELECT * FROM med_plan_version ORDER BY startDate DESC, id DESC")
    suspend fun plans(): List<PlanEntity>

    @Insert
    suspend fun insertPlan(p: PlanEntity): Long

    @Query("UPDATE med_plan_version SET endDate = :endDate WHERE id = :id")
    suspend fun closePlan(id: Long, endDate: Long)

    /** 方案当天变更时，清掉旧方案从变更日起尚未确认的待服记录（已服用/已跳过的保留）。 */
    @Query("DELETE FROM med_log WHERE planVersionId = :planId AND scheduledAt >= :from AND status = 'pending'")
    suspend fun deletePendingLogsFrom(planId: Long, from: Long)

    /** 只清理方案录入前还没确认过的多余待服记录；已服/已跳过/漏服的记录即使早于录入时刻也要保留。 */
    @Query("DELETE FROM med_log WHERE planVersionId = :planId AND scheduledAt < :ts AND status = 'pending'")
    suspend fun deletePendingLogsBefore(planId: Long, ts: Long)

    @Query("DELETE FROM med_log WHERE id = :id")
    suspend fun deleteMedLog(id: Long)

    @Query("SELECT * FROM med_log WHERE scheduledAt BETWEEN :start AND :end ORDER BY scheduledAt")
    suspend fun medLogsBetween(start: Long, end: Long): List<MedLogEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedLogs(logs: List<MedLogEntity>)

    @Update
    suspend fun updateMedLog(log: MedLogEntity)

    @Query("SELECT * FROM med_log WHERE id = :id")
    suspend fun medLog(id: Long): MedLogEntity?

    // summary & crisis
    @Insert
    suspend fun insertSummary(s: SummaryEntity): Long

    @Insert
    suspend fun insertCrisis(c: CrisisEntity)

    // reminders
    @Query("SELECT * FROM reminder")
    fun remindersFlow(): Flow<List<ReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putReminder(r: ReminderEntity)

    @Query("SELECT * FROM reminder")
    suspend fun reminders(): List<ReminderEntity>

    // 重新开始：清空录入记录（保留 drug / med_plan_version / profile / reminder）
    @Query("DELETE FROM mood_entry")
    suspend fun clearMoods()

    @Query("DELETE FROM panic_episode")
    suspend fun clearPanics()

    @Query("DELETE FROM fear_event")
    suspend fun clearFears()

    @Query("DELETE FROM assessment")
    suspend fun clearAssessments()

    @Query("DELETE FROM report")
    suspend fun clearReports()

    @Query("DELETE FROM thought_record")
    suspend fun clearThoughts()

    @Query("DELETE FROM practice_log")
    suspend fun clearPractices()

    @Query("DELETE FROM visit_summary")
    suspend fun clearSummaries()

    @Query("DELETE FROM crisis_event")
    suspend fun clearCrises()

    @Query("DELETE FROM med_log")
    suspend fun clearMedLogs()

    /** 只清理早于某时刻的服药记录（保留当天已生成的时点与确认结果）。 */
    @Query("DELETE FROM med_log WHERE scheduledAt < :before")
    suspend fun clearMedLogsBefore(before: Long)

    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun deleteSetting(key: String)

    /** 让在用的药物方案从此刻起重新生成服药记录（不补记今天更早的已过时点）。 */
    @Query("UPDATE med_plan_version SET createdAt = :ts WHERE endDate IS NULL AND changeType != 'stop'")
    suspend fun restartActivePlans(ts: Long)

    /** 清空历史记录时把所有方案（含已封存旧方案）的记录生成起点推到今天零点，避免生成报告时回填旧方案的漏服记录。 */
    @Query("UPDATE med_plan_version SET createdAt = :ts")
    suspend fun setAllPlansCreatedAt(ts: Long)
}
