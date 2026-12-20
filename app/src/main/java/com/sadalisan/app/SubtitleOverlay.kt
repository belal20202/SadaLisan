package com.sadalisan.app

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class SubtitleOverlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val h = Handler(Looper.getMainLooper())
    private val root = FrameLayout(ctx)
    private val box = LinearLayout(ctx)
    private val trv = TextView(ctx)
    private val orv = TextView(ctx)
    private val clear = Runnable { root.visibility = View.GONE }
    private var attached = false

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    init {
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(10), dp(16), dp(12))
        trv.gravity = Gravity.CENTER
        orv.gravity = Gravity.CENTER
        trv.textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        orv.textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        trv.setTypeface(trv.typeface, Typeface.BOLD)
        orv.setPadding(0, dp(4), 0, 0)
        box.addView(trv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(orv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.setPadding(dp(14), 0, dp(14), 0)
        root.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.visibility = View.GONE
    }

    private fun applyPos(lp: WindowManager.LayoutParams) {
        val top = Cfg.s.position == 1
        lp.gravity = (if (top) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
        lp.y = dp(if (top) 90 else 110)
    }

    fun show() {
        if (attached) return
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        applyPos(lp)
        wm.addView(root, lp)
        attached = true
    }

    fun update(orig: String, trans: String) {
        if (!attached) return
        val s = Cfg.s
        val bg = GradientDrawable()
        bg.cornerRadius = dp(18).toFloat()
        bg.setColor(Color.argb(s.bgOpacity * 255 / 100, 18, 32, 40))
        box.background = bg
        val col = when (s.textColor) {
            1 -> 0xFFFFF1D0.toInt()
            2 -> 0xFFD8F5E9.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
        trv.setTextColor(col)
        trv.textSize = s.fontSize.toFloat()
        orv.setTextColor((col and 0x00FFFFFF) or 0xB0000000.toInt())
        orv.textSize = (s.fontSize * 0.7f).coerceAtLeast(12f)
        trv.text = trans.takeLast(200)
        orv.text = orig.takeLast(160)
        orv.visibility = if (s.showOriginal && orig.isNotBlank() && orig != trans) View.VISIBLE else View.GONE
        root.visibility = View.VISIBLE
        (root.layoutParams as? WindowManager.LayoutParams)?.let {
            applyPos(it)
            wm.updateViewLayout(root, it)
        }
        h.removeCallbacks(clear)
        h.postDelayed(clear, 6000)
    }

    fun remove() {
        h.removeCallbacks(clear)
        if (attached) {
            try { wm.removeView(root) } catch (_: Throwable) {}
            attached = false
        }
    }
}
