package com.xinji.mood

import android.app.Application

class XinjiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Notifications.init(this)
    }

    companion object {
        lateinit var instance: XinjiApp
            private set
    }
}
