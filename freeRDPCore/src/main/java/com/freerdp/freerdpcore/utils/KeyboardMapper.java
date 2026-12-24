/*
   Android Keyboard Mapping

   Copyright 2013 Thincast Technologies GmbH, Author: Martin Fleisz

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
*/

package com.freerdp.freerdpcore.utils;

import android.content.Context;
import android.view.KeyEvent;

import com.freerdp.freerdpcore.presentation.KeyPanel;

import java.util.Arrays;

public class KeyboardMapper
{
	private static final int MOD_SHIFT = 0;
	private static final int MOD_CTRL = 1;
	private static final int MOD_ALT = 2;
	private static final int MOD_WIN = 3;

	final static int VK_LBUTTON = 0x01;
	final static int VK_RBUTTON = 0x02;
	final static int VK_CANCEL = 0x03;
	final static int VK_MBUTTON = 0x04;
	final static int VK_XBUTTON1 = 0x05;
	final static int VK_XBUTTON2 = 0x06;
	final static int VK_BACK = 0x08;
	final static int VK_TAB = 0x09;
	final static int VK_CLEAR = 0x0C;
	final static int VK_RETURN = 0x0D;
	final static int VK_SHIFT = 0x10;
	final static int VK_CONTROL = 0x11;
	final static int VK_MENU = 0x12;
	final static int VK_PAUSE = 0x13;
	final static int VK_CAPITAL = 0x14;
	final static int VK_KANA = 0x15;
	final static int VK_HANGUEL = 0x15;
	final static int VK_HANGUL = 0x15;
	final static int VK_JUNJA = 0x17;
	final static int VK_FINAL = 0x18;
	final static int VK_HANJA = 0x19;
	final static int VK_KANJI = 0x19;
	final static int VK_ESCAPE = 0x1B;
	final static int VK_CONVERT = 0x1C;
	final static int VK_NONCONVERT = 0x1D;
	final static int VK_ACCEPT = 0x1E;
	final static int VK_MODECHANGE = 0x1F;
	final static int VK_SPACE = 0x20;
	final static int VK_PRIOR = 0x21;
	final static int VK_NEXT = 0x22;
	final static int VK_END = 0x23;
	final static int VK_HOME = 0x24;
	final static int VK_LEFT = 0x25;
	final static int VK_UP = 0x26;
	final static int VK_RIGHT = 0x27;
	final static int VK_DOWN = 0x28;
	final static int VK_SELECT = 0x29;
	final static int VK_PRINT = 0x2A;
	final static int VK_EXECUTE = 0x2B;
	final static int VK_SNAPSHOT = 0x2C;
	final static int VK_INSERT = 0x2D;
	final static int VK_DELETE = 0x2E;
	final static int VK_HELP = 0x2F;
	final static int VK_KEY_0 = 0x30;
	final static int VK_KEY_1 = 0x31;
	final static int VK_KEY_2 = 0x32;
	final static int VK_KEY_3 = 0x33;
	final static int VK_KEY_4 = 0x34;
	final static int VK_KEY_5 = 0x35;
	final static int VK_KEY_6 = 0x36;
	final static int VK_KEY_7 = 0x37;
	final static int VK_KEY_8 = 0x38;
	final static int VK_KEY_9 = 0x39;
	final static int VK_KEY_A = 0x41;
	final static int VK_KEY_B = 0x42;
	final static int VK_KEY_C = 0x43;
	final static int VK_KEY_D = 0x44;
	final static int VK_KEY_E = 0x45;
	final static int VK_KEY_F = 0x46;
	final static int VK_KEY_G = 0x47;
	final static int VK_KEY_H = 0x48;
	final static int VK_KEY_I = 0x49;
	final static int VK_KEY_J = 0x4A;
	final static int VK_KEY_K = 0x4B;
	final static int VK_KEY_L = 0x4C;
	final static int VK_KEY_M = 0x4D;
	final static int VK_KEY_N = 0x4E;
	final static int VK_KEY_O = 0x4F;
	final static int VK_KEY_P = 0x50;
	final static int VK_KEY_Q = 0x51;
	final static int VK_KEY_R = 0x52;
	final static int VK_KEY_S = 0x53;
	final static int VK_KEY_T = 0x54;
	final static int VK_KEY_U = 0x55;
	final static int VK_KEY_V = 0x56;
	final static int VK_KEY_W = 0x57;
	final static int VK_KEY_X = 0x58;
	final static int VK_KEY_Y = 0x59;
	final static int VK_KEY_Z = 0x5A;
	final static int VK_LWIN = 0x5B;
	final static int VK_RWIN = 0x5C;
	final static int VK_APPS = 0x5D;
	final static int VK_SLEEP = 0x5F;
	final static int VK_NUMPAD0 = 0x60;
	final static int VK_NUMPAD1 = 0x61;
	final static int VK_NUMPAD2 = 0x62;
	final static int VK_NUMPAD3 = 0x63;
	final static int VK_NUMPAD4 = 0x64;
	final static int VK_NUMPAD5 = 0x65;
	final static int VK_NUMPAD6 = 0x66;
	final static int VK_NUMPAD7 = 0x67;
	final static int VK_NUMPAD8 = 0x68;
	final static int VK_NUMPAD9 = 0x69;
	final static int VK_MULTIPLY = 0x6A;
	final static int VK_ADD = 0x6B;
	final static int VK_SEPARATOR = 0x6C;
	final static int VK_SUBTRACT = 0x6D;
	final static int VK_DECIMAL = 0x6E;
	final static int VK_DIVIDE = 0x6F;
	final static int VK_F1 = 0x70;
	final static int VK_F2 = 0x71;
	final static int VK_F3 = 0x72;
	final static int VK_F4 = 0x73;
	final static int VK_F5 = 0x74;
	final static int VK_F6 = 0x75;
	final static int VK_F7 = 0x76;
	final static int VK_F8 = 0x77;
	final static int VK_F9 = 0x78;
	final static int VK_F10 = 0x79;
	final static int VK_F11 = 0x7A;
	final static int VK_F12 = 0x7B;
	final static int VK_F13 = 0x7C;
	final static int VK_F14 = 0x7D;
	final static int VK_F15 = 0x7E;
	final static int VK_F16 = 0x7F;
	final static int VK_F17 = 0x80;
	final static int VK_F18 = 0x81;
	final static int VK_F19 = 0x82;
	final static int VK_F20 = 0x83;
	final static int VK_F21 = 0x84;
	final static int VK_F22 = 0x85;
	final static int VK_F23 = 0x86;
	final static int VK_F24 = 0x87;
	final static int VK_NUMLOCK = 0x90;
	final static int VK_SCROLL = 0x91;
	final static int VK_LSHIFT = 0xA0;
	final static int VK_RSHIFT = 0xA1;
	final static int VK_LCONTROL = 0xA2;
	final static int VK_RCONTROL = 0xA3;
	final static int VK_LMENU = 0xA4;
	final static int VK_RMENU = 0xA5;
	final static int VK_BROWSER_BACK = 0xA6;
	final static int VK_BROWSER_FORWARD = 0xA7;
	final static int VK_BROWSER_REFRESH = 0xA8;
	final static int VK_BROWSER_STOP = 0xA9;
	final static int VK_BROWSER_SEARCH = 0xAA;
	final static int VK_BROWSER_FAVORITES = 0xAB;
	final static int VK_BROWSER_HOME = 0xAC;
	final static int VK_VOLUME_MUTE = 0xAD;
	final static int VK_VOLUME_DOWN = 0xAE;
	final static int VK_VOLUME_UP = 0xAF;
	final static int VK_MEDIA_NEXT_TRACK = 0xB0;
	final static int VK_MEDIA_PREV_TRACK = 0xB1;
	final static int VK_MEDIA_STOP = 0xB2;
	final static int VK_MEDIA_PLAY_PAUSE = 0xB3;
	final static int VK_LAUNCH_MAIL = 0xB4;
	final static int VK_LAUNCH_MEDIA_SELECT = 0xB5;
	final static int VK_LAUNCH_APP1 = 0xB6;
	final static int VK_LAUNCH_APP2 = 0xB7;
	final static int VK_OEM_1 = 0xBA;
	final static int VK_OEM_PLUS = 0xBB;
	final static int VK_OEM_COMMA = 0xBC;
	final static int VK_OEM_MINUS = 0xBD;
	final static int VK_OEM_PERIOD = 0xBE;
	final static int VK_OEM_2 = 0xBF;
	final static int VK_OEM_3 = 0xC0;
	final static int VK_ABNT_C1 = 0xC1;
	final static int VK_ABNT_C2 = 0xC2;
	final static int VK_OEM_4 = 0xDB;
	final static int VK_OEM_5 = 0xDC;
	final static int VK_OEM_6 = 0xDD;
	final static int VK_OEM_7 = 0xDE;
	final static int VK_OEM_8 = 0xDF;
	final static int VK_OEM_102 = 0xE2;
	final static int VK_PROCESSKEY = 0xE5;
	final static int VK_PACKET = 0xE7;
	final static int VK_ATTN = 0xF6;
	final static int VK_CRSEL = 0xF7;
	final static int VK_EXSEL = 0xF8;
	final static int VK_EREOF = 0xF9;
	final static int VK_PLAY = 0xFA;
	final static int VK_ZOOM = 0xFB;
	final static int VK_NONAME = 0xFC;
	final static int VK_PA1 = 0xFD;
	final static int VK_OEM_CLEAR = 0xFE;
	final static int VK_UNICODE = 0x80000000;
	final static int VK_EXT_KEY = 0x00000100;
	// this flag indicates if we got a VK or a unicode character in our translation map
	private static final int KEY_FLAG_UNICODE = 0x80000000;
	private static int[] keymapAndroid;
	private static boolean initialized = false;
	private KeyProcessingListener listener = null;
	// virtual keys of the MOD_* modifiers and their KeyPanel.MODIFIER_* states
	private static final int[] MODIFIER_VK = { VK_LSHIFT, VK_LCONTROL, VK_LMENU,
		                                       VK_LWIN | VK_EXT_KEY };
	private final int[] modifierState = new int[4];
	// the same modifiers held on a physical keyboard, and what the server was told
	private final int[] heldKeys = new int[4];
	private final boolean[] modifierDown = new boolean[4];

