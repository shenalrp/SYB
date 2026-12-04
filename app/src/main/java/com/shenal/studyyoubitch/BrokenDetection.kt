package com.shenal.studyyoubitch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.edit

/**
 * Shenal's fallback rule: if Shorts detection breaks (usually after a YouTube update),
 * treat ALL of YouTube like the other blocked apps, and send a notification saying
 * it needs fixing. Saved, so it survives restarts. It clears itself when a new
 * version of Study You Bitch is installed (i.e. after the fix).
 */
class BrokenDetection(private val context: Context) {
    private val prefs = context.getSharedPreferences("blocker", Context.MODE_PRIVATE)

    /** Changes every time a new build is installed over the cable. */
    private val ourVersion: Long =
        context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            .lastUpdateTime

    val isBroken: Boolean
        get() = prefs.getBoolean("yt_broken", false) && prefs.getLong("yt_broken_ver", -1) == ourVersion

    fun markBroken() {
        if (isBroken) return
        prefs.edit {
            putBoolean("yt_broken", true)
            putLong("yt_broken_ver", ourVersion)
        }
        notifyBroken()
    }

    private fun notifyBroken() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Blocker problems", NotificationManager.IMPORTANCE_HIGH)
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Shorts detection is broken")
            .setContentText("YouTube probably updated. All of YouTube now uses sessions until this is fixed.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "YouTube probably updated and Study You Bitch can no longer see Shorts. " +
                    "Until it's fixed, ALL of YouTube uses sessions like Instagram. " +
                    "Open Claude Code and say: Shorts detection broke, fix it."
            ))
            .build()
        try {
            nm.notify(NOTIFICATION_ID, n)
        } catch (e: SecurityException) {
            // Notifications not allowed; the YouTube fallback still applies.
        }
    }

    private companion object {
        const val CHANNEL = "blocker_problems"
        const val NOTIFICATION_ID = 7
    }
}
