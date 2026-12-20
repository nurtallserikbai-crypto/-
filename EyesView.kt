package com.example.eyespet

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Эмоции питомца. */
enum class Mood(val title: String) {
    NONE("—"), HAPPY("Радость"), THINK("Думает"), CUTE("Милый взгляд"), LOVE("Любовь"),
    WINK("Подмигивание"), SURPRISE("Удивление"), SLEEPY("Сон"), SAD("Грусть"),
    ANGRY("Строгий"), STARS("Звёзды"), DIZZY("Кружится голова"), SICK("Мутит")
}

/**
 * Питомец-глаза. Три стиля (плоские, реалистичные, точки), 12 эмоций с эффектами
 * (вопросики, сердечки, «z z Z», «!», искры, звёзды вокруг головы), реакция на тап,
 * наклон, звук, заряд батареи и тряску (телефона или самого питомца пальцем).
 */
class EyesView(ctx: Context, private val selfTouch: Boolean = false) : View(ctx), SensorEventListener {
    private val prefs = Prefs(ctx)

    // ---- настройки (читаются из Prefs в applyPrefs) ----
    private var style = EyeStyle.FLAT
    private var eyeCol = Color.WHITE
    private var bgCol = Color.parseColor("#0A0B12")
    private var irisCol = Color.parseColor("#3D6BFF")
    private var showBg = true
    private var shakeOn = true
    private var shakeSens = 50
    private var tiltOn = true
    private var soundOn = false
    private var batOn = true

