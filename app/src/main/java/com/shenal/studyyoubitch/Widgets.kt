package com.shenal.studyyoubitch

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.SizeF
import android.view.HapticFeedbackConstants
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import kotlin.math.hypot

/**
 * Each widget spot on the home screen, and the exact widget that goes in it
 * (the same ones Shenal used on Samsung's home screen).
 */
enum class WidgetSlot(val label: String, val provider: ComponentName, val defaultHeightDp: Int) {
    WHOOP("Whoop battery", ComponentName("com.whoop.android", "com.whoop.widget.network.SmallWidgetStrapBatteryProvider"), 70),
    CALENDAR("Calendar", ComponentName("com.samsung.android.calendar", "com.android.calendar.widget.list.ListWidgetProvider"), 200),
    WEATHER("Weather", ComponentName("com.sec.android.daemonapp", "com.sec.android.daemonapp.appwidget.WeatherForecastWidget"), 180),
    OPTIMIZE("Optimize", ComponentName("com.samsung.android.lool", "com.samsung.android.sm.widgetapp.SMGlanceWidgetProvider"), 100),
    MOM_BIRTHDAY("Mom's birthday", ComponentName("com.samsung.android.calendar", "com.android.calendar.widget.countdown.CountdownWidgetProvider"), 80),
    DAD_BIRTHDAY("Dad's birthday", ComponentName("com.samsung.android.calendar", "com.android.calendar.widget.countdown.CountdownWidgetProvider"), 80),
    SCREEN_TIME("Screen time", ComponentName("com.samsung.android.forest", "com.samsung.android.forest.widget.DwGlanceWidgetScreenTimeProvider"), 180),
}

/** Remembers which widget is in each spot, and how tall each spot is. */
class WidgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun id(slot: WidgetSlot): Int? = prefs.getInt("${slot.name}_id", -1).takeIf { it != -1 }
    fun setId(slot: WidgetSlot, id: Int?) = prefs.edit {
        if (id == null) remove("${slot.name}_id") else putInt("${slot.name}_id", id)
    }

    fun heightDp(slot: WidgetSlot): Int = prefs.getInt("${slot.name}_h", slot.defaultHeightDp)
    fun setHeightDp(slot: WidgetSlot, h: Int) = prefs.edit { putInt("${slot.name}_h", h) }
}

/** Everything the home screen needs to show widgets. Owned by MainActivity. */
class WidgetUi(
    val host: AppWidgetHost,
    val ids: SnapshotStateMap<WidgetSlot, Int>,
    val heights: SnapshotStateMap<WidgetSlot, Int>,
    val onAdd: (WidgetSlot) -> Unit,             // add, or set up again
    val onResize: (WidgetSlot, Int) -> Unit,     // change height by this many dp
    val onRemove: (WidgetSlot) -> Unit,
) {
    /** Which widget's options menu is open (null = none). */
    var menuFor by mutableStateOf<WidgetSlot?>(null)
    val onLongPress: (WidgetSlot) -> Unit = { menuFor = it }
}

/** Long-press menu for a widget: make it taller/shorter, set it up again, or remove it. */
@Composable
fun WidgetMenu(ui: WidgetUi) {
    val slot = ui.menuFor ?: return
    BackHandler { ui.menuFor = null }
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = null, indication = null) { ui.menuFor = null },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WhiteText(slot.label, 28.sp, Modifier.padding(bottom = 24.dp))
        MenuItem("Taller") { ui.onResize(slot, +20) }
        MenuItem("Shorter") { ui.onResize(slot, -20) }
        MenuItem("Set up again") { ui.menuFor = null; ui.onAdd(slot) }
        MenuItem("Remove") { ui.menuFor = null; ui.onRemove(slot) }
        MenuItem("Done") { ui.menuFor = null }
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    WhiteText(
        text,
        22.sp,
        Modifier
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 32.dp, vertical = 12.dp),
    )
}

/**
 * One widget spot. Empty: shows "+ Calendar" etc. (tap to add).
 * Filled: shows the real widget (long-press for options).
 * Note: widgets draw themselves, so they keep their own colours and fonts.
 */
@Composable
fun WidgetSpot(
    slot: WidgetSlot,
    ui: WidgetUi,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,   // true = take whatever height the caller gives (calendar)
) {
    val id = ui.ids[slot]
    val heightDp = ui.heights[slot] ?: slot.defaultHeightDp
    val sized = if (fillHeight) modifier.fillMaxWidth() else modifier.fillMaxWidth().height(heightDp.dp)
    if (id == null) {
        Box(
            (if (fillHeight) modifier else modifier.height(56.dp))
                .fillMaxWidth()
                .clickable(interactionSource = null, indication = null) { ui.onAdd(slot) },
            contentAlignment = Alignment.Center,
        ) { WhiteText("+ ${slot.label}", 16.sp) }
        return
    }
    key(id) {
        AndroidView(
            // Rounded corners, cut by Compose (some Samsung widgets ignored the View-level clip).
            modifier = sized.clip(RoundedCornerShape(24.dp)),
            factory = { ctx ->
                val info = AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)
                LongPressFrame(ctx) { ui.onLongPress(slot) }.apply {
                    // Android adds an invisible border inside widgets; remove it so the
                    // widget's own card reaches our rounded corners.
                    addView(ui.host.createView(ctx.applicationContext, id, info).apply { setPadding(0, 0, 0, 0) })
                    addView(CornerMask(ctx)) // on top of the widget
                }
            },
        )
    }
}

/**
 * Paints the four corners pure black, on top of the widget. On the black home screen
 * this looks exactly like rounded corners, and no widget can ignore it.
 * It never takes touches, so taps go straight through to the widget.
 */
class CornerMask(context: Context) : View(context) {
    private val radius = 24 * resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    private val path = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)        // whole box...
        path.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radius, radius, Path.Direction.CW) // ...minus rounded middle
    }

    override fun onDraw(canvas: Canvas) = canvas.drawPath(path, paint)
}

/**
 * Wraps a widget so a long-press anywhere on it opens our options menu,
 * while normal taps and scrolls still reach the widget.
 * Also tells the widget its real size so it lays itself out properly.
 */
@SuppressLint("ViewConstructor")
class LongPressFrame(context: Context, private val onLongPress: () -> Unit) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var fired = false
    init {
        // Rounded corners on every widget (cuts off any square edges the widget draws).
        val radius = 24 * resources.displayMetrics.density
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        clipToOutline = true
    }

    private val longPress = Runnable {
        fired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fired = false
                downX = ev.x; downY = ev.y
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(ev.x - downX, ev.y - downY) > slop) removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        return fired // after a long-press, stop the widget from also getting a tap
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = fired

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidateOutline()
        val density = resources.displayMetrics.density
        val size = SizeF(w / density, h / density)
        (getChildAt(0) as? AppWidgetHostView)?.updateAppWidgetSize(Bundle(), listOf(size))
    }
}
