/*
   Panel with the keys a phone keyboard does not have

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
*/

package com.freerdp.freerdpcore.presentation;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.AttributeSet;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.freerdp.freerdpcore.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One row of keys (Esc, Tab, modifiers...) that can be expanded into tabs with navigation,
 * function keys, digits and key combinations. Shared by the RDP, VNC and SSH sessions: the
 * panel only draws keys and reports them, the session decides what they send. Keys are
 * named by their Android {@link KeyEvent} key codes.
 */
public class KeyPanel extends LinearLayout
{
	public static final int MODIFIER_OFF = 0;
	/** Applies to the next key only. */
	public static final int MODIFIER_ONCE = 1;
	/** Stays on until tapped again. */
	public static final int MODIFIER_LOCKED = 2;

	/** Action: show or hide the system keyboard. */
	public static final int ACTION_KEYBOARD = 1;
	private static final int ACTION_EXPAND = 2;
	/** First action id a session may use for its own keys. */
	public static final int ACTION_CUSTOM = 100;

	private static final int WIDE_DP = 560;
	private static final int REPEAT_DELAY_MS = 400;
	private static final int REPEAT_INTERVAL_MS = 60;

	private static final int COLOR_PANEL = 0xFF111827;
	private static final int COLOR_KEY = 0xFF243044;
	private static final int COLOR_KEY_PRESSED = 0xFF3B4C68;
	private static final int COLOR_TEXT = 0xFFE2E8F0;
	private static final int COLOR_TAB_TEXT = 0xFF94A3B8;
	private static final int COLOR_TAB_ACTIVE = 0xFF1E293B;
	private static final int COLOR_ACCENT = 0xFF38BDF8;
	private static final int COLOR_ONCE = 0xFF12394F;
	private static final int COLOR_ONCE_TEXT = 0xFF7DD3FC;
	private static final int COLOR_LOCKED_TEXT = 0xFF082F49;

	public interface Listener {
		/** A key that has no character, or Enter/Backspace. */
		void onPanelKey(int keyCode);

		/** A character key (digits and symbols). */
		void onPanelText(char character);

		/** Ctrl, Alt, Shift or Win was tapped. */
		void onPanelModifier(int keyCode);

		/** Keys to press together: modifiers first, the key itself last. */
		void onPanelCombo(int[] keyCodes);

		void onPanelAction(int action);

		/** The arrow was tapped; the session calls {@link #setExpanded} if it agrees. */
		void onPanelExpand(boolean expand);
	}

	private enum Kind { KEY, TEXT, MODIFIER, COMBO, ACTION }

	/** One key of the panel. */
	public static final class Key
	{
		final Kind kind;
		final int code;
		final String label;
		final int icon;
		final int description;
		final int[] combo;

		private Key(Kind kind, int code, String label, int icon, int description, int[] combo)
		{
			this.kind = kind;
			this.code = code;
			this.label = label;
			this.icon = icon;
			this.description = description;
			this.combo = combo;
		}

		public static Key key(int keyCode, String label)
		{
			return new Key(Kind.KEY, keyCode, label, 0, 0, null);
		}

		public static Key key(int keyCode, int icon, int description)
		{
			return new Key(Kind.KEY, keyCode, null, icon, description, null);
		}

		public static Key text(char c)
		{
			return new Key(Kind.TEXT, c, String.valueOf(c), 0, 0, null);
		}

		public static Key modifier(int keyCode, String label)
		{
			return new Key(Kind.MODIFIER, keyCode, label, 0, 0, null);
		}

		public static Key combo(String label, int... keyCodes)
		{
			return new Key(Kind.COMBO, 0, label, 0, 0, keyCodes);
		}

		public static Key action(int action, int icon, int description)
		{
			return new Key(Kind.ACTION, action, null, icon, description, null);
		}

