/*
   Android Session view

   Copyright 2013 Thincast Technologies GmbH, Author: Martin Fleisz

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
*/

package com.freerdp.freerdpcore.presentation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.text.InputType;
import android.util.AttributeSet;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import androidx.annotation.NonNull;

import com.freerdp.freerdpcore.application.SessionState;
import com.freerdp.freerdpcore.services.LibFreeRDP;
import com.freerdp.freerdpcore.utils.DoubleGestureDetector;
import com.freerdp.freerdpcore.utils.GestureDetector;
import com.freerdp.freerdpcore.utils.Mouse;

import java.util.Stack;

public class SessionView extends View
{
	public static final float MAX_SCALE_FACTOR = 3.0f;
	public static final float MIN_SCALE_FACTOR = 1.0f;
	private static final String TAG = "SessionView";
	private static final float SCALE_FACTOR_DELTA = 0.0001f;
	private static final float TOUCH_SCROLL_DELTA = 10.0f;
	private int width;
	private int height;
	private BitmapDrawable surface;
	private Stack<Rect> invalidRegions;
	private int touchPointerPaddingWidth = 0;
	private int touchPointerPaddingHeight = 0;
	private SessionViewListener sessionViewListener = null;
	// helpers for scaling gesture handling
	private float scaleFactor = 1.0f;
	private float minScaleFactor = MIN_SCALE_FACTOR;
	private int offsetX = 0;
	private int offsetY = 0;
	private int doubleTapSlopSquare;
	private int touchSlopSquare;
	private float density;
	// direct touch (1.7.2 behaviour): Windows only accepts two clicks as a double click
	// when they land within a few pixels, which two finger taps rarely do
	private static final long DOUBLE_CLICK_MS = 500;
	private int lastTapX, lastTapY;
	private float lastTapViewX, lastTapViewY;
	private long lastTapTime = 0;
	private GestureDetector gestureDetector;
	private Matrix scaleMatrix;
	private Matrix invScaleMatrix;
	private RectF invalidRegionF;
	private SessionState currentSession;

	// private static final String TAG = "FreeRDP.SessionView";
	private DoubleGestureDetector doubleGestureDetector;
	public SessionView(Context context)
	{
		super(context);
		initSessionView(context);
	}

	public SessionView(Context context, AttributeSet attrs)
	{
		super(context, attrs);
		initSessionView(context);
	}

	public SessionView(Context context, AttributeSet attrs, int defStyle)
	{
		super(context, attrs, defStyle);
		initSessionView(context);
	}

	private void initSessionView(Context context)
	{
		invalidRegions = new Stack<>();
		ViewConfiguration vc = ViewConfiguration.get(context);
		touchSlopSquare = vc.getScaledTouchSlop() * vc.getScaledTouchSlop();
		density = context.getResources().getDisplayMetrics().density;
		sessionGestureListener = new SessionGestureListener();
		gestureDetector = new GestureDetector(context, sessionGestureListener, null, true);
		// a held finger means "right click" (or a drag once it moves), so use the system
		// long-press delay instead of the detector's 100 ms default
		gestureDetector.setLongPressTimeout(ViewConfiguration.getLongPressTimeout());
		dragSlopSquare = touchSlopSquare;
		doubleGestureDetector =
		    new DoubleGestureDetector(context, null, new SessionDoubleGestureListener());

		scaleFactor = 1.0f;
		scaleMatrix = new Matrix();
		invScaleMatrix = new Matrix();
		invalidRegionF = new RectF();
		int slop = vc.getScaledDoubleTapSlop();
		doubleTapSlopSquare = slop * slop;
		// System bars are managed by SessionActivity (WindowInsetsController); the
		// legacy per-view setSystemUiVisibility flags would fight with it.
	}

	/* External Mouse Hover */
	@Override public boolean onHoverEvent(MotionEvent event)
	{
		if (event.getAction() == MotionEvent.ACTION_HOVER_MOVE)
		{
			// Handle hover move event
			float x = event.getX();
			float y = event.getY();
			// Perform actions based on the hover position (x, y)
			MotionEvent mappedEvent = mapTouchEvent(event);
			LibFreeRDP.sendCursorEvent(currentSession.getInstance(), (int)mappedEvent.getX(),
			                           (int)mappedEvent.getY(), Mouse.getMoveEvent());
		}
		// Return true to indicate that you've handled the event
		return true;
	}

