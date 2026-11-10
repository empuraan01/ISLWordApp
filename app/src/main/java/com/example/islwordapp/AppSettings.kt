package com.example.islwordapp

import android.content.Context
import com.example.islwordapp.camera.CaptureMode

/** Small user preferences that persist across launches. */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var captureMode: CaptureMode
        get() = runCatching { CaptureMode.valueOf(prefs.getString(KEY_CAPTURE_MODE, null)!!) }
            .getOrDefault(CaptureMode.AUTO)
        set(value) = prefs.edit().putString(KEY_CAPTURE_MODE, value.name).apply()

    var warmUpEnabled: Boolean
        get() = prefs.getBoolean(KEY_WARM_UP, false)
        set(value) = prefs.edit().putBoolean(KEY_WARM_UP, value).apply()

    var lastGameLevel: Int
        get() = prefs.getInt(KEY_LEVEL, -1)
        set(value) = prefs.edit().putInt(KEY_LEVEL, value).apply()

    private companion object {
        const val KEY_CAPTURE_MODE = "capture_mode"
        const val KEY_WARM_UP = "warm_up"
        const val KEY_LEVEL = "last_game_level"
    }
}