		boolean repeats()
		{
			if (kind != Kind.KEY)
				return false;
			switch (code)
			{
				case KeyEvent.KEYCODE_DPAD_LEFT:
				case KeyEvent.KEYCODE_DPAD_RIGHT:
				case KeyEvent.KEYCODE_DPAD_UP:
				case KeyEvent.KEYCODE_DPAD_DOWN:
				case KeyEvent.KEYCODE_DEL:
				case KeyEvent.KEYCODE_FORWARD_DEL:
				case KeyEvent.KEYCODE_PAGE_UP:
				case KeyEvent.KEYCODE_PAGE_DOWN:
					return true;
				default:
					return false;
			}
		}
	}

	/** A page of keys; a wide panel (landscape, tablet) may lay them out differently. */
	public static final class Tab
	{
		final String title;
		final int columns;
		final List<Key> keys;
		final int wideColumns;
		final List<Key> wideKeys;

		public Tab(String title, int columns, List<Key> keys, int wideColumns, List<Key> wideKeys)
		{
			this.title = title;
			this.columns = columns;
			this.keys = keys;
			this.wideColumns = wideColumns;
			this.wideKeys = wideKeys;
		}

		public Tab(String title, int columns, int wideColumns, List<Key> keys)
		{
			this(title, columns, keys, wideColumns, keys);
		}
	}

	private List<Key> mainKeys = Collections.emptyList();
	private List<Tab> tabs = Collections.emptyList();
	private List<Key> tabActions = Collections.emptyList();
	private Listener listener;
	private boolean expanded = false;
	private boolean wide = false;
	private int currentTab = 0;
	private final SparseIntArray modifierStates = new SparseIntArray();
	private final List<View> modifierViews = new ArrayList<>();

	public KeyPanel(Context context)
	{
		this(context, null);
	}

	public KeyPanel(Context context, AttributeSet attrs)
	{
		super(context, attrs);
		setOrientation(VERTICAL);
		setBackgroundColor(COLOR_PANEL);
		int pad = dp(5);
		setPadding(pad, pad, pad, pad);
		// keys keep their order in right-to-left locales, like on a real keyboard
		setLayoutDirection(LAYOUT_DIRECTION_LTR);
	}

	/** Sets the keys; [tabActions] are small extra buttons next to the tab titles. */
	public void setKeys(List<Key> mainKeys, List<Tab> tabs, List<Key> tabActions, Listener listener)
	{
		this.mainKeys = mainKeys;
		this.tabs = tabs;
		this.tabActions = tabActions;
		this.listener = listener;
		rebuild();
	}

	public boolean isExpanded()
	{
		return expanded;
	}

	public void setExpanded(boolean expanded)
	{
		if (this.expanded == expanded)
			return;
		this.expanded = expanded;
		rebuild();
	}

	/** Shows [keyCode] (Ctrl, Alt, Shift, Win) as off, on for one key, or locked. */
	public void setModifierState(int keyCode, int state)
	{
		if (modifierStates.get(keyCode, MODIFIER_OFF) == state)
			return;
		modifierStates.put(keyCode, state);
		for (View v : modifierViews)
			styleModifier(v);
	}

	// ---- key sets ----------------------------------------------------------------------

	/** Main row for a remote desktop (RDP, VNC). */
	public static List<Key> desktopMainKeys()
	{
		return Arrays.asList(
		    Key.key(KeyEvent.KEYCODE_ESCAPE, "Esc"), Key.key(KeyEvent.KEYCODE_TAB, "Tab"),
		    Key.modifier(KeyEvent.KEYCODE_CTRL_LEFT, "Ctrl"),
		    Key.modifier(KeyEvent.KEYCODE_ALT_LEFT, "Alt"),
		    Key.modifier(KeyEvent.KEYCODE_SHIFT_LEFT, "Shift"),
		    Key.modifier(KeyEvent.KEYCODE_META_LEFT, "Win"),
		    Key.action(ACTION_KEYBOARD, R.drawable.ic_key_keyboard, R.string.key_panel_keyboard));
	}

