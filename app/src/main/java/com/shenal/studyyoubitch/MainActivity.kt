package com.shenal.studyyoubitch

import android.Manifest
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread

/**
 * The home screen app. Android shows this when Home is pressed (once it is set as default home).
 * Web analogy: this is index.html plus the main JS that wires up the buttons.
 */
class MainActivity : ComponentActivity() {

    private lateinit var parents: ParentStore
    private var namesVersion by mutableIntStateOf(0)   // bump to redraw Mom/Dad names
    private var homePresses by mutableIntStateOf(0)    // bump when Home is pressed
    private var allApps by mutableStateOf(emptyList<SearchApp>())
    private var pickingFor: Parent? = null
    private var afterPermissions: (() -> Unit)? = null

    private val pickContact = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        val p = pickingFor ?: return@registerForActivityResult
        pickingFor = null
        if (uri != null) {
            parents.save(p, uri)
            namesVersion++
        }
    }

    private val askPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val action = afterPermissions
            afterPermissions = null
            if (result.values.all { it }) action?.invoke()
            else toast("Mom and Dad need Contacts and Phone permission")
        }

    // ---------- Widgets ----------
    // Web analogy: an AppWidgetHost is like a page that embeds other sites in iframes.
    private lateinit var widgetHost: AppWidgetHost
    private lateinit var widgetStore: WidgetStore
    private lateinit var widgetUi: WidgetUi
    private var pendingWidget: Pair<WidgetSlot, Int>? = null  // (spot, widget id) being set up

    /** Android's "Allow Study You Bitch to create widgets?" pop-up. */
    private val askBindWidget =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val (slot, id) = pendingWidget ?: return@registerForActivityResult
            if (result.resultCode == RESULT_OK) configureOrFinish(slot, id)
            else cancelWidget(id)
        }

    private fun addWidget(slot: WidgetSlot) {
        val awm = AppWidgetManager.getInstance(this)
        if (awm.installedProviders.none { it.provider == slot.provider }) {
            toast("${slot.label} widget not found on this phone")
            return
        }
        val id = widgetHost.allocateAppWidgetId()
        pendingWidget = slot to id
        if (awm.bindAppWidgetIdIfAllowed(id, slot.provider)) {
            configureOrFinish(slot, id)
        } else {
            askBindWidget.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, slot.provider)
            )
        }
    }

    /** Some widgets have a set-up screen first (e.g. which birthday to count down to). */
    private fun configureOrFinish(slot: WidgetSlot, id: Int) {
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
        val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure != null && !optional) {
            pendingWidget = slot to id
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQUEST_CONFIGURE_WIDGET, null)
            } catch (e: Exception) {
                finishWidget(slot, id) // set-up screen would not open; show the widget anyway
            }
        } else {
            finishWidget(slot, id)
        }
    }

    @Deprecated("Widget set-up screens still report back this way")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONFIGURE_WIDGET) return
        val (slot, id) = pendingWidget ?: return
        if (resultCode == RESULT_OK) finishWidget(slot, id) else cancelWidget(id)
    }

    private fun finishWidget(slot: WidgetSlot, id: Int) {
        pendingWidget = null
        widgetStore.id(slot)?.let { old -> if (old != id) widgetHost.deleteAppWidgetId(old) }
        widgetStore.setId(slot, id)
        widgetUi.ids[slot] = id
    }

    private fun cancelWidget(id: Int) {
        pendingWidget = null
        widgetHost.deleteAppWidgetId(id)
    }

    private fun removeWidget(slot: WidgetSlot) {
        widgetStore.id(slot)?.let { widgetHost.deleteAppWidgetId(it) }
        widgetStore.setId(slot, null)
        widgetUi.ids.remove(slot)
    }

    private fun resizeWidget(slot: WidgetSlot, deltaDp: Int) {
        val h = (widgetStore.heightDp(slot) + deltaDp).coerceIn(40, 600)
        widgetStore.setHeightDp(slot, h)
        widgetUi.heights[slot] = h
    }

    override fun onStart() {
        super.onStart()
        widgetHost.startListening() // widgets update live while the home screen is visible
    }

    override fun onStop() {
        super.onStop()
        widgetHost.stopListening()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parents = ParentStore(this)

        widgetHost = AppWidgetHost(this, WIDGET_HOST_ID)
        widgetStore = WidgetStore(this)
        widgetUi = WidgetUi(
            host = widgetHost,
            ids = mutableStateMapOf<WidgetSlot, Int>().apply {
                WidgetSlot.entries.forEach { s -> widgetStore.id(s)?.let { put(s, it) } }
            },
            heights = mutableStateMapOf<WidgetSlot, Int>().apply {
                WidgetSlot.entries.forEach { s -> put(s, widgetStore.heightDp(s)) }
            },
            onAdd = ::addWidget,
            onResize = ::resizeWidget,
            onRemove = ::removeWidget,
        )

        // Black bars with white status-bar icons; the status bar itself is left alone.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        // Ask once for notifications (used to warn if Shorts detection breaks).
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }

        // Back does nothing on a home screen.
        onBackPressedDispatcher.addCallback(this) { }

        setContent {
            HomeScreen(
                allApps = allApps,
                homePresses = homePresses,
                widgets = widgetUi,
                parentName = { p -> namesVersion.let { parents.displayName(p) } },
                onParentTap = ::onParentTap,
                onParentLongPress = { p -> withPermissions { pick(p) } },
            )
        }
    }

    /** Every time the home screen comes back, refresh the app list (catches new installs). */
    override fun onResume() {
        super.onResume()
        thread {
            val apps = loadAllApps(this)
            runOnUiThread { allApps = apps }
        }
    }

    /** Android calls this when Home is pressed while the home screen is already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homePresses++
    }

    /** Tap: first time, choose the contact. After that, call straight away. */
    private fun onParentTap(p: Parent) = withPermissions {
        if (parents.lookupUri(p) == null) {
            pick(p)
            return@withPermissions
        }
        val number = parents.currentNumber(p)
        if (number == null) toast("No number found for ${parents.displayName(p)}. Long-press to choose again.")
        else callNow(this, number)
    }

    private fun pick(p: Parent) {
        pickingFor = p
        toast("Choose ${p.placeholder}")
        pickContact.launch(null)
    }

    private fun withPermissions(action: () -> Unit) {
        val needed = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        if (needed.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            action()
        } else {
            afterPermissions = action
            askPermissions.launch(needed)
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private companion object {
        const val WIDGET_HOST_ID = 2026
        const val REQUEST_CONFIGURE_WIDGET = 1
    }
}
