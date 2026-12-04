package com.shenal.studyyoubitch

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Study You Bitch's Accessibility Service.
 * Right now it does one thing: turn the screen off when the home screen is double-tapped.
 * Later (build step 6) the blocker will live here too, so Shenal only switches it on once.
 *
 * Android only lets an app turn the screen off like the power button does if the user
 * switches this on in Settings > Accessibility. It is off until he does.
 */
class PhoneService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Nothing yet. The blocker will watch which app is open here.
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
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
