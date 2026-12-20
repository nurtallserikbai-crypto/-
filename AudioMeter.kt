package com.example.eyespet

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Громкость звука вокруг телефона (микрофон). Запись не сохраняется: считается только уровень 0..1.
 * Работает, пока есть хотя бы один «слушатель» (глаза на экране). Уровень подстраивается под тишину в комнате.
 */
object AudioMeter {
    @Volatile var level = 0f
    private var users = 0
    private var generation = 0
    @Volatile private var run = false

    fun granted(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @Synchronized fun acquire(ctx: Context) {
        users++
        if (!run && granted(ctx)) start()
    }

    @Synchronized fun release() {
        users = maxOf(0, users - 1)
        if (users == 0) { run = false; level = 0f }
    }

    private fun start() {
        run = true
        val gen = ++generation
        Thread {
            val rate = 16000
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) { run = false; return@Thread }
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 2048) * 2)
            } catch (e: Throwable) { null }
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { rec?.release(); run = false; return@Thread }
            val buf = ShortArray(512)
            var floor = -60.0
            try {
                rec.startRecording()
                while (run && gen == generation) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) { Thread.sleep(30); continue }
                    var sum = 0.0
                    for (i in 0 until n) { val v = buf[i] / 32768.0; sum += v * v }
                    val db = 20.0 * Math.log10(Math.sqrt(sum / n) + 1e-6)
                    // «пол» шума: быстро падает, медленно растёт, но не выше -45 дБ, чтобы долгая музыка не гасила реакцию
                    floor = if (db < floor) db else floor + (db - floor) * 0.002
                    floor = floor.coerceIn(-80.0, -45.0)
                    level = ((db - floor - 6.0) / 22.0).coerceIn(0.0, 1.0).toFloat()
                }
            } catch (e: Throwable) {
            } finally {
                runCatching { rec.stop() }
                rec.release()
                if (gen == generation) { run = false; level = 0f }
            }
        }.apply { isDaemon = true; start() }
    }
}
