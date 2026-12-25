package com.xinji.mood.notify

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.xinji.mood.MainActivity
import com.xinji.mood.data.Repo
import com.xinji.mood.domain.fmtTime
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.Mist
import com.xinji.mood.ui.MoodTheme
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.SecondaryButton
import com.xinji.mood.ui.Slate
import com.xinji.mood.ui.THEME_KEY
import com.xinji.mood.ui.XinjiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 到点提醒时亮屏、覆盖锁屏弹出的“闹钟样式”提醒页。 */
class ReminderAlarmActivity : ComponentActivity() {
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val kind = intent.getStringExtra("kind") ?: "mood"
        val label = intent.getStringExtra("label") ?: kind
        val showName = Reminders.showMedName(this)
        val drugName = label.substringAfterLast(":")
        val title = if (kind == "med") {
            if (showName && drugName.isNotBlank() && drugName != label) "该服药啦：$drugName" else "该服药啦"
        } else "记一下此刻的心情"
        val text = if (kind == "med") "到服药时间了，点「已服用」记录，或打开应用核对。" else "花一分钟记下此刻的感受，帮你看清最近的变化。"

        val settings = Repo(applicationContext).settingsFlow
        setContent {
            val preferences by settings.collectAsState(initial = emptyList())
            XinjiTheme(MoodTheme.from(preferences.find { it.key == THEME_KEY }?.value)) {
                AlarmScreen(
                    kind = kind,
                    title = title,
                    text = text,
                    onTake = { markTaken() },
                    onOpenApp = {
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun markTaken() {
        val planId = intent.getLongExtra("planId", 0L)
        val scheduledAt = intent.getLongExtra("scheduledAt", 0L)
        lifecycleScope.launch {
            try {
                check(planId > 0 && scheduledAt > 0)
                Repo(applicationContext).confirmReminder(planId, scheduledAt)
                getSystemService(NotificationManager::class.java).cancel(planId.hashCode())
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@ReminderAlarmActivity,
                    "未能确认，请打开应用核对服药记录", Toast.LENGTH_LONG).show()
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun AlarmScreen(
    kind: String,
    title: String,
    text: String,
    onTake: () -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    Surface(Modifier.fillMaxSize(), color = Mist) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(40.dp))
            Text("闹钟提醒", fontSize = 14.sp, color = Slate, fontWeight = FontWeight.Medium)
            Text(fmtTime(now), fontSize = 64.sp, color = Ink, fontWeight = FontWeight.Light)
            Spacer(Modifier.height(16.dp))
            Text(title, fontSize = 26.sp, color = Ink, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(text, fontSize = 15.sp, color = Muted, textAlign = TextAlign.Center, lineHeight = 23.sp)
            Spacer(Modifier.height(36.dp))
            if (kind == "med") {
                PrimaryButton("已服用", onTake)
                SecondaryButton("打开应用核对", onOpenApp, Modifier.fillMaxWidth())
            } else {
                PrimaryButton("去记录", onOpenApp)
                SecondaryButton("知道了", onDismiss, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(8.dp))
            Text("来自「心迹」的本地提醒，不联网", fontSize = 13.sp, color = Muted)
        }
    }
}
