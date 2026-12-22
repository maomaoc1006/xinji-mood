package com.xinji.mood.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DataTransfer {
    fun suggestedName(now: Long = System.currentTimeMillis()): String =
        "xinji-data-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".xinji"

    private fun validate(file: File) {
        val head = ByteArray(16)
        val n = FileInputStream(file).use { it.read(head) }
        val header = String(head, 0, maxOf(n, 0), Charsets.US_ASCII)
        if (n < 16 || !header.startsWith("SQLite format 3")) {
            throw IllegalArgumentException("这不是本应用导出的数据文件（文件格式不符）")
        }
        val db = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        } catch (e: Exception) {
            throw IllegalArgumentException("无法打开该文件（可能已损坏）")
        }
        db.use { d ->
            val tables = mutableSetOf<String>()
            d.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                while (c.moveToNext()) tables += c.getString(0)
            }
            val missing = AppDatabase.requireTables().filter { it !in tables }
            if (missing.isNotEmpty()) {
                throw IllegalArgumentException("文件缺少数据表：${missing.take(3).joinToString("、")}，无法作为整库导入")
            }
            if ("room_master_table" !in tables) {
                throw IllegalArgumentException("这不是本应用导出的数据文件（缺少应用标识）")
            }
            val ver = d.version
            if (ver < 1) throw IllegalArgumentException("文件结构版本无效")
            if (ver > AppDatabase.DB_VERSION) {
                throw IllegalArgumentException("该文件来自更高版本的应用（数据版本 $ver，当前 ${AppDatabase.DB_VERSION}），请先升级应用后再导入")
            }
        }
    }

    private fun counts(file: File): String {
        val d = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        d.use {
            fun c(t: String): Int = it.rawQuery("SELECT COUNT(*) FROM $t", null).use { cur ->
                if (cur.moveToFirst()) cur.getInt(0) else 0
            }
            return "情绪 ${c("mood_entry")} 条 · 惊恐 ${c("panic_episode")} 次 · 担心事件 ${c("fear_event")} 件 · 测评 ${c("assessment")} 次 · 报告 ${c("report")} 份 · 服药记录 ${c("med_log")} 条；文件时间 ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(file.lastModified()))}"
        }
    }

    /** Export the whole database file. Returns timestamp of export. */
    suspend fun export(context: Context, uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val db = AppDatabase.get(context)
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            val src = context.getDatabasePath(AppDatabase.DB_NAME)
            if (!src.exists()) throw IllegalStateException("本机数据库尚未创建，请先记录一条数据")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(src).use { it.copyTo(out) }
                out.flush()
            } ?: throw IllegalStateException("无法写入所选位置")
            val now = System.currentTimeMillis()
            Repo(context).putSetting("last_export_at", now.toString())
            now
        }
    }

    /** Validate and preview a chosen file without touching local data. */
    suspend fun inspect(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val f = File(context.cacheDir, "inspect-incoming.db")
        try {
            f.delete()
            context.contentResolver.openInputStream(uri)?.use { input ->
                f.outputStream().use { input.copyTo(it) }
            } ?: throw IllegalStateException("无法读取所选文件")
            validate(f)
            Result.success(counts(f))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            f.delete()
        }
    }

    /** Import the chosen file, replacing local data. On failure local data is kept or rolled back. */
    suspend fun import(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "import").apply { mkdirs() }
        val incoming = File(dir, "incoming.db")
        val rollback = File(dir, "rollback.db")
        val cur = context.getDatabasePath(AppDatabase.DB_NAME)
        var replaced = false
        try {
            incoming.delete()
            context.contentResolver.openInputStream(uri)?.use { input ->
                incoming.outputStream().use { input.copyTo(it) }
            } ?: throw IllegalStateException("无法读取所选文件")
            validate(incoming)

            AppDatabase.closeForReplace()
            rollback.delete()
            if (cur.exists()) cur.copyTo(rollback, overwrite = true)
            listOf(cur, File(cur.path + "-wal"), File(cur.path + "-shm")).forEach { it.delete() }
            incoming.copyTo(cur, overwrite = true)
            replaced = true

            val db = AppDatabase.get(context)
            db.openHelper.writableDatabase
            val count = db.dao().moods().size
            replaced = false
            rollback.delete()
            Result.success<String>("导入完成：已恢复 $count 条情绪记录。")
        } catch (e: Exception) {
            val reason = e.message?.takeIf { it.contains("文件") || it.contains("版本") || it.contains("无法") }
            if (replaced) {
                try {
                    AppDatabase.closeForReplace()
                    listOf(cur, File(cur.path + "-wal"), File(cur.path + "-shm")).forEach { it.delete() }
                    if (rollback.exists()) rollback.copyTo(cur, overwrite = true)
                    AppDatabase.get(context).openHelper.writableDatabase
                    Result.failure<String>(IllegalStateException(reason ?: "导入失败：数据库校验未通过，已回滚到导入前的数据"))
                } catch (e2: Exception) {
                    Result.failure<String>(IllegalStateException("导入失败且自动回滚未完成，请尝试重新打开应用"))
                }
            } else {
                Result.failure<String>(IllegalStateException(reason ?: e.message ?: "导入失败，本机数据未改变"))
            }
        } finally {
            incoming.delete()
        }
    }
}
