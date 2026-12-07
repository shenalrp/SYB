package com.shenal.studyyoubitch

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

// Tinos everywhere (Shenal's choice, Dec 6): a free look-alike of Times New Roman,
// which itself can't be shipped in a public app. Replaced Poppins.
val AppFont = FontFamily(Font(R.font.tinos_regular, FontWeight.Normal))

private val ICON_SIZE = 44.dp

@Composable
fun WhiteText(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Center,
    weight: FontWeight = FontWeight.Normal,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(color = Color.White, fontFamily = AppFont, fontWeight = weight, fontSize = size, textAlign = align),
    )
}

/** The whole home screen: two swipeable pages plus the bottom bar under both. */
@Composable
fun HomeScreen(
    allApps: List<SearchApp>,
    homePresses: Int,
    widgets: WidgetUi,
    parentName: (Parent) -> String,
    onParentTap: (Parent) -> Unit,
    onParentLongPress: (Parent) -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val pager = rememberPagerState(pageCount = { 2 })
    var popupOpen by remember { mutableStateOf(false) }  // swipe-up search
    var popupQuery by remember { mutableStateOf("") }
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    fun closeSearch() {
        widgets.menuFor = null
        popupOpen = false
        popupQuery = ""
        focusManager.clearFocus()
    }

    val view = LocalView.current
    fun open(app: SearchApp, from: androidx.compose.ui.geometry.Rect?) {
        closeSearch()
        openSearchApp(context, app, view, from)
    }

    // Swiping further left than screen 1 (finger moving right) opens Claude.
    // The pager can't scroll any further there, so the leftover drag comes to us.
    // The home screen follows the finger to the right (Claude "lives" on the left), then
    // Claude slides in from the left and pushes home off to the right.
    val pullNeeded = with(LocalDensity.current) { 100.dp.toPx() }
    var claudeShift by remember { mutableFloatStateOf(0f) } // how far home is pushed right
    val openClaudePastScreenOne = remember(pager, view) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Dragging back left while pulled: undo the pull before the pager moves.
                if (claudeShift > 0f && available.x < 0f) {
                    val used = maxOf(available.x, -claudeShift * 2)
                    claudeShift = (claudeShift + used / 2).coerceAtLeast(0f)
                    return Offset(used, 0f)
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (pager.currentPage == 0 && available.x > 0f) {
                    claudeShift += available.x / 2 // half speed, so it feels like pulling
                    return Offset(available.x, 0f)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (claudeShift == 0f) return Velocity.Zero
                if (claudeShift * 2 > pullNeeded) {
                    openClaude(context, view)
                    delay(600)
                    claudeShift = 0f // ready for when you come back home
                } else {
                    animate(claudeShift, 0f, animationSpec = tween(150)) { v, _ -> claudeShift = v }
                }
                return Velocity.Zero
            }
        }
    }

    // Pressing Home always closes search and clears what was typed.
    LaunchedEffect(homePresses) { closeSearch() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                // Swipe up anywhere = pop-up search. Swipe down anywhere = notification panel.
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = {
                        when {
                            dragged < -120.dp.toPx() -> popupOpen = true
                            dragged > 120.dp.toPx() -> if (!PhoneService.showNotifications()) {
                                Toast.makeText(context, "Turn on Study You Bitch in Accessibility first", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ) { _, dy -> dragged += dy }
            }
            .pointerInput(Unit) {
                // Double-tap empty space = screen off. (Taps on apps/widgets never reach here.)
                detectTapGestures(onDoubleTap = { screenOffOrExplain(context) })
            }
    ) {
        // No keyboard padding here on purpose: when the keyboard slid in/out, every widget
        // underneath had to re-measure on every frame, which made search feel slow.
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = claudeShift }
                .systemBarsPadding()
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .weight(1f)
                    .nestedScroll(openClaudePastScreenOne),
            ) { page ->
                if (page == 0) ScreenOne(widgets, parentName, onParentTap, onParentLongPress)
                else ScreenTwo(widgets)
            }
            AppRows(BOTTOM_BAR_APPS, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }

        if (popupOpen) BackHandler { closeSearch() }
        // Pop-up search: covers the current screen; Back or tapping empty space closes it.
        // Quick fade + small slide up when it opens, quick fade when it closes.
        AnimatedVisibility(
            visible = popupOpen,
            enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 10 },
            exit = fadeOut(tween(120)),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(interactionSource = null, indication = null) { closeSearch() }
                    .systemBarsPadding()
                    .imePadding()
                    .padding(16.dp)
            ) {
                SearchResults(searchApps(allApps, popupQuery), { app, from -> open(app, from) }, ::closeSearch,
                    onShowKeyboard = { searchFocus.requestFocus(); keyboard?.show() },
                    modifier = Modifier.weight(1f),
                )
                SearchField(popupQuery, { popupQuery = it }, autoFocus = true, focus = searchFocus)
            }
        }

        WidgetMenu(widgets) // long-press options for a widget (draws nothing when closed)
    }
}

/** Opens Claude sliding in from the left, pushing the home screen off to the right.
 *  (The slide files must live in this app: Android ignores ones from elsewhere.) */