	public void init(Context context)
	{
		if (initialized)
			return;

		keymapAndroid = new int[256];

		keymapAndroid[KeyEvent.KEYCODE_0] = VK_KEY_0;
		keymapAndroid[KeyEvent.KEYCODE_1] = VK_KEY_1;
		keymapAndroid[KeyEvent.KEYCODE_2] = VK_KEY_2;
		keymapAndroid[KeyEvent.KEYCODE_3] = VK_KEY_3;
		keymapAndroid[KeyEvent.KEYCODE_4] = VK_KEY_4;
		keymapAndroid[KeyEvent.KEYCODE_5] = VK_KEY_5;
		keymapAndroid[KeyEvent.KEYCODE_6] = VK_KEY_6;
		keymapAndroid[KeyEvent.KEYCODE_7] = VK_KEY_7;
		keymapAndroid[KeyEvent.KEYCODE_8] = VK_KEY_8;
		keymapAndroid[KeyEvent.KEYCODE_9] = VK_KEY_9;

		keymapAndroid[KeyEvent.KEYCODE_A] = VK_KEY_A;
		keymapAndroid[KeyEvent.KEYCODE_B] = VK_KEY_B;
		keymapAndroid[KeyEvent.KEYCODE_C] = VK_KEY_C;
		keymapAndroid[KeyEvent.KEYCODE_D] = VK_KEY_D;
		keymapAndroid[KeyEvent.KEYCODE_E] = VK_KEY_E;
		keymapAndroid[KeyEvent.KEYCODE_F] = VK_KEY_F;
		keymapAndroid[KeyEvent.KEYCODE_G] = VK_KEY_G;
		keymapAndroid[KeyEvent.KEYCODE_H] = VK_KEY_H;
		keymapAndroid[KeyEvent.KEYCODE_I] = VK_KEY_I;
		keymapAndroid[KeyEvent.KEYCODE_J] = VK_KEY_J;
		keymapAndroid[KeyEvent.KEYCODE_K] = VK_KEY_K;
		keymapAndroid[KeyEvent.KEYCODE_L] = VK_KEY_L;
		keymapAndroid[KeyEvent.KEYCODE_M] = VK_KEY_M;
		keymapAndroid[KeyEvent.KEYCODE_N] = VK_KEY_N;
		keymapAndroid[KeyEvent.KEYCODE_O] = VK_KEY_O;
		keymapAndroid[KeyEvent.KEYCODE_P] = VK_KEY_P;
		keymapAndroid[KeyEvent.KEYCODE_Q] = VK_KEY_Q;
		keymapAndroid[KeyEvent.KEYCODE_R] = VK_KEY_R;
		keymapAndroid[KeyEvent.KEYCODE_S] = VK_KEY_S;
		keymapAndroid[KeyEvent.KEYCODE_T] = VK_KEY_T;
		keymapAndroid[KeyEvent.KEYCODE_U] = VK_KEY_U;
		keymapAndroid[KeyEvent.KEYCODE_V] = VK_KEY_V;
		keymapAndroid[KeyEvent.KEYCODE_W] = VK_KEY_W;
		keymapAndroid[KeyEvent.KEYCODE_X] = VK_KEY_X;
		keymapAndroid[KeyEvent.KEYCODE_Y] = VK_KEY_Y;
		keymapAndroid[KeyEvent.KEYCODE_Z] = VK_KEY_Z;

		keymapAndroid[KeyEvent.KEYCODE_DEL] = VK_BACK;
		keymapAndroid[KeyEvent.KEYCODE_ENTER] = VK_RETURN;
		keymapAndroid[KeyEvent.KEYCODE_SPACE] = VK_SPACE;
		keymapAndroid[KeyEvent.KEYCODE_TAB] = VK_TAB;
		//		keymapAndroid[KeyEvent.KEYCODE_SHIFT_LEFT] = VK_LSHIFT;
		//		keymapAndroid[KeyEvent.KEYCODE_SHIFT_RIGHT] = VK_RSHIFT;

		//		keymapAndroid[KeyEvent.KEYCODE_DPAD_DOWN] = VK_DOWN;
		//		keymapAndroid[KeyEvent.KEYCODE_DPAD_LEFT] = VK_LEFT;
		//		keymapAndroid[KeyEvent.KEYCODE_DPAD_RIGHT] = VK_RIGHT;
		//		keymapAndroid[KeyEvent.KEYCODE_DPAD_UP] = VK_UP;

		//		keymapAndroid[KeyEvent.KEYCODE_COMMA] = VK_OEM_COMMA;
		//		keymapAndroid[KeyEvent.KEYCODE_PERIOD] = VK_OEM_PERIOD;
		//		keymapAndroid[KeyEvent.KEYCODE_MINUS] = VK_OEM_MINUS;
		//		keymapAndroid[KeyEvent.KEYCODE_PLUS] = VK_OEM_PLUS;

		//		keymapAndroid[KeyEvent.KEYCODE_ALT_LEFT] = VK_LMENU;
		//		keymapAndroid[KeyEvent.KEYCODE_ALT_RIGHT] = VK_RMENU;

		//		keymapAndroid[KeyEvent.KEYCODE_AT] = (KEY_FLAG_UNICODE | 64);
		//		keymapAndroid[KeyEvent.KEYCODE_APOSTROPHE] = (KEY_FLAG_UNICODE | 39);
		//		keymapAndroid[KeyEvent.KEYCODE_BACKSLASH] = (KEY_FLAG_UNICODE | 92);
		//		keymapAndroid[KeyEvent.KEYCODE_COMMA] = (KEY_FLAG_UNICODE | 44);
		//		keymapAndroid[KeyEvent.KEYCODE_EQUALS] = (KEY_FLAG_UNICODE | 61);
		//		keymapAndroid[KeyEvent.KEYCODE_GRAVE] = (KEY_FLAG_UNICODE | 96);
		//		keymapAndroid[KeyEvent.KEYCODE_LEFT_BRACKET] = (KEY_FLAG_UNICODE | 91);
		//		keymapAndroid[KeyEvent.KEYCODE_RIGHT_BRACKET] = (KEY_FLAG_UNICODE | 93);
		//		keymapAndroid[KeyEvent.KEYCODE_MINUS] = (KEY_FLAG_UNICODE | 45);
		//		keymapAndroid[KeyEvent.KEYCODE_PERIOD] = (KEY_FLAG_UNICODE | 46);
		//		keymapAndroid[KeyEvent.KEYCODE_PLUS] = (KEY_FLAG_UNICODE | 43);
		//		keymapAndroid[KeyEvent.KEYCODE_POUND] = (KEY_FLAG_UNICODE | 35);
		//		keymapAndroid[KeyEvent.KEYCODE_SEMICOLON] = (KEY_FLAG_UNICODE | 59);
		//		keymapAndroid[KeyEvent.KEYCODE_SLASH] = (KEY_FLAG_UNICODE | 47);
		//		keymapAndroid[KeyEvent.KEYCODE_STAR] = (KEY_FLAG_UNICODE | 42);


		initialized = true;
	}

