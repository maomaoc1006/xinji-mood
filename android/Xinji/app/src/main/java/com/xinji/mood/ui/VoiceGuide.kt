package com.xinji.mood.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * 基于系统文字转语音（TTS）的本地语音引导，不联网、不申请网络权限。
 * 若手机没有可用的语音引擎或中文语音包，会记录 error 并在界面提示，文字引导仍可继续。
 */
class VoiceGuide(context: Context) {
    var ready by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var tts: TextToSpeech? = null
    private var released = false

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (released) return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    val t = tts
                    val res = t?.setLanguage(Locale.SIMPLIFIED_CHINESE)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        val res2 = t?.setLanguage(Locale.getDefault())
                        if (res2 == TextToSpeech.LANG_MISSING_DATA || res2 == TextToSpeech.LANG_NOT_SUPPORTED) {
                            error = "本机没有可用的语音引擎，已改为文字计时引导。可在系统设置中搜索「文字转语音」启用或安装后再试。"
                        } else {
                            error = "本机缺少中文语音包，已尝试用系统默认语音朗读。如果听不清，可在系统设置中搜索「文字转语音」安装中文语音。"
                        }
                    }
                    t?.setSpeechRate(0.9f)
                    t?.setPitch(1.0f)
                    ready = true
                } else {
                    error = "语音引擎初始化失败，已改为文字计时引导。可在系统设置中搜索「文字转语音」启用后再试。"
                }
            }
        } catch (e: Exception) {
            error = "无法启动语音朗读（${e.message ?: "未知原因"}），已改为文字计时引导。"
        }
    }

    fun speak(text: String) {
        if (!ready) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "xinji-${System.nanoTime()}")
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun release() {
        released = true
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
