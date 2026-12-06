package com.shenal.studyyoubitch

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/**
 * The blocker's two on-screen pieces, drawn by the Accessibility Service on top of everything:
 *  1. the full black block screen (Start Session / locked / all used)
 *  2. the floating timer pill during a session
 * Web analogy: these are like position:fixed overlays with a very high z-index.
 */
class BlockerUi(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val font = ResourcesCompat.getFont(context, R.font.poppins_medium)
    private val dp = context.resources.displayMetrics.density

    // ---------------- Block screen ----------------

    private var blockView: LinearLayout? = null
    private var title: TextView? = null
    private var line1: TextView? = null
    private var line2: TextView? = null
    private var startButton: TextView? = null
    private var homeButton: TextView? = null
    private var emergencyButton: TextView? = null
    private var breakButton: TextView? = null
    private var breakLine: TextView? = null

    val isBlockShowing get() = blockView != null

    /** Shows (or updates) the black block screen for [state]. */
    fun showBlock(
        state: BlockState,
        breaksLeft: Int,
        onStart: () -> Unit,
        onHome: () -> Unit,
        onEmergency: () -> Unit,
        onBreak: () -> Unit,
    ) {
        if (blockView == null) createBlock()
        val now = System.currentTimeMillis()
        val max = BlockRules.SESSIONS_PER_DAY
        when (state) {
            is BlockState.CanStart -> {
                title!!.text = "Start a session?"
                line1!!.text = "5 minutes"
                line2!!.text = "${state.used} of $max sessions used today"
                startButton!!.visibility = View.VISIBLE
                emergencyButton!!.visibility = View.GONE
                homeButton!!.text = "Go back"
            }
            is BlockState.LockedOut -> {
                title!!.text = "Locked"
                line1!!.text = "Next window in ${mmss(state.until - now)}"
                line2!!.text = "${state.used} of $max sessions used today"
                startButton!!.visibility = View.GONE
                emergencyButton!!.visibility = View.VISIBLE
                homeButton!!.text = "Go home"
            }
            is BlockState.AllUsed -> {
                title!!.text = "All sessions used"
                line1!!.text = "${state.used} of $max used. Unlocks at midnight"
                line2!!.text = ""
                startButton!!.visibility = View.GONE
                emergencyButton!!.visibility = View.VISIBLE
                homeButton!!.text = "Go home"
            }
            is BlockState.InSession, is BlockState.InBreak -> { hideBlock(); return }
        }
        // Break button at the bottom: only while there are breaks left today.
        breakButton!!.visibility = if (breaksLeft > 0) View.VISIBLE else View.GONE
        breakLine!!.text = when (breaksLeft) {
            0 -> "No breaks left today"
            1 -> "1 break left today"
            else -> "$breaksLeft breaks left today"
        }
        breakButton!!.setOnClickListener { onBreak() }
        startButton!!.setOnClickListener { onStart() }
        homeButton!!.setOnClickListener { onHome() }
        emergencyButton!!.setOnClickListener { onEmergency() }
    }

    fun hideBlock() {
        blockView?.let { wm.removeView(it) }
        blockView = null
    }

    private fun createBlock() {
        fun text(size: Float) = TextView(context).apply {
            typeface = font
            setTextColor(Color.WHITE)
            textSize = size
            gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
        }
        title = text(32f)
        line1 = text(22f)
        line2 = text(18f)
        startButton = text(26f).apply {
            text = "Start Session"
            background = outline()
            setPadding((32 * dp).toInt(), (12 * dp).toInt(), (32 * dp).toInt(), (12 * dp).toInt())
        }
        homeButton = text(20f)
        emergencyButton = text(22f).apply {
            text = "Emergency unlock"
            background = outline()
            setPadding((28 * dp).toInt(), (10 * dp).toInt(), (28 * dp).toInt(), (10 * dp).toInt())
        }
        breakButton = text(20f).apply {
            text = "Take a 30-min break"
            background = outline()
            setPadding((28 * dp).toInt(), (10 * dp).toInt(), (28 * dp).toInt(), (10 * dp).toInt())
        }
        breakLine = text(15f).apply { setTextColor(Color.GRAY) }
        fun grow() = LinearLayout.LayoutParams(1, 0, 1f) // stretchy empty space
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.BLACK)
            isClickable = true // swallow taps so nothing reaches the app underneath
            val wrap = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            addView(View(context), grow())
            addView(title); addView(line1); addView(line2)
            addView(spacer(32)); addView(startButton, wrap); addView(emergencyButton, wrap)
            addView(spacer(16)); addView(homeButton, wrap)
            addView(View(context), grow())
            // Bottom of the screen: the break option.
            addView(breakButton, wrap); addView(breakLine, wrap)
            addView(spacer(56))
        }
        wm.addView(view, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ))
        view.fadeIn() // quick fade-in instead of popping up
        listOf(startButton, emergencyButton, homeButton, breakButton).forEach { it?.shrinkWhenPressed() }
        blockView = view
    }

    // ---------------- Timer pill ----------------

    private var pill: TextView? = null
    private var pillParams: WindowManager.LayoutParams? = null

    val isPillShowing get() = pill != null

    /** Shows the pill at the TOP RIGHT (every new session starts there).
     *  [longTimer] = room for 2-digit minutes (a 30-minute break). */
    @SuppressLint("ClickableViewAccessibility")
    fun showPill(longTimer: Boolean = false) {
        if (pill != null) return
        val view = TextView(context).apply {
            typeface = font
            setTextColor(Color.WHITE)
            textSize = 18f
            background = outline()
            setPadding((16 * dp).toInt(), (6 * dp).toInt(), (16 * dp).toInt(), (6 * dp).toInt())
        }
        // Fixed width, sized for the widest possible digits, so the pill never
        // grows or shrinks as the numbers change. Text stays centred inside it.
        view.gravity = Gravity.CENTER
        val widestDigit = ('0'..'9').maxOf { view.paint.measureText(it.toString()) }
        val textWidth = widestDigit * (if (longTimer) 6 else 5) + view.paint.measureText(":.")
        val pillWidth = (textWidth + view.paddingLeft + view.paddingRight + 4 * dp).toInt()
        val params = WindowManager.LayoutParams(
            pillWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = context.resources.displayMetrics.widthPixels - pillWidth - (16 * dp).toInt()
            y = (48 * dp).toInt()
        }
        // Drag it anywhere. There is deliberately no way to close it.
        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
        view.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; touchX = e.rawX; touchY = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - touchX).toInt()
                    params.y = startY + (e.rawY - touchY).toInt()
                    wm.updateViewLayout(view, params)
                }
            }
            true
        }
        wm.addView(view, params)
        view.fadeIn(grow = true)
        pill = view
        pillParams = params
    }

    /** Updates the countdown: minutes:seconds.hundredths (2 digits), e.g. 4:59.87 */
    fun updatePill(msLeft: Long) {
        val ms = msLeft.coerceAtLeast(0)
        pill?.text = "%d:%02d.%02d".format(ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10)
    }

    fun hidePill() {
        pill?.let { wm.removeView(it) }
        pill = null
    }

    /** Live countdown on the locked screen. */
    fun updateLockCountdown(until: Long) {
        if (title?.text == "Locked") line1?.text = "Next window in ${mmss(until - System.currentTimeMillis())}"
    }

    // ---------------- helpers ----------------

    private fun outline() = GradientDrawable().apply {
        setColor(Color.BLACK)
        setStroke((1.5f * dp).toInt(), Color.WHITE)
        cornerRadius = 100 * dp
    }

    private fun spacer(heightDp: Int) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, (heightDp * dp).toInt())
    }

    private fun mmss(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 999) / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}
