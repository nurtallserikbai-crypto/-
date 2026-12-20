package com.example.eyespet

import android.content.Context
import android.graphics.Color

/** Стили глаз: можно переключать в настройках. */
enum class EyeStyle(val title: String) {
    FLAT("Плоские"),
    REAL("Реалистичные"),
    DOTS("Точки")
}

/** Настройки питомца, запоминаются между запусками. */
class Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("pet", Context.MODE_PRIVATE)

    var style: EyeStyle
        get() = EyeStyle.values().firstOrNull { it.name == p.getString("style", "FLAT") } ?: EyeStyle.FLAT
        set(v) = p.edit().putString("style", v.name).apply()
    var eyeColor: Int
        get() = p.getInt("eyeColor", Color.WHITE); set(v) = p.edit().putInt("eyeColor", v).apply()
    var bgColor: Int
        get() = p.getInt("bgColor", Color.parseColor("#0A0B12")); set(v) = p.edit().putInt("bgColor", v).apply()
    var irisColor: Int
        get() = p.getInt("irisColor", Color.parseColor("#3D6BFF")); set(v) = p.edit().putInt("irisColor", v).apply()
    var showBg: Boolean
        get() = p.getBoolean("showBg", true); set(v) = p.edit().putBoolean("showBg", v).apply()
    var sizeDp: Int
        get() = p.getInt("sizeDp", 160).coerceIn(60, 360); set(v) = p.edit().putInt("sizeDp", v).apply()
    var posX: Int
        get() = p.getInt("posX", -1); set(v) = p.edit().putInt("posX", v).apply()
    var posY: Int
        get() = p.getInt("posY", -1); set(v) = p.edit().putInt("posY", v).apply()
    var shakeOn: Boolean
        get() = p.getBoolean("shakeOn", true); set(v) = p.edit().putBoolean("shakeOn", v).apply()
    var shakeSens: Int
        get() = p.getInt("shakeSens", 50).coerceIn(1, 100); set(v) = p.edit().putInt("shakeSens", v).apply()
    var tiltOn: Boolean
        get() = p.getBoolean("tiltOn", true); set(v) = p.edit().putBoolean("tiltOn", v).apply()
    var soundOn: Boolean
        get() = p.getBoolean("soundOn", false); set(v) = p.edit().putBoolean("soundOn", v).apply()
    var batteryMood: Boolean
        get() = p.getBoolean("batteryMood", true); set(v) = p.edit().putBoolean("batteryMood", v).apply()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Отношение высоты окна питомца к ширине (сверху остаётся место для вопросиков, сердечек и т.п.). */
const val PET_RATIO = 0.7f
