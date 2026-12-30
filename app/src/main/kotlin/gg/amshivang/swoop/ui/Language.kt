// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList

object Language {
    private const val ENGLISH_TAG = "en"
    private val ENGLISH_LOCALES = LocaleList.forLanguageTags(ENGLISH_TAG)

    private fun prefs(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    /** Forces English across the app and migrates any previously stored non-English choice back to English. */
    fun wrap(context: Context): Context {
        val prefs = prefs(context)
        if (prefs.getString("choice", null) != ENGLISH_TAG) {
            prefs.edit().putString("choice", ENGLISH_TAG).apply()
        }
        if (Build.VERSION.SDK_INT >= 33) {
            val manager = context.getSystemService(LocaleManager::class.java)
            if (manager != null) {
                val locales = manager.applicationLocales
                if (locales.isEmpty || locales[0].language != ENGLISH_TAG) {
                    manager.applicationLocales = ENGLISH_LOCALES
                }
            }
        }
        val config = Configuration(context.resources.configuration).apply {
            setLocales(ENGLISH_LOCALES)
        }
        return context.createConfigurationContext(config)
    }
}
