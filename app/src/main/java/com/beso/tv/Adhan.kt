package com.beso.tv

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AdhanScheduler {
    private fun intent(c: Context, idx: Int) =
        PendingIntent.getBroadcast(
            c, 7, Intent(c, AdhanReceiver::class.java).setAction(AdhanReceiver.ACTION).putExtra("idx", idx),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun scheduleNext(c: Context, after: Long = System.currentTimeMillis()) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(intent(c, 0))
        if (!Prefs.adhanOn(c)) return
        val (idx, time) = PrayerTimes.next(c, after)
        val pi = intent(c, idx)
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        }
    }

    /** Adhan audio the user drops on the stick (any of these names/places). */
    fun adhanFile(): File? {
        val root = Environment.getExternalStorageDirectory()
        val candidates = listOf(
            File(root, "BESO/adhan.mp3"), File(root, "Download/BESO/adhan.mp3"),
            File(root, "Download/adhan.mp3"), File(root, "adhan.mp3")
        )
        return candidates.firstOrNull { it.isFile && it.canRead() }
    }
}

class AdhanReceiver : BroadcastReceiver() {
    companion object { const val ACTION = "com.beso.tv.ADHAN" }

    override fun onReceive(c: Context, i: Intent) {
        if (i.action == ACTION && Prefs.adhanOn(c)) {
            val idx = i.getIntExtra("idx", 0)
            c.startActivity(
                Intent(c, AdhanActivity::class.java)
                    .putExtra("idx", idx)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            AdhanScheduler.scheduleNext(c, System.currentTimeMillis() + 90_000L)
        } else {
            AdhanScheduler.scheduleNext(c)
        }
    }
}

/** Full-screen adhan: prayer name + plays the adhan. OK / Back stops it. */
class AdhanActivity : Activity() {
    private var player: MediaPlayer? = null
    private var ringtone: android.media.Ringtone? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true); setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        val idx = intent.getIntExtra("idx", 0).coerceIn(0, 5)
        val s = resources.displayMetrics.widthPixels / 1920f
        fun px(v: Float) = (v * s)

        val root = FrameLayout(this)
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.bg_marble); scaleType = ImageView.ScaleType.CENTER_CROP
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(android.view.View(this).apply { setBackgroundColor(Color.argb(150, 6, 10, 24)) },
            FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        fun tv(t: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
            text = t; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size)); gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setShadowLayer(px(16f), 0f, px(4f), Color.argb(140, 0, 0, 0))
        }
        col.addView(tv("ADHAN", 44f, Color.rgb(255, 201, 60), true))
        col.addView(tv(PrayerTimes.NAMES[idx], 180f, bold = true))
        col.addView(tv(SimpleDateFormat("HH:mm", Locale.US).format(Date()) + "  ·  " + Prefs.city(this).name, 48f))
        col.addView(tv("Press OK to stop", 30f, Color.rgb(214, 226, 240)).apply { setPadding(0, px(60f).toInt(), 0, 0) })
        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        play()
        handler.postDelayed({ finish() }, 6 * 60_000L)   // safety stop
    }

    private fun play() {
        val f = AdhanScheduler.adhanFile()
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        if (f != null) {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(f.absolutePath)
                    setOnCompletionListener { handler.postDelayed({ finish() }, 4000) }
                    prepare(); start()
                }
                return
            } catch (e: Exception) {
                player = null
            }
        }
        // no adhan file yet: short default alarm tone so the prayer isn't missed
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringtone = RingtoneManager.getRingtone(this, uri)?.apply { audioAttributes = attrs; play() }
            handler.postDelayed({ ringtone?.stop() }, 15_000L)
        } catch (e: Exception) { }
        handler.postDelayed({ finish() }, 60_000L)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        finish(); return true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { player?.stop() } catch (e: Exception) { }
        player?.release(); player = null
        ringtone?.stop()
        super.onDestroy()
    }
}