	/** Tabs for a remote desktop (RDP, VNC). */
	public static List<Tab> desktopTabs(Context context)
	{
		final int ctrl = KeyEvent.KEYCODE_CTRL_LEFT;
		final int alt = KeyEvent.KEYCODE_ALT_LEFT;
		final int shift = KeyEvent.KEYCODE_SHIFT_LEFT;
		final int win = KeyEvent.KEYCODE_META_LEFT;
		List<Key> nav = Arrays.asList(
		    Key.key(KeyEvent.KEYCODE_INSERT, "Ins"), Key.key(KeyEvent.KEYCODE_MOVE_HOME, "Home"),
		    Key.key(KeyEvent.KEYCODE_PAGE_UP, "PgUp"), Key.key(KeyEvent.KEYCODE_SYSRQ, "PrtSc"),
		    backspace(), up(), enter(), Key.key(KeyEvent.KEYCODE_FORWARD_DEL, "Del"),
		    Key.key(KeyEvent.KEYCODE_MOVE_END, "End"), Key.key(KeyEvent.KEYCODE_PAGE_DOWN, "PgDn"),
		    Key.key(KeyEvent.KEYCODE_MENU, R.drawable.ic_key_menu, R.string.key_panel_menu),
		    left(), down(), right());
		List<Key> combos = Arrays.asList(
		    Key.combo("Ctrl+Alt+Del", ctrl, alt, KeyEvent.KEYCODE_FORWARD_DEL),
		    Key.combo("Ctrl+Shift+Esc", ctrl, shift, KeyEvent.KEYCODE_ESCAPE),
		    Key.combo("Alt+Tab", alt, KeyEvent.KEYCODE_TAB),
		    Key.combo("Alt+F4", alt, KeyEvent.KEYCODE_F4),
		    Key.combo(context.getString(R.string.key_panel_start), win),
		    Key.combo("Win+R", win, KeyEvent.KEYCODE_R),
		    Key.combo("Win+E", win, KeyEvent.KEYCODE_E),
		    Key.combo("Win+L", win, KeyEvent.KEYCODE_L),
		    Key.combo("Win+D", win, KeyEvent.KEYCODE_D),
		    Key.combo("Ctrl+A", ctrl, KeyEvent.KEYCODE_A),
		    Key.combo("Ctrl+C", ctrl, KeyEvent.KEYCODE_C),
		    Key.combo("Ctrl+V", ctrl, KeyEvent.KEYCODE_V));
		return Arrays.asList(new Tab(context.getString(R.string.key_panel_navigation), 7, 7, nav),
		                     functionKeys(), digits(),
		                     new Tab(context.getString(R.string.key_panel_combos), 4, 6, combos));
	}

	public static Tab functionKeys()
	{
		List<Key> keys = new ArrayList<>();
		for (int i = 0; i < 12; i++)
			keys.add(Key.key(KeyEvent.KEYCODE_F1 + i, "F" + (i + 1)));
		return new Tab("F1–F12", 6, 12, keys);
	}

	private static Tab digits()
	{
		// portrait: a numeric pad; landscape: two rows, so the desktop stays visible
		List<Key> pad = texts("789/");
		pad.add(backspace());
		pad.addAll(texts("456*(123-)0.=+"));
		pad.add(enter());
		List<Key> rows = texts("1234567890");
		rows.addAll(texts("()/*-+=."));
		rows.add(backspace());
		rows.add(enter());
		return new Tab("123", 5, pad, 10, rows);
	}

	public static List<Key> texts(String characters)
	{
		List<Key> keys = new ArrayList<>();
		for (char c : characters.toCharArray())
			keys.add(Key.text(c));
		return keys;
	}

	public static Key backspace()
	{
		return Key.key(KeyEvent.KEYCODE_DEL, R.drawable.ic_key_backspace,
		               R.string.key_panel_backspace);
	}

	public static Key enter()
	{
		return Key.key(KeyEvent.KEYCODE_ENTER, R.drawable.ic_key_enter, R.string.key_panel_enter);
	}

	public static Key up()
	{
		return Key.key(KeyEvent.KEYCODE_DPAD_UP, R.drawable.ic_key_up, R.string.key_panel_up);
	}

	public static Key down()
	{
		return Key.key(KeyEvent.KEYCODE_DPAD_DOWN, R.drawable.ic_key_down, R.string.key_panel_down);
	}

