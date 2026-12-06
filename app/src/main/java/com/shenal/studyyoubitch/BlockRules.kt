package com.shenal.studyyoubitch

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate

/**
 * The blocker's rules (all decided by Shenal, see the brief, section 4).
 * Everything is saved to storage, so a restart or reboot can't reset it.
 */
object BlockRules {
    /** The blocked apps. YouTube is handled separately later (Shorts only, build step 7). */
    val BLOCKED_APPS = setOf(
        "com.instagram.android",                       // Instagram
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", // TikTok (two regional versions)
        "com.facebook.katana", "com.facebook.lite",    // Facebook (Messenger stays free)
        "com.twitter.android",                         // X
    )

    const val SESSION_MS = 5 * 60 * 1000L     // 5-minute sessions
    const val LOCKOUT_MS = 30 * 60 * 1000L    // 30-minute lockout after each session
    const val SESSIONS_PER_DAY = 20           // shared across all blocked apps, resets at midnight

    // Breaks (added Dec 6): 30 minutes of using ANY app freely, twice a day (commute, work break).
    // A break does not count toward the 20 and has no lockout after it.
    const val BREAK_MS = 30 * 60 * 1000L
    const val BREAKS_PER_DAY = 2
}

/** What the blocker should do right now when a blocked app is open. */
sealed interface BlockState {
    /** A session is running: let the app through. */
    data class InSession(val endsAt: Long) : BlockState
    /** A 30-minute break is running: everything is free. */
    data class InBreak(val endsAt: Long) : BlockState
    /** Locked for 30 minutes after a session. */
    data class LockedOut(val until: Long, val used: Int) : BlockState
    /** All 20 used today. */
    data class AllUsed(val used: Int) : BlockState
    /** Free to start a session: show the Start Session button. */
    data class CanStart(val used: Int) : BlockState
}

/** Saved blocker state: survives app restarts and phone reboots. */
class BlockStore(context: Context) {
    private val prefs = context.getSharedPreferences("blocker", Context.MODE_PRIVATE)

    var sessionEndsAt: Long
        get() = prefs.getLong("session_end", 0L)
        private set(v) = prefs.edit { putLong("session_end", v) }

    var lockoutUntil: Long
        get() = prefs.getLong("lockout_until", 0L)
        private set(v) = prefs.edit { putLong("lockout_until", v) }

    /** Sessions used today. Rolls back to 0 at midnight. */
    val usedToday: Int
        get() = if (prefs.getString("used_day", null) == today()) prefs.getInt("used", 0) else 0

    /** Breaks used today. Rolls back to 0 at midnight. */
    val breaksUsedToday: Int
        get() = if (prefs.getString("breaks_day", null) == today()) prefs.getInt("breaks_used", 0) else 0

    val breaksLeft: Int get() = (BlockRules.BREAKS_PER_DAY - breaksUsedToday).coerceAtLeast(0)

    /** Tapped "Take a break". 30 free minutes; the session count and any lockout are untouched. */
    fun startBreak(now: Long = System.currentTimeMillis()) {
        if (breaksLeft <= 0) return
        prefs.edit {
            putLong("break_end", now + BlockRules.BREAK_MS)
            putString("breaks_day", today())
            putInt("breaks_used", breaksUsedToday + 1)
        }
    }

    fun state(now: Long = System.currentTimeMillis()): BlockState = when {
        now < sessionEndsAt -> BlockState.InSession(sessionEndsAt)
        now < prefs.getLong("break_end", 0L) -> BlockState.InBreak(prefs.getLong("break_end", 0L))
        now < lockoutUntil -> BlockState.LockedOut(lockoutUntil, usedToday)
        usedToday >= BlockRules.SESSIONS_PER_DAY -> BlockState.AllUsed(usedToday)
        else -> BlockState.CanStart(usedToday)
    }

    /** Tapped "Start Session". Uses one of today's sessions; lockout starts when it ends. */
    fun startSession(now: Long = System.currentTimeMillis()) {
        val end = now + BlockRules.SESSION_MS
        prefs.edit {
            putLong("session_end", end)
            putLong("lockout_until", end + BlockRules.LOCKOUT_MS)
            putString("used_day", today())
            putInt("used", usedToday + 1)
        }
    }

    private fun today() = LocalDate.now().toString()
}
