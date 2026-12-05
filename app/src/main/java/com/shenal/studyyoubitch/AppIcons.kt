package com.shenal.studyyoubitch

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Process
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** One app the launcher can show: its ID, its name, and its white logo (if it has one). */
data class LauncherApp(
    val packageName: String,
    val label: String,
    val whiteLogo: ImageBitmap?,   // null = the app has no built-in one-colour icon
)

/**
 * Looks up an installed app and builds its white logo.
 * Returns null if the app is not installed.
 */
fun loadApp(context: Context, packageName: String, sizePx: Int): LauncherApp? {
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val activity = launcherApps
        .getActivityList(packageName, Process.myUserHandle())
        .firstOrNull() ?: return null

    // Read the app's ORIGINAL icon file. (Samsung's ready-made icons hide the one-colour version.)
    val info = activity.activityInfo
    val iconRes = info.iconResource.takeIf { it != 0 } ?: info.applicationInfo.icon
    val icon = try {
        context.packageManager.getResourcesForApplication(info.applicationInfo)
            .getDrawableForDensity(iconRes, context.resources.displayMetrics.densityDpi, null)
    } catch (e: Exception) {
        null
    } ?: activity.getIcon(0)
    // Android 13+ apps can ship a one-colour ("monochrome") version of their icon.
    // If not (e.g. Pulse), use the icon's front layer: usually the logo on a see-through background.
    val adaptive = icon as? AdaptiveIconDrawable
    val usingFrontLayer = adaptive?.monochrome == null
    val mono = adaptive?.monochrome ?: adaptive?.foreground
    val whiteLogo = mono?.let { drawable ->
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val d = drawable.mutate()
        // Paint every visible pixel pure white.
        d.colorFilter = PorterDuffColorFilter(android.graphics.Color.WHITE, PorterDuff.Mode.SRC_IN)
        // Adaptive icon layers are 1.5x bigger than the visible part, so spill them over the edges.
        // Front-layer logos (Pulse) are drawn bigger by their apps, so shrink them to ~80%.
        val overflow = if (usingFrontLayer) sizePx / 10 else sizePx / 4
        d.setBounds(-overflow, -overflow, sizePx + overflow, sizePx + overflow)
        d.draw(canvas)
        bitmap.asImageBitmap()
    }
    return LauncherApp(packageName, activity.label.toString(), whiteLogo)
}

/** Opens an app, zooming out of the tapped spot [from] (inside [view]). */
fun openApp(
    context: Context,
    packageName: String,
    view: android.view.View? = null,
    from: androidx.compose.ui.geometry.Rect? = null,
) {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent, openOptions(context, view, from))
}
