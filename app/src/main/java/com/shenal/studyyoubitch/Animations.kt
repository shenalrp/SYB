package com.shenal.studyyoubitch

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.StateListAnimator
import android.app.ActivityOptions
import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Quick animations (added Dec 5, Shenal asked for all four kinds):
 *  - tap feedback: things shrink a little while pressed
 *  - opening apps: the app zooms out of the icon / name you tapped
 *  - search pop-up and block screen / quiz fade in (in HomeScreen, BlockerUi, QuizUi)
 */

/** Tap (and optional long-press) that shrinks the thing slightly while the finger is down. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressShrink(
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, tween(100), label = "press")
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(
            interactionSource = source,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
}

/**
 * Opening animation: the app grows out of [from] (the tapped spot, in [view]'s coordinates).
 * Without a spot, it opens with no animation, like before.
 */
fun openOptions(context: Context, view: View?, from: Rect?): Bundle {
    val options = if (view != null && from != null && !from.isEmpty) {
        ActivityOptions.makeScaleUpAnimation(
            view, from.left.toInt(), from.top.toInt(), from.width.toInt(), from.height.toInt(),
        )
    } else {
        ActivityOptions.makeCustomAnimation(context, 0, 0)
    }
    return options.toBundle()
}

/** Classic-view version of the tap shrink, for the block screen and quiz buttons. */
fun View.shrinkWhenPressed() {
    fun scaleTo(s: Float) = ObjectAnimator.ofPropertyValuesHolder(
        this,
        PropertyValuesHolder.ofFloat(View.SCALE_X, s),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, s),
    ).setDuration(90)
    stateListAnimator = StateListAnimator().apply {
        addState(intArrayOf(android.R.attr.state_pressed), scaleTo(0.94f))
        addState(intArrayOf(), scaleTo(1f))
    }
}

/** Quick fade-in (and tiny grow) for overlays when they appear. */
fun View.fadeIn(durationMs: Long = 160, grow: Boolean = false) {
    alpha = 0f
    if (grow) { scaleX = 0.96f; scaleY = 0.96f }
    animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(durationMs).start()
}
