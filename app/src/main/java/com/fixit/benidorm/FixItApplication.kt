package com.fixit.benidorm

import android.app.Application
import com.fixit.benidorm.di.AppContainer

class FixItApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.themePreferences.applyStoredTheme()
    }
}
