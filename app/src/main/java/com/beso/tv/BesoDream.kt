package com.beso.tv

import android.graphics.Color
import android.graphics.Typeface
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.VideoView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Screensaver: big clock + date + next prayer.
 * Background = your own videos from the BESO/screensaver folder (mp4, looped), or the marble background slowly drifting.
 */
class BesoDream : DreamService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var s: Scale
    private lateinit var dateText: TextView
    private lateinit var nextText: TextView
    private var video: VideoView? = null
    private var videos: List<File> = emptyList()
    private var current = 0

    private val tick = object : Runnable {
        override fun run() {
            dateText.text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US).format(Date()) +
                "  ·  " + PrayerTimes.hijri()
            val (i, t) = PrayerTimes.next(this@BesoDream)
            nextText.text = "${PrayerTimes.NAMES[i]} ${SimpleDateFormat("HH:mm", Locale.US).format(Date(t))}  ·  ${PrayerTimes.countdown(t)}"
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        s = Scale(this)

        val root = FrameLayout(this)
        videos = findVideos()
        if (videos.isNotEmpty()) {
            val v = VideoView(this)
            v.setOnPreparedListener { mp -> mp.setVolume(0f, 0f); mp.isLooping = videos.size == 1 }
            v.setOnCompletionListener { playNext() }
            v.setOnErrorListener { _, _, _ -> playNext(); true }
            root.addView(v, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            video = v
        } else {
            val img = ImageView(this).apply {
                setImageResource(R.drawable.bg_marble); scaleType = ImageView.ScaleType.CENTER_CROP
                scaleX = 1.15f; scaleY = 1.15f
            }
            root.addView(img, FrameLayout.LayoutParams(-1, -1))
            drift(img, true)
        }
        root.addView(View(this).apply { setBackgroundColor(Color.argb(110, 6, 10, 24)) }, FrameLayout.LayoutParams(-1, -1))

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val clock = TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_PX, s.pxf(240f))
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); includeFontPadding = false
            setShadowLayer(s.pxf(30f), 0f, s.pxf(6f), Color.argb(130, 0, 0, 0))
        }
        col.addView(clock)
        dateText = text(34f)
        col.addView(dateText, LinearLayout.LayoutParams(-2, -2).apply { topMargin = s.px(14f) })
        nextText = text(28f, true).apply {
            background = gradient(s.pxf(36f), Pal.RED, Pal.ORANGE, Pal.AMBER).apply { setStroke(s.px(2f), Color.rgb(255, 224, 138)) }
            setPadding(s.px(32f), s.px(14f), s.px(32f), s.px(14f))
        }
        col.addView(nextText, LinearLayout.LayoutParams(-2, -2).apply { topMargin = s.px(34f) })
        root.addView(col, FrameLayout.LayoutParams(-1, -1))

        val brand = text(30f, true).apply { text = "BESO TV" }
        root.addView(brand, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply {
            setMargins(s.px(80f), 0, 0, s.px(56f))
        })
        setContentView(root)
    }

    private fun text(size: Float, bold: Boolean = false) = TextView(this).apply {
        setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_PX, s.pxf(size)); gravity = Gravity.CENTER
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setShadowLayer(s.pxf(14f), 0f, s.pxf(3f), Color.argb(130, 0, 0, 0))
    }

    private fun drift(v: View, forward: Boolean) {
        val dx = s.pxf(90f); val dy = s.pxf(50f)
        v.animate().translationX(if (forward) dx else -dx).translationY(if (forward) -dy else dy)
            .setDuration(40_000L).withEndAction { drift(v, !forward) }.start()
    }

    private fun findVideos(): List<File> {
        val root = Environment.getExternalStorageDirectory()
        val dirs = listOf(File(root, "BESO/screensaver"), File(root, "Download/BESO/screensaver"))
        return try {
            dirs.flatMap { d -> d.listFiles()?.toList() ?: emptyList() }
                .filter { it.isFile && it.name.lowercase(Locale.ROOT).let { n -> n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm") } }
                .sortedBy { it.name }
        } catch (e: Exception) { emptyList() }
    }

    private fun playNext() {
        val v = video ?: return
        if (videos.isEmpty()) return
        current = (current + 1) % videos.size
        v.setVideoPath(videos[current].absolutePath); v.start()
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        video?.let { if (videos.isNotEmpty()) { current = 0; it.setVideoPath(videos[0].absolutePath); it.start() } }
        handler.post(tick)
    }

    override fun onDreamingStopped() {
        handler.removeCallbacks(tick)
        video?.stopPlayback()
        super.onDreamingStopped()
    }
}
