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
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Mouse pointer overlay for touchpad-style control. It only draws an arrow cursor; the
 * touches go to SessionView, which moves the pointer by the finger's movement anywhere
 * on the screen. Since the finger never has to sit on the cursor, the tip reaches every
 * pixel of the screen, corners included.
 */
public class TouchPointerView extends View
{
	private static final long CLICK_FLASH_MS = 250;

	private float tipX = Float.NaN;
	private float tipY = Float.NaN;
	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint flash = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path arrow = new Path();
	private float arrowW, arrowH;
	// area the tip may move in (the visible desktop), view coordinates; empty = whole view
	private final RectF bounds = new RectF();
	private float flashRadius;
	private long flashStart = 0;
	private boolean flashRight = false;

	public TouchPointerView(Context context)
	{
		super(context);
		init(context);
	}

	public TouchPointerView(Context context, AttributeSet attrs)
	{
		super(context, attrs);
		init(context);
	}

	public TouchPointerView(Context context, AttributeSet attrs, int defStyle)
	{
		super(context, attrs, defStyle);
		init(context);
	}

	private void init(Context context)
	{
		final float density = context.getResources().getDisplayMetrics().density;
		fill.setColor(Color.WHITE);
		fill.setStyle(Paint.Style.FILL);
		stroke.setColor(Color.BLACK);
		stroke.setStyle(Paint.Style.STROKE);
		stroke.setStrokeWidth(1.5f * density);
		stroke.setStrokeJoin(Paint.Join.ROUND);
		flash.setStyle(Paint.Style.STROKE);
		flash.setStrokeWidth(3f * density);
		flashRadius = 18f * density;

		// classic arrow cursor with its tip at (0, 0), about 26 dp tall
		final float u = 1.6f * density;
		arrow.moveTo(0, 0);
		arrow.lineTo(0, 14 * u);
		arrow.lineTo(3.5f * u, 10.5f * u);
		arrow.lineTo(6 * u, 16 * u);
		arrow.lineTo(8.2f * u, 15 * u);
		arrow.lineTo(5.8f * u, 9.8f * u);
		arrow.lineTo(10.5f * u, 9.8f * u);
		arrow.close();
		arrowW = 10.5f * u;
		arrowH = 16 * u;

		setClickable(false);
		setFocusable(false);
	}

	/** Current cursor tip in view coordinates. */
	public float[] getTipPosition()
	{
		ensureTip();
		return new float[] { tipX, tipY };
	}

	/** Moves the cursor by a finger delta, clamped to the view. */
	public void moveBy(float dx, float dy)
	{
		ensureTip();
		tipX += dx;
		tipY += dy;
		clampTip();
		invalidate();
	}

	/** Limits the tip to the visible desktop (view coordinates). */
	public void setBounds(float left, float top, float right, float bottom)
	{
		bounds.set(Math.max(0, left), Math.max(0, top), Math.min(getWidth(), right),
		           Math.min(getHeight(), bottom));
		clampTip();
		invalidate();
	}

	/** Puts the cursor in the middle of the view. */
	public void center()
	{
		tipX = bounds.isEmpty() ? getWidth() / 2f : bounds.centerX();
		tipY = bounds.isEmpty() ? getHeight() / 2f : bounds.centerY();
		invalidate();
	}

	/** Short ring around the tip as click feedback (blue left, orange right). */
	public void showClick(boolean right)
	{
		flashRight = right;
		flashStart = SystemClock.uptimeMillis();
		invalidate();
	}

	private void ensureTip()
	{
		if (Float.isNaN(tipX) || Float.isNaN(tipY))
		{
			tipX = getWidth() / 2f;
			tipY = getHeight() / 2f;
		}
	}

	private void clampTip()
	{
		if (getWidth() <= 0 || getHeight() <= 0)
			return;
		float l = 0, t = 0, r = getWidth(), b = getHeight();
		if (!bounds.isEmpty())
		{
			l = bounds.left;
			t = bounds.top;
			r = bounds.right;
			b = bounds.bottom;
		}
		tipX = Math.max(l, Math.min(tipX, r - 1));
		tipY = Math.max(t, Math.min(tipY, b - 1));
	}

	@Override protected void onSizeChanged(int w, int h, int oldw, int oldh)
	{
		super.onSizeChanged(w, h, oldw, oldh);
		clampTip();
	}

	@Override public boolean onTouchEvent(MotionEvent event)
	{
		return false; // touches belong to the session view underneath
	}

	@Override protected void onDraw(Canvas canvas)
	{
		super.onDraw(canvas);
		ensureTip();

		long age = SystemClock.uptimeMillis() - flashStart;
		if (age < CLICK_FLASH_MS)
		{
			float t = age / (float)CLICK_FLASH_MS;
			flash.setColor(flashRight ? Color.rgb(255, 152, 0) : Color.rgb(33, 150, 243));
			flash.setAlpha((int)(255 * (1 - t)));
			canvas.drawCircle(tipX, tipY, flashRadius * (0.4f + 0.6f * t), flash);
			postInvalidateOnAnimation();
		}

		canvas.save();
		canvas.translate(tipX, tipY);
		// mirror the arrow near the right/bottom edge so it stays visible
		canvas.scale(tipX + arrowW > getWidth() ? -1f : 1f, tipY + arrowH > getHeight() ? -1f : 1f);
		canvas.drawPath(arrow, fill);
		canvas.drawPath(arrow, stroke);
		canvas.restore();
	}
}