	public void reset(KeyProcessingListener listener)
	{
		Arrays.fill(modifierState, KeyPanel.MODIFIER_OFF);
		Arrays.fill(heldKeys, 0);
		Arrays.fill(modifierDown, false);
		setKeyProcessingListener(listener);
	}

	public void setKeyProcessingListener(KeyProcessingListener listener)
	{
		this.listener = listener;
	}

	public boolean processAndroidKeyEvent(KeyEvent event)
	{
		int mod = getHeldModifierIndex(event.getKeyCode());
		switch (event.getAction())
		{
			// we only process down events
			case KeyEvent.ACTION_UP:
			{
				// keys are sent as a press when they go down; only modifiers are really held
				if (mod < 0 || heldKeys[mod] == 0)
					return false;
				heldKeys[mod] &= ~getHeldKeyBit(event.getKeyCode());
				updateModifier(mod);
				return true;
			}

			case KeyEvent.ACTION_DOWN:
			{
				if (mod >= 0)
				{
					heldKeys[mod] |= getHeldKeyBit(event.getKeyCode());
					updateModifier(mod);
					return true;
				}
				if (!processKeyDown(event))
					return false;
				// panel modifiers that were on for one key
				if (isModifierPressed())
					resetModifierKeysAfterInput(false);
				return true;
			}

			case KeyEvent.ACTION_MULTIPLE:
			{
				String str = event.getCharacters();
				// ACTION_MULTIPLE is also used for plain key repeats, where there are no
				// characters (getCharacters() == null) - that used to crash with an NPE.
				if (str == null)
					return false;
				for (int i = 0; i < str.length(); i++)
					listener.processUnicodeKey(str.charAt(i));
				return true;
			}

			default:
				break;
		}
		return false;
	}