	public void setScaleGestureDetector(ScaleGestureDetector scaleGestureDetector)
	{
		doubleGestureDetector.setScaleGestureDetector(scaleGestureDetector);
	}

	public void setSessionViewListener(SessionViewListener sessionViewListener)
	{
		this.sessionViewListener = sessionViewListener;
	}

	public void addInvalidRegion(Rect invalidRegion)
	{
		// correctly transform invalid region depending on current scaling
		invalidRegionF.set(invalidRegion);
		scaleMatrix.mapRect(invalidRegionF);
		invalidRegionF.roundOut(invalidRegion);
		invalidRegion.offset(offsetX, offsetY);

		invalidRegions.add(invalidRegion);
	}

	public void invalidateRegion()
	{
		invalidate(invalidRegions.pop());
	}

	public void onSurfaceChange(SessionState session)
	{
		surface = session.getSurface();
		Bitmap bitmap = surface.getBitmap();
		width = bitmap.getWidth();
		height = bitmap.getHeight();
		surface.setBounds(0, 0, width, height);

		setMinimumWidth(width);
		setMinimumHeight(height);

		requestLayout();
		currentSession = session;
	}

	public float getZoom()
	{
		return scaleFactor;
	}

	public void setZoom(float factor)
	{
		// calc scale matrix and inverse scale matrix (to correctly transform the view and moues
		// coordinates)
		scaleFactor = factor;
		scaleMatrix.setScale(scaleFactor, scaleFactor);
		invScaleMatrix.setScale(1.0f / scaleFactor, 1.0f / scaleFactor);

		// update layout
		requestLayout();
	}

	public boolean isAtMaxZoom()
	{
		return (scaleFactor > (MAX_SCALE_FACTOR - SCALE_FACTOR_DELTA));
	}

	/**
	 * Lowest zoom the user can reach. Defaults to 1:1, but is lowered to the
	 * "fit to screen" factor when the remote desktop is larger than the view
	 * (e.g. a landscape session shown on a portrait screen).
	 */
	public float getMinZoom()
	{
		return minScaleFactor;
	}

	public void setMinZoom(float factor)
	{
		minScaleFactor = Math.min(MIN_SCALE_FACTOR, Math.max(0.05f, factor));
	}

	public boolean isAtMinZoom()
	{
		return (scaleFactor < (minScaleFactor + SCALE_FACTOR_DELTA));
	}

	public boolean zoomIn(float factor)
	{
		boolean res = true;
		scaleFactor += factor;
		if (scaleFactor > (MAX_SCALE_FACTOR - SCALE_FACTOR_DELTA))
		{
			scaleFactor = MAX_SCALE_FACTOR;
			res = false;
		}
		setZoom(scaleFactor);
		return res;
	}

	public boolean zoomOut(float factor)
	{
		boolean res = true;
		scaleFactor -= factor;
		if (scaleFactor < (minScaleFactor + SCALE_FACTOR_DELTA))
		{
			scaleFactor = minScaleFactor;
			res = false;
		}
		setZoom(scaleFactor);
		return res;
	}

	public void setTouchPointerPadding(int width, int height)
	{
		touchPointerPaddingWidth = width;
		touchPointerPaddingHeight = height;
		requestLayout();
	}

	public int getTouchPointerPaddingWidth()
	{
		return touchPointerPaddingWidth;
	}

	public int getTouchPointerPaddingHeight()
	{
		return touchPointerPaddingHeight;
	}

	/** Horizontal offset of the desktop inside this view (centering when it is smaller). */
	public int getOffsetX()
	{
		return offsetX;
	}

	public int getOffsetY()
	{
		return offsetY;
	}

	// When the scaled desktop is smaller than the viewport (fit-to-screen), center it
	// instead of pinning it to the top-left corner.
	private void updateCenteringOffsets(int contentWidth, int contentHeight)
	{
		View parent = (View)getParent();
		int pw = parent != null ? parent.getWidth() : 0;
		int ph = parent != null ? parent.getHeight() : 0;
		offsetX = Math.max(0, (pw - contentWidth) / 2);
		offsetY = Math.max(0, (ph - contentHeight) / 2);
	}

