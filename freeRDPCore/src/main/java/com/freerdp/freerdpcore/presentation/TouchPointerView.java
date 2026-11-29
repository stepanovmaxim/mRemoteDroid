/*
   Android Touch Pointer view

   Copyright 2013 Thincast Technologies GmbH, Author: Martin Fleisz

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
*/

package com.freerdp.freerdpcore.presentation;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Message;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.ImageView;

import com.freerdp.freerdpcore.R;
import com.freerdp.freerdpcore.utils.GestureDetector;

public class TouchPointerView extends ImageView
{

	private static final int POINTER_ACTION_CURSOR = 0;
	private static final int POINTER_ACTION_CLOSE = 3;

	// the touch pointer consists of 9 quadrants with the following functionality:
	//
	// -------------
	// | 0 | 1 | 2 |
	// -------------
	// | 3 | 4 | 5 |
	// -------------
	// | 6 | 7 | 8 |
	// -------------
	//
	// 0 ... contains the actual pointer (the tip must be centered in the quadrant)
	// 1 ... is left empty
	// 2, 3, 5, 6, 7, 8 ... function quadrants that issue a callback
	// 4 ... pointer center used for left clicks and to drag the pointer
	private static final int POINTER_ACTION_RCLICK = 2;
	private static final int POINTER_ACTION_LCLICK = 4;
	private static final int POINTER_ACTION_MOVE = 4;
	private static final int POINTER_ACTION_SCROLL = 5;
	private static final int POINTER_ACTION_RESET = 6;
	private static final int POINTER_ACTION_KEYBOARD = 7;
	private static final int POINTER_ACTION_EXTKEYBOARD = 8;
	private static final float SCROLL_DELTA = 10.0f;
	private static final int DEFAULT_TOUCH_POINTER_RESTORE_DELAY = 150;
	private RectF pointerRect;
	private final RectF[] pointerAreaRects = new RectF[9];
	private Matrix translationMatrix;
	private boolean pointerMoving = false;
	private boolean pointerScrolling = false;
	private TouchPointerListener listener = null;
	private final UIHandler uiHandler = new UIHandler();
	// gesture detection
	private GestureDetector gestureDetector;
	// The cursor tip in view coordinates. Normally it sits in the centre of quadrant 0, but
	// the pointer graphics are always kept fully on screen so the handle can be grabbed
	// again. Dragging further against an edge moves only the tip (drawn as a separate
	// arrow), so every pixel up to the screen edge stays reachable.
	private float tipX = Float.NaN;
	private float tipY = Float.NaN;
	private final Paint tipFill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint tipStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint tetherPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path tipPath = new Path();
	private float tipArrowWidth;
	private float tipArrowHeight;
	public TouchPointerView(Context context)
	{
		super(context);
		initTouchPointer(context);
	}

	public TouchPointerView(Context context, AttributeSet attrs)
	{
		super(context, attrs);
		initTouchPointer(context);
	}

	public TouchPointerView(Context context, AttributeSet attrs, int defStyle)
	{
		super(context, attrs, defStyle);
		initTouchPointer(context);
	}

	private void initTouchPointer(Context context)
	{
		gestureDetector =
		    new GestureDetector(context, new TouchPointerGestureListener(), null, true);
		gestureDetector.setLongPressTimeout(500);
		translationMatrix = new Matrix();
		setScaleType(ScaleType.MATRIX);
		setImageMatrix(translationMatrix);

		// init rects
		final float rectSizeWidth = (float)getDrawable().getIntrinsicWidth() / 3.0f;
		final float rectSizeHeight = (float)getDrawable().getIntrinsicWidth() / 3.0f;
		for (int i = 0; i < 3; i++)
		{
			for (int j = 0; j < 3; j++)
			{
				int left = (int)(j * rectSizeWidth);
				int top = (int)(i * rectSizeHeight);
				int right = left + (int)rectSizeWidth;
				int bottom = top + (int)rectSizeHeight;
				pointerAreaRects[i * 3 + j] = new RectF(left, top, right, bottom);
			}
		}
		pointerRect =
		    new RectF(0, 0, getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());

		final float density = context.getResources().getDisplayMetrics().density;
		tipFill.setColor(Color.WHITE);
		tipFill.setStyle(Paint.Style.FILL);
		tipStroke.setColor(Color.BLACK);
		tipStroke.setStyle(Paint.Style.STROKE);
		tipStroke.setStrokeWidth(1.5f * density);
		tipStroke.setStrokeJoin(Paint.Join.ROUND);
		tetherPaint.setColor(0x99FFFFFF);
		tetherPaint.setStyle(Paint.Style.STROKE);
		tetherPaint.setStrokeWidth(2f * density);
		// classic arrow cursor with its tip at (0, 0)
		final float u = 1.6f * density;
		tipPath.moveTo(0, 0);
		tipPath.lineTo(0, 14 * u);
		tipPath.lineTo(3.5f * u, 10.5f * u);
		tipPath.lineTo(6 * u, 16 * u);
		tipPath.lineTo(8.2f * u, 15 * u);
		tipPath.lineTo(5.8f * u, 9.8f * u);
		tipPath.lineTo(10.5f * u, 9.8f * u);
		tipPath.close();
		tipArrowWidth = 10.5f * u;
		tipArrowHeight = 16 * u;
	}

