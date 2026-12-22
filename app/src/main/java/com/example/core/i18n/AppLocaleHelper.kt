package com.example.core.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.example.data.preferences.AppLanguage
import java.util.Locale

object AppLocaleHelper {
    private const val PREFS_NAME = "wesal_locale_sync"
    private const val KEY_LANGUAGE_TAG = "app_language_tag"

    fun readPersistedLanguageOrNull(context: Context): AppLanguage? {
        val raw = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LANGUAGE_TAG, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }.getOrNull() ?: return null
        return AppLanguage.fromRaw(raw)
    }

    fun readPersistedLanguage(context: Context): AppLanguage =
        readPersistedLanguageOrNull(context) ?: AppLanguage.ARABIC

    fun persistLanguageSync(context: Context, language: AppLanguage) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE_TAG, language.tag)
                .commit()
        }
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val lm = context.getSystemService(LocaleManager::class.java)
                lm?.applicationLocales = LocaleList.forLanguageTags(language.tag)
            }
        }
    }

    fun buildLocaleOverrideConfiguration(base: Context): Configuration? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return null
        }
        val lang = readPersistedLanguageOrNull(base) ?: return null
        val locale = Locale.forLanguageTag(lang.tag)
        Locale.setDefault(locale)
        return Configuration().apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
    }
}