	/** A key of the extra key panel, by its Android key code. */
	public void processPanelKey(int keyCode)
	{
		int vk = getPanelVirtualKey(keyCode);
		if (vk == 0)
			return;
		listener.processVirtualKey(vk, true);
		listener.processVirtualKey(vk, false);
		resetModifierKeysAfterInput(false);
	}

	/**
	 * A digit or symbol of the extra key panel. Sent as a character, so it depends neither on
	 * the remote layout nor on Num Lock; with a modifier on, as a key (Ctrl+0, Win+1).
	 */
	public void processPanelText(char character)
	{
		int vk = isModifierPressed() ? getCharacterVirtualKey(character) : 0;
		if (vk != 0)
		{
			listener.processVirtualKey(vk, true);
			listener.processVirtualKey(vk, false);
		}
		else
			listener.processUnicodeKey(character);
		resetModifierKeysAfterInput(false);
	}

	/** Presses the keys together, e.g. Ctrl+Alt+Del; modifiers that were on are released. */
	public void processPanelCombo(int[] keyCodes)
	{
		clearlAllModifiers();
		for (int keyCode : keyCodes)
			listener.processVirtualKey(getPanelVirtualKey(keyCode), true);
		for (int i = keyCodes.length - 1; i >= 0; i--)
			listener.processVirtualKey(getPanelVirtualKey(keyCodes[i]), false);
	}

