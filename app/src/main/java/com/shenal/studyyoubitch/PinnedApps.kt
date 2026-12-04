package com.shenal.studyyoubitch

// Which apps appear on the home screen, in order.
// Each entry is the app's package name (its internal ID on the phone).

/** Screen 1 app logos, left to right, top to bottom. */
val SCREEN_ONE_APPS = listOf(
    // Row 1
    "com.google.android.apps.walletnfcrel",   // Wallet
    "com.google.android.apps.maps",           // Google Maps
    "com.google.android.gm",                  // Gmail
    "com.d2l.brightspace.student.android",    // Pulse
    "com.discord",                            // Discord
    // Row 2
    "com.anthropic.claude",                   // Claude
    "com.sec.android.gallery3d",              // Gallery
    "com.whatsapp",                           // WhatsApp
    "com.sec.android.app.myfiles",            // Files
    "com.samsung.android.app.notes",          // Notes
)

/** Bottom bar, shown on both screens. */
val BOTTOM_BAR_APPS = listOf(
    "com.google.android.apps.messaging",      // Messages
    "com.samsung.android.dialer",             // Phone
    "com.android.settings",                   // Settings
    "com.sec.android.app.clockpackage",       // Clock
    "com.sec.android.app.camera",             // Camera
)