	public static Key left()
	{
		return Key.key(KeyEvent.KEYCODE_DPAD_LEFT, R.drawable.ic_key_left, R.string.key_panel_left);
	}

	public static Key right()
	{
		return Key.key(KeyEvent.KEYCODE_DPAD_RIGHT, R.drawable.ic_key_right,
		               R.string.key_panel_right);
	}

	// ---- layout ------------------------------------------------------------------------

	@Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)
	{
		boolean nowWide = MeasureSpec.getSize(widthMeasureSpec) >= dp(WIDE_DP);
		if (nowWide != wide)
		{
			wide = nowWide;
			rebuild();
		}
		super.onMeasure(widthMeasureSpec, heightMeasureSpec);
	}

	private void rebuild()
	{
		removeAllViews();
		modifierViews.clear();

		LinearLayout main = addRow();
		for (Key key : mainKeys)
			addKey(main, key);
		if (tabs.isEmpty())
			return;
		addKey(main, expanded ? Key.action(ACTION_EXPAND, R.drawable.ic_key_collapse,
		                                   R.string.key_panel_collapse)
		                      : Key.action(ACTION_EXPAND, R.drawable.ic_key_expand,
		                                   R.string.key_panel_expand));
		if (!expanded)
			return;

		addTabTitles();
		Tab tab = tabs.get(currentTab);
		List<Key> keys = wide ? tab.wideKeys : tab.keys;
		int columns = wide ? tab.wideColumns : tab.columns;
		for (int start = 0; start < keys.size(); start += columns)
		{
			LinearLayout row = addRow();
			for (int i = start; i < start + columns; i++)
			{
				if (i < keys.size())
					addKey(row, keys.get(i));
				else
					addCell(row, new View(getContext())); // keeps the last row on the grid
			}
		}
	}

	private LinearLayout addRow()
	{
		LinearLayout row = new LinearLayout(getContext());
		addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, dp(wide ? 42 : 48)));
		return row;
	}

	private void addCell(LinearLayout row, View view)
	{
		LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
		int gap = dp(3);
		lp.setMargins(gap, gap, gap, gap);
		row.addView(view, lp);
	}

	private void addTabTitles()
	{
		LinearLayout row = new LinearLayout(getContext());
		addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, dp(wide ? 36 : 42)));
		for (int i = 0; i < tabs.size(); i++)
		{
			final int index = i;
			final boolean active = i == currentTab;
			TextView title = label(tabs.get(i).title, 13);
			title.setTextColor(active ? COLOR_ONCE_TEXT : COLOR_TAB_TEXT);
			title.setBackground(keyBackground(active ? COLOR_TAB_ACTIVE : COLOR_PANEL, 0));
			title.setSelected(active);
			title.setOnClickListener(v -> {
				if (currentTab == index)
					return;
				currentTab = index;
				rebuild();
			});
			addCell(row, title);
			// wide titles get more room, so that all of them keep the same text size
			((LayoutParams)title.getLayoutParams()).weight =
			    title.getPaint().measureText(tabs.get(i).title) + dp(10);
		}
		for (Key key : tabActions)
		{
			addKey(row, key);
			View v = row.getChildAt(row.getChildCount() - 1);
			LayoutParams lp = (LayoutParams)v.getLayoutParams();
			lp.weight = 0;
			lp.width = dp(34);
			v.setBackground(keyBackground(COLOR_PANEL, 0));
		}
	}

	@SuppressLint("ClickableViewAccessibility") // the click listener does the same thing
	private void addKey(LinearLayout row, Key key)
	{
		View view;
		if (key.icon != 0)
		{
			ImageView image = new ImageView(getContext());
			image.setImageResource(key.icon);
			image.setScaleType(ImageView.ScaleType.CENTER);
			image.setImageTintList(ColorStateList.valueOf(COLOR_TEXT));
			image.setContentDescription(getContext().getString(key.description));
			view = image;
		}
		else
			view = label(key.label, 14);
		view.setFocusable(false); // never takes the input focus from the session
		view.setTag(key);
		view.setOnClickListener(v -> press(v, key));
		if (key.kind == Kind.MODIFIER)
		{
			modifierViews.add(view);
			styleModifier(view);
		}
		else
			view.setBackground(keyBackground(COLOR_KEY, 0));
		if (key.repeats())
			view.setOnTouchListener(new Repeater(key));
		addCell(row, view);
	}

	private TextView label(String text, int maxSp)
	{
		TextView view = new TextView(getContext());
		view.setText(text);
		view.setTextColor(COLOR_TEXT);
		view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
		view.setGravity(Gravity.CENTER);
		view.setMaxLines(1);
		view.setIncludeFontPadding(false);
		view.setPadding(dp(2), 0, dp(2), 0);
		view.setFocusable(false);
		// long labels and large system fonts shrink to the key instead of being cut
		view.setAutoSizeTextTypeUniformWithConfiguration(8, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
		return view;
	}

	private void styleModifier(View view)
	{
		int state = modifierStates.get(((Key)view.getTag()).code, MODIFIER_OFF);
		int text = COLOR_TEXT;
		if (state == MODIFIER_ONCE)
		{
			text = COLOR_ONCE_TEXT;
			view.setBackground(keyBackground(COLOR_ONCE, COLOR_ACCENT));
		}
		else if (state == MODIFIER_LOCKED)
		{
			text = COLOR_LOCKED_TEXT;
			view.setBackground(keyBackground(COLOR_ACCENT, 0));
		}
		else
			view.setBackground(keyBackground(COLOR_KEY, 0));
		((TextView)view).setTextColor(text);
		view.setSelected(state != MODIFIER_OFF);
	}

	private Drawable keyBackground(int color, int outline)
	{
		StateListDrawable states = new StateListDrawable();
		states.addState(new int[] { android.R.attr.state_pressed },
		                rounded(COLOR_KEY_PRESSED, outline));
		states.addState(new int[0], rounded(color, outline));
		return states;
	}

	private Drawable rounded(int color, int outline)
	{
		GradientDrawable shape = new GradientDrawable();
		shape.setColor(color);
		shape.setCornerRadius(dp(8));
		if (outline != 0)
			shape.setStroke(dp(2), outline);
		return shape;
	}

	private int dp(int value)
	{
		return Math.round(value * getResources().getDisplayMetrics().density);
	}

	// ---- input -------------------------------------------------------------------------

	private void press(View view, Key key)
	{
		view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
		send(key);
	}

	private void send(Key key)
	{
		if (listener == null)
			return;
		switch (key.kind)
		{
			case KEY:
				listener.onPanelKey(key.code);
				break;
			case TEXT:
				listener.onPanelText((char)key.code);
				break;
			case MODIFIER:
				listener.onPanelModifier(key.code);
				break;
			case COMBO:
				listener.onPanelCombo(key.combo);
				break;
			case ACTION:
				if (key.code == ACTION_EXPAND)
					listener.onPanelExpand(!expanded);
				else
					listener.onPanelAction(key.code);
				break;
		}
	}

	/** Sends the key on touch and keeps sending it while it is held. */
	private final class Repeater implements OnTouchListener
	{
		private final Key key;
		private View held;
		private final Runnable repeat = new Runnable() {
			@Override public void run()
			{
				if (held == null || !held.isShown())
					return;
				send(key);
				if (held != null)
					held.postDelayed(this, REPEAT_INTERVAL_MS);
			}
		};

		Repeater(Key key)
		{
			this.key = key;
		}

		@SuppressLint("ClickableViewAccessibility")
		@Override public boolean onTouch(View v, MotionEvent event)
		{
			switch (event.getActionMasked())
			{
				case MotionEvent.ACTION_DOWN:
					v.setPressed(true);
					held = v;
					press(v, key);
					v.postDelayed(repeat, REPEAT_DELAY_MS);
					break;
				case MotionEvent.ACTION_UP:
				case MotionEvent.ACTION_CANCEL:
					v.setPressed(false);
					held = null;
					v.removeCallbacks(repeat);
					break;
				default:
					break;
			}
			return true;
		}
	}
}