    // ---- краски ----
    private val eyeP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pupilP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val hl2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 255, 255, 255) }
    private val pink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF4D79") }
    private val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFD23F") }
    private val tear = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#7CCBFF") }
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#7DDB5A") }
    private val scleraP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val irisP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(150, 5, 8, 20) }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, -1f, 0f, 0.15f, Color.argb(95, 17, 23, 41), Color.argb(0, 17, 23, 41), Shader.TileMode.CLAMP)
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(170, 5, 8, 20) }
    private val lash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#05081A"); strokeCap = Paint.Cap.ROUND
    }
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val spiralP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val textFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
    }
    private val textStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = Color.parseColor("#B3000000")
    }
    private val partP = Paint(Paint.ANTI_ALIAS_FLAG)

    // ---- пути ----
    private val shape = Path()
    private val pshape = Path()
    private val ovalP = Path()
    private val lidP = Path()
    private val coverP = Path()
    private val regionP = Path()
    private val spiralPath = Path()
    private val rect = RectF()
    private val pillRect = RectF()

    private val rnd = java.util.Random()
    private val ui = Handler(Looper.getMainLooper())

    // ---- состояние ----
    private var mood = Mood.NONE
    private var lastMood = Mood.NONE
    private var moodStart = 0L
    private var moodEnd = 0L
    private var nextMood = 0L
    private var amt = 0f
    private var downAt = 0L; private var downX = 0f; private var downY = 0f
    private var batLow = false; private var batCharging = false; private var nextBat = 0L
    private var jx = 0f; private var jy = 0f; private var nextJit = 0L
    private var running = false

    // звук
    private var holdingMic = false
    private var snd = 0f; private var sndSlow = 0f
    private var soundCool = 0L; private var loudSince = 0L

    // взгляд
    private var tiltX = 0f; private var tiltY = 0f
    private var lookX = 0f; private var lookY = 0f
    private var glanceUntil = 0L; private var nextGlance = 0L
    private var touchX = 0f; private var touchY = 0f; private var touching = false
    private var px = 0f; private var py = 0f
    private var blink = 0f; private var blinkStart = 0L; private var nextBlink = 0L

    // тряска
    private var energy = 0f
    private var dizzyMs = 0L
    private var gx = 0f; private var gy = 0f; private var gz = 0f; private var gInit = false

    // веки текущего глаза
    private var lidDl = 0f; private var lidDr = 0f; private var lidLift = 0f

    // геометрия таблетки
    private var pillL = 0f; private var pillT = 0f; private var pillR = 0f; private var pillB = 0f
    private var pillW = 0f; private var pillH = 0f; private var unit = 1f

    // частицы (вопросики, сердечки, z, искры…)
    private class Pt(
        val type: Int, val ch: String, val x0: Float, val y0: Float, val vx: Float, val vy: Float,
        val size: Float, val born: Long, val life: Long, val sway: Float, val phase: Float,
        val rot: Float, val col: Int
    )
    private val pts = ArrayList<Pt>()
    private var nextSpawn = 0L

    private val loop = object : Runnable {
        override fun run() {
            if (!running) return
            step(); invalidate()
            ui.postDelayed(this, 33)
        }
    }

    init { applyPrefs() }

    // =====================================================================
    //  настройки
    // =====================================================================
    fun applyPrefs() {
        style = prefs.style; eyeCol = prefs.eyeColor; bgCol = prefs.bgColor; irisCol = prefs.irisColor
        showBg = prefs.showBg; shakeOn = prefs.shakeOn; shakeSens = prefs.shakeSens
        tiltOn = prefs.tiltOn; soundOn = prefs.soundOn; batOn = prefs.batteryMood
        eyeP.color = eyeCol; bgP.color = bgCol
        pupilP.color = when {
            style == EyeStyle.REAL -> Color.parseColor("#0B1020")
            showBg -> bgCol
            else -> Color.parseColor("#0B0B12")
        }
        glowP.color = eyeCol
        scleraP.shader = LinearGradient(0f, -1f, 0f, 1f,
            intArrayOf(mixColor(eyeCol, Color.parseColor("#9FB0DD"), 0.45f), eyeCol,
                mixColor(eyeCol, Color.parseColor("#E6ECFF"), 0.5f)),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        irisP.shader = RadialGradient(0f, 0f, 1f,
            intArrayOf(mixColor(irisCol, Color.WHITE, 0.55f), mixColor(irisCol, Color.WHITE, 0.12f),
                irisCol, mixColor(irisCol, Color.BLACK, 0.55f)),
            floatArrayOf(0f, 0.38f, 0.74f, 1f), Shader.TileMode.CLAMP)
        if (!shakeOn) energy = 0f
        syncMic()
        invalidate()
    }

    private fun syncMic() {
        val want = soundOn && isAttachedToWindow && AudioMeter.granted(context)
        if (want && !holdingMic) { AudioMeter.acquire(context); holdingMic = true }
        if (!want && holdingMic) { AudioMeter.release(); holdingMic = false; snd = 0f }
    }

    // =====================================================================
    //  жизненный цикл
    // =====================================================================
    override fun onMeasure(w: Int, h: Int) {
        val dw = context.dp(160)
        setMeasuredDimension(resolveSize(dw, w), resolveSize((dw * PET_RATIO).toInt(), h))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { computeGeo() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        syncMic()
        ui.post(loop)
        val sm = context.getSystemService(SensorManager::class.java)
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onDetachedFromWindow() {
        running = false
        if (holdingMic) { AudioMeter.release(); holdingMic = false }
        snd = 0f
        ui.removeCallbacks(loop)
        context.getSystemService(SensorManager::class.java)?.unregisterListener(this)
        super.onDetachedFromWindow()
    }

    private fun computeGeo() {
        val w = width.toFloat(); val h = height.toFloat()
        unit = w / 160f
        pillW = w * 0.86f
        pillH = pillW / 2.57f
        pillL = (w - pillW) / 2f
        pillR = pillL + pillW
        pillB = h - w * 0.03f
        pillT = pillB - pillH
    }

    // =====================================================================
    //  датчики
    // =====================================================================
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    @Suppress("DEPRECATION")
    override fun onSensorChanged(e: SensorEvent) {
        val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
        if (!gInit) { gx = x; gy = y; gz = z; gInit = true }
        gx += (x - gx) * 0.12f; gy += (y - gy) * 0.12f; gz += (z - gz) * 0.12f
        // тряска: ускорение без постоянной силы тяжести
        val hx = x - gx; val hy = y - gy; val hz = z - gz
        val mag = sqrt(hx * hx + hy * hy + hz * hz)
        if (shakeOn) {
            val thr = 2.5f + (100 - shakeSens) * 0.1f
            if (mag > thr) energy = min(4f, energy + (mag - thr) * 0.012f)
        }
        // наклон
        if (!tiltOn) { tiltX = 0f; tiltY = 0f; return }
        val rot = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        val sx: Float; val sy: Float
        when (rot) {
            Surface.ROTATION_90 -> { sx = -gy; sy = gx }
            Surface.ROTATION_180 -> { sx = -gx; sy = -gy }
            Surface.ROTATION_270 -> { sx = gy; sy = -gx }
            else -> { sx = gx; sy = gy }
        }
        tiltX = (-sx / 6f).coerceIn(-1f, 1f)
        tiltY = ((sy - 6.5f) / 6f).coerceIn(-1f, 1f)
    }

    /** Тряска «пальцем»: окно питомца таскают туда-сюда. Сила 0..1 за один «разворот». */
    fun addShake(e: Float) {
        if (!shakeOn) return
        val k = 0.5f + shakeSens / 50f
        energy = min(4f, energy + e * k)
    }

    // =====================================================================
    //  касания
    // =====================================================================
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!selfTouch) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> touch(e.rawX, e.rawY, true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touch(e.rawX, e.rawY, false)
        }
        return true
    }

    /** Палец на питомце: координаты на экране. Короткий тап без движения вызывает радость. */
    fun touch(rawX: Float, rawY: Float, down: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (down && !touching) { downAt = now; downX = rawX; downY = rawY }
        if (!down && touching) {
            val dx = rawX - downX; val dy = rawY - downY
            val lim = context.dp(10).toFloat()
            if (now - downAt < 300 && dx * dx + dy * dy < lim * lim) {
                val joy = arrayOf(Mood.HAPPY, Mood.LOVE, Mood.CUTE, Mood.SURPRISE, Mood.STARS, Mood.WINK)
                trigger(joy[rnd.nextInt(joy.size)])
            }
        }
        touching = down
        if (!down) return
        val loc = IntArray(2); getLocationOnScreen(loc)
        val cx = loc[0] + width / 2f; val cy = loc[1] + (pillT + pillB) / 2f
        touchX = ((rawX - cx) / (width * 0.6f)).coerceIn(-1f, 1f)
        touchY = ((rawY - cy) / (height * 1.0f)).coerceIn(-1f, 1f)
    }

    // =====================================================================
    //  логика
    // =====================================================================
    private fun step() {
        val now = SystemClock.uptimeMillis()
        if (width == 0) return

        if (nextMood == 0L) nextMood = now + 2500 + rnd.nextInt(3000)
        if (now >= nextBat) { nextBat = now + 15000; readBattery() }

        // тряска: энергия плавно затухает
        energy *= 0.965f
        if (energy < 0.01f) energy = 0f
        if (!shakeOn) energy = 0f
        if (energy > 1.5f && mood != Mood.DIZZY && mood != Mood.SICK) { dizzyMs = 0L; trigger(Mood.DIZZY) }
        if (mood == Mood.DIZZY) {
            if (energy > 0.6f) moodEnd = max(moodEnd, now + 700)
            dizzyMs += 33
            if (dizzyMs > 7000) { dizzyMs = 0L; trigger(Mood.SICK) }
        }
        if (mood == Mood.SICK && energy > 1.2f) moodEnd = max(moodEnd, now + 900)

        // звук: быстро нарастает, плавно затихает
        val target = if (holdingMic) AudioMeter.level else 0f
        snd += (target - snd) * (if (target > snd) 0.55f else 0.12f)
        sndSlow += (target - sndSlow) * 0.03f
        if (holdingMic && !touching && now >= soundCool && energy < 0.3f) {
            if (target - sndSlow > 0.42f && target > 0.5f) {
                trigger(Mood.SURPRISE); soundCool = now + 2500; loudSince = 0L
            } else if (snd > 0.42f) {
                if (loudSince == 0L) loudSince = now
                else if (now - loudSince > 1800) {
                    val fun_ = arrayOf(Mood.STARS, Mood.HAPPY, Mood.LOVE, Mood.WINK)
                    trigger(fun_[rnd.nextInt(fun_.size)]); soundCool = now + 4500; loudSince = 0L
                }
            } else loudSince = 0L
        }
        if (mood == Mood.NONE && !touching && snd < 0.2f && energy < 0.3f && now >= nextMood) trigger(pickMood())

        if (mood != Mood.NONE) {
            // палец на питомце: эмоция плавно гаснет (кроме головокружения)
            if (touching && mood != Mood.DIZZY && mood != Mood.SICK && moodEnd > now + 300) moodEnd = now + 300
            if (now >= moodEnd) {
                val prev = mood
                mood = Mood.NONE; amt = 0f
                if ((prev == Mood.DIZZY && dizzyMs > 2500) || prev == Mood.SICK) {
                    // после долгой тряски: обиделся или засмеялся
                    dizzyMs = 0L
                    trigger(if (rnd.nextBoolean()) Mood.ANGRY else Mood.HAPPY)
                } else {
                    dizzyMs = 0L
                    nextMood = now + 4000 + rnd.nextInt(6000)
                }
            } else {
                val inT = ((now - moodStart) / 250f).coerceAtMost(1f)
                val outT = ((moodEnd - now) / 300f).coerceAtMost(1f)
                amt = min(inT, outT)
            }
        }

        // моргание
        if (nextBlink == 0L) nextBlink = now + 1500 + rnd.nextInt(2500)
        if (blinkStart == 0L && now >= nextBlink) blinkStart = now
        if (blinkStart != 0L) {
            val t = (now - blinkStart) / 180f
            if (t >= 1f) { blink = 0f; blinkStart = 0L; nextBlink = now + 2500 + rnd.nextInt(3500) }
            else blink = 1f - abs(2f * t - 1f)
        }
        // оглядывается
        if (nextGlance == 0L) nextGlance = now + 3000 + rnd.nextInt(4000)
        if (now >= nextGlance) {
            lookX = rnd.nextFloat() * 2f - 1f; lookY = (rnd.nextFloat() * 2f - 1f) * 0.6f
            glanceUntil = now + 900 + rnd.nextInt(700)
            nextGlance = glanceUntil + 2500 + rnd.nextInt(4500)
        }
        var tx = tiltX; var ty = tiltY
        if (now < glanceUntil && mood == Mood.NONE) { tx = lookX; ty = lookY }
        when (mood) {
            Mood.THINK -> { tx = 0.75f; ty = -0.85f }
            Mood.CUTE -> { tx = sin(now / 400.0).toFloat() * 0.25f; ty = 0.1f }
            Mood.SLEEPY -> { tx = 0f; ty = 0.6f }
            Mood.SAD -> { tx = 0f; ty = 0.55f }
            Mood.ANGRY -> { tx = 0f; ty = 0.05f }
            Mood.HAPPY, Mood.LOVE, Mood.SURPRISE, Mood.WINK, Mood.STARS -> { tx = 0f; ty = 0f }
            Mood.DIZZY -> { val ang = now / 140.0; tx = cos(ang).toFloat() * 0.9f; ty = sin(ang).toFloat() * 0.9f }
            Mood.SICK -> { tx = sin(now / 330.0).toFloat() * 0.35f; ty = 0.5f + sin(now / 210.0).toFloat() * 0.2f }
            Mood.NONE -> {}
        }
        if (touching && mood != Mood.DIZZY && mood != Mood.SICK) { tx = touchX; ty = touchY }
        // лёгкое живое подрагивание взгляда
        if (now >= nextJit) {
            val k = 1f + snd * 2.5f
            jx = (rnd.nextFloat() - 0.5f) * 0.18f * k; jy = (rnd.nextFloat() - 0.5f) * 0.12f * k
            nextJit = now + ((350 + rnd.nextInt(700)) / (1f + snd * 2f)).toLong()
        }
        var follow = 0.25f
        if (mood == Mood.NONE && !touching) { tx += jx; ty += jy }
        // лёгкая тряска: зрачки болтаются
        if (energy > 0.2f && mood == Mood.NONE) {
            tx = (rnd.nextFloat() * 2f - 1f); ty = (rnd.nextFloat() * 2f - 1f) * 0.8f; follow = 0.6f
        }
        if (mood == Mood.DIZZY) follow = 0.5f
        px += (tx - px) * follow; py += (ty - py) * follow

        spawnParticles(now)
        pts.removeAll { now - it.born > it.life }
    }

    private fun trigger(m: Mood) {
        val now = SystemClock.uptimeMillis()
        mood = m; lastMood = m; moodStart = now
        moodEnd = now + when (m) {
            Mood.THINK -> 3800
            Mood.SLEEPY, Mood.SAD -> 2800
            Mood.DIZZY -> 1500
            Mood.SICK -> 3500
            else -> 1900
        } + rnd.nextInt(1200)
        nextSpawn = now
        if (width > 0 && m == Mood.SURPRISE) {
            spawnText("!", pillL + pillW * 0.5f + (rnd.nextFloat() - 0.5f) * pillW * 0.1f, pillT, 0f, -unit * 14f,
                unit * 30f, 1300, 0f, 0f, Color.parseColor("#FFD23F"))
        }
    }

    /** Случайное настроение. При зарядке чаще любовь и радость, при низком заряде грусть и сон. */
    private fun pickMood(): Mood {
        val pool = ArrayList<Mood>()
        for (m in Mood.values()) if (m != Mood.NONE && m != Mood.DIZZY && m != Mood.SICK) pool.add(m)
        pool.add(Mood.THINK) // думает чуть чаще: у него красивые вопросики
        if (batOn && batCharging) repeat(2) { pool.add(Mood.LOVE); pool.add(Mood.HAPPY); pool.add(Mood.STARS) }
        if (batOn && batLow) repeat(3) { pool.add(Mood.SAD); pool.add(Mood.SLEEPY) }
        pool.removeAll { it == lastMood }
        return pool[rnd.nextInt(pool.size)]
    }

    private fun readBattery() {
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        batCharging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        batLow = !batCharging && level >= 0 && level * 100 / scale <= 15
    }

    // =====================================================================
    //  частицы
    // =====================================================================
    private fun spawnText(ch: String, x: Float, y: Float, vx: Float, vy: Float, size: Float, life: Long,
                          sway: Float, rot: Float, col: Int) {
        pts.add(Pt(0, ch, x, y, vx, vy, size, SystemClock.uptimeMillis(), life, sway, rnd.nextFloat() * 6.28f, rot, col))
    }

    private fun spawnShape(type: Int, x: Float, y: Float, vx: Float, vy: Float, size: Float, life: Long, sway: Float) {
        pts.add(Pt(type, "", x, y, vx, vy, size, SystemClock.uptimeMillis(), life, sway, rnd.nextFloat() * 6.28f, 0f, 0))
    }

    private fun spawnParticles(now: Long) {
        if (width == 0 || now < nextSpawn || mood == Mood.NONE || amt < 0.3f) return
        val u = unit
        val topY = pillT + u * 2f
        val rx = { a: Float, b: Float -> pillL + pillW * (a + rnd.nextFloat() * (b - a)) }
        when (mood) {
            Mood.THINK -> {
                if (pts.size < 6) {
                    // несколько вопросительных знаков разного размера плывут вверх и покачиваются
                    spawnText("?", rx(0.3f, 0.85f), topY, u * (rnd.nextFloat() * 10f - 3f), -u * (17f + rnd.nextFloat() * 9f),
                        u * (15f + rnd.nextFloat() * 15f), 2400, 2.5f + rnd.nextFloat() * 2f,
                        (rnd.nextFloat() - 0.5f) * 36f, eyeCol)
                }
                nextSpawn = now + 380 + rnd.nextInt(320)
            }
            Mood.LOVE -> {
                spawnShape(1, rx(0.15f, 0.85f), topY, 0f, -u * (14f + rnd.nextFloat() * 8f), u * (4f + rnd.nextFloat() * 4f), 2000, 3f)
                nextSpawn = now + 320
            }
            Mood.SLEEPY -> {
                spawnText(if (rnd.nextBoolean()) "z" else "Z", pillL + pillW * 0.78f, topY, u * 7f, -u * 13f,
                    u * (13f + rnd.nextFloat() * 9f), 2300, 2f, (rnd.nextFloat() - 0.5f) * 20f, Color.parseColor("#9AD7FF"))
                nextSpawn = now + 800
            }
            Mood.HAPPY, Mood.STARS -> {
                spawnShape(2, rx(0.05f, 0.95f), pillT + pillH * rnd.nextFloat() * 0.7f, 0f, -u * 7f, u * (3f + rnd.nextFloat() * 3f), 900, 0f)
                nextSpawn = now + 230
            }
            Mood.CUTE -> {
                spawnShape(2, rx(0.1f, 0.9f), pillT + pillH * rnd.nextFloat() * 0.5f, 0f, -u * 5f, u * 3f, 800, 0f)
                nextSpawn = now + 500
            }
            Mood.SICK -> {
                spawnShape(3, rx(0.2f, 0.8f), pillT + u * 1f, 0f, u * 8f, u * 5f, 1400, 0f)
                nextSpawn = now + 500
            }
            else -> nextSpawn = now + 200
        }
    }

    // =====================================================================
    //  рисование
    // =====================================================================
    private fun star(p: Path, cx: Float, cy: Float, r: Float, n: Int = 5, inner: Float = 0.45f) {
        p.reset()
        for (i in 0 until n * 2) {
            val rad = if (i % 2 == 0) r else r * inner
            val ang = Math.PI * i / n - Math.PI / 2.0
            val x = cx + (cos(ang) * rad).toFloat(); val y = cy + (sin(ang) * rad).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
    }

    private fun heart(p: Path, cx: Float, cy: Float, s: Float) {
        p.reset()
        p.moveTo(cx, cy + s * 0.9f)
        p.cubicTo(cx - s * 1.6f, cy - s * 0.1f, cx - s * 0.7f, cy - s * 1.3f, cx, cy - s * 0.4f)
        p.cubicTo(cx + s * 0.7f, cy - s * 1.3f, cx + s * 1.6f, cy - s * 0.1f, cx, cy + s * 0.9f)
        p.close()
    }

    private fun drop(p: Path, cx: Float, cy: Float, s: Float) {
        p.reset()
        p.moveTo(cx, cy - s * 1.3f)
        p.quadTo(cx + s * 1.1f, cy + s * 0.2f, cx, cy + s)
        p.quadTo(cx - s * 1.1f, cy + s * 0.2f, cx, cy - s * 1.3f)
        p.close()
    }

    private fun spiral(c: Canvas, cx: Float, cy: Float, r: Float, rot: Float) {
        spiralPath.reset()
        var t = 0f; var first = true
        while (t <= 12.5f) {
            val rr = r * t / 12.5f; val ang = t + rot
            val x = cx + cos(ang) * rr; val y = cy + sin(ang) * rr
            if (first) { spiralPath.moveTo(x, y); first = false } else spiralPath.lineTo(x, y)
            t += 0.25f
        }
        spiralP.color = pupilP.color
        spiralP.strokeWidth = max(1f, r * 0.2f)
        c.drawPath(spiralPath, spiralP)
    }

    /** Положение век для глаза k (0 слева, 1 справа): падение верхнего века у левого и правого края и подъём нижнего. */
    private fun computeLids(k: Int) {
        val a = amt
        val base = if (style == EyeStyle.FLAT) 0.10f else 0f
        var dl = base; var dr = base; var lift = 0f
        fun mx(t: Float) = base + (t - base) * a
        when (mood) {
            Mood.HAPPY -> lift = a
            Mood.WINK -> if (k == 1) lift = a
            Mood.THINK -> if (k == 0) { dl = mx(0.38f); dr = mx(0.38f) } else { dl = mx(0f); dr = mx(0f) }
            Mood.SAD -> { val o = mx(0.5f); val i = mx(0.05f); if (k == 0) { dl = o; dr = i } else { dl = i; dr = o } }
            Mood.ANGRY -> { val o = mx(0.05f); val i = mx(0.42f); if (k == 0) { dl = o; dr = i } else { dl = i; dr = o } }
            Mood.SLEEPY -> {
                val droop = 0.12f * (sin(SystemClock.uptimeMillis() / 700.0).toFloat() + 1f) * 0.5f
                val o = mx(0.42f + droop); val i = mx(0.2f + droop)
                if (k == 0) { dl = o; dr = i } else { dl = i; dr = o }
            }
            Mood.SICK -> { dl = mx(0.3f); dr = mx(0.3f) }
            Mood.DIZZY -> { dl = mx(0.08f); dr = mx(0.08f) }
            Mood.SURPRISE, Mood.CUTE, Mood.LOVE, Mood.STARS -> { dl = mx(0f); dr = mx(0f) }
            Mood.NONE -> {}
        }
        lidDl = dl; lidDr = dr; lidLift = lift
    }

    override fun onDraw(c: Canvas) {
        if (width == 0) return
        computeGeo()
        val now = SystemClock.uptimeMillis()
        val w = width.toFloat()
        val m = mood; val a = amt; val s = snd
        val u = unit

        c.save()
        // тряска: весь питомец дрожит, при головокружении ещё и качается
        val wob = min(1f, energy)
        if (wob > 0.1f) c.translate((rnd.nextFloat() - 0.5f) * 2f * u * 2.4f * wob, (rnd.nextFloat() - 0.5f) * 2f * u * 1.6f * wob)
        if (m == Mood.DIZZY || m == Mood.SICK) c.rotate(sin(now / 190.0).toFloat() * 6f * a, w / 2f, (pillT + pillB) / 2f)

        if (showBg) {
            pillRect.set(pillL, pillT, pillR, pillB)
            c.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, bgP)
        }

        val cy0 = (pillT + pillB) / 2f - s * u * 0.9f
        val rx0 = when (style) { EyeStyle.FLAT -> pillW * 0.15f; EyeStyle.REAL -> pillW * 0.17f; EyeStyle.DOTS -> pillW * 0.12f }
        val ryFull0 = when (style) { EyeStyle.FLAT -> pillW * 0.15f; EyeStyle.REAL -> pillW * 0.155f; EyeStyle.DOTS -> pillW * 0.16f }
        var rx = rx0
        if (m == Mood.SURPRISE) rx *= 1f + 0.1f * a
        rx *= 1f + 0.05f * s
        val ryFull = ryFull0 * (0.9f + 0.1f * s) * (if (m == Mood.SURPRISE) 1f + 0.1f * a else 1f)
        val bl = if (m == Mood.HAPPY || m == Mood.LOVE || m == Mood.WINK || m == Mood.SURPRISE ||
            m == Mood.STARS || m == Mood.ANGRY || m == Mood.DIZZY) 0f else blink
        val ry = (ryFull * (1f - bl * 0.92f)).coerceAtLeast(0.5f)

        eyeP.color = if (m == Mood.SICK) mixColor(eyeCol, Color.parseColor("#B9F2A0"), 0.55f * a) else eyeCol
        for (k in 0..1) {
            val cx = (pillL + pillR) / 2f + (if (k == 0) -1f else 1f) * pillW * 0.2f
            drawEye(c, k, cx, cy0, rx, ryFull, ry, now)
        }
        c.restore()

        drawParticles(c, now)
    }

    private fun drawEye(c: Canvas, k: Int, ecx: Float, ecy: Float, rx: Float, ryFull: Float, ry: Float, now: Long) {
        val m = mood; val a = amt; val s = snd; val u = unit
        var cx = ecx; var cy = ecy
        var ryE = ry
        if (m == Mood.THINK && k == 1) ryE = ry * (1f + 0.08f * a)
        if (style == EyeStyle.DOTS) { cx += px * rx * 0.28f; cy += py * ryFull * 0.22f }
        rect.set(cx - rx, cy - ryE, cx + rx, cy + ryE)

        computeLids(k)
        // видимая часть глаза = овал минус веки
        ovalP.reset(); ovalP.addOval(rect, Path.Direction.CW)
        lidP.reset()
        lidP.moveTo(cx - rx - 2f, cy - ryE + lidDl * 2f * ryE)
        lidP.lineTo(cx + rx + 2f, cy - ryE + lidDr * 2f * ryE)
        lidP.lineTo(cx + rx + 2f, cy + ryE + 2f)
        lidP.lineTo(cx - rx - 2f, cy + ryE + 2f)
        lidP.close()
        regionP.set(ovalP)
        regionP.op(lidP, Path.Op.INTERSECT)
        if (lidLift > 0.001f) {
            // радость и подмигивание: нижнее веко поднимается, глаз превращается в «^»
            val big = rx * 1.5f
            val lidY = cy + ryE - lidLift * ryE * 1.05f
            coverP.reset(); coverP.addCircle(cx, lidY + big, big, Path.Direction.CW)
            regionP.op(coverP, Path.Op.DIFFERENCE)
        }

        val special = (m == Mood.LOVE || m == Mood.STARS) && a > 0.4f
        val lkx = px + (if (m == Mood.SICK) (if (k == 0) 0.6f else -0.6f) * a else 0f)

        if (style == EyeStyle.DOTS) {
            if (special) {
                // в стиле «точки» сердечко или звезда занимают весь глаз
                if (m == Mood.LOVE) { heart(shape, cx, cy, rx * 1.05f * a); c.drawPath(shape, pink) }
                else {
                    star(shape, cx, cy, rx * 1.3f * a)
                    c.save(); c.rotate(now / 12f % 360f, cx, cy); c.drawPath(shape, gold); c.restore()
                }
                return
            }
            if (s > 0.05f) glow(c, s)
            else { glowP.strokeWidth = u * 2.2f; glowP.alpha = 40; c.drawPath(regionP, glowP); glowP.alpha = 255 }
            c.drawPath(regionP, eyeP)
            if (m == Mood.DIZZY) { c.save(); c.clipPath(regionP); spiral(c, cx, cy, min(rx, ryE) * 0.8f, now / 110f); c.restore() }
            if (m == Mood.SICK && a > 0.01f) { tint.alpha = (70 * a).toInt(); c.drawPath(regionP, tint) }
        } else {
            if (s > 0.05f) glow(c, s)
            c.save()
            c.clipPath(regionP)
            if (style == EyeStyle.REAL) {
                c.save(); c.translate(cx, cy); c.scale(rx, ryE); c.drawCircle(0f, 0f, 1f, scleraP); c.restore()
            } else {
                c.drawRect(rect, eyeP)
            }

            // радужка / зрачок
            val base = if (style == EyeStyle.REAL) 0.58f else 0.46f
            var f = 1f
            when (m) {
                Mood.CUTE -> f = 1f + 0.48f * a
                Mood.SURPRISE -> f = 1f - 0.34f * a
                Mood.LOVE -> f = 1f + 0.2f * a
                Mood.ANGRY -> f = 1f - 0.17f * a
                Mood.SAD -> f = 1f + 0.1f * a
                Mood.SICK -> f = 1f - 0.2f * a
                else -> {}
            }
            val pr = rx * base * f * (1f + 0.07f * s)
            val ox = (rx - pr - 1f).coerceAtLeast(0f); val oy = (ryFull - pr * 0.7f - 1f).coerceAtLeast(0f)
            val pcx = cx + lkx * ox
            val pcy = cy + (py + (if (style == EyeStyle.FLAT) -0.22f else 0f)) * oy

            if (m == Mood.LOVE && a > 0.4f) {
                heart(shape, pcx, pcy, rx * 0.55f * a); c.drawPath(shape, pink)
                c.drawCircle(pcx - rx * 0.2f * a, pcy - rx * 0.22f * a, rx * 0.12f * a, hl2)
            } else if (m == Mood.STARS && a > 0.4f) {
                star(shape, pcx, pcy, rx * 0.78f * a)
                c.save(); c.rotate(now / 12f % 360f, pcx, pcy); c.drawPath(shape, gold); c.restore()
            } else if (m == Mood.DIZZY) {
                if (style == EyeStyle.REAL) { c.save(); c.translate(pcx, pcy); c.scale(pr, pr); c.drawCircle(0f, 0f, 1f, irisP); c.restore() }
                spiral(c, pcx, pcy, pr * 1.05f, now / 110f)
            } else if (style == EyeStyle.REAL) {
                c.save(); c.translate(pcx, pcy); c.scale(pr, pr); c.drawCircle(0f, 0f, 1f, irisP); c.restore()
                ring.strokeWidth = max(1f, pr * 0.12f)
                c.drawCircle(pcx, pcy, pr - ring.strokeWidth / 2f, ring)
                val pup = pr * (0.40f + 0.2f * s + (if (m == Mood.CUTE) 0.08f * a else 0f))
                c.drawCircle(pcx, pcy, pup, pupilP)
                val hs = if (m == Mood.CUTE) 1f + 0.5f * a else 1f
                c.drawCircle(pcx - pr * 0.36f, pcy - pr * 0.38f, pr * 0.27f * hs, white)
                c.drawCircle(pcx + pr * 0.34f, pcy + pr * 0.36f, pr * 0.12f * hs, hl2)
            } else {
                // плоский стиль: тёмный зрачок-вырез, у милого взгляда ещё и блик
                c.drawCircle(pcx, pcy, pr * (1f + 0.2f * s), pupilP)
                if (m == Mood.CUTE) c.drawCircle(pcx - pr * 0.32f, pcy - pr * 0.34f, pr * 0.3f * a, white)
            }
            if (style == EyeStyle.REAL) { c.save(); c.translate(cx, cy); c.scale(rx, ryE); c.drawCircle(0f, 0f, 1f, shade); c.restore() }
            if (m == Mood.SICK && a > 0.01f) { tint.alpha = (70 * a).toInt(); c.drawRect(rect, tint) }
            c.restore()

            if (style == EyeStyle.REAL) {
                val closed = m == Mood.HAPPY || (m == Mood.WINK && k == 1)
                if (!closed) { outline.strokeWidth = u * 0.9f; c.drawPath(regionP, outline) }
                lash.strokeWidth = u * 1.5f
                c.drawArc(rect, 200f, 140f, false, lash)
                val sg = if (k == 0) -1f else 1f
                val ex = cx + sg * rx
                c.drawLine(ex - sg * u * 0.3f, cy - ryE * 0.15f, ex + sg * u * 1.7f, cy - ryE * 0.5f, lash)
            }
        }

        // слезинка у грустного глаза
        if (m == Mood.SAD) {
            val prog = ((SystemClock.uptimeMillis() - moodStart) / (moodEnd - moodStart).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            if (prog > 0.25f) c.drawCircle(cx + (if (k == 0) -1f else 1f) * rx * 0.3f, cy + ryE * (0.1f + 1.1f * prog), rx * 0.2f * a, tear)
        }
    }

    /** Свечение вокруг глаза: чем громче звук, тем ярче. */
    private fun glow(c: Canvas, s: Float) {
        val u = unit
        glowP.strokeWidth = u * (1.2f + 1.6f * s); glowP.alpha = (70 * s).toInt()
        c.drawPath(regionP, glowP)
        glowP.strokeWidth = u * 0.8f; glowP.alpha = (200 * s).toInt()
        c.drawPath(regionP, glowP)
        glowP.alpha = 255
    }

    private fun drawParticles(c: Canvas, now: Long) {
        val u = unit
        for (p in pts) {
            val age = now - p.born
            val f = (age / p.life.toFloat()).coerceIn(0f, 1f)
            val al = when { f < 0.15f -> f / 0.15f; f > 0.65f -> (1f - f) / 0.35f; else -> 1f }
            val x = p.x0 + p.vx * age / 1000f + sin(p.phase + age / 260f) * p.sway * u
            val y = p.y0 + p.vy * age / 1000f
            val sz = p.size * (0.8f + 0.4f * min(1f, f * 2f))
            when (p.type) {
                0 -> {
                    textFill.textSize = sz; textStroke.textSize = sz
                    textStroke.strokeWidth = sz * 0.18f
                    textFill.color = p.col; textFill.alpha = (255 * al).toInt(); textStroke.alpha = (180 * al).toInt()
                    c.save(); c.rotate(p.rot + sin(p.phase + age / 330f) * 6f, x, y)
                    c.drawText(p.ch, x, y, textStroke); c.drawText(p.ch, x, y, textFill)
                    c.restore()
                }
                1 -> { heart(pshape, x, y, sz); partP.color = Color.parseColor("#FF4D79"); partP.alpha = (255 * al).toInt(); c.drawPath(pshape, partP) }
                2 -> {
                    star(pshape, x, y, sz * (1f - 0.4f * f), 4, 0.3f)
                    partP.color = Color.parseColor("#FFE27A"); partP.alpha = (255 * al).toInt()
                    c.save(); c.rotate(age / 5f, x, y); c.drawPath(pshape, partP); c.restore()
                }
                3 -> { drop(pshape, x, y, sz); partP.color = Color.parseColor("#7CCBFF"); partP.alpha = (255 * al).toInt(); c.drawPath(pshape, partP) }
            }
        }
        // звёздочки кружатся над головой
        if (mood == Mood.DIZZY || mood == Mood.SICK) {
            val al = (255 * amt).toInt()
            val ccx = width / 2f; val ccy = pillT - u * 4f
            for (i in 0 until 3) {
                val ang = now / 260.0 + i * 2.0944
                val x = ccx + (cos(ang) * u * 34f).toFloat(); val y = ccy + (sin(ang) * u * 8f).toFloat()
                star(pshape, x, y, u * (if (mood == Mood.SICK) 5f else 7f))
                partP.color = if (mood == Mood.SICK) Color.parseColor("#9BE37A") else Color.parseColor("#FFD23F"); partP.alpha = al
                c.save(); c.rotate(now / 6f, x, y); c.drawPath(pshape, partP); c.restore()
            }
        }
    }

    // =====================================================================
    //  публичные методы
    // =====================================================================
    /** Вызвать эмоцию вручную (кнопки в настройках). */
    fun showMood(m: Mood) { if (m != Mood.NONE) post { trigger(m) } }
}

internal fun mixColor(a: Int, b: Int, t: Float): Int = Color.rgb(
    (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt().coerceIn(0, 255),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt().coerceIn(0, 255),
    (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt().coerceIn(0, 255))
