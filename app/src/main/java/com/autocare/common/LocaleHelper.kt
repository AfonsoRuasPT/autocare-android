package com.autocare.common

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object LocaleHelper {

    const val PREFS_NAME = "autocare_settings"
    const val PREFS_KEY  = "app_language"
    const val LANG_PT    = "pt"
    const val LANG_EN    = "en"

    /** Returns the user-chosen language code (default: "pt") */
    fun getLanguage(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREFS_KEY, LANG_PT) ?: LANG_PT

    /** Saves the language preference */
    fun setLanguage(context: Context, lang: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREFS_KEY, lang).apply()
    }

    /**
     * Wraps [context] with the correct locale.
     * Call this inside every Activity's attachBaseContext().
     */
    fun applyLocale(context: Context): Context {
        val lang   = getLanguage(context)
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }
}
