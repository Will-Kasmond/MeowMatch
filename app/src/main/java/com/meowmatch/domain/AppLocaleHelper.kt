package com.meowmatch.domain

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

enum class AppLanguage(val tag: String, val shortCode: String) {
    ENGLISH("en", "EN"),
    MALAY("ms", "BM"),
    CHINESE("zh", "中文");

    companion object {
        fun current(): AppLanguage {
            val appLocales = AppCompatDelegate.getApplicationLocales()
            val activeTag = if (!appLocales.isEmpty) {
                appLocales[0]?.language.orEmpty()
            } else {
                Locale.getDefault().language
            }
            return when {
                activeTag.startsWith("ms") || activeTag.startsWith("id") -> MALAY
                activeTag.startsWith("zh") -> CHINESE
                else -> ENGLISH
            }
        }

        fun apply(language: AppLanguage) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(language.tag)
            )
        }
    }
}
