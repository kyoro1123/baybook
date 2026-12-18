package com.example.readio.ui.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.ChecksSdkIntAtLeast
import com.example.readio.domain.model.Language

/**
 * The language the app's own words are in. Not a book's language, which decides how
 * that book is read aloud and which way it is translated.
 *
 * The system keeps the choice (Android 13's per-app language), so there is nothing to
 * store here, the same choice appears in the phone's own app settings, and the screen
 * is redrawn in the new language by the system. Before Android 13 there is no such
 * setting and the app follows the phone's language.
 */
object AppLanguage {

    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    val switchable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /**
     * The language the screen is in. Chinese is the default resource set, so a phone
     * in a language the app does not have shows Chinese, and that is what this says.
     */
    fun current(configuration: Configuration): Language =
        Language.fromTag(configuration.locales[0].language) ?: Language.ZH

    fun set(context: Context, language: Language) {
        if (!switchable) return
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            LocaleList.forLanguageTags(language.code)
    }
}