	@Override public void onMeasure(int widthMeasureSpec, int heightMeasureSpec)
	{
		int contentWidth = (int)(width * scaleFactor) + touchPointerPaddingWidth;
		int contentHeight = (int)(height * scaleFactor) + touchPointerPaddingHeight;
		updateCenteringOffsets(contentWidth, contentHeight);
		this.setMeasuredDimension(contentWidth + 2 * offsetX, contentHeight + 2 * offsetY);
	}

	@Override public void onDraw(@NonNull Canvas canvas)
	{
		super.onDraw(canvas);

		canvas.drawColor(Color.BLACK);
		canvas.save();
		canvas.translate(offsetX, offsetY);
		canvas.concat(scaleMatrix);
		if (surface != null)
		{
			surface.draw(canvas);
		}
		canvas.restore();
	}

	// dirty hack: we call back to our activity and call onBackPressed as this doesn't reach us when
	// the soft keyboard is shown ...
	@Override public boolean dispatchKeyEventPreIme(KeyEvent event)
	{
		if (event.getKeyCode() == KeyEvent.KEYCODE_BACK &&
		    event.getAction() == KeyEvent.ACTION_DOWN)
			((SessionActivity)this.getContext()).onBackPressed();
		return super.dispatchKeyEventPreIme(event);
	}

	// perform mapping on the touch event's coordinates according to the current scaling
	private MotionEvent mapTouchEvent(MotionEvent event)
	{
		MotionEvent mappedEvent = MotionEvent.obtain(event);
		float[] coordinates = { mappedEvent.getX() - offsetX, mappedEvent.getY() - offsetY };
		invScaleMatrix.mapPoints(coordinates);
		mappedEvent.setLocation(coordinates[0], coordinates[1]);
		return mappedEvent;
	}

	// perform mapping on the double touch event's coordinates according to the current scaling
	private MotionEvent mapDoubleTouchEvent(MotionEvent event)
	{
		MotionEvent mappedEvent = MotionEvent.obtain(event);
		float[] coordinates = { (mappedEvent.getX(0) + mappedEvent.getX(1)) / 2 - offsetX,
			                    (mappedEvent.getY(0) + mappedEvent.getY(1)) / 2 - offsetY };
		invScaleMatrix.mapPoints(coordinates);
		mappedEvent.setLocation(coordinates[0], coordinates[1]);
		return mappedEvent;
	}

