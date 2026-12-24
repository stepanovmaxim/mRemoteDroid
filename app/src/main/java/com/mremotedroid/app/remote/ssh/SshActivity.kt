package com.mremotedroid.app.remote.ssh

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import android.view.Gravity
import com.freerdp.freerdpcore.presentation.SessionIntents
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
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
import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.settings.SnippetStore
import com.mremotedroid.app.remote.SessionUi
import com.mremotedroid.app.remote.StickyModifiers
import com.mremotedroid.app.remote.RemoteSessions
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.launch

/** The window of one SSH session: a terminal plus the keys phones lack. */
class SshActivity : ComponentActivity() {

    private lateinit var terminalView: TerminalView
    private val current = MutableStateFlow<SshSession?>(null)
    private val session: SshSession? get() = current.value
    private lateinit var reconnect: View
    private lateinit var keyPanel: KeyPanel
    private val modifiers = StickyModifiers { keyPanel }
    private var imeShown = false
    private var promptDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // black window: light system bar icons
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))

        val tag = intent.dataString
        val existing = RemoteSessions.find(tag) as? SshSession
        val s = existing ?: run {
            val (node, login) = RemoteSessions.takePending(intent.getStringExtra(RemoteSessions.EXTRA_PENDING))
                ?: run { finish(); return }
            createSession(node, login, tag!!)
        }
        current.value = s
        s.terminal.updateTerminalSessionClient(sessionClient)

        setContentView(buildLayout())
        terminalView.attachSession(s.terminal)
        terminalView.setTextSize(prefs().getInt(PREF_TEXT_SIZE, defaultTextSize()))
        terminalView.requestFocus()
        reconnect.visibility = if (existing?.terminal?.isRunning == false) View.VISIBLE else View.GONE
        if (existing == null) s.connect()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmDisconnect()
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                current.collectLatest { s ->
                    s?.prompt?.collect { promptDialog = SessionUi.showPrompt(this@SshActivity, s, it, promptDialog) }
                }
            }
        }
    }

    private fun createSession(node: NodeEntity, login: com.mremotedroid.app.launch.EmbeddedRdpLauncher.Login, tag: String): SshSession {
        val s = SshSession(
            context = this,
            nodeId = node.id,
            title = node.name.ifBlank { node.hostname },
            tag = tag,
            target = SshTarget(
                title = node.name.ifBlank { node.hostname },
                host = node.hostname,
                port = if (node.port in 1..65535) node.port else 22,
                username = login.username,
                password = login.password,
                privateKey = login.privateKey
            ),
            jump = login.tunnel,
            forwards = PortForward.parse(node.portForwards).forwards,
            client = sessionClient
        )
        s.origin = node to login
        RemoteSessions.register(this, s, RemoteSessions.intent(this, SshActivity::class.java, tag))
        return s
    }

    /** Opens an ended session again in the same window. */
    private fun connectAgain() {
        val old = session ?: return
        val (node, login) = old.origin ?: return
        val s = createSession(node, login, old.tag)
        current.value = s
        reconnect.visibility = View.GONE
        terminalView.attachSession(s.terminal)
        terminalView.requestFocus()
        s.connect()
    }

    private fun buildLayout(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        terminalView = TerminalView(this, null).apply {
            setTerminalViewClient(viewClient)
            isFocusable = true
            isFocusableInTouchMode = true
            keepScreenOn = SessionIntents.isKeepScreenOn(this@SshActivity)
        }
        root.addView(terminalView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        reconnect = SessionUi.reconnectButton(this) { connectAgain() }
        root.addView(reconnect, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            })
        keyPanel = buildKeys()
        root.addView(keyPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // stay clear of system bars, the cutout and the on-screen keyboard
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

    private fun buildKeys(): KeyPanel {
        val nav = listOf(
            Key.key(KeyEvent.KEYCODE_INSERT, "Ins"), Key.key(KeyEvent.KEYCODE_MOVE_HOME, "Home"),
            Key.key(KeyEvent.KEYCODE_PAGE_UP, "PgUp"), KeyPanel.backspace(), KeyPanel.up(), KeyPanel.enter(),
            Key.key(KeyEvent.KEYCODE_FORWARD_DEL, "Del"), Key.key(KeyEvent.KEYCODE_MOVE_END, "End"),
            Key.key(KeyEvent.KEYCODE_PAGE_DOWN, "PgDn"), KeyPanel.left(), KeyPanel.down(), KeyPanel.right()
        )
        val combos = "CDZLRAEWUKXO".map { c ->
            Key.combo("Ctrl+$c", KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_A + (c - 'A'))
        }
        return KeyPanel(this).apply {
            setKeys(
                listOf(
                    Key.key(KeyEvent.KEYCODE_ESCAPE, "Esc"), Key.key(KeyEvent.KEYCODE_TAB, "Tab"),
                    Key.modifier(KeyEvent.KEYCODE_CTRL_LEFT, "Ctrl"), Key.modifier(KeyEvent.KEYCODE_ALT_LEFT, "Alt"),
                    KeyPanel.up(), KeyPanel.down(),
                    Key.action(ACTION_SNIPPETS, R.drawable.ic_key_snippets, R.string.snippets_title),
                    Key.action(KeyPanel.ACTION_KEYBOARD, CoreR.drawable.ic_key_keyboard, CoreR.string.key_panel_keyboard)
                ),
                listOf(
                    KeyPanel.Tab(getString(CoreR.string.key_panel_navigation), 6, 6, nav),
                    KeyPanel.functionKeys(),
                    KeyPanel.Tab("#/~", 7, 11, KeyPanel.texts("|/\\-_~\$&*(){};[]<>\"'`")),
                    KeyPanel.Tab(getString(CoreR.string.key_panel_combos), 4, 6, combos)
                ),
                emptyList(), panelListener
            )
        }
    }

    private val panelListener = object : KeyPanel.Listener {
        override fun onPanelKey(keyCode: Int) {
            sendKey(keyCode)
            terminalView.requestFocus()
        }

        // reads Ctrl/Alt through the view client, which then releases them
        override fun onPanelText(character: Char) = terminalView.inputCodePoint(character.code, false, false)

        override fun onPanelModifier(keyCode: Int) = modifiers.tap(keyCode)

        // only Ctrl+letter here: the control character itself, whatever modifiers are on
        override fun onPanelCombo(keyCodes: IntArray) {
            session?.terminal?.writeCodePoint(false, keyCodes.last() - KeyEvent.KEYCODE_A + 1)
            modifiers.keySent()
        }

        override fun onPanelAction(action: Int) {
            if (action == KeyPanel.ACTION_KEYBOARD) toggleKeyboard() else showSnippets()
        }

        override fun onPanelExpand(expand: Boolean) {
            if (expand) hideKeyboard()
            keyPanel.setExpanded(expand)
        }
    }

    private fun sendKey(keyCode: Int) {
        var meta = 0
        if (ctrlDown) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (altDown) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        val now = SystemClock.uptimeMillis()
        terminalView.onKeyDown(keyCode, KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        modifiers.keySent()
    }

    private val ctrlDown get() = modifiers.isOn(KeyEvent.KEYCODE_CTRL_LEFT)
    private val altDown get() = modifiers.isOn(KeyEvent.KEYCODE_ALT_LEFT)

    /** Saved commands: pick one to type it, or add a new one. */
    private fun showSnippets() {
        val store = SnippetStore.get(this)
        val snippets = store.snippets.value
        val labels = snippets.map { it.name } + getString(R.string.snippet_new_item)
        AlertDialog.Builder(this)
            .setTitle(R.string.snippets_title)
            .setItems(labels.toTypedArray()) { _, i ->
                if (i < snippets.size) {
                    val bytes = SnippetStore.keystrokes(snippets[i])
                    session?.terminal?.write(bytes, 0, bytes.size)
                    terminalView.requestFocus()
                } else {
                    addSnippet(store)
                }
            }
            .show()
    }

    private fun addSnippet(store: SnippetStore) {
        val name = EditText(this).apply { hint = getString(R.string.field_name); isSingleLine = true }
        val command = EditText(this).apply {
            hint = getString(R.string.snippet_command)
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(name)
            addView(command)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.snippet_add)
            .setView(box)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val text = command.text.toString()
                if (text.isNotBlank()) store.put(name.text.toString().trim(), text, enter = true)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun toggleKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        val visible = ViewCompat.getRootWindowInsets(terminalView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (visible) hideKeyboard()
        else {
            terminalView.requestFocus()
            imm.showSoftInput(terminalView, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(terminalView.windowToken, 0)
    }

    private fun confirmDisconnect() {
        SessionUi.confirmDisconnect(this, session?.terminal?.isRunning == true) { closeSession() }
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
        // swiped away from Recents or finished: the session goes with its window
        if (isFinishing) session?.let {
            it.disconnect()
            RemoteSessions.unregister(this, it)
        }
        super.onDestroy()
    }

    private fun prefs() = getSharedPreferences("terminal", Context.MODE_PRIVATE)

    private fun defaultTextSize() = (14 * resources.displayMetrics.scaledDensity).toInt()

    private fun dp(v: Int) = SessionUi.dp(this, v)

    private val sessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) = terminalView.onScreenUpdated()
        override fun onTitleChanged(changedSession: TerminalSession) = Unit
        override fun onSessionFinished(finishedSession: TerminalSession) {
            val s = session ?: return
            // a late report of the session that was replaced
            if (s.terminal !== finishedSession) return
            RemoteSessions.unregister(this@SshActivity, s)
            reconnect.visibility = View.VISIBLE
        }

        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            if (text.isNullOrEmpty()) return
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("terminal", text))
            Toast.makeText(this@SshActivity, R.string.ssh_copied, Toast.LENGTH_SHORT).show()
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) {
            val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return
            val text = clip.getItemAt(0)?.coerceToText(this@SshActivity)?.toString() ?: return
            this@SshActivity.session?.terminal?.emulator?.paste(text)
        }

        override fun onBell(session: TerminalSession) = Unit
        override fun onColorsChanged(session: TerminalSession) = Unit
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        override fun getTerminalCursorStyle(): Int? = null
        override fun logError(tag: String?, message: String?) = Unit
        override fun logWarn(tag: String?, message: String?) = Unit
        override fun logInfo(tag: String?, message: String?) = Unit
        override fun logDebug(tag: String?, message: String?) = Unit
        override fun logVerbose(tag: String?, message: String?) = Unit
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
        override fun logStackTrace(tag: String?, e: Exception?) = Unit
    }

    private val viewClient = object : TerminalViewClient {
        private var scale = 1f

        override fun onScale(scale: Float): Float {
            if (scale < 0.9f || scale > 1.1f) {
                val size = (prefs().getInt(PREF_TEXT_SIZE, defaultTextSize()) * scale).toInt()
                    .coerceIn(dp(6), dp(40))
                prefs().edit().putInt(PREF_TEXT_SIZE, size).apply()
                terminalView.setTextSize(size)
                return 1f
            }
            return scale
        }

        override fun onSingleTapUp(e: MotionEvent?) {
            terminalView.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(terminalView, InputMethodManager.SHOW_IMPLICIT)
        }

        override fun shouldBackButtonBeMappedToEscape() = false
        override fun shouldEnforceCharBasedInput() = true
        override fun shouldUseCtrlSpaceWorkaround() = false
        override fun isTerminalViewSelected() = true
        override fun copyModeChanged(copyMode: Boolean) = Unit
        override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?) = false
        override fun onKeyUp(keyCode: Int, e: KeyEvent?) = false
        override fun onLongPress(event: MotionEvent?) = false
        override fun readControlKey() = ctrlDown
        override fun readAltKey() = altDown
        override fun readShiftKey() = false
        override fun readFnKey() = false

        override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?): Boolean {
            // the sticky CTRL/ALT apply to one character, then release
            terminalView.post { modifiers.keySent() }
            return false
        }

        override fun onEmulatorSet() = Unit
        override fun logError(tag: String?, message: String?) = Unit
        override fun logWarn(tag: String?, message: String?) = Unit
        override fun logInfo(tag: String?, message: String?) = Unit
        override fun logDebug(tag: String?, message: String?) = Unit
        override fun logVerbose(tag: String?, message: String?) = Unit
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
        override fun logStackTrace(tag: String?, e: Exception?) = Unit
    }

    private companion object {
        const val ACTION_SNIPPETS = KeyPanel.ACTION_CUSTOM
        const val PREF_TEXT_SIZE = "text_size"
    }
}
