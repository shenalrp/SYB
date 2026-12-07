package com.shenal.studyyoubitch

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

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
    private lateinit var quiz: QuizUi
    private val handler = Handler(Looper.getMainLooper())

    /** The app currently on screen (package name). */
    private var foreground: String? = null

    /** Cache: is this (package, class) a real app screen (an Activity)? */
    private val isActivityCache = HashMap<String, Boolean>()

    /** True while YouTube is showing a Short, or Chrome is on a blocked website. */
    private var contentBlocked = false
    private lateinit var broken: BrokenDetection
    private var brokenSince = 0L

    override fun onServiceConnected() {
        instance = this
        store = BlockStore(this)
        ui = BlockerUi(this)
        quiz = QuizUi(this)
        broken = BrokenDetection(this)
        refresh() // e.g. after a reboot mid-session, bring the pill straight back
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val cls = event.className?.toString()
                // Only count real app screens. This ignores the keyboard, the notification shade,
                // pop-ups, and our own overlays, so pulling down the shade can't sneak you past.
                if (cls != null && isActivity(pkg, cls)) {
                    if (pkg != foreground) contentBlocked = false
                    foreground = pkg
                    refresh()
                }
                if (pkg == foreground) scheduleContentCheck()
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                if (pkg == foreground) scheduleContentCheck()
        }
    }

    // ---- Looking inside YouTube and Chrome (at most ~4 times a second) ----

    private var checkQueued = false
    private val contentCheck = Runnable {
        checkQueued = false
        checkContent()
    }

    private fun scheduleContentCheck(delayMs: Long = 250) {
        if (foreground != ScreenReader.YOUTUBE && foreground != ScreenReader.CHROME) return
        if (checkQueued) return
        checkQueued = true
        handler.postDelayed(contentCheck, delayMs)
    }

    private fun checkContent() {
        val pkg = foreground ?: return
        val root = rootOf(pkg) ?: return
        val was = contentBlocked
        when (pkg) {
            ScreenReader.YOUTUBE -> {
                val yt = ScreenReader.checkYouTube(root)
                contentBlocked = yt.shortsShowing
                if (yt.looksBroken) {
                    // Must look broken for 3 seconds straight (not just a screen still loading).
                    val now = System.currentTimeMillis()
                    if (brokenSince == 0L) brokenSince = now
                    if (now - brokenSince > 3000) broken.markBroken()
                    else scheduleContentCheck(1000)
                } else {
                    brokenSince = 0L
                }
            }
            ScreenReader.CHROME -> contentBlocked = ScreenReader.chromeOnBlockedSite(root)
        }
        if (contentBlocked != was || broken.isBroken) refresh()
    }

    /** The on-screen contents of [pkg]'s window (even with our overlay on top). */
    private fun rootOf(pkg: String): AccessibilityNodeInfo? =
        windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName == pkg }?.root
            ?: rootInActiveWindow?.takeIf { it.packageName == pkg }

    /** Is the thing on screen right now something that needs a session? */
    private fun inBlockedThing(): Boolean {
        val pkg = foreground ?: return false
        return pkg in BlockRules.BLOCKED_APPS ||
            contentBlocked ||
            (pkg == ScreenReader.YOUTUBE && broken.isBroken) // fallback: all of YouTube
    }

    /** Decides what should be on screen right now, based on the rules. */
    private fun refresh() {
        val state = store.state()
        val inBlockedApp = inBlockedThing()

        if (state is BlockState.InSession) {
            quiz.hide()
            ui.hideBlock()
            ui.showPill() // everywhere, until the session ends
            startTicking()
        } else if (state is BlockState.InBreak) {
            // Break: no pill (Shenal's choice, Dec 6). Notifications at 5 and 1 minute left instead.
            quiz.hide()
            ui.hideBlock()
            ui.hidePill()
            scheduleBreakAlerts(state.endsAt)
        } else {
            ui.hidePill()
            if (inBlockedApp) {
                ui.showBlock(
                    state, store.breaksLeft,
                    onStart = ::startSession, onHome = ::goHome, onEmergency = ::startQuiz, onBreak = ::startBreak,
                )
                startTicking() // keeps the "Next window in" countdown live
            } else {
                quiz.hide() // left the blocked app (e.g. pressed Home) mid-quiz
                ui.hideBlock()
            }
        }
    }

    private fun startSession() {
        store.startSession()
        refresh()
    }

    /** 30 free minutes. Not a session: no count, no lockout after. */
    private fun startBreak() {
        store.startBreak()
        refresh()
    }

    /** Emergency unlock: 5 questions on top of the block screen. Passing = a normal 5-minute
     *  session (counts toward the 20, even past 20, and the 30-minute lockout follows). */
    private fun startQuiz() {
        quiz.show(
            onPass = { quiz.hide(); startSession() },
            onCancel = { quiz.hide() },
        )
    }

    /** "Go back": leave a blocked app to the home screen; leave Shorts / a blocked site by going back. */
    private fun goHome() {
        ui.hideBlock()
        val wholeApp = foreground in BlockRules.BLOCKED_APPS ||
            (foreground == ScreenReader.YOUTUBE && broken.isBroken)
        performGlobalAction(if (wholeApp) GLOBAL_ACTION_HOME else GLOBAL_ACTION_BACK)
        contentBlocked = false
        scheduleContentCheck(500) // if we're still on Shorts / the site, the block comes back
    }

    // ---- Ticking: updates the pill ~30 times a second, and ends sessions on time ----

    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val state = store.state(now)
            when {
                state is BlockState.InSession -> ui.updatePill(state.endsAt - now)
                state is BlockState.InBreak -> {}                 // breaks have no pill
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

    // ---- Break alerts: "5 minutes left", "1 minute left", then back to normal ----

    private val fiveMinAlert = Runnable { breakNotice("5 minutes of your break left") }
    private val oneMinAlert = Runnable { breakNotice("1 minute of your break left") }
    private val breakEnd = Runnable {
        if (inBlockedThing()) {            // break over while in a blocked app: back home
            performGlobalAction(GLOBAL_ACTION_HOME)
            contentBlocked = false
        }
        refresh()
    }

    /** Sets the timers for a break ending at [endsAt]. Safe to call again (e.g. after a reboot). */
    private fun scheduleBreakAlerts(endsAt: Long) {
        listOf(fiveMinAlert, oneMinAlert, breakEnd).forEach(handler::removeCallbacks)
        val now = System.currentTimeMillis()
        fun at(time: Long, r: Runnable) { if (time > now) handler.postDelayed(r, time - now) }
        at(endsAt - 5 * 60_000, fiveMinAlert)
        at(endsAt - 60_000, oneMinAlert)
        handler.postDelayed(breakEnd, (endsAt - now).coerceAtLeast(0) + 200)
    }

    private fun breakNotice(text: String) {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(
            android.app.NotificationChannel("breaks", "Break reminders", android.app.NotificationManager.IMPORTANCE_HIGH)
        )
        val n = androidx.core.app.NotificationCompat.Builder(this, "breaks")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Break")
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .build()
        try { nm.notify(BREAK_NOTIFICATION_ID, n) } catch (e: SecurityException) { }
    }

    /** Time's up: kick out to the home screen if a blocked app is open; 30-minute lockout starts. */
    private fun sessionOver() {
        ui.hidePill()
        if (inBlockedThing()) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            contentBlocked = false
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
        if (::ui.isInitialized) { ui.hidePill(); ui.hideBlock(); quiz.hide() }
        instance = null
        return super.onUnbind(intent)
    }

    companion object {
        private const val BREAK_NOTIFICATION_ID = 8
        private var instance: PhoneService? = null

        /** True if Shenal has switched the service on. */
        val isOn: Boolean get() = instance != null

        /** Same as pressing the power button. Returns false if the service is off. */
        fun screenOff(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) ?: false

        /** Pulls down the notification panel, same as swiping down from the top edge. */
        fun showNotifications(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) ?: false
    }
}
