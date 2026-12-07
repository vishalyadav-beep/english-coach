package com.vishal.englishcoach

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** Floating corner bubble + tap-to-open suggestion panel. All calls must be on the main thread. */
class Overlay(private val ctx: Context, private val host: Host) {

    interface Host {
        fun currentText(): String
        fun applyReplace(newText: String): Boolean
    }

    private val BLUE = 0xFF2563EB.toInt()
    private val GREEN = 0xFF15803D.toInt()
    private val RED = 0xFFDC2626.toInt()
    private val GRAY = 0xFF6B7280.toInt()
    private val DARK = 0xFF111827.toInt()
    private val LIGHT = 0xFFE5E7EB.toInt()

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null

    private var fixes = mutableListOf<Fix>()
    private var rephrased = ""
    private var rephraseBase = ""
    private var engine = ""
    private var error: String? = null
    private var notice: String? = null
    private var busy = false
    private var okFlash = false

    // ---------- public API ----------

    fun showBusy() {
        busy = true
        refresh()
    }

    fun endBusy() {
        busy = false
        refresh()
    }

    fun show(newFixes: List<Fix>, newRephrase: String, base: String, engineName: String) {
        busy = false
        error = null
        notice = null
        fixes = newFixes.toMutableList()
        rephrased = newRephrase
        rephraseBase = base
        engine = engineName
        okFlash = fixes.isEmpty() && rephrased.isBlank()
        refresh()
        if (okFlash) {
            ui.postDelayed({
                okFlash = false
                refresh()
            }, 1200)
        }
    }

    fun showError(msg: String) {
        busy = false
        okFlash = false
        error = msg
        notice = null
        refresh()
    }

    /** Called while the user is typing: a whole-text rephrase would be out of date. */
    fun invalidateRephrase() {
        if (rephrased.isNotEmpty()) {
            rephrased = ""
            refresh()
        }
    }

    fun clear() {
        busy = false
        okFlash = false
        fixes.clear()
        rephrased = ""
        error = null
        notice = null
        hidePanel()
        removeBubble()
    }