	public void setTouchPointerListener(TouchPointerListener listener)
	{
		this.listener = listener;
	}

	public int getPointerWidth()
	{
		return getDrawable().getIntrinsicWidth();
	}

	public int getPointerHeight()
	{
		return getDrawable().getIntrinsicHeight();
	}

	public float[] getPointerPosition()
	{
		float[] curPos = new float[2];
		translationMatrix.mapPoints(curPos);
		return curPos;
	}

	/** Current cursor tip in view coordinates. */
	public float[] getTipPosition()
	{
		ensureTip();
		return new float[] { tipX, tipY };
	}

	// offset of the drawn arrow tip from the top-left corner of the pointer graphics
	private float tipOffset()
	{
		return pointerAreaRects[POINTER_ACTION_CURSOR].centerX();
	}

	private void ensureTip()
	{
		if (Float.isNaN(tipX) || Float.isNaN(tipY))
		{
			float[] pos = getPointerPosition();
			tipX = pos[0] + tipOffset();
			tipY = pos[1] + tipOffset();
		}
	}

	private void movePointer(float deltaX, float deltaY)
	{
		ensureTip();
		tipX += deltaX;
		tipY += deltaY;
		layoutPointer(getWidth(), getHeight());
	}

	// clamps the tip to the view and places the graphics so the tip is on its arrow when
	// possible, while keeping the whole graphics (and thus the handle) inside the view
	private void layoutPointer(int width, int height)
	{
		if (width <= 0 || height <= 0)
			return;
		ensureTip();
		tipX = Math.max(0, Math.min(tipX, width - 1));
		tipY = Math.max(0, Math.min(tipY, height - 1));

		float left = tipX - tipOffset();
		float top = tipY - tipOffset();
		left = Math.max(0, Math.min(left, width - pointerRect.width()));
		top = Math.max(0, Math.min(top, height - pointerRect.height()));

		translationMatrix.setTranslate(left, top);
		setImageMatrix(translationMatrix);
		invalidate();
	}

	private boolean tipDetached()
	{
		ensureTip();
		float[] pos = getPointerPosition();
		return Math.abs(pos[0] + tipOffset() - tipX) > 1 ||
		    Math.abs(pos[1] + tipOffset() - tipY) > 1;
	}

	@Override protected void onDraw(Canvas canvas)
	{
		super.onDraw(canvas);
		if (!tipDetached())
			return;
		float[] pos = getPointerPosition();
		canvas.drawLine(pos[0] + tipOffset(), pos[1] + tipOffset(), tipX, tipY, tetherPaint);
		// mirror the arrow when it would stick out of the view
		float sx = (tipX + tipArrowWidth > getWidth()) ? -1f : 1f;
		float sy = (tipY + tipArrowHeight > getHeight()) ? -1f : 1f;
		canvas.save();
		canvas.translate(tipX, tipY);
		canvas.scale(sx, sy);
		canvas.drawPath(tipPath, tipFill);
		canvas.drawPath(tipPath, tipStroke);
		canvas.restore();
	}

	private void displayPointerImageAction(int resId)
	{
		setPointerImage(resId);
		uiHandler.sendEmptyMessageDelayed(0, DEFAULT_TOUCH_POINTER_RESTORE_DELAY);
	}

	private void setPointerImage(int resId)
	{
		setImageResource(resId);
	}

	// returns the pointer area with the current translation matrix applied
	private RectF getCurrentPointerArea(int area)
	{
		RectF transRect = new RectF(pointerAreaRects[area]);
		translationMatrix.mapRect(transRect);
		return transRect;
	}

	private boolean pointerAreaTouched(MotionEvent event, int area)
	{
		RectF transRect = new RectF(pointerAreaRects[area]);
		translationMatrix.mapRect(transRect);
		return transRect.contains(event.getX(), event.getY());
	}

	private boolean pointerTouched(MotionEvent event)
	{
		RectF transRect = new RectF(pointerRect);
		translationMatrix.mapRect(transRect);
		return transRect.contains(event.getX(), event.getY());
	}

	@Override public boolean onTouchEvent(MotionEvent event)
	{
		// check if pointer is being moved or if we are in scroll mode or if the pointer is touched
		if (!pointerMoving && !pointerScrolling && !pointerTouched(event))
			return false;
		return gestureDetector.onTouchEvent(event);
	}

	@Override protected void onLayout(boolean changed, int left, int top, int right, int bottom)
	{
		// ensure touch pointer is visible
		if (changed)
			layoutPointer(right - left, bottom - top);
	}

	// touch pointer listener - is triggered if an action field is
	public interface TouchPointerListener {
		void onTouchPointerClose();

		void onTouchPointerLeftClick(int x, int y, boolean down);

		void onTouchPointerRightClick(int x, int y, boolean down);

		void onTouchPointerMove(int x, int y);

		void onTouchPointerScroll(boolean down);

