package com.contexivra.citizen

import android.content.Context

/** Where inference runs. Maps to the Firebase AI Logic hybrid inference modes. */
enum class Mode(val label: String, val description: String) {
    PREFER_ON_DEVICE("Prefer on-device", "On this phone when it supports it, the cloud model otherwise."),
    ONLY_ON_DEVICE("On-device only", "Nothing leaves this phone. Fails if the phone has no on-device model."),
    ONLY_IN_CLOUD("Cloud only", "Frames are always sent to the cloud model."),
}

data class Settings(val mode: Mode = Mode.PREFER_ON_DEVICE, val frames: Int = 3)

val FRAME_CHOICES = listOf(3, 5)

class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): Settings = Settings(
        mode = Mode.entries.firstOrNull { it.name == preferences.getString("mode", null) } ?: Mode.PREFER_ON_DEVICE,
        frames = preferences.getInt("frames", 3).takeIf { it in FRAME_CHOICES } ?: 3,
    )

    fun save(settings: Settings) {
        preferences.edit().putString("mode", settings.mode.name).putInt("frames", settings.frames).apply()
    }
}
