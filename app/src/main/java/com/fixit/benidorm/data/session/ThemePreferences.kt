package com.fixit.benidorm.data.session

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val nightModeFlag: Int) {
    SYSTEM(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    LIGHT(AppCompatDelegate.MODE_NIGHT_NO),
    DARK(AppCompatDelegate.MODE_NIGHT_YES)
}

class ThemePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(readStoredMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    fun applyStoredTheme() {
        val mode = readStoredMode()
        _themeMode.value = mode
        AppCompatDelegate.setDefaultNightMode(mode.nightModeFlag)
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit { putString(KEY_THEME_MODE, mode.name) }
        _themeMode.value = mode
        AppCompatDelegate.setDefaultNightMode(mode.nightModeFlag)
    }

    private fun readStoredMode(): AppThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
        return runCatching { AppThemeMode.valueOf(raw ?: AppThemeMode.SYSTEM.name) }
            .getOrDefault(AppThemeMode.SYSTEM)
    }

    private companion object {
        const val PREFS_NAME = "fixit_benidorm_theme_prefs"
        const val KEY_THEME_MODE = "theme_mode"
    }
}
