package com.shenal.studyyoubitch

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

/**
 * Study You Bitch's Accessibility Service. Android starts it automatically at boot
 * (once Shenal has switched it on), so the blocker comes back after every restart.
 *
 * It does two jobs:
 *  - double-tap to sleep (screenOff)
 *  - the blocker: watches which app is open and shows the block screen / timer pill
 */
class PhoneService : AccessibilityService() {

    private lateinit var store: BlockStore
    private lateinit var ui: BlockerUi
    private val handler = Handler(Looper.getMainLooper())

    /** The app currently on screen (package name). */
    private var foreground: String? = null

    /** Cache: is this (package, class) a real app screen (an Activity)? */
    private val isActivityCache = HashMap<String, Boolean>()

    override fun onServiceConnected() {
        instance = this
        store = BlockStore(this)
        ui = BlockerUi(this)
        refresh() // e.g. after a reboot mid-session, bring the pill straight back
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        // Only count real app screens. This ignores the keyboard, the notification shade,
        // pop-ups, and our own overlays, so pulling down the shade can't sneak you past.
        if (!isActivity(pkg, cls)) return
        foreground = pkg
        refresh()
    }

    /** Decides what should be on screen right now, based on the rules. */
    private fun refresh() {
        val state = store.state()
        val inBlockedApp = foreground in BlockRules.BLOCKED_APPS

        if (state is BlockState.InSession) {
            ui.hideBlock()
            ui.showPill() // everywhere, until the session ends
            startTicking()
        } else {
            ui.hidePill()
            if (inBlockedApp) {
                ui.showBlock(state, onStart = ::startSession, onHome = ::goHome)
                startTicking() // keeps the "Next window in" countdown live
            } else {
                ui.hideBlock()
            }
        }
    }

    private fun startSession() {
        store.startSession()
        refresh()
    }

    private fun goHome() {
        ui.hideBlock()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    // ---- Ticking: updates the pill ~30 times a second, and ends sessions on time ----

    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val state = store.state(now)
            when {
                state is BlockState.InSession -> ui.updatePill(state.endsAt - now)
                ui.isPillShowing -> sessionOver()                 // the session just ran out
                state is BlockState.LockedOut -> ui.updateLockCountdown(state.until)
                else -> refresh()                                 // e.g. lockout just ended
            }
            if (ui.isPillShowing || ui.isBlockShowing) handler.postDelayed(this, 33)
            else ticking = false
        }
    }

    private fun startTicking() {
        if (ticking) return
        ticking = true
        handler.post(tick)
    }

    /** Time's up: kick out to the home screen if a blocked app is open; 30-minute lockout starts. */
    private fun sessionOver() {
        ui.hidePill()
        if (foreground in BlockRules.BLOCKED_APPS) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
        refresh()
    }

    private fun isActivity(pkg: String, cls: String): Boolean = isActivityCache.getOrPut("$pkg/$cls") {
        try {
            packageManager.getActivityInfo(ComponentName(pkg, cls), PackageManager.ComponentInfoFlags.of(0))
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(tick)
        ticking = false
        if (::ui.isInitialized) { ui.hidePill(); ui.hideBlock() }
        instance = null
        return super.onUnbind(intent)
    }

    companion object {
        private var instance: PhoneService? = null

        /** True if Shenal has switched the service on. */
        val isOn: Boolean get() = instance != null

        /** Same as pressing the power button. Returns false if the service is off. */
        fun screenOff(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) ?: false
    }
}