	@Override public boolean onTouchEvent(MotionEvent event)
	{
		if (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE)
			return onMouseEvent(event);
		if (pointerMode)
			onFingerEvent(event); // touchpad-style mouse pointer
		else
		{
			// direct touch: tap clicks at once, hold = right click on release,
			// hold and move = drag
			int action = event.getActionMasked();
			if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL)
				sessionGestureListener.abortHold(event);
			gestureDetector.onTouchEvent(event);
		}
		doubleGestureDetector.onTouchEvent(event);
		return true;
	}

	public interface SessionViewListener {
		void onSessionViewBeginTouch();

		void onSessionViewEndTouch();

		void onSessionViewLeftTouch(int x, int y, boolean down);

		void onSessionViewRightTouch(int x, int y, boolean down);

		void onSessionViewMove(int x, int y);

		void onSessionViewScroll(boolean down);

		/** Mouse pointer mode: the finger moved the pointer by (dx, dy) screen pixels. */
		void onSessionViewPointerMove(float dx, float dy);

		/** Mouse pointer mode: a button event at the pointer position. */
		void onSessionViewPointerButton(boolean right, boolean down);

		/** Text typed on the soft keyboard (committed or composing delta). */
		void onSessionViewText(CharSequence text);

		/** Key event coming from the soft keyboard's input connection (Backspace, Enter, ...). */
		void onSessionViewKeyEvent(KeyEvent event);
	}

	// ---------------------------------------------------------------------------------
	// One-finger touch handling in mouse pointer mode (direct touch uses
	// SessionGestureListener above):
	//   tap                  left click (sent after the double-tap timeout)
	//   double tap           double click
	//   touch and hold       right click, sent as soon as the hold is recognised
	//   tap, then hold+move  left-button drag
	// Direct mode clicks where the finger is (a hold clicks at the hold point) and lets
	// a plain one-finger move pan the zoomed desktop. Pointer mode works like a
	// touchpad: a move anywhere on the screen moves the pointer and clicks land at it.

	private boolean pointerMode = false;

	public void setPointerMode(boolean on)
	{
		cancelFingerGesture();
		sessionGestureListener.longPressInProgress = false;
		sessionGestureListener.dragging = false;
		pointerMode = on;
	}

	public boolean isPointerMode()
	{
		return pointerMode;
	}

	private final Runnable longPressRunnable = this::onFingerLongPress;
	private final Runnable pendingClickRunnable = this::flushPendingClick;

	private boolean fingerDown = false;
	private boolean fingerMulti = false;
	private boolean fingerMoved = false;
	private boolean fingerLongFired = false;
	private boolean fingerSecondTap = false;
	private boolean fingerDragging = false;
	private boolean scrollLocked = false;
	private float downX, downY, lastRawX, lastRawY;
	private long lastMoveTime;

	// a tap waiting to see whether a second tap follows
	private boolean clickPending = false;
	private int pendingX, pendingY; // session coordinates (direct mode)
	private float pendingViewX, pendingViewY;
	private long pendingUpTime;

	private void lockScroll()
	{
		if (!scrollLocked)
		{
			scrollLocked = true;
			sessionViewListener.onSessionViewBeginTouch();
		}
	}

	private void unlockScroll()
	{
		if (scrollLocked)
		{
			scrollLocked = false;
			sessionViewListener.onSessionViewEndTouch();
		}
	}

	private Point mapPoint(float viewX, float viewY)
	{
		float[] c = { viewX - offsetX, viewY - offsetY };
		invScaleMatrix.mapPoints(c);
		return new Point((int)c[0], (int)c[1]);
	}

	private void click(boolean right, int x, int y)
	{
		if (pointerMode)
		{
			sessionViewListener.onSessionViewPointerButton(right, true);
			sessionViewListener.onSessionViewPointerButton(right, false);
		}
		else if (right)
		{
			sessionViewListener.onSessionViewRightTouch(x, y, true);
			sessionViewListener.onSessionViewRightTouch(x, y, false);
		}
		else
		{
			sessionViewListener.onSessionViewLeftTouch(x, y, true);
			sessionViewListener.onSessionViewLeftTouch(x, y, false);
		}
	}

	private void flushPendingClick()
	{
		removeCallbacks(pendingClickRunnable);
		if (!clickPending)
			return;
		clickPending = false;
		click(false, pendingX, pendingY);
	}

	private void releaseDrag()
	{
		if (!fingerDragging)
			return;
		fingerDragging = false;
		if (pointerMode)
			sessionViewListener.onSessionViewPointerButton(false, false);
		else
			sessionViewListener.onSessionViewLeftTouch(pendingX, pendingY, false);
	}

	private void cancelFingerGesture()
	{
		removeCallbacks(longPressRunnable);
		releaseDrag();
		fingerDown = false;
		flushPendingClick();
		unlockScroll();
	}

	private void onFingerLongPress()
	{
		if (!fingerDown || fingerMoved || fingerMulti || fingerSecondTap)
			return;
		fingerLongFired = true;
		performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
		Point p = mapPoint(downX, downY);
		click(true, p.x, p.y);
	}

	private void onFingerEvent(MotionEvent e)
	{
		switch (e.getActionMasked())
		{
			case MotionEvent.ACTION_DOWN:
			{
				fingerDown = true;
				fingerMulti = false;
				fingerMoved = false;
				fingerLongFired = false;
				fingerDragging = false;
				downX = e.getX();
				downY = e.getY();
				lastRawX = e.getRawX();
				lastRawY = e.getRawY();
				lastMoveTime = e.getEventTime();

				fingerSecondTap = false;
				if (clickPending)
				{
					float dx = pointerMode ? 0 : e.getX() - pendingViewX;
					float dy = pointerMode ? 0 : e.getY() - pendingViewY;
					if (e.getEventTime() - pendingUpTime <= ViewConfiguration.getDoubleTapTimeout() &&
					    dx * dx + dy * dy <= doubleTapSlopSquare)
					{
						fingerSecondTap = true;
						removeCallbacks(pendingClickRunnable);
					}
					else
						flushPendingClick();
				}

				// pointer mode moves the pointer instead of panning; a second tap may
				// become a drag, which must not pan either
				if (pointerMode || fingerSecondTap)
					lockScroll();
				if (!fingerSecondTap)
					postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
				break;
			}

			case MotionEvent.ACTION_POINTER_DOWN:
				// a second finger: leave it to the two-finger gestures
				if (!fingerMulti)
				{
					fingerMulti = true;
					removeCallbacks(longPressRunnable);
					releaseDrag();
					if (fingerSecondTap)
					{
						clickPending = true; // the first tap still counts as a click
						fingerSecondTap = false;
					}
					flushPendingClick();
				}
				break;

			case MotionEvent.ACTION_MOVE:
			{
				if (!fingerDown || fingerMulti || fingerLongFired)
					break;
				if (!fingerMoved)
				{
					float dx = e.getX() - downX;
					float dy = e.getY() - downY;
					if (dx * dx + dy * dy <= touchSlopSquare)
						break;
					fingerMoved = true;
					removeCallbacks(longPressRunnable);
				}

				if (fingerSecondTap && !fingerDragging)
				{
					// tap, then hold and move: drag with the left button
					fingerDragging = true;
					clickPending = false;
					if (pointerMode)
						sessionViewListener.onSessionViewPointerButton(false, true);
					else
						sessionViewListener.onSessionViewLeftTouch(pendingX, pendingY, true);
				}

				float rdx = e.getRawX() - lastRawX;
				float rdy = e.getRawY() - lastRawY;
				long dt = Math.max(1, e.getEventTime() - lastMoveTime);
				lastRawX = e.getRawX();
				lastRawY = e.getRawY();
				lastMoveTime = e.getEventTime();

				if (pointerMode)
				{
					// gentle acceleration: precise when slow, fast flicks cross the screen
					float speed = (float)Math.hypot(rdx, rdy) / dt / density; // dp per ms
					float gain = speed < 0.3f ? 1f : Math.min(3f, 1f + (speed - 0.3f) * 1.5f);
					sessionViewListener.onSessionViewPointerMove(rdx * gain, rdy * gain);
				}
				else if (fingerDragging)
				{
					Point p = mapPoint(e.getX(), e.getY());
					sessionViewListener.onSessionViewMove(p.x, p.y);
				}
				break;
			}

			case MotionEvent.ACTION_UP:
			{
				removeCallbacks(longPressRunnable);
				if (!fingerDown)
					break;
				fingerDown = false;
				if (fingerMulti)
				{
					unlockScroll();
					break;
				}

				if (fingerDragging)
				{
					fingerDragging = false;
					if (pointerMode)
						sessionViewListener.onSessionViewPointerButton(false, false);
					else
					{
						Point p = mapPoint(e.getX(), e.getY());
						sessionViewListener.onSessionViewLeftTouch(p.x, p.y, false);
					}
				}
				else if (!fingerMoved && !fingerLongFired)
				{
					if (fingerSecondTap)
					{
						// double tap: both clicks at the first tap's position so Windows
						// sees a double click even if the finger landed a bit apart
						click(false, pendingX, pendingY);
						click(false, pendingX, pendingY);
						clickPending = false;
					}
					else
					{
						Point p = mapPoint(downX, downY);
						clickPending = true;
						pendingX = p.x;
						pendingY = p.y;
						pendingViewX = downX;
						pendingViewY = downY;
						pendingUpTime = e.getEventTime();
						postDelayed(pendingClickRunnable, ViewConfiguration.getDoubleTapTimeout());
					}
				}
				fingerSecondTap = false;
				unlockScroll();
				break;
			}

			case MotionEvent.ACTION_CANCEL:
				// e.g. the scroll view took over to pan the desktop
				if (fingerSecondTap)
					clickPending = true;
				fingerSecondTap = false;
				cancelFingerGesture();
				break;
		}
	}

	// A real mouse (OTG/Bluetooth): buttons map straight through.
	private boolean mouseRight = false;
	private boolean mousePressed = false;

	private boolean onMouseEvent(MotionEvent e)
	{
		Point p = mapPoint(e.getX(), e.getY());
		switch (e.getActionMasked())
		{
			case MotionEvent.ACTION_DOWN:
				mouseRight = (e.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0;
				mousePressed = true;
				if (mouseRight)
					sessionViewListener.onSessionViewRightTouch(p.x, p.y, true);
				else
					sessionViewListener.onSessionViewLeftTouch(p.x, p.y, true);
				break;
			case MotionEvent.ACTION_MOVE:
				if (mousePressed)
					sessionViewListener.onSessionViewMove(p.x, p.y);
				break;
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_CANCEL:
				if (mousePressed)
				{
					if (mouseRight)
						sessionViewListener.onSessionViewRightTouch(p.x, p.y, false);
					else
						sessionViewListener.onSessionViewLeftTouch(p.x, p.y, false);
				}
				mousePressed = false;
				break;
		}
		return true;
	}

	/**
	 * Remote coordinates for a tap click. A tap that follows the previous one quickly
	 * and nearby reuses its exact remote position, so the two clicks form a Windows
	 * double click even though the finger moved a few pixels.
	 */
	private Point clickPoint(MotionEvent viewEvent, MotionEvent mappedEvent)
	{
		int x = (int)mappedEvent.getX();
		int y = (int)mappedEvent.getY();
		long now = viewEvent.getEventTime();
		float dx = viewEvent.getX() - lastTapViewX;
		float dy = viewEvent.getY() - lastTapViewY;
		if (now - lastTapTime < DOUBLE_CLICK_MS && dx * dx + dy * dy < doubleTapSlopSquare)
		{
			x = lastTapX;
			y = lastTapY;
		}
		lastTapX = x;
		lastTapY = y;
		lastTapViewX = viewEvent.getX();
		lastTapViewY = viewEvent.getY();
		lastTapTime = now;
		return new Point(x, y);
	}

	private int dragSlopSquare;
	private SessionGestureListener sessionGestureListener;

	private class SessionGestureListener extends GestureDetector.SimpleOnGestureListener
	{
		// Touch and hold: releasing without moving sends a right click; moving turns the
		// hold into a left-button drag that starts where the finger was held.
		boolean longPressInProgress = false;
		boolean dragging = false;
		float holdX, holdY;          // raw view coordinates of the hold
		int holdMappedX, holdMappedY; // session coordinates of the hold

		public boolean onDown(MotionEvent e)
		{
			return true;
		}

		public boolean onUp(MotionEvent e)
		{
			sessionViewListener.onSessionViewEndTouch();
			return true;
		}

		public void onLongPress(MotionEvent e)
		{
			MotionEvent mappedEvent = mapTouchEvent(e);
			holdX = e.getX();
			holdY = e.getY();
			holdMappedX = (int)mappedEvent.getX();
			holdMappedY = (int)mappedEvent.getY();
			mappedEvent.recycle();
			longPressInProgress = true;
			dragging = false;
			// keep the scroll view from panning while the finger is held
			sessionViewListener.onSessionViewBeginTouch();
			performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
		}

		// a second finger or a cancelled gesture ends a hold without a right click and
		// releases the button of a drag in progress
		void abortHold(MotionEvent e)
		{
			if (!longPressInProgress)
				return;
			longPressInProgress = false;
			if (dragging)
			{
				MotionEvent mappedEvent = mapTouchEvent(e);
				sessionViewListener.onSessionViewLeftTouch((int)mappedEvent.getX(),
				                                           (int)mappedEvent.getY(), false);
				mappedEvent.recycle();
			}
			dragging = false;
		}

		public void onLongPressUp(MotionEvent e)
		{
			if (!longPressInProgress)
				return;
			longPressInProgress = false;
			sessionViewListener.onSessionViewBeginTouch();
			if (dragging)
			{
				MotionEvent mappedEvent = mapTouchEvent(e);
				sessionViewListener.onSessionViewLeftTouch((int)mappedEvent.getX(),
				                                           (int)mappedEvent.getY(), false);
				mappedEvent.recycle();
			}
			else
			{
				sessionViewListener.onSessionViewRightTouch(holdMappedX, holdMappedY, true);
				sessionViewListener.onSessionViewRightTouch(holdMappedX, holdMappedY, false);
			}
			dragging = false;
			sessionViewListener.onSessionViewEndTouch();
		}

		public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY)
		{
			if (longPressInProgress)
			{
				if (!dragging)
				{
					float dx = e2.getX() - holdX;
					float dy = e2.getY() - holdY;
					if (dx * dx + dy * dy <= dragSlopSquare)
						return true; // finger jitter while holding
					dragging = true;
					sessionViewListener.onSessionViewBeginTouch();
					sessionViewListener.onSessionViewLeftTouch(holdMappedX, holdMappedY, true);
				}
				MotionEvent mappedEvent = mapTouchEvent(e2);
				sessionViewListener.onSessionViewMove((int)mappedEvent.getX(),
				                                      (int)mappedEvent.getY());
				mappedEvent.recycle();
				return true;
			}

			return false;
		}

		public boolean onDoubleTap(MotionEvent e)
		{
			// send 2nd click for double click, at the first click's position
			Point p = clickPoint(e, mapTouchEvent(e));
			sessionViewListener.onSessionViewLeftTouch(p.x, p.y, true);
			sessionViewListener.onSessionViewLeftTouch(p.x, p.y, false);
			return true;
		}

		public boolean onSingleTapUp(MotionEvent e)
		{
			// send single click
			MotionEvent mappedEvent = mapTouchEvent(e);
			sessionViewListener.onSessionViewBeginTouch();
			switch (e.getButtonState())
			{
				// A finger tap has no buttons (state 0). Upstream only handled
				// BUTTON_PRIMARY (mouse/stylus), so taps never clicked and a double
				// tap produced a single click from onDoubleTap.
				case 0:
				case MotionEvent.BUTTON_PRIMARY:
				{
					Point p = clickPoint(e, mappedEvent);
					sessionViewListener.onSessionViewLeftTouch(p.x, p.y, true);
					sessionViewListener.onSessionViewLeftTouch(p.x, p.y, false);
					break;
				}
				case MotionEvent.BUTTON_SECONDARY:
					sessionViewListener.onSessionViewRightTouch((int)mappedEvent.getX(),
					                                            (int)mappedEvent.getY(), true);
					sessionViewListener.onSessionViewRightTouch((int)mappedEvent.getX(),
					                                            (int)mappedEvent.getY(), false);
					break;
			}
			sessionViewListener.onSessionViewEndTouch();
			return true;
		}
	}

	private class SessionDoubleGestureListener
	    implements DoubleGestureDetector.OnDoubleGestureListener
	{
		private MotionEvent prevEvent = null;

		public boolean onDoubleTouchDown(MotionEvent e)
		{
			sessionViewListener.onSessionViewBeginTouch();
			prevEvent = MotionEvent.obtain(e);
			return true;
		}

		public boolean onDoubleTouchUp(MotionEvent e)
		{
			if (prevEvent != null)
			{
				prevEvent.recycle();
				prevEvent = null;
			}
			sessionViewListener.onSessionViewEndTouch();
			return true;
		}

		public boolean onDoubleTouchScroll(MotionEvent e1, MotionEvent e2)
		{
			// calc if user scrolled up or down (or if any scrolling happened at all)
			float deltaY = e2.getY() - prevEvent.getY();
			if (deltaY > TOUCH_SCROLL_DELTA)
			{
				sessionViewListener.onSessionViewScroll(true);
				prevEvent.recycle();
				prevEvent = MotionEvent.obtain(e2);
			}
			else if (deltaY < -TOUCH_SCROLL_DELTA)
			{
				sessionViewListener.onSessionViewScroll(false);
				prevEvent.recycle();
				prevEvent = MotionEvent.obtain(e2);
			}
			return true;
		}

		public boolean onDoubleTouchSingleTap(MotionEvent e)
		{
			// two-finger tap: right click (at the pointer in pointer mode, otherwise
			// between the fingers)
			if (pointerMode)
			{
				sessionViewListener.onSessionViewPointerButton(true, true);
				sessionViewListener.onSessionViewPointerButton(true, false);
				return true;
			}
			MotionEvent mappedEvent = mapDoubleTouchEvent(e);
			sessionViewListener.onSessionViewRightTouch((int)mappedEvent.getX(),
			                                            (int)mappedEvent.getY(), true);
			sessionViewListener.onSessionViewRightTouch((int)mappedEvent.getX(),
			                                            (int)mappedEvent.getY(), false);
			return true;
		}
	}

	// The session view acts as a text editor for the soft keyboard; otherwise modern
	// IMEs refuse to show for it or only half-work.
	@Override public boolean onCheckIsTextEditor()
	{
		return true;
	}

	@Override public InputConnection onCreateInputConnection(EditorInfo outAttrs)
	{
		super.onCreateInputConnection(outAttrs);
		// Plain multi-line text, no suggestions/auto-caps; keep the language switch (so
		// Cyrillic works) and never go into the landscape fullscreen "extract" editor
		// that would hide the remote desktop.
		outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS |
		                     InputType.TYPE_TEXT_FLAG_MULTI_LINE;
		outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI |
		                      EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_NONE;
		return new RemoteInputConnection();
	}

	/**
	 * Forwards soft keyboard input to the remote session. Nothing is kept locally
	 * except the IME's current composing word, so its later corrections can be
	 * replayed remotely as backspaces plus the changed tail.
	 */
	private class RemoteInputConnection extends BaseInputConnection
	{
		private String composing = "";

		RemoteInputConnection()
		{
			super(SessionView.this, false);
		}

		private void sendKey(int keyCode)
		{
			if (sessionViewListener == null)
				return;
			sessionViewListener.onSessionViewKeyEvent(
			    new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
			sessionViewListener.onSessionViewKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
		}

		// Replace the remote copy of the composing text with newText, sending only the diff.
		private void replaceComposing(CharSequence newText)
		{
			String next = newText == null ? "" : newText.toString();
			int common = 0;
			while (common < composing.length() && common < next.length() &&
			       composing.charAt(common) == next.charAt(common))
				common++;
			for (int i = common; i < composing.length(); i++)
				sendKey(KeyEvent.KEYCODE_DEL);
			if (common < next.length() && sessionViewListener != null)
				sessionViewListener.onSessionViewText(next.substring(common));
			composing = next;
		}

		@Override public boolean commitText(CharSequence text, int newCursorPosition)
		{
			replaceComposing(text);
			composing = "";
			return true;
		}

		@Override public boolean setComposingText(CharSequence text, int newCursorPosition)
		{
			replaceComposing(text);
			return true;
		}

		@Override public boolean finishComposingText()
		{
			composing = "";
			return true;
		}

		@Override public boolean deleteSurroundingText(int beforeLength, int afterLength)
		{
			for (int i = 0; i < beforeLength; i++)
				sendKey(KeyEvent.KEYCODE_DEL);
			for (int i = 0; i < afterLength; i++)
				sendKey(KeyEvent.KEYCODE_FORWARD_DEL);
			if (beforeLength > 0 && !composing.isEmpty())
				composing = composing.substring(0, Math.max(0, composing.length() - beforeLength));
			return true;
		}

		@Override public boolean sendKeyEvent(KeyEvent event)
		{
			if (sessionViewListener != null)
				sessionViewListener.onSessionViewKeyEvent(event);
			return true;
		}

		@Override public boolean performEditorAction(int actionCode)
		{
			sendKey(KeyEvent.KEYCODE_ENTER);
			return true;
		}

		// The remote side owns the text; don't let the IME read a stale local buffer.
		@Override public CharSequence getTextBeforeCursor(int length, int flags)
		{
			return "";
		}

		@Override public CharSequence getTextAfterCursor(int length, int flags)
		{
			return "";
		}
	}
}
