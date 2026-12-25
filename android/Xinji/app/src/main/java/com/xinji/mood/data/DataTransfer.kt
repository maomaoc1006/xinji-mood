package com.xinji.mood.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.withTransaction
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
        if (n < 16 || header != AppDatabase.SQLITE_HEADER) {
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

    /** 在写事务内、首次修改之前调用，避免边复制边写入。 */
    internal fun snapshot(context: Context, target: File) {
        try {
            context.getDatabasePath(AppDatabase.DB_NAME).copyTo(target, overwrite = true)
            validate(target)
        } catch (e: Exception) {
            target.delete()
            throw IllegalStateException("备份失败，本机数据未改变，请检查可用空间", e)
        }
    }

    suspend fun export(context: Context, uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val db = AppDatabase.get(context)
            val temp = File.createTempFile("export-", ".db", context.cacheDir)
            try {
                db.withTransaction { snapshot(context, temp) }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    temp.inputStream().use { it.copyTo(out) }
                } ?: error("无法写入所选位置")
            } finally {
                temp.delete()
            }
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

    /** 先在临时库完成迁移。只替换业务表，原库连接和订阅保持有效。 */
    suspend fun import(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File.createTempFile("incoming-", ".db", context.cacheDir)
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { input.copyTo(it) }
                } ?: error("无法读取所选文件")
                validate(file)
                val candidate = AppDatabase.open(context, file.absolutePath)
                try {
                    check(candidate.openHelper.writableDatabase.isDatabaseIntegrityOk) { "文件已损坏" }
                } finally {
                    candidate.close()
                }
                val db = AppDatabase.get(context)
                val sql = db.openHelper.writableDatabase
                sql.execSQL("ATTACH DATABASE ? AS incoming", arrayOf(file.absolutePath))
                try {
                    db.withTransaction {
                        for (table in AppDatabase.requireTables()) {
                            // 旧版本迁移后列顺序可能不同，按目标库列名复制。
                            val columns = sql.query("SELECT * FROM main.$table LIMIT 0").use {
                                it.columnNames.joinToString { name -> "`$name`" }
                            }
                            sql.execSQL("DELETE FROM main.$table")
                            sql.execSQL("INSERT INTO main.$table ($columns) SELECT $columns FROM incoming.$table")
                        }
                        val count = sql.query("SELECT COUNT(*) FROM main.mood_entry").use {
                            it.moveToFirst()
                            it.getLong(0)
                        }
                        "导入完成：已恢复 $count 条情绪记录。"
                    }
                } finally {
                    sql.execSQL("DETACH DATABASE incoming")
                }
            } finally {
                SQLiteDatabase.deleteDatabase(file)
            }
        }
    }
}
