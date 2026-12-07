package com.shenal.studyyoubitch

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlin.math.abs
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Text sizes for search (made smaller on Dec 4 at Shenal's request; were 24 and 26).
private val SEARCH_TEXT = 15.sp
private val RESULT_TEXT = 17.sp

/** Any app that has a home-screen icon. Only its name is shown in search (no icon). */
data class SearchApp(val label: String, val component: ComponentName)

/** Every launchable app on the phone, A to Z (this launcher itself left out). */
fun loadAllApps(context: Context): List<SearchApp> {
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    return launcherApps.getActivityList(null, Process.myUserHandle())
        .filter { it.componentName.packageName != context.packageName }
        .map { SearchApp(it.label.toString(), it.componentName) }
        .sortedBy { it.label.lowercase() }
}

/**
 * Search rule (Shenal's, changed Dec 5): match ANYWHERE in the app name.
 * "tube" finds YouTube and YouTube Music. Names that START with the text come first,
 * then the other matches; each group stays alphabetical.
 */
fun searchApps(all: List<SearchApp>, query: String): List<SearchApp> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    val (starts, inside) = all
        .filter { it.label.contains(q, ignoreCase = true) }
        .partition { it.label.startsWith(q, ignoreCase = true) }
    return starts + inside
}

/** Opens a searched app, zooming out of the tapped name [from] (inside [view]). */
fun openSearchApp(
    context: Context,
    app: SearchApp,
    view: android.view.View? = null,
    from: androidx.compose.ui.geometry.Rect? = null,
) {
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    launcherApps.startMainActivity(app.component, Process.myUserHandle(), null, openOptions(context, view, from))
}

/** The search box: white outline, white Tinos text. */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    focus: FocusRequester = remember { FocusRequester() },
) {
    val keyboard = LocalSoftwareKeyboardController.current
    if (autoFocus) {
        LaunchedEffect(Unit) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontFamily = AppFont, fontSize = SEARCH_TEXT),
        cursorBrush = SolidColor(Color.White),
        // "Done" only closes the keyboard. Nothing ever opens without a tap.
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .border(1.dp, Color.White, RoundedCornerShape(28.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        decorationBox = { inner ->
            Box {
                if (query.isEmpty()) WhiteText("Search", SEARCH_TEXT, align = TextAlign.Start)
                inner()
            }
        },
    )
}

/**
 * Calls [onDrag] as soon as a finger drags up or down on this area (true = finger moved down).
 * Watches only; it does not stop the list from scrolling or taps from working.
 */
fun Modifier.onAnyVerticalDrag(onDrag: (down: Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var moved = 0f
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                .firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            moved += change.position.y - change.previousPosition.y
            if (abs(moved) > viewConfiguration.touchSlop) {
                onDrag(moved > 0)
                break
            }
        }
    }
}

/**
 * Matching app names, sitting just above the search box. Tap one to open it.
 * First scroll puts the keyboard away (what you typed stays).
 * Scrolling DOWN again, with the keyboard already gone, closes search (back to home),
 * unless the list still has names above to scroll back to.
 * Scrolling UP with the keyboard gone brings the keyboard back (unless there are more
 * names below to scroll to first).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SearchResults(
    results: List<SearchApp>,
    onOpen: (SearchApp, androidx.compose.ui.geometry.Rect?) -> Unit,
    onClose: () -> Unit,
    onShowKeyboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val list = rememberLazyListState()
    val keyboardUp by rememberUpdatedState(WindowInsets.isImeVisible)
    val close by rememberUpdatedState(onClose)
    val showKeyboard by rememberUpdatedState(onShowKeyboard)
    LazyColumn(
        state = list,
        modifier = modifier
            .fillMaxSize()
            .onAnyVerticalDrag { down ->
                when {
                    keyboardUp -> focusManager.clearFocus()
                    down && !list.canScrollBackward -> close()
                    !down && !list.canScrollForward -> showKeyboard()
                }
            },
        verticalArrangement = Arrangement.Bottom,
    ) {
        items(results, key = { it.component.flattenToString() }) { app ->
            var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
            WhiteText(
                app.label,
                RESULT_TEXT,
                align = TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { bounds = it.boundsInRoot() }
                    .pressShrink { onOpen(app, bounds) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }
}
