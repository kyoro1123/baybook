package app.baybook.ui.settings

import android.app.UiModeManager
import android.content.Context
import androidx.annotation.StringRes
import app.baybook.R

/**
 * Light, dark, or as the phone is, which is the default Android recommends. The system
 * applies the choice and remembers it, so the window is right from its first frame; it
 * cannot be asked what the choice was, so [app.baybook.data.repository.SettingsStore]
 * keeps [mode] for the settings page to show.
 */
enum class Appearance(val mode: Int, @param:StringRes val label: Int) {
    SYSTEM(UiModeManager.MODE_NIGHT_AUTO, R.string.appearance_system),
    LIGHT(UiModeManager.MODE_NIGHT_NO, R.string.appearance_light),
    DARK(UiModeManager.MODE_NIGHT_YES, R.string.appearance_dark),
    ;

    fun apply(context: Context) {
        context.getSystemService(UiModeManager::class.java).setApplicationNightMode(mode)
    }

    companion object {
        fun of(mode: Int?): Appearance = entries.find { it.mode == mode } ?: SYSTEM
    }
}
