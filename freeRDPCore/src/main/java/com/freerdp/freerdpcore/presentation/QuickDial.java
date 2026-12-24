/*
   Floating session button with a ring of quick actions around it

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
*/

package com.freerdp.freerdpcore.presentation;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;

import com.freerdp.freerdpcore.R;

/**
 * A small round button. A tap opens a ring with the actions around it and the ring stays
 * until the next tap on the button, so every action is one tap away. The whole thing can be
 * dragged by any part. Next to the left or right edge the ring is an arc facing the screen.
 *
 * The view is a square around the button; touches outside of what is drawn fall through to
 * the desktop. It moves itself inside its parent, see {@link #place}.
 */
public class QuickDial extends ViewGroup
{
	public static final int KEYBOARD = 0;
	public static final int POINTER = 1;
	public static final int FUNCTION_KEYS = 2;
	public static final int MENU = 3;
	private static final int COUNT = 4;

	public interface Listener
	{
		void onDialAction(int action);
		void onDialLongPress();
		/** The place or the open state was changed by the user. */
		void onDialChanged();
	}

	// sizes in dp
	private static final int SIZE = 140;
	private static final int BUTTON_RADIUS = 20;
	private static final int BUTTON_TOUCH_RADIUS = 24;
	private static final int RING_RADIUS = 44; // the middle of the band
	private static final int RING_WIDTH = 36;
	private static final int ITEM_SIZE = 32;
	private static final int ICON_PADDING = 7;
	/** Closest the centre gets to the edges: closed, and with the ring open. */
	private static final int MARGIN = 26;
	private static final int OPEN_MARGIN = 66;
	private static final float MIN_SCALE = 0.75f;

	private static final int COLOR_BAND = 0xFF202124;
	private static final int COLOR_OUTLINE = 0xFF74777C;
	private static final int COLOR_PRESSED = 0xFF3B4C68;
	private static final int COLOR_ACCENT = 0xFF38BDF8;
	private static final int COLOR_ON_ACCENT = 0xFF082F49;

	private static final float IDLE_ALPHA_CLOSED = 0.55f;
	private static final float IDLE_ALPHA_OPEN = 0.7f;
	private static final int FADE_DELAY_MS = 1200;
	private static final int ANIMATION_MS = 160;

	// degrees, counterclockwise from the right
	private static final float[] FULL = { 90, 180, 270, 360 };
	private static final float[] FACING_LEFT = { 103.5f, 154.5f, 205.5f, 256.5f };
	private static final float[] FACING_RIGHT = { 76.5f, 25.5f, -25.5f, -76.5f };

	private final float density = getResources().getDisplayMetrics().density;
	private final int touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
	private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final ImageButton center;
	private final ImageButton[] items = new ImageButton[COUNT];
	private final boolean[] active = new boolean[COUNT];
	private float[] angles = FACING_LEFT;

	private Listener listener;
	private boolean open;
	private float openness; // 0 closed .. 1 open, animated
	private ValueAnimator openAnimator;
	private ObjectAnimator fadeAnimator;

	// the user's place as a share of the free space, so it survives rotation
	private float placeX = 1f;
	private float placeY = 0.5f;
	private boolean placed;
	private View bottomNeighbour;

	private View pressed;
	private boolean dragging;
	private float downX, downY, grabX, grabY;
	private long touchDownTime;

	public QuickDial(Context context, AttributeSet attrs)
	{
		super(context, attrs);
		setWillNotDraw(false);
		band.setStyle(Paint.Style.STROKE);
		band.setStrokeCap(Paint.Cap.ROUND);

		addItem(KEYBOARD, R.drawable.ic_key_keyboard, R.string.menu_sys_keyboard);
		addItem(POINTER, R.drawable.ic_session_mouse, R.string.menu_mouse_pointer_on);
		addItem(FUNCTION_KEYS, R.drawable.ic_session_keys, R.string.menu_ext_keyboard);
		addItem(MENU, R.drawable.ic_session_more, R.string.session_menu);
		center = button(R.drawable.ic_session_menu, 10);
		GradientDrawable background = circle(COLOR_BAND);
		background.setStroke(Math.round(density), COLOR_OUTLINE);
		center.setBackground(background);
		center.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
		center.setOnClickListener(v -> {
			setOpen(!open);
			if (listener != null)
				listener.onDialChanged();
		});
		addView(center);
		describeCenter();
		applyOpenness(0);
		setAlpha(IDLE_ALPHA_CLOSED);
	}

