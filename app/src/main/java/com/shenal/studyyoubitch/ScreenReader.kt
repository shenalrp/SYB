package com.shenal.studyyoubitch

import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads what's on screen inside YouTube and Chrome, to spot Shorts and blocked websites.
 * Web analogy: like document.querySelector('#reel_watch_player') on the app's screen.
 *
 * These names come from the apps themselves (checked on Shenal's phone, Dec 4).
 * If YouTube or Chrome rename them in an update, detection can break and needs patching.
 */
object ScreenReader {
    const val YOUTUBE = "com.google.android.youtube"
    const val CHROME = "com.android.chrome"

    /** Parts of the screen that only exist while a Short is playing. */
    private val SHORTS_PLAYER_IDS = listOf(
        "$YOUTUBE:id/reel_watch_player",
        "$YOUTUBE:id/reel_recycler",
        "$YOUTUBE:id/reel_player_page_container",
    )
    private const val YT_BOTTOM_BAR_ID = "$YOUTUBE:id/pivot_bar"
    private const val CHROME_URL_BAR_ID = "$CHROME:id/url_bar"

    /** Websites blocked in Chrome (and all their sub-sites like m. or www.). */
    private val BLOCKED_SITES = listOf(
        "instagram.com", "tiktok.com", "facebook.com", "fb.com", "x.com", "twitter.com",
    )

    // ---------------- YouTube ----------------

    data class YouTubeCheck(val shortsShowing: Boolean, val looksBroken: Boolean)

    fun checkYouTube(root: AccessibilityNodeInfo): YouTubeCheck {
        val shorts = SHORTS_PLAYER_IDS.any { id ->
            root.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser }
        }
        // Signs that YouTube changed its insides and we can no longer see Shorts:
        //  (a) the "Shorts" tab is selected, but no Shorts player found, or
        //  (b) the Home/Shorts tabs are on screen but the bottom bar's name changed.
        val shortsTab = root.findAccessibilityNodeInfosByText("Shorts")
            .firstOrNull { it.contentDescription?.toString() == "Shorts" }
        val homeTab = root.findAccessibilityNodeInfosByText("Home")
            .any { it.contentDescription?.toString() == "Home" }
        val bottomBarFound = root.findAccessibilityNodeInfosByViewId(YT_BOTTOM_BAR_ID).isNotEmpty()
        val broken = (shortsTab?.isSelected == true && !shorts) ||
            (shortsTab != null && homeTab && !bottomBarFound)
        return YouTubeCheck(shorts, broken)
    }

    // ---------------- Chrome ----------------

    /** True if Chrome is showing a blocked website. Ignores the bar while you're typing in it. */
    fun chromeOnBlockedSite(root: AccessibilityNodeInfo): Boolean {
        val bar = root.findAccessibilityNodeInfosByViewId(CHROME_URL_BAR_ID).firstOrNull() ?: return false
        if (bar.isFocused) return false
        return isBlockedUrl(bar.text?.toString() ?: return false)
    }

    /** "m.youtube.com/shorts/abc" -> blocked; "youtube.com/watch?v=..." -> free. */
    fun isBlockedUrl(raw: String): Boolean {
        val url = raw.trim().lowercase().removePrefix("https://").removePrefix("http://")
        if (url.isEmpty() || url.contains(' ')) return false // a search, not a website
        val host = url.substringBefore('/').substringBefore('?').substringBefore(':')
        val path = url.removePrefix(host)
        fun onSite(site: String) = host == site || host.endsWith(".$site")
        if (BLOCKED_SITES.any(::onSite)) return true
        return onSite("youtube.com") && path.startsWith("/shorts")
    }
}