	/** Tap on a modifier: on for one key, then locked, then off. */
	public void processPanelModifier(int keyCode)
	{
		int mod = getModifierIndex(keyCode);
		if (mod < 0)
			return;
		switch (modifierState[mod])
		{
			case KeyPanel.MODIFIER_OFF:
				modifierState[mod] = KeyPanel.MODIFIER_ONCE;
				updateModifier(mod);
				break;
			case KeyPanel.MODIFIER_ONCE:
				modifierState[mod] = KeyPanel.MODIFIER_LOCKED;
				break;
			default:
				modifierState[mod] = KeyPanel.MODIFIER_OFF;
				updateModifier(mod);
				break;
		}
		listener.modifiersChanged();
	}

	/**
	 * A key of a physical keyboard (or sent as one by the on-screen keyboard). Letters, digits
	 * and shortcuts go as keys, symbols as the character they type.
	 */
	private boolean processKeyDown(KeyEvent event)
	{
		int keyCode = event.getKeyCode();
		if (keyCode == KeyEvent.KEYCODE_CAPS_LOCK && event.getRepeatCount() > 0)
			return true; // holding it must not switch it back and forth
		int unicode = event.getUnicodeChar();
		boolean ctrl = modifierDown[MOD_CTRL] || event.isCtrlPressed();
		boolean win = modifierDown[MOD_WIN] || event.isMetaPressed();
		// Without Alt itself being held, Alt in the event selects a character: the right one is
		// AltGr (@ and € on many keyboards), and it is not sent to the server on its own.
		boolean symbol = !ctrl && !win && !modifierDown[MOD_ALT] && unicode != 0 &&
		                 (event.isAltPressed() || event.isSymPressed());
		int vk = symbol ? 0 : getVirtualKeyCode(keyCode);
		if (vk == 0 && !symbol)
			vk = getPanelVirtualKey(keyCode);
		if (vk == 0 && !symbol && (ctrl || win || modifierDown[MOD_ALT]))
			vk = getSymbolVirtualKey(keyCode);
		if (vk == 0)
		{
			if (unicode == 0)
				return false;
			listener.processUnicodeKey(unicode);
			return true;
		}

		// modifiers the event names but whose own key was not seen
		boolean[] add = { event.isShiftPressed() && !modifierDown[MOD_SHIFT],
			              event.isCtrlPressed() && !modifierDown[MOD_CTRL],
			              event.isAltPressed() && !modifierDown[MOD_ALT],
			              event.isMetaPressed() && !modifierDown[MOD_WIN] };
		for (int i = 0; i < add.length; i++)
			if (add[i])
				listener.processVirtualKey(MODIFIER_VK[i], true);
		listener.processVirtualKey(vk, true);
		listener.processVirtualKey(vk, false);
		for (int i = add.length - 1; i >= 0; i--)
			if (add[i])
				listener.processVirtualKey(MODIFIER_VK[i], false);
		return true;
	}

