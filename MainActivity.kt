package com.example.eyespet

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** Экран настроек: включить питомца, выбрать стиль и цвета, размер, тряску, звук, проверить эмоции. */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var preview: EyesView
    private lateinit var toggleBtn: TextView
    private lateinit var root: LinearLayout

    private val BG = Color.parseColor("#0E1220")
    private val CARD = Color.parseColor("#1A2036")
    private val TEXT = Color.WHITE
    private val SUB = Color.parseColor("#9AA4C2")
    private val ACC = Color.parseColor("#3D6BFF")

    private val EYE_COLORS = listOf("#FFFFFF", "#7CF3FF", "#6BFF8F", "#FFD23F", "#FF6BD6", "#FF5A36", "#B28CFF", "#FF3B3B").map { Color.parseColor(it) }.toIntArray()
    private val BG_COLORS = listOf("#0A0B12", "#1B1F3B", "#2B0F1E", "#0F2A1F", "#3A3A3A", "#F2F2F7").map { Color.parseColor(it) }.toIntArray()
    private val IRIS_COLORS = listOf("#3D6BFF", "#9B4DFF", "#1DB954", "#FF5A36", "#FF3D8B", "#00B8D9").map { Color.parseColor(it) }.toIntArray()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        build()
    }

    override fun onResume() {
        super.onResume()
        refreshToggle()
    }

    private fun apply() {
        preview.applyPrefs()
        if (PetService.running) startService(Intent(this, PetService::class.java).setAction(PetService.ACTION_RELOAD))
    }

    private fun build() {
        val sv = ScrollView(this).apply { setBackgroundColor(BG); isFillViewport = true }
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(32)) }
        sv.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(sv)

        root.addView(text("Глазки", 26f, TEXT, true))
        root.addView(text("Питомец-глаза поверх всех приложений", 14f, SUB, false), lp(0, 2, 0, 12))

        // предпросмотр: на нём тоже можно тапать и трясти телефон
        val box = FrameLayout(this).apply { background = rounded(CARD, 18) }
        preview = EyesView(this, true)
        box.addView(preview, FrameLayout.LayoutParams(dp(240), (dp(240) * PET_RATIO).toInt(), Gravity.CENTER))
        root.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190)))

        toggleBtn = text("", 17f, TEXT, true).apply {
            gravity = Gravity.CENTER; setPadding(dp(12), dp(14), dp(12), dp(14))
            setOnClickListener { toggle() }
        }
        root.addView(toggleBtn, lp(0, 14, 0, 4))
        root.addView(text("Двигайте пальцем, размер меняется щипком двумя пальцами. Тап радует питомца, долгое нажатие открывает эти настройки.", 12f, SUB, false))

        // ---- стиль ----
        section("Стиль")
        chips(EyeStyle.values().map { it.title }, EyeStyle.values().indexOf(prefs.style)) { i -> prefs.style = EyeStyle.values()[i]; apply(); rebuild() }
        toggleRow("Фон-таблетка", prefs.showBg) { prefs.showBg = it; apply() }
        label("Цвет глаз"); swatches(EYE_COLORS, prefs.eyeColor) { prefs.eyeColor = it; apply() }
        label("Цвет фона"); swatches(BG_COLORS, prefs.bgColor) { prefs.bgColor = it; apply() }
        if (prefs.style == EyeStyle.REAL) { label("Цвет радужки"); swatches(IRIS_COLORS, prefs.irisColor) { prefs.irisColor = it; apply() } }

        // ---- размер ----
        section("Размер")
        seek("Ширина", 60, 360, prefs.sizeDp, "dp") { prefs.sizeDp = it; apply() }

        // ---- поведение ----
        section("Поведение")
        toggleRow("Реагирует на тряску", prefs.shakeOn) { prefs.shakeOn = it; apply() }
        seek("Чувствительность к тряске", 1, 100, prefs.shakeSens, "") { prefs.shakeSens = it; apply() }
        toggleRow("Следит за наклоном телефона", prefs.tiltOn) { prefs.tiltOn = it; apply() }
        toggleRow("Настроение от заряда батареи", prefs.batteryMood) { prefs.batteryMood = it; apply() }
        toggleRow("Реагирует на звук (микрофон)", prefs.soundOn) { on ->
            if (on && !AudioMeter.granted(this)) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
            else { prefs.soundOn = on; apply() }
        }
        root.addView(text("Звук не записывается, считается только громкость.", 12f, SUB, false))

        // ---- эмоции ----
        section("Проверить эмоции")
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val moods = Mood.values().filter { it != Mood.NONE }
        var rowL: LinearLayout? = null
        moods.forEachIndexed { i, m ->
            if (i % 3 == 0) { rowL = LinearLayout(this); grid.addView(rowL, lp(0, 0, 0, 6)) }
            rowL!!.addView(chip(m.title, false) {
                preview.showMood(m); PetService.eyes?.showMood(m)
            }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        root.addView(grid)
        root.addView(text("Потрясите телефон: питомец закружится, а если трясти долго, его замутит.", 12f, SUB, false), lp(0, 8, 0, 0))
        refreshToggle()
    }

    private fun rebuild() { root.removeAllViews(); (root.parent as? ScrollView)?.removeAllViews(); build() }

    // ---- включение ----
    private fun toggle() {
        if (PetService.running) {
            startService(Intent(this, PetService::class.java).setAction(PetService.ACTION_STOP))
            PetService.running = false
            refreshToggle(); return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Разрешите показ поверх других приложений", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        startForegroundService(Intent(this, PetService::class.java))
        PetService.running = true
        refreshToggle()
    }

    private fun refreshToggle() {
        if (!::toggleBtn.isInitialized) return
        val on = PetService.running
        toggleBtn.text = if (on) "Выключить питомца" else "Включить питомца"
        toggleBtn.background = rounded(if (on) Color.parseColor("#D0342C") else ACC, 14)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 2) {
            prefs.soundOn = res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED
            apply(); rebuild()
        }
    }

    // ---- кирпичики интерфейса ----
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    private fun lp(l: Int, t: Int, r: Int, b: Int) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(l), dp(t), dp(r), dp(b)) }

    private fun text(s: String, size: Float, col: Int, bold: Boolean) = TextView(this).apply {
        text = s; textSize = size; setTextColor(col); if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun section(s: String) = root.addView(text(s, 17f, TEXT, true), lp(0, 22, 0, 6))
    private fun label(s: String) = root.addView(text(s, 13f, SUB, false), lp(0, 8, 0, 4))

    private fun chip(s: String, sel: Boolean, click: () -> Unit) = text(s, 13f, TEXT, sel).apply {
        gravity = Gravity.CENTER; setPadding(dp(6), dp(4), dp(6), dp(4))
        background = rounded(if (sel) ACC else CARD, 12)
        setOnClickListener { click() }
    }

    private fun chips(items: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val row = LinearLayout(this)
        items.forEachIndexed { i, s ->
            row.addView(chip(s, i == selected) { onPick(i) }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        root.addView(row)
    }

    private fun toggleRow(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
        row.addView(text(title, 15f, TEXT, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = android.widget.Switch(this).apply { isChecked = value; setOnCheckedChangeListener { _, on -> onChange(on) } }
        row.addView(sw)
        root.addView(row)
    }

    private fun swatches(colors: IntArray, selected: Int, onPick: (Int) -> Unit) {
        val row = LinearLayout(this)
        colors.forEach { col ->
            val d = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(col)
                setStroke(dp(if (col == selected) 3 else 1), if (col == selected) ACC else Color.parseColor("#55FFFFFF"))
            }
            val v = View(this).apply { background = d; setOnClickListener { onPick(col); rebuild() } }
            row.addView(v, LinearLayout.LayoutParams(dp(34), dp(34)).apply { setMargins(0, 0, dp(10), 0) })
        }
        root.addView(row)
    }

    private fun seek(title: String, min: Int, max: Int, value: Int, unit: String, onChange: (Int) -> Unit) {
        val t = text("$title: $value $unit", 13f, SUB, false)
        root.addView(t, lp(0, 8, 0, 0))
        val sb = SeekBar(this).apply {
            this.max = max - min; progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    t.text = "$title: ${p + min} $unit"; onChange(p + min)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(sb)
    }
}