		void onTouchPointerToggleKeyboard();

		void onTouchPointerToggleExtKeyboard();

		void onTouchPointerResetScrollZoom();
	}

	private class UIHandler extends Handler
	{

		UIHandler()
		{
			super();
		}

		@Override public void handleMessage(Message msg)
		{
			setPointerImage(R.drawable.touch_pointer_default);
		}
	}

	private class TouchPointerGestureListener extends GestureDetector.SimpleOnGestureListener
	{

		private MotionEvent prevEvent = null;

		public boolean onDown(MotionEvent e)
		{
			if (pointerAreaTouched(e, POINTER_ACTION_MOVE))
			{
				prevEvent = MotionEvent.obtain(e);
				pointerMoving = true;
			}
			else if (pointerAreaTouched(e, POINTER_ACTION_SCROLL))
			{
				prevEvent = MotionEvent.obtain(e);
				pointerScrolling = true;
				setPointerImage(R.drawable.touch_pointer_scroll);
			}

			return true;
		}

		public boolean onUp(MotionEvent e)
		{
			if (prevEvent != null)
			{
				prevEvent.recycle();
				prevEvent = null;
			}

			if (pointerScrolling)
				setPointerImage(R.drawable.touch_pointer_default);

			pointerMoving = false;
			pointerScrolling = false;
			return true;
		}

		public void onLongPress(MotionEvent e)
		{
			if (pointerAreaTouched(e, POINTER_ACTION_LCLICK))
			{
				setPointerImage(R.drawable.touch_pointer_active);
				pointerMoving = true;
				ensureTip();
				listener.onTouchPointerLeftClick((int)tipX, (int)tipY, true);
			}
		}

		public void onLongPressUp(MotionEvent e)
		{
			if (pointerMoving)
			{
				setPointerImage(R.drawable.touch_pointer_default);
				pointerMoving = false;
				ensureTip();
				listener.onTouchPointerLeftClick((int)tipX, (int)tipY, false);
			}
		}

		public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY)
		{
			if (pointerMoving)
			{
				// move pointer graphics
				movePointer((int)(e2.getX() - prevEvent.getX()),
				            (int)(e2.getY() - prevEvent.getY()));
				prevEvent.recycle();
				prevEvent = MotionEvent.obtain(e2);

				// send move notification
				ensureTip();
				listener.onTouchPointerMove((int)tipX, (int)tipY);
				return true;
			}
			else if (pointerScrolling)
			{
				// calc if user scrolled up or down (or if any scrolling happened at all)
				float deltaY = e2.getY() - prevEvent.getY();
				if (deltaY > SCROLL_DELTA)
				{
					listener.onTouchPointerScroll(true);
					prevEvent.recycle();
					prevEvent = MotionEvent.obtain(e2);
				}
				else if (deltaY < -SCROLL_DELTA)
				{
					listener.onTouchPointerScroll(false);
					prevEvent.recycle();
					prevEvent = MotionEvent.obtain(e2);
				}
				return true;
			}
			return false;
		}

		public boolean onSingleTapUp(MotionEvent e)
		{
			// look what area got touched and fire actions accordingly
			if (pointerAreaTouched(e, POINTER_ACTION_CLOSE))
				listener.onTouchPointerClose();
			else if (pointerAreaTouched(e, POINTER_ACTION_LCLICK))
			{
				displayPointerImageAction(R.drawable.touch_pointer_lclick);
				ensureTip();
				listener.onTouchPointerLeftClick((int)tipX, (int)tipY, true);
				listener.onTouchPointerLeftClick((int)tipX, (int)tipY, false);
			}
			else if (pointerAreaTouched(e, POINTER_ACTION_RCLICK))
			{
				displayPointerImageAction(R.drawable.touch_pointer_rclick);
				ensureTip();
				listener.onTouchPointerRightClick((int)tipX, (int)tipY, true);
				listener.onTouchPointerRightClick((int)tipX, (int)tipY, false);
			}
			else if (pointerAreaTouched(e, POINTER_ACTION_KEYBOARD))
			{
				displayPointerImageAction(R.drawable.touch_pointer_keyboard);
				listener.onTouchPointerToggleKeyboard();
			}
			else if (pointerAreaTouched(e, POINTER_ACTION_EXTKEYBOARD))
			{
				displayPointerImageAction(R.drawable.touch_pointer_extkeyboard);
				listener.onTouchPointerToggleExtKeyboard();
			}
			else if (pointerAreaTouched(e, POINTER_ACTION_RESET))
			{
				displayPointerImageAction(R.drawable.touch_pointer_reset);
				listener.onTouchPointerResetScrollZoom();
			}

			return true;
		}

		public boolean onDoubleTap(MotionEvent e)
		{
			// issue a double click notification if performed in center quadrant
			if (pointerAreaTouched(e, POINTER_ACTION_LCLICK))
			{
				ensureTip();
				listener.onTouchPointerLeftClick((int)tipX, (int)tipY, true);
				listener.onTouchPointerLeftClick((int)tipX, (int)tipY, false);
			}
			return true;
		}
	}
}
