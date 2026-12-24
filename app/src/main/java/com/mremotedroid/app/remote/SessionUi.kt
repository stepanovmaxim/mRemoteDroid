package com.mremotedroid.app.remote

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.widget.Button
import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.freerdp.freerdpcore.presentation.CertificateDialog
import com.freerdp.freerdpcore.presentation.KeyPanel
import com.mremotedroid.app.R

/** Dialogs shared by the SSH and VNC windows. */
object SessionUi {

    /** Shows [prompt] (dismissing [previous]) and returns the new dialog, if any. */
    fun showPrompt(activity: Activity, session: RemoteSession, prompt: Prompt?, previous: AlertDialog?): AlertDialog? {
        previous?.dismiss()
        return when (prompt) {
            null -> null
            is Prompt.HostKey -> AlertDialog.Builder(activity)
                .setTitle(if (prompt.changed) R.string.hostkey_changed_title else R.string.hostkey_new_title)
                .setMessage(
                    activity.getString(
                        if (prompt.changed) R.string.hostkey_changed_message else R.string.hostkey_new_message,
                        prompt.host, prompt.type, prompt.fingerprint
                    )
                )
                .setCancelable(false)
                .setPositiveButton(R.string.hostkey_trust) { _, _ -> session.answer(true) }
                .setNegativeButton(R.string.action_cancel) { _, _ -> session.answer(false) }
                .show()
            is Prompt.Certificate -> CertificateDialog.show(
                activity, prompt.server, prompt.certificate, prompt.fingerprint, prompt.changed
            ) { session.answer(it) }
            is Prompt.Secret -> {
                val field = EditText(activity).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    hint = activity.getString(R.string.field_password)
                }
                val box = LinearLayout(activity).apply {
                    setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), 0)
                    addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
                AlertDialog.Builder(activity)
                    .setTitle(prompt.label?.ifBlank { null } ?: activity.getString(R.string.field_password))
                    .setView(box)
                    .setCancelable(false)
                    .setPositiveButton(R.string.action_ok) { _, _ -> session.answer(field.text.toString()) }
                    .setNegativeButton(R.string.action_cancel) { _, _ -> session.answer(null) }
                    .show()
            }
        }
    }

    /** Back in a session: disconnect, or keep it running and go to the list. */
    fun confirmDisconnect(activity: Activity, running: Boolean, onDisconnect: () -> Unit) {
        if (!running) {
            onDisconnect()
            return
        }
        AlertDialog.Builder(activity)
            .setMessage(R.string.disconnect_confirm)
            .setPositiveButton(R.string.action_disconnect) { _, _ -> onDisconnect() }
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.action_to_list) { _, _ -> activity.moveTaskToBack(true) }
            .show()
    }

    /** The button of an ended session that opens it again. */
    fun reconnectButton(activity: Activity, onClick: () -> Unit) = Button(activity).apply {
        setText(R.string.action_reconnect)
        isAllCaps = false
        textSize = 15f
        setTextColor(Color.WHITE)
        setPadding(dp(activity, 24), dp(activity, 12), dp(activity, 24), dp(activity, 12))
        stateListAnimator = null
        background = RippleDrawable(
            ColorStateList.valueOf(0x40FFFFFF),
            GradientDrawable().apply {
                setColor(0xFF1F6FB2.toInt())
                cornerRadius = dp(activity, 24).toFloat()
            },
            null
        )
        setOnClickListener { onClick() }
    }

    fun dp(activity: Activity, v: Int) = (v * activity.resources.displayMetrics.density).toInt()
}

/**
 * Ctrl/Alt/Shift/Win of a [KeyPanel] in sessions that add them to a key when it is sent:
 * a tap turns one on for the next key, a second tap locks it, a third turns it off.
 */
class StickyModifiers(private val panel: () -> KeyPanel) {
    private val states = mutableMapOf<Int, Int>()

    /** The modifiers that are on, as KEYCODE_*_LEFT. */
    val active: List<Int> get() = states.filterValues { it != KeyPanel.MODIFIER_OFF }.keys.toList()

    fun isOn(keyCode: Int) = (states[keyCode] ?: KeyPanel.MODIFIER_OFF) != KeyPanel.MODIFIER_OFF

    fun tap(keyCode: Int) = set(
        keyCode,
        when (states[keyCode]) {
            KeyPanel.MODIFIER_ONCE -> KeyPanel.MODIFIER_LOCKED
            KeyPanel.MODIFIER_LOCKED -> KeyPanel.MODIFIER_OFF
            else -> KeyPanel.MODIFIER_ONCE
        }
    )

    /** After a key: the ones that were on for one key go off, locked ones stay. */
    fun keySent() = states.filterValues { it == KeyPanel.MODIFIER_ONCE }.keys.toList()
        .forEach { set(it, KeyPanel.MODIFIER_OFF) }

    private fun set(keyCode: Int, state: Int) {
        states[keyCode] = state
        panel().setModifierState(keyCode, state)
    }
}
