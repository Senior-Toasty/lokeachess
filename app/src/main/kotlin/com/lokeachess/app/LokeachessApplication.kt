package com.lokeachess.app

import android.app.Application

class LokeachessApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        appContainer = AppContainer(applicationContext = this)
    }
}