	/** Lets go of modifiers held on a physical keyboard: their release may go elsewhere. */
	public void releaseHeldKeys()
	{
		for (int mod = 0; mod < heldKeys.length; mod++)
		{
			heldKeys[mod] = 0;
			updateModifier(mod);
		}
	}

	/** Tells the server when a modifier, of the panel or of a keyboard, goes down or up. */
	private void updateModifier(int mod)
	{
		boolean down = modifierState[mod] != KeyPanel.MODIFIER_OFF || heldKeys[mod] != 0;
		if (down == modifierDown[mod])
			return;
		modifierDown[mod] = down;
		if (listener != null)
			listener.processVirtualKey(MODIFIER_VK[mod], down);
	}

	/** Modifier of a physical key; the right Alt is AltGr and only selects characters. */
	private static int getHeldModifierIndex(int keyCode)
	{
		switch (keyCode)
		{
			case KeyEvent.KEYCODE_SHIFT_RIGHT:
				return MOD_SHIFT;
			case KeyEvent.KEYCODE_CTRL_RIGHT:
				return MOD_CTRL;
			case KeyEvent.KEYCODE_META_RIGHT:
				return MOD_WIN;
			default:
				return getModifierIndex(keyCode);
		}
	}

	/** Left and right keys count separately: letting go of one keeps the other. */
	private static int getHeldKeyBit(int keyCode)
	{
		return getModifierIndex(keyCode) >= 0 ? 1 : 2;
	}