	private void addItem(int action, int icon, int label)
	{
		ImageButton item = button(icon, ICON_PADDING);
		StateListDrawable background = new StateListDrawable();
		background.addState(new int[] { android.R.attr.state_pressed }, circle(COLOR_PRESSED));
		background.addState(new int[] { android.R.attr.state_selected }, circle(COLOR_ACCENT));
		background.addState(new int[] { android.R.attr.state_hovered }, circle(COLOR_PRESSED));
		background.addState(new int[] {}, circle(0));
		item.setBackground(background);
		item.setImageTintList(new ColorStateList(
		    new int[][] { { android.R.attr.state_pressed },
			              { android.R.attr.state_selected },
			              {} },
		    new int[] { 0xFFFFFFFF, COLOR_ON_ACCENT, 0xFFFFFFFF }));
		item.setOnClickListener(v -> {
			if (listener != null)
				listener.onDialAction(action);
		});
		items[action] = item;
		addView(item);
		setLabel(action, getContext().getString(label));
	}

	private ImageButton button(int icon, int padding)
	{
		ImageButton button = new ImageButton(getContext());
		button.setImageResource(icon);
		button.setScaleType(ImageView.ScaleType.FIT_CENTER);
		int p = dp(padding);
		button.setPadding(p, p, p, p);
		// the session view must keep the focus, or the system keyboard closes
		button.setFocusable(false);
		return button;
	}

	private static GradientDrawable circle(int color)
	{
		GradientDrawable shape = new GradientDrawable();
		shape.setShape(GradientDrawable.OVAL);
		shape.setColor(color);
		return shape;
	}

	private int dp(float value)
	{
		return Math.round(value * density);
	}

	// ****************************************************************************
	// State

	public void setListener(Listener listener)
	{
		this.listener = listener;
	}

	/** The dial stays above this view while it is visible. */
	public void setBottomNeighbour(View view)
	{
		bottomNeighbour = view;
	}

	public void setLabel(int action, String label)
	{
		items[action].setContentDescription(label);
		items[action].setTooltipText(label);
	}

	/** Highlights an action that is switched on. */
	public void setActive(int action, boolean on)
	{
		if (active[action] == on)
			return;
		active[action] = on;
		items[action].setSelected(on);
		invalidate();
	}

	public boolean isOpen()
	{
		return open;
	}

	public float getPlaceX()
	{
		return placeX;
	}

	public float getPlaceY()
	{
		return placeY;
	}

	/** Restores what {@link Listener#onDialChanged} told to save. */
	public void restore(float x, float y, boolean open)
	{
		placeX = clamp(x, 0, 1);
		placeY = clamp(y, 0, 1);
		this.open = open;
		applyOpenness(open ? 1 : 0);
		describeCenter();
		setAlpha(idleAlpha());
		place(false);
	}

	private void setOpen(boolean open)
	{
		this.open = open;
		describeCenter();
		if (openAnimator != null)
			openAnimator.cancel();
		openAnimator = ValueAnimator.ofFloat(openness, open ? 1 : 0);
		openAnimator.setDuration(ANIMATION_MS);
		openAnimator.addUpdateListener(a -> applyOpenness((float)a.getAnimatedValue()));
		openAnimator.start();
		place(true);
		fadeLater();
	}

	private void describeCenter()
	{
		center.setImageResource(open ? R.drawable.ic_session_close : R.drawable.ic_session_menu);
		String label =
		    getContext().getString(open ? R.string.quick_dial_close : R.string.quick_dial_open);
		center.setContentDescription(label);
		center.setTooltipText(label);
	}

	private void applyOpenness(float value)
	{
		openness = value;
		for (ImageButton item : items)
		{
			item.setVisibility(value > 0 ? VISIBLE : INVISIBLE);
			item.setAlpha(value);
		}
		positionItems();
		invalidate();
	}

	/** When the current touch started (uptime), 0 for clicks that are not touches. */
	public long getTouchDownTime()
	{
		return touchDownTime;
	}

	// ****************************************************************************
	// Place and size

