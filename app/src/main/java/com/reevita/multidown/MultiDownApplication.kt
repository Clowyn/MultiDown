package com.reevita.multidown

import android.app.Application
import com.reevita.multidown.data.YtDlpEngine

class MultiDownApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        YtDlpEngine.startInitialization(applicationContext)
    }
}
