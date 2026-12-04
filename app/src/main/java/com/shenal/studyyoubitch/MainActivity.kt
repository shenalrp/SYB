package com.shenal.studyyoubitch

import android.Manifest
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parents = ParentStore(this)

        // Black bars with white status-bar icons; the status bar itself is left alone.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        // Back does nothing on a home screen.
        onBackPressedDispatcher.addCallback(this) { }

        setContent {
            HomeScreen(
                allApps = allApps,
                homePresses = homePresses,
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
}
