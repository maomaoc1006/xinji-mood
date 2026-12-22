package com.xinji.mood.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "profile")
data class ProfileEntity(@PrimaryKey val id: Int = 1, val nickname: String = "")

@Entity(tableName = "settings")
data class SettingEntity(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "mood_entry")
data class MoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val occurredAt: Long,
    val emotion: String,
    val intensity: Int,
    val energy: Int? = null,
    val sleepHours: Float? = null,
    val sleepQuality: Int? = null,
    val body: String = "",
    val contexts: String = "",
    val note: String = "",
    val isBackfill: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "panic_episode")
data class PanicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    val isMinimal: Boolean = false,
    val peakIntensity: Int? = null,
    val symptoms: String = "",
    val situation: String? = null,
    val trigger: String? = null,
    val thought: String? = null,
    val copingUsed: Boolean? = null,
    val copingEffect: Int? = null,
    val tookMed: Boolean? = null,
    val recoveryMinutes: Int? = null,
)

@Entity(tableName = "fear_event")
data class FearEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val occurredAt: Long,
    val description: String,
    val worryLevel: Int,
    val fearedOutcome: String = "",
    val outcomeProbability: Int? = null,
    val catastrophicThought: String = "",
    val safetyBehavior: String = "",
    val avoided: Boolean = false,
)

@Entity(tableName = "assessment")
data class AssessmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scale: String,
    val takenAt: Long,
    val answers: String,
    val total: Int,
    val severity: String,
    val isExtra: Boolean = false,
    val item9: Int? = null,
)

@Entity(tableName = "report")
data class ReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val windowStart: Long,
    val windowEnd: Long,
    val generatedAt: Long,
    val level: String,
    val signals: String,
    val metrics: String,
    val narrative: String,
)

@Entity(tableName = "thought_record")
data class ThoughtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val situation: String = "",
    val autoThought: String = "",
    val emotionText: String = "",
    val evidenceFor: String = "",
    val evidenceAgainst: String = "",
    val balancedThought: String = "",
    val emotionAfter: Int? = null,
    val status: String = "draft",
)

@Entity(tableName = "practice_log")
data class PracticeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contentId: String,
    val contentVersion: Int,
    val startedAt: Long,
    val endedAt: Long,
    val completed: Boolean,
    val preScore: Int,
    val postScore: Int,
)

@Entity(tableName = "drug")
data class DrugEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val specMg: String = "",
    val doctor: String = "",
    val note: String = "",
    val active: Boolean = true,
)

@Entity(tableName = "med_plan_version")
data class PlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val drugId: Long,
    val doseMg: String = "",
    /** 剂量单位：mg、g、μg、片、粒、ml、IU。 */
    val doseUnit: String = "mg",
    val freqType: String = "daily",
    val times: String = "[]",
    val mealRelation: String = "",
    val startDate: Long,
    val endDate: Long? = null,
    val changeType: String = "start",
    /** 方案录入时刻，用于「今天开始前已过去的时点不补发」；旧数据为 0（不限制）。 */
    val createdAt: Long = 0,
)

@Entity(
    tableName = "med_log",
    indices = [Index(value = ["planVersionId", "scheduledAt"], unique = true)]
)
data class MedLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planVersionId: Long,
    val scheduledAt: Long,
    val takenAt: Long? = null,
    val status: String = "pending",
    val reasonCode: String? = null,
    val note: String? = null,
    val isBackfill: Boolean = false,
)

@Entity(tableName = "visit_summary")
data class SummaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val windowStart: Long,
    val windowEnd: Long,
    val toggles: String,
    val content: String,
    val createdAt: Long,
)

@Entity(tableName = "crisis_event")
data class CrisisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val triggerType: String,
    val occurredAt: Long,
)

@Entity(tableName = "reminder")
data class ReminderEntity(
    @PrimaryKey val type: String,
    val times: String = "[\"21:00\"]",
    val enabled: Boolean = true,
    val lastFiredAt: Long? = null,
    val downgradeState: String = "",
)
