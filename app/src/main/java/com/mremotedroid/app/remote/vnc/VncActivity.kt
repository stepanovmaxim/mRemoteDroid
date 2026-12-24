package com.mremotedroid.app.remote.vnc

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CoroutineScope
import com.mremotedroid.app.launch.EmbeddedRdpLauncher
import com.mremotedroid.app.data.db.NodeEntity
import com.freerdp.freerdpcore.presentation.SessionIntents
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.freerdp.freerdpcore.R as CoreR
import com.freerdp.freerdpcore.presentation.KeyPanel
import com.freerdp.freerdpcore.presentation.KeyPanel.Key
import com.mremotedroid.app.R
import com.mremotedroid.app.remote.RemoteSessions
import com.mremotedroid.app.remote.SessionUi
import com.mremotedroid.app.remote.StickyModifiers
import kotlinx.coroutines.launch

/** The window of one VNC session: the remote desktop plus extra keys. */
class VncActivity : ComponentActivity(), VncView.Listener {

    private lateinit var vncView: VncView
    private lateinit var status: TextView
    private lateinit var statusBox: LinearLayout
    private lateinit var reconnect: android.view.View
    private val current = MutableStateFlow<VncSession?>(null)
    private val session: VncSession? get() = current.value
    private var promptDialog: AlertDialog? = null
    private lateinit var keyPanel: KeyPanel
    private val modifiers = StickyModifiers { keyPanel }
    private var imeShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // black window: light system bar icons
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))

        val tag = intent.dataString
        val existing = RemoteSessions.find(tag) as? VncSession
        val s = existing ?: run {
            val (node, login) = RemoteSessions.takePending(intent.getStringExtra(RemoteSessions.EXTRA_PENDING))
                ?: run { finish(); return }
            createSession(node, login, tag!!)
        }
        current.value = s

        setContentView(buildLayout())
        s.view = vncView
        if (existing == null) s.connect()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() =
                SessionUi.confirmDisconnect(this@VncActivity, session?.state?.value !is VncSession.State.Ended) { closeSession() }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                current.collectLatest { s -> if (s != null) coroutineScope { follow(s) } }
            }
        }
    }

    private fun CoroutineScope.follow(s: VncSession) {
        launch { s.prompt.collect { promptDialog = SessionUi.showPrompt(this@VncActivity, s, it, promptDialog) } }
        launch {
            s.state.collect { state ->
                statusBox.visibility = if (state is VncSession.State.Connected) android.view.View.GONE
                else android.view.View.VISIBLE
                reconnect.visibility = if (state is VncSession.State.Ended) android.view.View.VISIBLE
                else android.view.View.GONE
                status.text = when (state) {
                    VncSession.State.Connecting -> getString(R.string.remote_connecting, s.title)
                    VncSession.State.Connected -> ""
                    is VncSession.State.Ended -> {
                        RemoteSessions.unregister(this@VncActivity, s)
                        state.message
                    }
                }
            }
        }
        launch {
            s.serverClipboard.collect { text ->
                if (!text.isNullOrEmpty()) {
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("vnc", text))
                    s.serverClipboard.value = null
                }
            }
        }
    }

    private fun createSession(node: NodeEntity, login: EmbeddedRdpLauncher.Login, tag: String) = VncSession(
        context = this,
        nodeId = node.id,
        title = node.name.ifBlank { node.hostname },
        tag = tag,
        host = node.hostname,
        port = if (node.port in 1..65535) node.port else 5900,
        username = login.username,
        password = login.password,
        tunnelTarget = login.tunnel
    ).also {
        it.origin = node to login
        RemoteSessions.register(this, it, RemoteSessions.intent(this, VncActivity::class.java, tag))
    }

    /** Opens an ended session again in the same window. */
    private fun connectAgain() {
        val old = session ?: return
        val (node, login) = old.origin ?: return
        old.view = null
        val s = createSession(node, login, old.tag)
        s.view = vncView
        current.value = s
        s.connect()
    }

    private fun buildLayout(): android.view.View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        val frame = FrameLayout(this)
        vncView = VncView(this).apply {
            listener = this@VncActivity
            isFocusable = true
            isFocusableInTouchMode = true
            keepScreenOn = SessionIntents.isKeepScreenOn(this@VncActivity)
        }
        frame.addView(vncView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            textSize = 16f
            setPadding(SessionUi.dp(this@VncActivity, 24), 0, SessionUi.dp(this@VncActivity, 24), 0)
        }
        reconnect = SessionUi.reconnectButton(this) { connectAgain() }
        statusBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            // readable over the last picture of an ended session
            setBackgroundColor(0xB0000000.toInt())
            addView(status)
            addView(reconnect, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = SessionUi.dp(this@VncActivity, 16) })
        }
        frame.addView(statusBox, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        keyPanel = KeyPanel(this).apply {
            setKeys(
                KeyPanel.desktopMainKeys(), KeyPanel.desktopTabs(this@VncActivity),
                listOf(
                    Key.action(ACTION_FIT, CoreR.drawable.ic_session_fit, CoreR.string.menu_fit_screen),
                    Key.action(ACTION_CLIPBOARD, R.drawable.ic_key_paste, R.string.vnc_send_clipboard)
                ),
                panelListener
            )
        }
        root.addView(keyPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            // both would leave no room for the session
            val ime = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (ime && !imeShown) keyPanel.setExpanded(false)
            imeShown = ime
            WindowInsetsCompat.CONSUMED
        }
        return root
    }

    private val panelListener = object : KeyPanel.Listener {
        override fun onPanelKey(keyCode: Int) = onTyped(Keysyms.forKeyCode(keyCode))

        override fun onPanelText(character: Char) = onTyped(Keysyms.forChar(character.code))

        override fun onPanelModifier(keyCode: Int) = modifiers.tap(keyCode)

        override fun onPanelCombo(keyCodes: IntArray) {
            val s = session ?: return
            val keys = keyCodes.map { Keysyms.forPanelKey(it) }
            keys.forEach { s.key(it, true) }
            keys.reversed().forEach { s.key(it, false) }
            modifiers.keySent()
        }

        override fun onPanelAction(action: Int) = when (action) {
            KeyPanel.ACTION_KEYBOARD -> toggleKeyboard()
            ACTION_FIT -> vncView.resetZoom()
            else -> sendClipboard()
        }

        override fun onPanelExpand(expand: Boolean) {
            if (expand) hideKeyboard()
            keyPanel.setExpanded(expand)
        }
    }

    /** Puts the phone's clipboard on the server's clipboard (paste it there with Ctrl+V). */
    private fun sendClipboard() {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return
        val text = clip.getItemAt(0)?.coerceToText(this)?.toString() ?: return
        session?.sendClipboard(text)
        android.widget.Toast.makeText(this, R.string.vnc_clipboard_sent, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun toggleKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        val visible = ViewCompat.getRootWindowInsets(vncView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (visible) hideKeyboard()
        else {
            vncView.requestFocus()
            imm.showSoftInput(vncView, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(vncView.windowToken, 0)
    }

    // --- VncView.Listener ---

    override fun onPointer(x: Int, y: Int, buttons: Int) {
        session?.pointer(x, y, buttons)
    }

    override fun onKeysym(keysym: Int, down: Boolean) {
        session?.key(keysym, down)
    }

    /** One key press, wrapped in the panel's modifiers that are on. */
    override fun onTyped(keysym: Int) {
        val s = session ?: return
        val held = modifiers.active.map { Keysyms.forKeyCode(it) }
        // Shift+letter is the capital's keysym; servers type the keysym, not the key
        val key = if (Keysyms.SHIFT_L in held && keysym in 'a'.code..'z'.code) keysym - 32 else keysym
        held.forEach { s.key(it, true) }
        s.key(key, true)
        s.key(key, false)
        held.reversed().forEach { s.key(it, false) }
        modifiers.keySent()
    }

    private fun closeSession() {
        session?.let {
            it.disconnect()
            RemoteSessions.unregister(this, it)
        }
        current.value = null
        finishAndRemoveTask()
    }

    override fun onDestroy() {
        promptDialog?.dismiss()
        session?.view = null
        if (isFinishing) session?.let {
            it.disconnect()
            RemoteSessions.unregister(this, it)
        }
        super.onDestroy()
    }

    private companion object {
        const val ACTION_FIT = KeyPanel.ACTION_CUSTOM
        const val ACTION_CLIPBOARD = KeyPanel.ACTION_CUSTOM + 1
    }
}
