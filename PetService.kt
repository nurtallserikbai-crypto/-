package com.example.eyespet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Плавающий питомец поверх всех приложений.
 * Двигать: перетаскивание пальцем. Размер: щипок двумя пальцами. Тап: радуется.
 * Если таскать быстро из стороны в сторону, питомца «трясёт»: кружится голова, потом его мутит.
 * Долгое нажатие открывает настройки.
 */
class PetService : Service() {
    companion object {
        const val ACTION_RELOAD = "com.example.eyespet.RELOAD"
        const val ACTION_STOP = "com.example.eyespet.STOP"
        private const val CHANNEL = "pet"
        private const val NOTIF_ID = 7

        @Volatile var running = false
        @Volatile var eyes: EyesView? = null
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private var view: EyesView? = null
    private var lp: WindowManager.LayoutParams? = null
    private val ui = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        goForeground()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (view == null) addPet() else reload()
        running = true
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        eyes = null
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        super.onDestroy()
    }

    // ---- уведомление ----
    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Питомец", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, PetService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Питомец с вами")
            .setContentText("Нажмите, чтобы открыть настройки")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Выключить", stop).build())
            .setOngoing(true)
            .build()
        try {
            val mic = prefs.soundOn && AudioMeter.granted(this)
            if (Build.VERSION.SDK_INT >= 34) {
                var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                if (mic) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                startForeground(NOTIF_ID, n, t)
            } else if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIF_ID, n, if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Throwable) {
            // например, нельзя взять микрофон из фона: запускаем без него
            runCatching { startForeground(NOTIF_ID, n) }
        }
    }

    // ---- окно питомца ----
    private fun addPet() {
        val v = EyesView(this)
        val width = dp(prefs.sizeDp)
        val p = WindowManager.LayoutParams(
            width, (width * PET_RATIO).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        val dm = resources.displayMetrics
        p.x = if (prefs.posX >= 0) prefs.posX else (dm.widthPixels - width) / 2
        p.y = if (prefs.posY >= 0) prefs.posY else dm.heightPixels / 3
        lp = p; view = v; eyes = v
        v.setOnTouchListener(PetTouch(v))
        wm.addView(v, p)
    }

    private fun reload() {
        val v = view ?: return
        val p = lp ?: return
        v.applyPrefs()
        p.width = dp(prefs.sizeDp); p.height = (p.width * PET_RATIO).toInt()
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Жесты: перетаскивание, щипок для размера, тап, долгое нажатие, тряска пальцем. */
    private inner class PetTouch(private val v: EyesView) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(this@PetService).scaledTouchSlop
        private var downX = 0f; private var downY = 0f
        private var startX = 0; private var startY = 0
        private var dragging = false; private var pinching = false
        private var lastX = 0f; private var lastY = 0f
        private var lastVx = 0f; private var lastVy = 0f
        private var curSize = 0f
        private val longPress = Runnable {
            if (!dragging && !pinching) {
                val i = Intent(this@PetService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(i) }
            }
        }
        private val scale = ScaleGestureDetector(this@PetService, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(d: ScaleGestureDetector): Boolean { curSize = prefs.sizeDp.toFloat(); return true }
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val p = lp ?: return true
                curSize = (curSize * d.scaleFactor).coerceIn(60f, 360f)
                val oldW = p.width
                p.width = dp(curSize.toInt()); p.height = (p.width * PET_RATIO).toInt()
                p.x -= (p.width - oldW) / 2 // растём от центра
                runCatching { wm.updateViewLayout(v, p) }
                return true
            }
            override fun onScaleEnd(d: ScaleGestureDetector) {
                prefs.sizeDp = curSize.toInt()
                lp?.let { prefs.posX = it.x; prefs.posY = it.y }
            }
        })

        override fun onTouch(view: View, e: MotionEvent): Boolean {
            scale.onTouchEvent(e)
            if (e.pointerCount > 1 || scale.isInProgress) {
                pinching = true; ui.removeCallbacks(longPress)
                return true
            }
            val p = lp ?: return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pinching = false; dragging = false
                    downX = e.rawX; downY = e.rawY; lastX = e.rawX; lastY = e.rawY
                    lastVx = 0f; lastVy = 0f
                    startX = p.x; startY = p.y
                    v.touch(e.rawX, e.rawY, true)
                    ui.postDelayed(longPress, 700)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pinching) return true
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && sqrt(dx * dx + dy * dy) > slop) { dragging = true; ui.removeCallbacks(longPress) }
                    if (dragging) {
                        val dm = resources.displayMetrics
                        p.x = (startX + dx).toInt().coerceIn(-p.width / 3, dm.widthPixels - p.width * 2 / 3)
                        p.y = (startY + dy).toInt().coerceIn(-p.height / 3, dm.heightPixels - p.height * 2 / 3)
                        runCatching { wm.updateViewLayout(v, p) }
                        // тряска: быстрые развороты движения туда-сюда
                        val vx = e.rawX - lastX; val vy = e.rawY - lastY
                        val th = dp(6).toFloat()
                        if (abs(vx) > th && abs(lastVx) > th && vx * lastVx < 0f) v.addShake(0.45f)
                        if (abs(vy) > th && abs(lastVy) > th && vy * lastVy < 0f) v.addShake(0.45f)
                        if (abs(vx) > th) lastVx = vx
                        if (abs(vy) > th) lastVy = vy
                        lastX = e.rawX; lastY = e.rawY
                    }
                    v.touch(e.rawX, e.rawY, true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(longPress)
                    v.touch(e.rawX, e.rawY, false)
                    if (dragging) { prefs.posX = p.x; prefs.posY = p.y }
                    dragging = false
                }
            }
            return true
        }
    }
}