	public void sendAltF4()
	{
		listener.processVirtualKey(VK_LMENU, true);
		listener.processVirtualKey(VK_F4, true);
		listener.processVirtualKey(VK_F4, false);
		listener.processVirtualKey(VK_LMENU, false);
	}

	public boolean isModifierPressed()
	{
		for (int state : modifierState)
			if (state != KeyPanel.MODIFIER_OFF)
				return true;
		return false;
	}

	/** State (KeyPanel.MODIFIER_*) of a modifier, by its Android key code. */
	public int getModifierState(int keyCode)
	{
		int mod = getModifierIndex(keyCode);
		return mod < 0 ? KeyPanel.MODIFIER_OFF : modifierState[mod];
	}

	private static int getModifierIndex(int keyCode)
	{
		switch (keyCode)
		{
			case KeyEvent.KEYCODE_SHIFT_LEFT:
				return MOD_SHIFT;
			case KeyEvent.KEYCODE_CTRL_LEFT:
				return MOD_CTRL;
			case KeyEvent.KEYCODE_ALT_LEFT:
				return MOD_ALT;
			case KeyEvent.KEYCODE_META_LEFT:
				return MOD_WIN;
			default:
				return -1;
		}
	}

	private int getVirtualKeyCode(int keycode)
	{
		if (keycode >= 0 && keycode <= 0xFF)
			return keymapAndroid[keycode];
		return 0;
	}

