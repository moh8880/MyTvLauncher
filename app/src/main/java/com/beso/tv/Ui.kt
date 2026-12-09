package com.beso.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.View

object Pal {
    val RED = Color.rgb(232, 36, 15)
    val ORANGE = Color.rgb(255, 122, 26)
    val AMBER = Color.rgb(255, 176, 46)
    val YELLOW = Color.rgb(255, 201, 60)
    val TEAL = Color.rgb(30, 159, 180)
    val CYAN = Color.rgb(63, 211, 224)
    val NAVY = Color.rgb(21, 94, 140)
    val GLASS = Color.argb(150, 8, 12, 26)
    val GLASS_LINE = Color.argb(34, 255, 255, 255)
    val MUTED = Color.rgb(214, 226, 240)
    val TILE_COLORS = intArrayOf(
        Color.rgb(232, 36, 15), Color.rgb(255, 122, 26), Color.rgb(224, 162, 26), Color.rgb(30, 159, 180),
        Color.rgb(21, 94, 140), Color.rgb(201, 22, 14), Color.rgb(15, 110, 140), Color.rgb(232, 84, 15)
    )
}

/** Sizes are given in 1920-wide design pixels and scaled to the real screen. */
class Scale(c: Context) {
    private val f = c.resources.displayMetrics.widthPixels / 1920f
    fun px(v: Float): Int = (v * f).toInt()
    fun pxf(v: Float): Float = v * f
}

fun roundRect(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
    setColor(color); cornerRadius = radius
    if (strokeW > 0) setStroke(strokeW, strokeColor)
}

fun gradient(radius: Float, vararg colors: Int) =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply { cornerRadius = radius }

/** Wi-Fi icon: 3 arcs + dot, lit by signal level 0..4 (-1 = offline, 9 = ethernet). */
class WifiIcon(c: Context) : View(c) {
    var level = 4
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.strokeWidth = w * 0.09f
        val on = if (level < 0) Color.rgb(255, 110, 90) else Pal.CYAN
        val off = Color.argb(70, 255, 255, 255)
        val cx = w / 2; val cy = h * 0.86f
        if (level == 9) { // ethernet: simple plug box
            p.color = on; p.style = Paint.Style.STROKE
            cv.drawRoundRect(RectF(w * 0.2f, h * 0.25f, w * 0.8f, h * 0.75f), w * 0.08f, w * 0.08f, p)
            cv.drawLine(cx, h * 0.75f, cx, h * 0.92f, p)
            return
        }
        for (k in 1..3) {
            val r = w * 0.15f * k + w * 0.05f
            p.color = if (level >= k + 1 || (level >= 1 && k == 1)) on else off
            cv.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), 225f, 90f, false, p)
        }
        p.style = Paint.Style.FILL; p.color = if (level >= 0) on else off
        cv.drawCircle(cx, cy, w * 0.07f, p)
        p.style = Paint.Style.STROKE
    }
}

/** Gear icon drawn in code (no image files needed). */
class GearIcon(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val cx = w / 2; val cy = height / 2f
        val r = w * 0.30f
        p.style = Paint.Style.FILL
        for (i in 0 until 8) {
            cv.save(); cv.rotate(i * 45f, cx, cy)
            cv.drawRoundRect(RectF(cx - w * 0.07f, cy - r - w * 0.12f, cx + w * 0.07f, cy - r + w * 0.05f), w * 0.03f, w * 0.03f, p)
            cv.restore()
        }
        cv.drawCircle(cx, cy, r, p)
        p.color = Color.rgb(20, 24, 40); cv.drawCircle(cx, cy, r * 0.45f, p); p.color = Color.WHITE
    }
}

/** Rounded square with an X — the "close all apps" glyph. */
class CloseAllIcon(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); p.strokeWidth = w * 0.09f
        cv.drawRoundRect(RectF(w * 0.12f, w * 0.12f, w * 0.88f, w * 0.88f), w * 0.18f, w * 0.18f, p)
        cv.drawLine(w * 0.36f, w * 0.36f, w * 0.64f, w * 0.64f, p)
        cv.drawLine(w * 0.64f, w * 0.36f, w * 0.36f, w * 0.64f, p)
    }
}