private fun openClaude(context: Context, view: android.view.View? = null) {
    val intent = context.packageManager.getLaunchIntentForPackage("com.anthropic.claude") ?: run {
        Toast.makeText(context, "Claude isn't installed", Toast.LENGTH_SHORT).show()
        return
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // Grow Claude out of a thin strip along the LEFT edge of the screen.
    val v = view ?: run { context.startActivity(intent); return }
    val fromLeftEdge = android.app.ActivityOptions.makeScaleUpAnimation(v, 0, 0, 1, v.height)
    context.startActivity(intent, fromLeftEdge.toBundle())
}

/** Turns the screen off. If the service isn't switched on yet, takes Shenal to the switch. */
private fun screenOffOrExplain(context: Context) {
    if (PhoneService.screenOff()) return
    Toast.makeText(
        context,
        "Switch on Study You Bitch here (Installed apps) to use double-tap to sleep",
        Toast.LENGTH_LONG,
    ).show()
    context.startActivity(
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
private fun ScreenOne(
    widgets: WidgetUi,
    parentName: (Parent) -> String,
    onParentTap: (Parent) -> Unit,
    onParentLongPress: (Parent) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 24.dp)
    ) {
        ClockBlock()
        Spacer(Modifier.height(16.dp))
        // One row: Ammi | Whoop battery | Thaththi
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ParentButton(Parent.MOM, parentName, onParentTap, onParentLongPress)
            WidgetSpot(WidgetSlot.WHOOP, widgets, Modifier.weight(1f))
            ParentButton(Parent.DAD, parentName, onParentTap, onParentLongPress)
        }
        Spacer(Modifier.height(12.dp))
        // Calendar takes all the space that's left.
        WidgetSpot(WidgetSlot.CALENDAR, widgets, Modifier.weight(1f), fillHeight = true)
        Spacer(Modifier.height(16.dp))
        AppRows(SCREEN_ONE_APPS)
    }
}

/** Screen 2: widgets only (search is the swipe-up pop-up). Sized to fit, no scrolling. */
@Composable
private fun ScreenTwo(widgets: WidgetUi) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 24.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WidgetSpot(WidgetSlot.WEATHER, widgets)
        WidgetSpot(WidgetSlot.OPTIMIZE, widgets)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WidgetSpot(WidgetSlot.MOM_BIRTHDAY, widgets, Modifier.weight(1f))
            WidgetSpot(WidgetSlot.DAD_BIRTHDAY, widgets, Modifier.weight(1f))
        }
        WidgetSpot(WidgetSlot.SCREEN_TIME, widgets)
    }
}

/** Two big clocks side by side: Canada (Toronto) on the left, Sri Lanka (Colombo) on the right. */
@Composable
private fun ClockBlock() {
    val context = LocalContext.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(1000 - System.currentTimeMillis() % 1000) // tick on each new second
        }
    }
    // Follows the phone's own 12/24-hour setting.
    val is24 = DateFormat.is24HourFormat(context)
    val big = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm")
    // Short month so the longest date ("Wednesday, Sep 30") still fits half the screen.
    val date = DateTimeFormatter.ofPattern("EEEE, MMM d")

    @Composable
    fun OneClock(zone: String, country: String, modifier: Modifier) {
        val t = now.withZoneSameInstant(ZoneId.of(zone))
        // Time zone short name: EST (EDT in summer) for Toronto. The phone has no short
        // name for Sri Lanka (it would say GMT+05:30), so use the official one, SLST.
        val abbr = if (zone == "Asia/Colombo") "SLST" else t.format(DateTimeFormatter.ofPattern("zzz"))
        val label = "$country / $abbr"
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            // Big time with a small AM/PM beside it (12-hour phones only).
            val amPm = if (is24) "" else if (t.hour < 12) " AM" else " PM"
            BasicText(
                buildAnnotatedString {
                    append(t.format(big))
                    withStyle(SpanStyle(fontSize = 20.sp)) { append(amPm) }
                },
                maxLines = 1,
                softWrap = false,
                style = TextStyle(color = Color.White, fontFamily = AppFont, fontSize = 58.sp),
            )
            WhiteText(t.format(date), 16.sp)
            WhiteText(label, 16.sp)
        }
    }

    Row(Modifier.fillMaxWidth()) {
        OneClock("America/Toronto", "Canada", Modifier.weight(1f))
        OneClock("Asia/Colombo", "Sri Lanka", Modifier.weight(1f))
    }
}

/** Mom or Dad: tap = call, long-press = choose the contact again. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ParentButton(
    p: Parent,
    parentName: (Parent) -> String,
    onTap: (Parent) -> Unit,
    onLongPress: (Parent) -> Unit,
) {
    WhiteText(
        parentName(p),
        18.sp,
        Modifier
            .pressShrink(onLongClick = { onLongPress(p) }) { onTap(p) } // shrinks a little when pressed
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}

/** Rows of 5 white logos. Apps without a one-colour logo show their name for now. */
@Composable
private fun AppRows(packages: List<String>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { ICON_SIZE.roundToPx() }
    val apps by produceState(initialValue = emptyList<LauncherApp>(), packages) {
        value = withContext(Dispatchers.Default) {
            packages.mapNotNull { loadApp(context, it, sizePx) }
        }
    }
    Column(modifier.fillMaxWidth()) {
        apps.chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { app -> AppCell(app) { view, from -> openApp(context, app.packageName, view, from) } }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) } // keep columns lined up
            }
        }
    }
}

@Composable
private fun RowScope.AppCell(app: LauncherApp, onClick: (android.view.View, androidx.compose.ui.geometry.Rect?) -> Unit) {
    val view = LocalView.current
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Box(
        Modifier
            .weight(1f)
            .height(64.dp)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .pressShrink { onClick(view, bounds) },
        contentAlignment = Alignment.Center,
    ) {
        if (app.whiteLogo != null) {
            Image(bitmap = app.whiteLogo, contentDescription = app.label, modifier = Modifier.size(ICON_SIZE))
        } else {
            WhiteText(app.label, 12.sp)
        }
    }
}