	private int getPanelVirtualKey(int keyCode)
	{
		int mod = getModifierIndex(keyCode);
		if (mod >= 0)
			return MODIFIER_VK[mod];
		if (keyCode >= KeyEvent.KEYCODE_F1 && keyCode <= KeyEvent.KEYCODE_F12)
			return VK_F1 + (keyCode - KeyEvent.KEYCODE_F1);
		if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z)
			return VK_KEY_A + (keyCode - KeyEvent.KEYCODE_A);
		switch (keyCode)
		{
			case KeyEvent.KEYCODE_ESCAPE:
				return VK_ESCAPE;
			case KeyEvent.KEYCODE_TAB:
				return VK_TAB;
			case KeyEvent.KEYCODE_ENTER:
				return VK_RETURN;
			case KeyEvent.KEYCODE_NUMPAD_ENTER:
				return VK_RETURN | VK_EXT_KEY;
			case KeyEvent.KEYCODE_CAPS_LOCK:
				return VK_CAPITAL;
			case KeyEvent.KEYCODE_DEL:
				return VK_BACK;
			case KeyEvent.KEYCODE_FORWARD_DEL:
				return VK_DELETE | VK_EXT_KEY;
			case KeyEvent.KEYCODE_INSERT:
				return VK_INSERT | VK_EXT_KEY;
			case KeyEvent.KEYCODE_MOVE_HOME:
				return VK_HOME | VK_EXT_KEY;
			case KeyEvent.KEYCODE_MOVE_END:
				return VK_END | VK_EXT_KEY;
			case KeyEvent.KEYCODE_PAGE_UP:
				return VK_PRIOR | VK_EXT_KEY;
			case KeyEvent.KEYCODE_PAGE_DOWN:
				return VK_NEXT | VK_EXT_KEY;
			case KeyEvent.KEYCODE_DPAD_UP:
				return VK_UP | VK_EXT_KEY;
			case KeyEvent.KEYCODE_DPAD_DOWN:
				return VK_DOWN | VK_EXT_KEY;
			case KeyEvent.KEYCODE_DPAD_LEFT:
				return VK_LEFT | VK_EXT_KEY;
			case KeyEvent.KEYCODE_DPAD_RIGHT:
				return VK_RIGHT | VK_EXT_KEY;
			case KeyEvent.KEYCODE_SYSRQ:
				return VK_SNAPSHOT | VK_EXT_KEY;
			case KeyEvent.KEYCODE_MENU:
				return VK_APPS | VK_EXT_KEY;
			default:
				return 0;
		}
	}

	/** Keys of symbols, for shortcuts such as Ctrl+/ or Win+. */
	private static int getSymbolVirtualKey(int keyCode)
	{
		switch (keyCode)
		{
			case KeyEvent.KEYCODE_COMMA:
				return VK_OEM_COMMA;
			case KeyEvent.KEYCODE_PERIOD:
				return VK_OEM_PERIOD;
			case KeyEvent.KEYCODE_MINUS:
				return VK_OEM_MINUS;
			case KeyEvent.KEYCODE_EQUALS:
			case KeyEvent.KEYCODE_PLUS:
				return VK_OEM_PLUS;
			case KeyEvent.KEYCODE_SEMICOLON:
				return VK_OEM_1;
			case KeyEvent.KEYCODE_SLASH:
				return VK_OEM_2;
			case KeyEvent.KEYCODE_GRAVE:
				return VK_OEM_3;
			case KeyEvent.KEYCODE_LEFT_BRACKET:
				return VK_OEM_4;
			case KeyEvent.KEYCODE_BACKSLASH:
				return VK_OEM_5;
			case KeyEvent.KEYCODE_RIGHT_BRACKET:
				return VK_OEM_6;
			case KeyEvent.KEYCODE_APOSTROPHE:
				return VK_OEM_7;
			case KeyEvent.KEYCODE_NUMPAD_ADD:
				return VK_ADD;
			case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:
				return VK_SUBTRACT;
			case KeyEvent.KEYCODE_NUMPAD_MULTIPLY:
				return VK_MULTIPLY;
			case KeyEvent.KEYCODE_NUMPAD_DIVIDE:
				return VK_DIVIDE | VK_EXT_KEY;
			default:
				return 0;
		}
	}

	private static int getCharacterVirtualKey(char c)
	{
		if (c >= '0' && c <= '9')
			return VK_KEY_0 + (c - '0');
		switch (c)
		{
			case '/':
				return VK_DIVIDE | VK_EXT_KEY;
			case '*':
				return VK_MULTIPLY;
			case '-':
				return VK_SUBTRACT;
			case '+':
				return VK_ADD;
			case '=':
				return VK_OEM_PLUS;
			case '.':
				return VK_OEM_PERIOD;
			default:
				return 0;
		}
	}

	public void clearlAllModifiers()
	{
		resetModifierKeysAfterInput(true);
	}

	private void resetModifierKeysAfterInput(boolean force)
	{
		for (int mod = 0; mod < modifierState.length; mod++)
		{
			if (modifierState[mod] == KeyPanel.MODIFIER_ONCE ||
			    (force && modifierState[mod] == KeyPanel.MODIFIER_LOCKED))
			{
				modifierState[mod] = KeyPanel.MODIFIER_OFF;
				updateModifier(mod);
			}
		}
		listener.modifiersChanged();
	}

	// interface that gets called for input handling
	public interface KeyProcessingListener {
		void processVirtualKey(int virtualKeyCode, boolean down);

		void processUnicodeKey(int unicodeKey);

		void modifiersChanged();
	}
}