	@Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)
	{
		for (int i = 0; i < getChildCount(); i++)
		{
			View child = getChildAt(i);
			int size = MeasureSpec.makeMeasureSpec(
			    child == center ? dp(2 * BUTTON_RADIUS) : dp(ITEM_SIZE), MeasureSpec.EXACTLY);
			child.measure(size, size);
		}
		setMeasuredDimension(dp(SIZE), dp(SIZE));
	}

	@Override protected void onLayout(boolean changed, int l, int t, int r, int b)
	{
		// every button in the middle; the ring moves them by translation
		for (int i = 0; i < getChildCount(); i++)
		{
			View child = getChildAt(i);
			int left = (r - l - child.getMeasuredWidth()) / 2;
			int top = (b - t - child.getMeasuredHeight()) / 2;
			child.layout(left, top, left + child.getMeasuredWidth(),
			             top + child.getMeasuredHeight());
		}
	}

	private float ringRadius()
	{
		return RING_RADIUS * density * (0.4f + 0.6f * openness);
	}

	private void positionItems()
	{
		for (int i = 0; i < COUNT; i++)
		{
			double a = Math.toRadians(angles[i]);
			items[i].setTranslationX((float)Math.cos(a) * ringRadius());
			items[i].setTranslationY((float)-Math.sin(a) * ringRadius());
		}
	}

	/** Puts the dial where the user left it, or as near as the free space allows. */
	public void place(boolean animate)
	{
		View parent = (View)getParent();
		if (parent == null || parent.getWidth() == 0)
			return;
		float margin = dp(MARGIN);
		float x = lerp(parent.getPaddingLeft() + margin,
		               parent.getWidth() - parent.getPaddingRight() - margin, placeX);
		float y = lerp(parent.getPaddingTop() + margin, parent.getHeight() - margin, placeY);
		moveTo(x, y, animate && placed);
		placed = true;
	}

	private float freeBottom(View parent)
	{
		float bottom = parent.getHeight() - parent.getPaddingBottom();
		if (bottomNeighbour != null && bottomNeighbour.getVisibility() == VISIBLE)
			bottom = Math.min(bottom, bottomNeighbour.getTop());
		return bottom;
	}

	/** Moves the centre to x, y of the parent, kept inside the free space. */
	private void moveTo(float x, float y, boolean animate)
	{
		View parent = (View)getParent();
		float left = parent.getPaddingLeft();
		float right = parent.getWidth() - parent.getPaddingRight();
		float top = parent.getPaddingTop();
		float bottom = freeBottom(parent);

		// little room (a phone in landscape with the keyboard open): a smaller ring
		float scale = open ? clamp((bottom - top) / dp(2 * OPEN_MARGIN), MIN_SCALE, 1) : 1;
		float marginY = dp(open ? OPEN_MARGIN : MARGIN) * scale;
		x = clamp(x, left + dp(MARGIN), right - dp(MARGIN));
		y = clamp(y, top + marginY, bottom - marginY);

		float reach = dp(OPEN_MARGIN) * scale;
		angles = x > right - reach ? FACING_LEFT : x < left + reach ? FACING_RIGHT : FULL;
		positionItems();
		invalidate();

		float viewX = x - dp(SIZE) / 2f;
		float viewY = y - dp(SIZE) / 2f;
		animate().cancel();
		if (animate)
			animate().x(viewX).y(viewY).scaleX(scale).scaleY(scale).setDuration(ANIMATION_MS);
		else
		{
			setX(viewX);
			setY(viewY);
			setScaleX(scale);
			setScaleY(scale);
		}
	}

	/** What is drawn, in the coordinates of the window. */
	public void getShapeInWindow(Rect out)
	{
		int[] parent = new int[2];
		((View)getParent()).getLocationInWindow(parent);
		float cx = parent[0] + getX() + getWidth() / 2f;
		float cy = parent[1] + getY() + getHeight() / 2f;
		float small = dp(BUTTON_RADIUS) * getScaleX();
		float big = open ? dp(RING_RADIUS + RING_WIDTH / 2f) * getScaleX() : small;
		out.set(Math.round(cx - (angles == FACING_RIGHT ? small : big)), Math.round(cy - big),
		        Math.round(cx + (angles == FACING_LEFT ? small : big)), Math.round(cy + big));
	}

	@Override protected void onAttachedToWindow()
	{
		super.onAttachedToWindow();
		// also runs when the keyboard or the key panel comes and goes
		((View)getParent())
		    .addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
			    if (!dragging)
				    place(true);
		    });
	}

	// ****************************************************************************
	// Drawing

	@Override protected void onDraw(Canvas canvas)
	{
		if (openness <= 0)
			return;
		float c = getWidth() / 2f;
		float r = ringRadius();
		float width = RING_WIDTH * density * openness;
		drawBand(canvas, c, r, width + 2 * density, COLOR_OUTLINE);
		drawBand(canvas, c, r, width, COLOR_BAND);
	}

	private void drawBand(Canvas canvas, float c, float r, float width, int color)
	{
		band.setColor(color);
		band.setStrokeWidth(width);
		if (angles == FULL)
			canvas.drawCircle(c, c, r, band);
		else
			canvas.drawArc(c - r, c - r, c + r, c + r, -angles[0], angles[0] - angles[COUNT - 1],
			               false, band);
	}

	@Override protected void dispatchDraw(Canvas canvas)
	{
		super.dispatchDraw(canvas);
		// closed: a dot tells that something is switched on
		boolean any = active[KEYBOARD] || active[POINTER] || active[FUNCTION_KEYS];
		if (openness >= 1 || !any)
			return;
		float x = getWidth() / 2f + dp(14);
		float y = getHeight() / 2f - dp(14);
		dot.setColor(COLOR_BAND);
		canvas.drawCircle(x, y, 7 * density * (1 - openness), dot);
		dot.setColor(COLOR_ACCENT);
		canvas.drawCircle(x, y, 5 * density * (1 - openness), dot);
	}

	private float idleAlpha()
	{
		return open ? IDLE_ALPHA_OPEN : IDLE_ALPHA_CLOSED;
	}

	private void wake()
	{
		if (fadeAnimator != null)
			fadeAnimator.cancel();
		setAlpha(1);
	}

	private void fadeLater()
	{
		if (fadeAnimator != null)
			fadeAnimator.cancel();
		fadeAnimator = ObjectAnimator.ofFloat(this, ALPHA, idleAlpha());
		fadeAnimator.setStartDelay(FADE_DELAY_MS);
		fadeAnimator.start();
	}

	// ****************************************************************************
	// Touch

	/** The button under x, y, or null outside of the drawn shape. */
	private View buttonAt(float x, float y)
	{
		float dx = (x - getWidth() / 2f) / density;
		float dy = (y - getHeight() / 2f) / density;
		double distance = Math.hypot(dx, dy);
		if (distance <= BUTTON_TOUCH_RADIUS)
			return center;
		if (!open)
			return null;
		View nearest = null;
		double nearestDistance = Double.MAX_VALUE;
		for (int i = 0; i < COUNT; i++)
		{
			double a = Math.toRadians(angles[i]);
			double d = Math.hypot(dx - Math.cos(a) * RING_RADIUS, dy + Math.sin(a) * RING_RADIUS);
			if (d < nearestDistance)
			{
				nearestDistance = d;
				nearest = items[i];
			}
		}
		// on the band, or within the round ends of the arc
		double halfBand = RING_WIDTH / 2.0 + 3;
		boolean onBand = Math.abs(distance - RING_RADIUS) <= halfBand;
		double reach = angles == FULL ? Double.MAX_VALUE : ITEM_SIZE * 0.75;
		return onBand && nearestDistance <= reach ? nearest : null;
	}

	@Override public boolean onInterceptTouchEvent(MotionEvent e)
	{
		return true; // any part can be the start of a drag
	}

	@SuppressLint("ClickableViewAccessibility") // clicks go to the buttons, see performClick
	@Override public boolean onTouchEvent(MotionEvent e)
	{
		View parent = (View)getParent();
		switch (e.getActionMasked())
		{
			case MotionEvent.ACTION_DOWN:
				pressed = buttonAt(e.getX(), e.getY());
				if (pressed == null)
					return false; // the desktop gets it
				downX = e.getRawX();
				downY = e.getRawY();
				grabX = getX() + getWidth() / 2f - downX;
				grabY = getY() + getHeight() / 2f - downY;
				dragging = false;
				pressed.setPressed(true);
				wake();
				return true;
			case MotionEvent.ACTION_MOVE:
				if (pressed == null)
					return false;
				if (!dragging && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) > touchSlop)
				{
					dragging = true;
					pressed.setPressed(false);
				}
				if (dragging)
					moveTo(e.getRawX() + grabX, e.getRawY() + grabY, false);
				return true;
			case MotionEvent.ACTION_UP:
				if (pressed == null)
					return false;
				View target = pressed;
				pressed = null;
				target.setPressed(false);
				fadeLater();
				if (dragging)
				{
					dragging = false;
					rememberPlace(parent);
				}
				else if (target == center && e.getEventTime() - e.getDownTime() >=
				                                 ViewConfiguration.getLongPressTimeout())
				{
					performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
					if (listener != null)
						listener.onDialLongPress();
				}
				else
				{
					touchDownTime = e.getDownTime();
					target.performClick();
					touchDownTime = 0;
				}
				return true;
			case MotionEvent.ACTION_CANCEL:
				if (pressed != null)
					pressed.setPressed(false);
				pressed = null;
				dragging = false;
				fadeLater();
				place(true);
				return true;
		}
		return pressed != null;
	}

	private void rememberPlace(View parent)
	{
		float margin = dp(MARGIN);
		float left = parent.getPaddingLeft() + margin;
		float right = parent.getWidth() - parent.getPaddingRight() - margin;
		float top = parent.getPaddingTop() + margin;
		float bottom = parent.getHeight() - margin;
		placeX = right > left ? clamp((getX() + getWidth() / 2f - left) / (right - left), 0, 1) : 1;
		placeY =
		    bottom > top ? clamp((getY() + getHeight() / 2f - top) / (bottom - top), 0, 1) : 0.5f;
		if (listener != null)
			listener.onDialChanged();
	}

	private static float lerp(float from, float to, float share)
	{
		return from + (to - from) * share;
	}

	private static float clamp(float value, float min, float max)
	{
		return Math.max(min, Math.min(value, max));
	}
}