    // ---------- helpers ----------

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(t: String, bg: Int, fg: Int, onClick: () -> Unit) = label(t, 15f, fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(20), dp(10), dp(20), dp(10))
        background = rounded(bg, 22)
        setOnClickListener { onClick() }
    }

    private fun add(parent: LinearLayout, v: View, top: Int = 8) {
        parent.addView(
            v,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(top) }
        )
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    )

    private fun copy(t: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("English Coach", t))
    }

    private fun count() = fixes.size + if (rephrased.isNotBlank()) 1 else 0

    // ---------- bubble ----------

    private fun ensureBubble() {
        if (bubble != null) return
        val dm = ctx.resources.displayMetrics
        val tv = label("", 17f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            elevation = dp(6).toFloat()
        }
        val lp = params(dp(52), dp(52)).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dm.widthPixels - dp(64)
            y = dp(120)
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = lp.x; startY = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - downX) > dp(8) || abs(e.rawY - downY) > dp(8)) moved = true
                    if (moved) {
                        lp.x = startX + (e.rawX - downX).toInt()
                        lp.y = startY + (e.rawY - downY).toInt()
                        wm.updateViewLayout(tv, lp)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) togglePanel()
            }
            true
        }
        wm.addView(tv, lp)
        bubble = tv
    }

    private fun removeBubble() {
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
    }

    // ---------- panel ----------

    private fun togglePanel() {
        if (panel == null) showPanel() else hidePanel()
    }

    private fun showPanel() {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
            background = rounded(Color.WHITE, 18, 0xFFD1D5DB.toInt())
            elevation = dp(8).toFloat()
        }
        val lp = params(
            ctx.resources.displayMetrics.widthPixels - dp(24),
            WindowManager.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(56)
        }
        render(root)
        wm.addView(root, lp)
        panel = root
    }

    private fun hidePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    private fun refresh() {
        val n = count()
        val hasError = error != null
        val isBusy = busy
        val flash = okFlash
        if (!hasError && n == 0 && panel == null && !isBusy && !flash) {
            removeBubble()
            return
        }
        ensureBubble()
        bubble?.apply {
            text = when {
                hasError -> "!"
                n > 0 -> n.toString()
                isBusy -> "…"
                else -> "✓"
            }
            background = rounded(
                when {
                    hasError -> RED
                    isBusy -> GRAY
                    n == 0 -> GREEN
                    else -> BLUE
                },
                26
            )
        }
        panel?.let { render(it) }
        if (!hasError && n == 0 && !isBusy && panel != null) {
            ui.postDelayed({
                if (error == null && count() == 0 && !busy) {
                    hidePanel()
                    refresh()
                }
            }, 1200)
        }
    }

    private fun render(root: LinearLayout) {
        root.removeAllViews()

        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = if (engine.isNotBlank()) "English Coach  ·  $engine" else "English Coach"
        head.addView(
            label(title, 16f, DARK, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        head.addView(label("✕", 20f, GRAY).apply {
            setPadding(dp(14), dp(4), dp(4), dp(4))
            setOnClickListener { hidePanel(); refresh() }
        })
        root.addView(head)

        val err = error
        if (err != null) {
            add(root, label(err, 14f, RED))
            return
        }
        notice?.let { add(root, label(it, 13f, RED)) }

        when {
            fixes.isNotEmpty() -> fixCard(root)
            rephrased.isNotBlank() -> rephraseCard(root)
            busy -> add(root, label("Checking…", 15f, GRAY))
            else -> add(root, label("Looks good ✓", 16f, GREEN, true))
        }
    }

    private fun fixCard(root: LinearLayout) {
        val f = fixes.first()
        val sub = if (rephrased.isNotBlank()) " · then a rephrase" else ""
        add(root, label("Fix 1 of ${fixes.size}$sub", 12f, GRAY))
        add(root, label(f.original, 16f, RED).apply {
            paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        add(root, label(f.fixed, 17f, GREEN, true), 4)
        if (f.reason.isNotBlank()) add(root, label(f.reason, 13f, GRAY), 4)

        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Apply", BLUE, Color.WHITE) { applyFix(f) })
        row.addView(
            button("Skip", LIGHT, DARK) {
                fixes.remove(f)
                notice = null
                refresh()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(10) }
        )
        add(root, row, 14)
    }

    private fun rephraseCard(root: LinearLayout) {
        add(root, label("Rephrase suggestion", 12f, GRAY))
        add(root, label(rephrased, 16f, DARK, true).apply {
            maxLines = 10
            ellipsize = TextUtils.TruncateAt.END
        }, 6)

        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Use this", BLUE, Color.WHITE) { applyRephrase() })
        row.addView(
            button("Dismiss", LIGHT, DARK) {
                rephrased = ""
                notice = null
                refresh()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(10) }
        )
        add(root, row, 14)
    }

    // ---------- actions ----------

    private fun applyFix(f: Fix) {
        val cur = host.currentText()
        if (!cur.contains(f.original)) {          // text changed since the suggestion was made
            fixes.remove(f)
            notice = null
            refresh()
            return
        }
        val updated = cur.replaceFirst(f.original, f.fixed)
        if (host.applyReplace(updated)) {
            fixes.remove(f)
            notice = null
            if (rephraseBase.contains(f.original)) {
                rephraseBase = rephraseBase.replaceFirst(f.original, f.fixed)
            }
        } else {
            copy(updated)
            notice = "This app blocks editing. Corrected text copied - paste it."
        }
        refresh()
    }

    private fun applyRephrase() {
        val cur = host.currentText()
        if (rephraseBase.isBlank() || !cur.contains(rephraseBase)) {
            rephrased = ""
            notice = "Your text changed. Keep typing and I will check again."
            refresh()
            return
        }
        val updated = cur.replaceFirst(rephraseBase, rephrased)
        if (host.applyReplace(updated)) {
            rephrased = ""
            fixes.clear()
            notice = null
            hidePanel()
        } else {
            copy(updated)
            notice = "This app blocks editing. Rephrase copied - paste it."
        }
        refresh()
    }
}
