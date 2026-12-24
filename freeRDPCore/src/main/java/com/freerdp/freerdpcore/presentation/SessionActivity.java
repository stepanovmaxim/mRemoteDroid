/*
   Android Session Activity

   Copyright 2013 Thincast Technologies GmbH, Author: Martin Fleisz

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
 */

package com.freerdp.freerdpcore.presentation;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.app.UiModeManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Bitmap.Config;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.ImageViewCompat;

import android.content.pm.ApplicationInfo;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import android.text.InputType;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver.OnGlobalLayoutListener;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.EditText;
import android.widget.Toast;
import android.widget.ZoomControls;

import com.freerdp.freerdpcore.R;
import com.freerdp.freerdpcore.application.GlobalApp;
import com.freerdp.freerdpcore.application.SessionState;
import com.freerdp.freerdpcore.domain.BookmarkBase;
import com.freerdp.freerdpcore.domain.ConnectionReference;
import com.freerdp.freerdpcore.domain.ManualBookmark;
import com.freerdp.freerdpcore.services.LibFreeRDP;
import com.freerdp.freerdpcore.services.ServerCertificates;
import java.util.concurrent.CountDownLatch;
import java.util.Set;
import java.util.Locale;
import java.util.HashSet;
import java.security.cert.X509Certificate;
import com.freerdp.freerdpcore.services.SessionKeepAliveService;
import com.freerdp.freerdpcore.utils.ClipboardManagerProxy;
import com.freerdp.freerdpcore.utils.KeyboardMapper;
import com.freerdp.freerdpcore.utils.Mouse;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;

public class SessionActivity extends AppCompatActivity
    implements LibFreeRDP.UIEventListener, KeyPanel.Listener,
               ScrollView2D.ScrollView2DListener, KeyboardMapper.KeyProcessingListener,
               SessionView.SessionViewListener,
               ClipboardManagerProxy.OnClipboardChangedListener
{
	public static final String PARAM_CONNECTION_REFERENCE = "conRef";
	public static final String PARAM_INSTANCE = "instance";
	/** Token for {@link GlobalApp#takePendingConnection}; the intent's data is the tag. */
	public static final String PARAM_PENDING_CONNECTION = "pendingConnection";

	private static final float ZOOMING_STEP = 0.5f;
	private static final int ZOOMCONTROLS_AUTOHIDE_TIMEOUT = 4000;
	// timeout between subsequent scrolling requests when the touch-pointer is
	// at the edge of the session view
	private static final int SCROLLING_TIMEOUT = 50;
	private static final int SCROLLING_DISTANCE = 20;
	private static final String TAG = "FreeRDP.SessionActivity";
	// variables for delayed move event sending
	private static final int MAX_DISCARDED_MOVE_EVENTS = 3;
	private static final int SEND_MOVE_EVENT_TIMEOUT = 150;
	private Bitmap bitmap;
	private SessionState session;
	private SessionView sessionView;
	private TouchPointerView touchPointerView;
	private ProgressDialog progressDialog;
	private KeyPanel keyPanel;
	private ZoomControls zoomControls;
	private KeyboardMapper keyboardMapper;

	// a certificate question the native thread waits on
	private AlertDialog certificateDialog;
	private volatile CountDownLatch certificateLatch;
	private volatile int certificateAnswer;
	// accepted "only this time": a reconnect of this session does not ask again
	private final Set<String> acceptedOnce = Collections.synchronizedSet(new HashSet<>());
	private ProgressDialog reconnectDialog;
	private AlertDialog dlgUserCredentials;
	private View userCredView;

	private UIHandler uiHandler;

	private int screen_width;
	private int screen_height;

	private boolean connectCancelledByUser = false;
	private boolean sessionRunning = false;
	private boolean refitPending = false;
	private boolean imeShown = false;
	private boolean sessionConnected = false;
	private boolean disconnectRequested = false;
	private boolean activityVisible = false;

	// Dynamic resolution: when the session window changes size (Samsung DeX window
	// resized or maximized, split screen, rotation) ask the server to match it.
	private static final int REMOTE_RESIZE_DELAY_MS = 700;
	private int lastRequestedWidth = -1;
	private int lastRequestedHeight = -1;

	// Windows display scale for the session (like 150% in Windows display settings), so
	// dense screens (Fold, tablets) don't show a tiny desktop. 0 = automatic.
	// pixels per inch of a comfortable Windows UI on a hand-held screen
	private static final float COMFORT_DPI = 224f;
	private static final int MIN_LOGICAL_LONG = 1024;
	private static final int MIN_LOGICAL_SHORT = 720;
	private int lastRequestedScale = -1;

	private int scalePreference()
	{
		return SessionIntents.getDesktopScale(this);
	}

	/** Scale in percent for a remote desktop of this size in pixels (steps of 25). */
	private int desktopScaleFor(int width, int height)
	{
		int chosen = scalePreference();
		if (chosen != 0)
			return chosen;
		float scale = getResources().getDisplayMetrics().densityDpi / COMFORT_DPI;
		// never so large that the logical desktop gets too small for Windows dialogs
		scale = Math.min(scale, Math.max(width, height) / (float)MIN_LOGICAL_LONG);
		scale = Math.min(scale, Math.min(width, height) / (float)MIN_LOGICAL_SHORT);
		int percent = ((int)(scale * 100)) / 25 * 25;
		return Math.max(100, Math.min(300, percent));
	}

	/** MS-RDPEDISP allows only 100, 140 and 180 for the device scale. */
	private static int deviceScaleFor(int desktopScale)
	{
		return desktopScale < 120 ? 100 : (desktopScale < 160 ? 140 : 180);
	}

	private String scaleLabel()
	{
		int chosen = scalePreference();
		return chosen == 0 ? getString(R.string.menu_scale_auto)
		                   : getString(R.string.menu_scale_value, chosen);
	}
	private final Runnable remoteResize = this::requestRemoteResize;
	private String sessionTag;

	// Session screen rotation, chosen in the session menu and remembered.
	// AUTO follows the orientation sensor even when the system auto-rotate is
	// locked (SCREEN_ORIENTATION_SENSOR ignores the user's rotation lock).
	private static final String PREF_ORIENTATION = "orientation_mode";
	private static final int ORIENT_AUTO = 0;
	private static final int ORIENT_LANDSCAPE = 1;
	private static final int ORIENT_PORTRAIT = 2;
	private int orientationMode = ORIENT_AUTO;

	private void applyOrientationMode()
	{
		int requested;
		if (orientationMode == ORIENT_LANDSCAPE)
			requested = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
		else if (orientationMode == ORIENT_PORTRAIT)
			requested = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
		else
			requested = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR;
		setRequestedOrientation(requested);
	}

	private int orientationLabel()
	{
		if (orientationMode == ORIENT_LANDSCAPE)
			return R.string.menu_rotation_landscape;
		if (orientationMode == ORIENT_PORTRAIT)
			return R.string.menu_rotation_portrait;
		return R.string.menu_rotation_auto;
	}
	private String sessionTitle;

	/** Android 13+: the keep-alive notification needs permission to be visible. */
	private void requestNotificationPermissionOnce()
	{
		if (Build.VERSION.SDK_INT < 33)
			return;
		if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
		    android.content.pm.PackageManager.PERMISSION_GRANTED)
			return;
		SharedPreferences prefs = getSharedPreferences("session_ui", MODE_PRIVATE);
		if (prefs.getBoolean("notif_perm_asked", false))
			return;
		prefs.edit().putBoolean("notif_perm_asked", true).apply();
		requestPermissions(new String[] { android.Manifest.permission.POST_NOTIFICATIONS }, 7);
	}
	// fit-to-screen state: autoFit is cleared once the user zooms by hand
	private boolean autoFit = true;
	private int lastFitWidth = -1;
	private int lastFitHeight = -1;
	private View sessionMenuButton;
	private PopupWindow sessionMenuPopup;
	private static final float FAB_IDLE_ALPHA = 0.55f;
	// where the user dragged the menu button, relative to its place in the layout
	private float menuButtonOffsetY = 0;

	private LibFreeRDPBroadcastReceiver libFreeRDPBroadcastReceiver;
	private ScrollView2D scrollView;
	// keyboard visibility flags
	private boolean sysKeyboardVisible = false;
	private boolean extKeyboardVisible = false;
	private int discardedMoveEvents = 0;
	private ClipboardManagerProxy mClipboardManager;
	private boolean callbackDialogResult;
	View mDecor;

	private void createDialogs()
	{
		// build the dialog
		userCredView = getLayoutInflater().inflate(R.layout.credentials, null, true);
		dlgUserCredentials =
		    new AlertDialog.Builder(this)
		        .setView(userCredView)
		        .setTitle(R.string.dlg_title_credentials)
		        .setPositiveButton(android.R.string.ok,
		                           new DialogInterface.OnClickListener() {
			                           @Override
			                           public void onClick(DialogInterface dialog, int which)
			                           {
				                           callbackDialogResult = true;
				                           synchronized (dialog)
				                           {
					                           dialog.notify();
				                           }
			                           }
		                           })
		        .setNegativeButton(android.R.string.cancel,
		                           new DialogInterface.OnClickListener() {
			                           @Override
			                           public void onClick(DialogInterface dialog, int which)
			                           {
				                           callbackDialogResult = false;
				                           connectCancelledByUser = true;
				                           synchronized (dialog)
				                           {
					                           dialog.notify();
				                           }
			                           }
		                           })
		        .setCancelable(false)
		        .create();
	}

	private boolean hasHardwareMenuButton()
	{
		if (Build.VERSION.SDK_INT <= 10)
			return true;

		if (Build.VERSION.SDK_INT >= 14)
		{
			boolean rc = false;
			final ViewConfiguration cfg = ViewConfiguration.get(this);

			return cfg.hasPermanentMenuKey();
		}

		return false;
	}

	@Override public void onCreate(Bundle savedInstanceState)
	{
		super.onCreate(savedInstanceState);

		// Always run the session edge-to-edge and fullscreen (immersive). The old
		// action bar is gone: on Android 15+ edge-to-edge is enforced and it ended
		// up drawn under the status bar. Session commands live in a floating button.
		androidx.activity.EdgeToEdge.enable(this);
		// Draw into the camera cutout too (the desktop fills the screen; insets keep the
		// controls clear). ALWAYS replaces SHORT_EDGES, deprecated in Android 15.
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
		{
			WindowManager.LayoutParams lp = getWindow().getAttributes();
			lp.layoutInDisplayCutoutMode =
			    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
			getWindow().setAttributes(lp);
		}
		else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
		{
			WindowManager.LayoutParams lp = getWindow().getAttributes();
			lp.layoutInDisplayCutoutMode =
			    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
			getWindow().setAttributes(lp);
		}

		this.setContentView(R.layout.session);
		if (SessionIntents.isKeepScreenOn(this))
			getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

		orientationMode = getSharedPreferences("session_ui", MODE_PRIVATE)
		                      .getInt(PREF_ORIENTATION, ORIENT_AUTO);
		applyOrientationMode();
		if (getSupportActionBar() != null)
			getSupportActionBar().hide();

		// Keep the desktop out of the camera cutout and above the on-screen keyboard.
		ViewCompat.setOnApplyWindowInsetsListener(
		    findViewById(R.id.session_root_view), (v, insets) -> {
			    Insets cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
			    Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
			    v.setPadding(cut.left, cut.top, cut.right, Math.max(cut.bottom, ime.bottom));

			    // keep our state in sync when the user closes the keyboard with its own
			    // button / gesture instead of our menu
			    boolean imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
			    if (imeShown && !imeVisible && sysKeyboardVisible)
			    {
				    sysKeyboardVisible = false;
				    if (keyPanel != null && !extKeyboardVisible)
				    {
					    keyPanel.setVisibility(View.GONE);
					    // a locked Ctrl must not stay down on the server unseen
					    keyboardMapper.clearlAllModifiers();
				    }
			    }
			    // Focus returning to the session view (after the "Connecting..." dialog,
			    // reconnecting, switching windows) can bring the IME up on its own: the
			    // view reports itself as a text editor. Only our menu may open it.
			    if (imeVisible && !sysKeyboardVisible)
				    setSoftInputState(false);
			    imeShown = imeVisible;
			    return WindowInsetsCompat.CONSUMED;
		    });

		getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
			@Override public void handleOnBackPressed()
			{
				// Back never drops the session: it closes the menu or keyboards, otherwise
				// opens the menu.
				if (sessionMenuPopup != null && sessionMenuPopup.isShowing())
					sessionMenuPopup.dismiss();
				else if (sysKeyboardVisible || extKeyboardVisible)
					showKeyboard(false, false);
				else
					showSessionMenu(sessionMenuButton);
			}
		});

		Log.v(TAG, "Session.onCreate");

		// ATTENTION: We use the onGlobalLayout notification to start our
		// session.
		// This is because only then we can know the exact size of our session
		// when using fit screen
		// accounting for any status bars etc. that Android might throws on us.
		// A bit weird looking
		// but this is the only way ...
		final View activityRootView = findViewById(R.id.session_root_view);
		activityRootView.getViewTreeObserver().addOnGlobalLayoutListener(
		    new OnGlobalLayoutListener() {
			    @Override public void onGlobalLayout()
			    {
				    screen_width = activityRootView.getWidth();
				    screen_height = activityRootView.getHeight();

				    // start session
				    if (!sessionRunning && getIntent() != null)
				    {
					    processIntent(getIntent());
					    sessionRunning = true;
				    }
				    else if (sessionRunning && bitmap != null)
				    {
					    // Re-fit whenever the viewport changes shape (rotation, coming back
					    // from the background), unless the user zoomed by hand or a
					    // keyboard is what shrank it.
					    boolean sizeChanged = scrollView.getWidth() != lastFitWidth ||
					                          scrollView.getHeight() != lastFitHeight;
					    boolean keyboardUp = sysKeyboardVisible || extKeyboardVisible;
					    if (refitPending || (autoFit && sizeChanged && !keyboardUp))
					    {
						    refitPending = false;
						    fitSessionToScreen();
					    }
					    if (sizeChanged && !keyboardUp)
						    scheduleRemoteResize(REMOTE_RESIZE_DELAY_MS);
				    }
			    }
		    });

		sessionView = findViewById(R.id.sessionView);
		sessionView.setScaleGestureDetector(
		    new ScaleGestureDetector(this, new PinchZoomListener()));
		sessionView.setSessionViewListener(this);
		sessionView.requestFocus();

		touchPointerView = findViewById(R.id.touchPointerView);

		keyboardMapper = new KeyboardMapper();
		keyboardMapper.init(this);
		keyboardMapper.reset(this);

		keyPanel = findViewById(R.id.key_panel);
		keyPanel.setKeys(KeyPanel.desktopMainKeys(), KeyPanel.desktopTabs(this),
		                 Collections.emptyList(), this);

		scrollView = findViewById(R.id.sessionScrollView);
		scrollView.setScrollViewListener(this);
		uiHandler = new UIHandler();
		libFreeRDPBroadcastReceiver = new LibFreeRDPBroadcastReceiver();

		zoomControls = findViewById(R.id.zoomControls);
		zoomControls.hide();
		zoomControls.setOnZoomInClickListener(new View.OnClickListener() {
			@Override public void onClick(View v)
			{
				resetZoomControlsAutoHideTimeout();
				autoFit = false;
				zoomControls.setIsZoomInEnabled(sessionView.zoomIn(ZOOMING_STEP));
				zoomControls.setIsZoomOutEnabled(true);
			}
		});
		zoomControls.setOnZoomOutClickListener(new View.OnClickListener() {
			@Override public void onClick(View v)
			{
				resetZoomControlsAutoHideTimeout();
				autoFit = false;
				zoomControls.setIsZoomOutEnabled(sessionView.zoomOut(ZOOMING_STEP));
				zoomControls.setIsZoomInEnabled(true);
			}
		});

		createDialogs();

		// register freerdp events broadcast receiver
		IntentFilter filter = new IntentFilter();
		filter.addAction(GlobalApp.ACTION_EVENT_FREERDP);
		registerReceiver(libFreeRDPBroadcastReceiver, filter, RECEIVER_EXPORTED);

		mClipboardManager = ClipboardManagerProxy.getClipboardManager(this);
		mClipboardManager.addClipboardChangedListener(this);

		mDecor = getWindow().getDecorView();
		applyImmersive();

		setupSessionMenuButton();
	}

	// ****************************************************************************
	// Debug-only demo session: the full session UI (floating menu, zoom, touch,
	// keyboard/IME) over a placeholder desktop, with no native connection. Input is
	// logged by LibFreeRDP (inst == 0). Lets the UI be tested without an RDP server:
	//   adb shell am start -a android.intent.action.VIEW -d freerdp://demo.local
	//     -n <app>/com.freerdp.freerdpcore.presentation.SessionActivity

	private boolean isDemoUri(Uri uri)
	{
		boolean debuggable = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
		return debuggable && "demo.local".equals(uri.getHost());
	}

	/** Generic placeholder desktop (gradient, two windows, a taskbar) for the demo session. */
	private static void drawDemoDesktop(Canvas canvas, int w, int h)
	{
		Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
		p.setShader(new android.graphics.LinearGradient(0, 0, w, h, 0xFF0D2B5E, 0xFF1F6FB2,
		                                                 android.graphics.Shader.TileMode.CLAMP));
		canvas.drawRect(0, 0, w, h, p);
		p.setShader(null);

		float bar = h * 0.06f;
		p.setColor(0xE6101820);
		canvas.drawRect(0, h - bar, w, h, p);
		p.setColor(0xFF4FA3E0);
		canvas.drawRoundRect(bar * 0.3f, h - bar * 0.8f, bar * 0.9f, h - bar * 0.2f, 6, 6, p);
		p.setColor(0x66FFFFFF);
		for (int i = 0; i < 4; i++)
		{
			float x = bar * (1.4f + i * 0.9f);
			canvas.drawRoundRect(x, h - bar * 0.75f, x + bar * 0.5f, h - bar * 0.25f, 5, 5, p);
		}

		drawDemoWindow(canvas, p, w * 0.08f, h * 0.10f, w * 0.52f, h * 0.70f, "Server status");
		drawDemoWindow(canvas, p, w * 0.45f, h * 0.22f, w * 0.92f, h * 0.84f, "Event log");
	}

	private static void drawDemoWindow(Canvas c, Paint p, float l, float t, float r, float b,
	                                   String title)
	{
		float title_h = (b - t) * 0.09f;
		p.setColor(0x55000000);
		c.drawRoundRect(l + 8, t + 10, r + 8, b + 10, 14, 14, p);
		p.setColor(0xFFF4F6F9);
		c.drawRoundRect(l, t, r, b, 14, 14, p);
		p.setColor(0xFF2B3A4A);
		c.drawRoundRect(l, t, r, t + title_h, 14, 14, p);
		c.drawRect(l, t + title_h / 2, r, t + title_h, p);
		p.setColor(Color.WHITE);
		p.setTextSize(title_h * 0.5f);
		c.drawText(title, l + title_h * 0.4f, t + title_h * 0.68f, p);
		float y = t + title_h * 1.8f;
		int i = 0;
		while (y < b - title_h * 0.6f)
		{
			p.setColor(i % 5 == 0 ? 0xFF3C8DD6 : 0xFFCDD5DF);
			float len = (r - l) * (0.35f + 0.45f * ((i * 37) % 10) / 10f);
			c.drawRoundRect(l + title_h * 0.4f, y, l + title_h * 0.4f + len, y + title_h * 0.28f,
			                4, 4, p);
			y += title_h * 0.62f;
			i++;
		}
	}

	private void startDemoSession(Uri uri)
	{
		int[] size = landscapeSessionSize();
		bitmap = Bitmap.createBitmap(size[0], size[1], Config.ARGB_8888);
		drawDemoDesktop(new Canvas(bitmap), size[0], size[1]);

		session = new SessionState(0, uri);
		session.setSurface(new BitmapDrawable(getResources(), bitmap));

		// mimic the real flow: a modal "Connecting..." dialog, then bind on success
		final ProgressDialog dlg = new ProgressDialog(this);
		dlg.setTitle("demo.local");
		dlg.setMessage(getResources().getText(R.string.dlg_msg_connecting));
		dlg.setCancelable(false);
		dlg.show();
		sessionView.postDelayed(() -> {
			bindSession();
			dlg.dismiss();
			SessionKeepAliveService.start(this, 0, "demo.local", getIntent().getDataString());
			Log.i(TAG, "Demo session " + size[0] + "x" + size[1]);
		}, 1500);
	}

	/** Hide status and navigation bars; a swipe from the edge shows them briefly. */
	private void applyImmersive()
	{
		WindowInsetsControllerCompat controller =
		    WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
		controller.hide(WindowInsetsCompat.Type.systemBars());
		controller.setSystemBarsBehavior(
		    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
	}

	private int dp(float value)
	{
		return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
		                                            getResources().getDisplayMetrics()));
	}

	/**
	 * Scale the remote desktop so it fits the visible area entirely (letterboxed),
	 * e.g. a landscape session on a portrait screen. Pinch-zoom still enlarges it.
	 */
	private void fitSessionToScreen()
	{
		if (bitmap == null || scrollView == null || sessionView == null)
			return;
		int vw = scrollView.getWidth();
		int vh = scrollView.getHeight();
		if (vw <= 0 || vh <= 0 || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0)
			return;
		float fit = Math.min((float)vw / bitmap.getWidth(), (float)vh / bitmap.getHeight());
		sessionView.setMinZoom(fit);
		sessionView.setZoom(Math.min(fit, 1.0f));
		scrollView.scrollTo(0, 0);
		autoFit = true;
		lastFitWidth = vw;
		lastFitHeight = vh;
	}

	/**
	 * Remote desktop resolution for URI launches: always landscape-shaped (long
	 * side x short side of the visible area), so it fills the screen 1:1 in
	 * landscape and is fit-to-screen in portrait.
	 */
	private int[] landscapeSessionSize()
	{
		View root = findViewById(R.id.session_root_view);
		int w = root.getWidth() - root.getPaddingLeft() - root.getPaddingRight();
		int h = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
		int lw = Math.max(w, h);
		int lh = Math.min(w, h);
		lw = Math.max(640, lw) & ~3; // RDP prefers a width divisible by 4
		lh = Math.max(480, lh) & ~1;
		return new int[] { lw, lh };
	}

	// ****************************************************************************
	// Floating session menu (replaces the action bar overflow menu)

	private void setupSessionMenuButton()
	{
		sessionMenuButton = findViewById(R.id.session_menu_fab);
		final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
		sessionMenuButton.setOnClickListener(this::showSessionMenu);
		((View)sessionMenuButton.getParent())
		    .addOnLayoutChangeListener(
		        (v, l, t, rt, b, ol, ot, ort, ob) -> placeMenuButton());
		// draggable, so it never permanently covers part of the remote desktop
		sessionMenuButton.setOnTouchListener(new View.OnTouchListener() {
			private float offsetX, offsetY, downX, downY;
			private long downTime;
			private boolean dragging;

			@Override public boolean onTouch(View v, MotionEvent e)
			{
				View parent = (View)v.getParent();
				switch (e.getActionMasked())
				{
					case MotionEvent.ACTION_DOWN:
						downX = e.getRawX();
						downY = e.getRawY();
						offsetX = v.getX() - downX;
						offsetY = v.getY() - downY;
						downTime = e.getEventTime();
						dragging = false;
						v.setAlpha(0.9f);
						return true;
					case MotionEvent.ACTION_MOVE:
						if (!dragging && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) >
						                     touchSlop)
							dragging = true;
						if (dragging)
						{
							float x = Math.max(0, Math.min(e.getRawX() + offsetX,
							                               parent.getWidth() - v.getWidth()));
							float y = Math.max(0, Math.min(e.getRawY() + offsetY,
							                               getMenuButtonBottomLimit() -
							                                   v.getHeight()));
							v.setX(x);
							v.setY(y);
							menuButtonOffsetY = v.getTranslationY();
						}
						return true;
					case MotionEvent.ACTION_UP:
						v.setAlpha(FAB_IDLE_ALPHA);
						if (!dragging)
						{
							// long press = quick keyboard toggle, tap = menu
							if (e.getEventTime() - downTime >=
							    ViewConfiguration.getLongPressTimeout())
							{
								v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
								handleSessionMenuItem(R.id.session_sys_keyboard);
							}
							else
								v.performClick();
						}
						return true;
					case MotionEvent.ACTION_CANCEL:
						v.setAlpha(FAB_IDLE_ALPHA);
						return true;
				}
				return false;
			}
		});
	}

	/** Keeps the menu button off the key panel; without the panel it returns to its place. */
	private void placeMenuButton()
	{
		View button = sessionMenuButton;
		float y = Math.min(button.getTop() + menuButtonOffsetY,
		                   getMenuButtonBottomLimit() - button.getHeight());
		button.setY(Math.max(0, y));
	}

	private int getMenuButtonBottomLimit()
	{
		return keyPanel.getVisibility() == View.VISIBLE
		    ? keyPanel.getTop()
		    : ((View)sessionMenuButton.getParent()).getHeight();
	}

	private void showSessionMenu(View anchor)
	{
		if (anchor == null)
			return;
		final LinearLayout list = new LinearLayout(this);
		list.setOrientation(LinearLayout.VERTICAL);
		GradientDrawable bg = new GradientDrawable();
		bg.setColor(0xE6202124);
		bg.setCornerRadius(dp(14));

		// Not focusable: the session window keeps input focus, so the soft keyboard
		// stays bound (and open) while the menu is used. Outside taps still dismiss it;
		// Back is handled by the activity's back callback.
		final PopupWindow popup = new PopupWindow(this);
		popup.setFocusable(false);
		popup.setOutsideTouchable(true);
		sessionMenuPopup = popup;
		popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
		popup.setElevation(dp(8));

		boolean pointerOn = touchPointerView.getVisibility() == View.VISIBLE;
		addSessionMenuRow(list, popup, R.drawable.icon_menu_touch_pointer,
		                  getString(pointerOn ? R.string.menu_mouse_pointer_off
		                                      : R.string.menu_mouse_pointer_on),
		                  R.id.session_touch_pointer);
		addSessionMenuRow(list, popup, R.drawable.ic_key_keyboard,
		                  getString(R.string.menu_sys_keyboard), R.id.session_sys_keyboard);
		addSessionMenuRow(list, popup, R.drawable.ic_key_functions,
		                  getString(R.string.menu_ext_keyboard), R.id.session_ext_keyboard);
		addSessionMenuRow(list, popup, R.drawable.ic_session_rotate, getString(orientationLabel()),
		                  R.id.session_orientation);
		addSessionMenuRow(list, popup, R.drawable.ic_session_scale, scaleLabel(),
		                  R.id.session_scale);
		addSessionMenuRow(list, popup, R.drawable.ic_session_fit,
		                  getString(R.string.menu_fit_screen), R.id.session_fit_screen);
		addSessionMenuRow(list, popup, R.drawable.ic_session_list, getString(R.string.menu_to_list),
		                  R.id.session_to_list);
		addSessionMenuRow(list, popup, R.drawable.icon_menu_disconnect,
		                  getString(R.string.menu_disconnect), R.id.session_disconnect);

		// Too tall for the screen (a phone in landscape): two columns, and if even that
		// does not fit, scroll.
		View root = findViewById(R.id.session_root_view);
		int maxHeight = root.getHeight() - dp(16);
		int maxWidth = root.getWidth() - dp(16);
		list.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
		View content = list;
		if (list.getMeasuredHeight() > maxHeight)
		{
			LinearLayout columns = twoColumns(list);
			columns.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
			if (columns.getMeasuredWidth() <= maxWidth)
				content = columns;
			else
				content = unwrapColumns(columns);
		}
		android.widget.ScrollView scroll = new android.widget.ScrollView(this);
		scroll.setBackground(bg);
		scroll.setPadding(dp(6), dp(6), dp(6), dp(6));
		scroll.setClipToPadding(false);
		scroll.setVerticalScrollBarEnabled(true);
		scroll.addView(content);
		scroll.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
		int pw = scroll.getMeasuredWidth();
		int ph = Math.min(scroll.getMeasuredHeight(), maxHeight);
		popup.setContentView(scroll);
		popup.setWidth(pw);
		popup.setHeight(ph);

		// place it beside the button, flipping to whichever side has room
		int[] loc = new int[2];
		anchor.getLocationInWindow(loc);
		int x = loc[0] - pw - dp(8);
		if (x < dp(8))
			x = loc[0] + anchor.getWidth() + dp(8);
		int y = loc[1] + anchor.getHeight() / 2 - ph / 2;
		y = Math.max(dp(8), Math.min(y, root.getHeight() - ph - dp(8)));
		popup.showAtLocation(root, Gravity.NO_GRAVITY, x, y);
	}

	/** Moves the rows of [list] into two side-by-side columns (first half left). */
	private LinearLayout twoColumns(LinearLayout list)
	{
		LinearLayout columns = new LinearLayout(this);
		columns.setOrientation(LinearLayout.HORIZONTAL);
		LinearLayout left = new LinearLayout(this);
		left.setOrientation(LinearLayout.VERTICAL);
		LinearLayout right = new LinearLayout(this);
		right.setOrientation(LinearLayout.VERTICAL);
		int count = list.getChildCount();
		int half = (count + 1) / 2;
		java.util.List<View> rows = new java.util.ArrayList<>();
		for (int i = 0; i < count; i++)
			rows.add(list.getChildAt(i));
		list.removeAllViews();
		for (int i = 0; i < rows.size(); i++)
			(i < half ? left : right)
			    .addView(rows.get(i), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
			                                                        ViewGroup.LayoutParams.WRAP_CONTENT));
		columns.addView(left);
		columns.addView(right);
		return columns;
	}

	/** Back to one column (for a screen too narrow for two). */
	private View unwrapColumns(LinearLayout columns)
	{
		LinearLayout list = new LinearLayout(this);
		list.setOrientation(LinearLayout.VERTICAL);
		java.util.List<View> rows = new java.util.ArrayList<>();
		for (int c = 0; c < columns.getChildCount(); c++)
		{
			LinearLayout column = (LinearLayout)columns.getChildAt(c);
			for (int i = 0; i < column.getChildCount(); i++)
				rows.add(column.getChildAt(i));
			column.removeAllViews();
		}
		for (View row : rows)
			list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
			                                                ViewGroup.LayoutParams.WRAP_CONTENT));
		return list;
	}

	private void addSessionMenuRow(LinearLayout list, PopupWindow popup, int iconRes,
	                               String label, int itemId)
	{
		LinearLayout row = new LinearLayout(this);
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(dp(12), dp(10), dp(20), dp(10));
		TypedValue ripple = new TypedValue();
		getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
		row.setBackgroundResource(ripple.resourceId);

		ImageView icon = new ImageView(this);
		icon.setImageResource(iconRes);
		ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(Color.WHITE));
		row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

		TextView text = new TextView(this);
		text.setText(label);
		text.setTextColor(Color.WHITE);
		text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
		    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		tlp.setMarginStart(dp(14));
		row.addView(text, tlp);

		row.setOnClickListener(v -> {
			popup.dismiss();
			// run after the popup has released window focus (the keyboard needs it)
			sessionView.post(() -> handleSessionMenuItem(itemId));
		});
		list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
		                                                ViewGroup.LayoutParams.WRAP_CONTENT));
	}

	@Override public void onWindowFocusChanged(boolean hasFocus)
	{
		super.onWindowFocusChanged(hasFocus);
		if (!hasFocus)
			keyboardMapper.releaseHeldKeys();
		mClipboardManager.getPrimaryClipManually();
		// dialogs/keyboard can bring the system bars back; hide them again, and take
		// keyboard focus back (e.g. after the "Connecting..." dialog closes)
		if (hasFocus)
		{
			applyImmersive();
			ensureSessionViewFocus();
		}
	}

	@Override protected void onStart()
	{
		super.onStart();
		Log.v(TAG, "Session.onStart");
		activityVisible = true;
		updateSuppressOutput();
	}

	private void scheduleRemoteResize(int delayMs)
	{
		uiHandler.removeCallbacks(remoteResize);
		uiHandler.postDelayed(remoteResize, delayMs);
	}

	/**
	 * Ask the server to change the remote desktop to the current window size. A
	 * full-screen phone in portrait keeps the landscape desktop (fitted to width);
	 * windows (DeX, split screen), large screens and landscape follow the window. Servers
	 * without Display Control ignore it and the desktop is just scaled as before.
	 */
	private void requestRemoteResize()
	{
		if (session == null || !sessionConnected || bitmap == null || session.getInstance() == 0)
			return;
		if (sysKeyboardVisible || extKeyboardVisible)
			return;
		int w = scrollView.getWidth();
		int h = scrollView.getHeight();
		if (w <= 0 || h <= 0)
			return;
		boolean windowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInMultiWindowMode();
		// foldables and tablets follow the window in any orientation
		boolean largeScreen = getResources().getConfiguration().smallestScreenWidthDp >= 600;
		if (!windowed && !largeScreen && h > w)
		{
			// keep the current desktop size; only the scale may still change
			w = bitmap.getWidth();
			h = bitmap.getHeight();
		}
		// MS-RDPEDISP: 200..8192 px, width must be even
		w = Math.max(200, Math.min(8192, w)) & ~1;
		h = Math.max(200, Math.min(8192, h));
		int scale = desktopScaleFor(w, h);
		boolean sameSize = w == bitmap.getWidth() && h == bitmap.getHeight();
		if (sameSize && scale == lastRequestedScale)
			return;
		if (w == lastRequestedWidth && h == lastRequestedHeight && scale == lastRequestedScale)
			return;
		lastRequestedWidth = w;
		lastRequestedHeight = h;
		lastRequestedScale = scale;
		Log.i(TAG, "Requesting remote resolution " + w + "x" + h + " at " + scale + "%");
		LibFreeRDP.sendMonitorLayout(session.getInstance(), w, h, scale, deviceScaleFor(scale));
	}

	/** Stop graphics while this session window is not visible; resume (repaint) when it is. */
	private void updateSuppressOutput()
	{
		if (session != null && sessionConnected)
		{
			LibFreeRDP.setForeground(session.getInstance(), activityVisible);
			LibFreeRDP.sendSuppressOutput(session.getInstance(), !activityVisible);
		}
	}

	@Override protected void onNewIntent(Intent intent)
	{
		super.onNewIntent(intent);
		// Reopened from the connection list / notification: this window already runs
		// the session. Drop a connection handed over in a race, it is not needed.
		GlobalApp.takePendingConnection(intent.getStringExtra(PARAM_PENDING_CONNECTION));
	}

	@Override protected void onRestart()
	{
		super.onRestart();
		Log.v(TAG, "Session.onRestart");
	}

	@Override protected void onResume()
	{
		super.onResume();
		Log.v(TAG, "Session.onResume");
	}

	@Override protected void onPause()
	{
		super.onPause();
		Log.v(TAG, "Session.onPause");

		// hide any visible keyboards
		showKeyboard(false, false);
	}

	@Override protected void onStop()
	{
		super.onStop();
		Log.v(TAG, "Session.onStop");
		activityVisible = false;
		updateSuppressOutput();
	}

	@Override protected void onDestroy()
	{
		// the session ends with its window (also when its card is swiped out of Recents)
		if (session != null)
			SessionKeepAliveService.stop(this, session.getInstance());
		if (connectThread != null)
		{
			connectThread.interrupt();
		}
		super.onDestroy();
		Log.v(TAG, "Session.onDestroy");

		// release a certificate question the native thread may be waiting on
		if (certificateDialog != null)
			certificateDialog.dismiss();
		if (certificateLatch != null)
			certificateLatch.countDown();
		dismissReconnectDialog();

		// Cancel running disconnect timers.
		GlobalApp.cancelDisconnectTimer();

		// Disconnect this window's session only; other sessions live in their own windows.
		if (session != null && session.getInstance() != 0)
			LibFreeRDP.disconnect(session.getInstance());

		// unregister freerdp events broadcast receiver
		unregisterReceiver(libFreeRDPBroadcastReceiver);

		// remove clipboard listener
		mClipboardManager.removeClipboardboardChangedListener(this);

		// free session
		if (session != null)
		{
			session.setUIEventListener(null);
			GlobalApp.freeSession(session.getInstance());
		}

		session = null;
	}

	@Override public void onConfigurationChanged(Configuration newConfig)
	{
		super.onConfigurationChanged(newConfig);

		applyImmersive();

		// re-fit the desktop once the rotated layout is measured, and put the
		// (possibly dragged) menu button back in its default spot
		refitPending = true;
		if (sessionMenuButton != null)
		{
			sessionMenuButton.setTranslationX(0);
			sessionMenuButton.setTranslationY(0);
		}
	}

	private void processIntent(Intent intent)
	{
		// get either session instance or create one from a bookmark/uri
		Bundle bundle = intent.getExtras();
		Uri openUri = intent.getData();
		if (bundle != null && bundle.containsKey(PARAM_PENDING_CONNECTION))
		{
			// opened from the connection list: the real URI (with the password) was
			// handed over in memory; the intent's data is only the connection's tag
			Uri connectUri =
			    GlobalApp.takePendingConnection(bundle.getString(PARAM_PENDING_CONNECTION));
			if (connectUri == null)
				closeSessionActivity(RESULT_CANCELED); // stale window restored from Recents
			else
			{
				sessionTag = intent.getDataString();
				connect(connectUri);
			}
		}
		else if (openUri != null && isDemoUri(openUri))
		{
			startDemoSession(openUri);
		}
		else if (openUri != null)
		{
			// Launched from URI, e.g:
			// freerdp://user@ip:port/connect?sound=&rfx=&p=password&clipboard=%2b&themes=-
			connect(openUri);
		}
		else if (bundle == null)
		{
			// started without any connection info (no URI, no extras): nothing to show
			closeSessionActivity(RESULT_CANCELED);
		}
		else if (bundle.containsKey(PARAM_INSTANCE))
		{
			int inst = bundle.getInt(PARAM_INSTANCE);
			session = GlobalApp.getSession(inst);
			bitmap = session.getSurface().getBitmap();
			bindSession();
		}
		else if (bundle.containsKey(PARAM_CONNECTION_REFERENCE))
		{
			BookmarkBase bookmark = null;
			String refStr = bundle.getString(PARAM_CONNECTION_REFERENCE);
			if (ConnectionReference.isHostnameReference(refStr))
			{
				bookmark = new ManualBookmark();
				bookmark.<ManualBookmark>get().setHostname(ConnectionReference.getHostname(refStr));
			}
			else if (ConnectionReference.isBookmarkReference(refStr))
			{
				if (ConnectionReference.isManualBookmarkReference(refStr))
					bookmark = GlobalApp.getManualBookmarkGateway().findById(
					    ConnectionReference.getManualBookmarkId(refStr));
				else
					assert false;
			}

			if (bookmark != null)
				connect(bookmark);
			else
				closeSessionActivity(RESULT_CANCELED);
		}
		else
		{
			// no session found - exit
			closeSessionActivity(RESULT_CANCELED);
		}
	}

	private void connect(BookmarkBase bookmark)
	{
		session = GlobalApp.createSession(bookmark, getApplicationContext());

		BookmarkBase.ScreenSettings screenSettings =
		    session.getBookmark().getActiveScreenSettings();
		Log.v(TAG, "Screen Resolution: " + screenSettings.getResolutionString());
		if (screenSettings.isAutomatic())
		{
			if ((getResources().getConfiguration().screenLayout &
			     Configuration.SCREENLAYOUT_SIZE_MASK) >= Configuration.SCREENLAYOUT_SIZE_LARGE)
			{
				// large screen device i.e. tablet: simply use screen info
				screenSettings.setHeight(screen_height);
				screenSettings.setWidth(screen_width);
			}
			else
			{
				// small screen device i.e. phone:
				// Automatic uses the largest side length of the screen and
				// makes a 16:10 resolution setting out of it
				int screenMax = Math.max(screen_width, screen_height);
				screenSettings.setHeight(screenMax);
				screenSettings.setWidth((int)((float)screenMax * 1.6f));
			}
		}
		if (screenSettings.isFitScreen())
		{
			screenSettings.setHeight(screen_height);
			screenSettings.setWidth(screen_width);
		}

		connectWithTitle(bookmark.getLabel());
	}

	private void connect(Uri openUri)
	{
		// No explicit size: use a landscape desktop matching the screen, instead of
		// FreeRDP's default (or the portrait shape the launcher happened to be in).
		if (openUri.getQueryParameter("size") == null && openUri.getQueryParameter("w") == null)
		{
			int[] size = landscapeSessionSize();
			openUri =
			    openUri.buildUpon().appendQueryParameter("size", size[0] + "x" + size[1]).build();
			int scale = desktopScaleFor(size[0], size[1]);
			lastRequestedScale = scale;
			openUri = openUri.buildUpon()
			              .appendQueryParameter("scale-desktop", String.valueOf(scale))
			              .appendQueryParameter("scale-device",
			                                    String.valueOf(deviceScaleFor(scale)))
			              .build();
			Log.i(TAG, "Session resolution " + size[0] + "x" + size[1] + " at " + scale + "%");
		}
		session = GlobalApp.createSession(openUri, sessionTag, getApplicationContext());

		connectWithTitle(openUri.getHost());
	}

	static class ConnectThread extends Thread
	{
		private final SessionState runnableSession;
		private final Context context;

		public ConnectThread(@NonNull Context context, @NonNull SessionState session)
		{
			this.context = context;
			runnableSession = session;
		}

		public void run()
		{
			runnableSession.connect(context.getApplicationContext());
		}
	}

	private ConnectThread connectThread = null;

	private void connectWithTitle(String title)
	{
		sessionTitle = title;
		session.setTitle(title);
		session.setUIEventListener(this);
		// name the Recents card after the connection
		setTaskDescription(new ActivityManager.TaskDescription(title));
		// Start the keep-alive service now, while this window is in the foreground:
		// Android forbids starting it from the background, so waiting for the connect
		// to finish would leave the session unprotected if the user switched away.
		SessionKeepAliveService.start(this, session.getInstance(), title != null ? title : "",
		                              getIntent().getDataString());

		progressDialog = new ProgressDialog(this);
		progressDialog.setTitle(title);
		progressDialog.setMessage(getResources().getText(R.string.dlg_msg_connecting));
		progressDialog.setButton(
		    ProgressDialog.BUTTON_NEGATIVE, getString(R.string.cancel), new DialogInterface.OnClickListener() {
			    @Override public void onClick(DialogInterface dialog, int which)
			    {
				    connectCancelledByUser = true;
				    LibFreeRDP.cancelConnection(session.getInstance());
			    }
		    });
		progressDialog.setCancelable(false);
		progressDialog.show();

		connectThread = new ConnectThread(getApplicationContext(), session);
		connectThread.start();
	}

	// binds the current session to the activity by wiring it up with the
	// sessionView and updating all internal objects accordingly
	private void bindSession()
	{
		Log.v(TAG, "bindSession called");
		session.setUIEventListener(this);
		sessionView.onSurfaceChange(session);
		scrollView.requestLayout();
		keyboardMapper.reset(this);
		applyImmersive();
		ensureSessionViewFocus();
		scrollView.post(this::fitSessionToScreen);
	}

	private void setSoftInputState(boolean state)
	{
		// SHOW_FORCED on a non-editor view is ignored by current Android/IMEs, and it
		// silently failed while the menu popup still held window focus. The insets
		// controller waits for focus; SessionView now reports itself as a text editor.
		final WindowInsetsControllerCompat controller =
		    WindowCompat.getInsetsController(getWindow(), sessionView);
		final InputMethodManager imm =
		    (InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
		if (state)
		{
			// The IME only shows for the view it is bound to. After the "Connecting..."
			// dialog the session view could be unfocused, and a show request issued
			// before the IME re-binds was dropped on some devices. Focus, (re)bind,
			// then show on the next frame through both the new and the classic API.
			ensureSessionViewFocus();
			if (!imm.isActive(sessionView))
				imm.restartInput(sessionView);
			sessionView.post(() -> {
				controller.show(WindowInsetsCompat.Type.ime());
				imm.showSoftInput(sessionView, InputMethodManager.SHOW_IMPLICIT);
			});
		}
		else
		{
			controller.hide(WindowInsetsCompat.Type.ime());
			imm.hideSoftInputFromWindow(sessionView.getWindowToken(), 0);
		}
	}

	private boolean isImeVisible()
	{
		WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(sessionView);
		return insets != null ? insets.isVisible(WindowInsetsCompat.Type.ime()) : sysKeyboardVisible;
	}

	/** Keep keyboard focus on the session view so the IME stays bound to it. */
	private void ensureSessionViewFocus()
	{
		if (sessionView != null && !sessionView.isFocused())
			sessionView.requestFocus();
	}

	// displays either the system or the extended keyboard or non of them
	private void showKeyboard(final boolean showSystemKeyboard, final boolean showExtendedKeyboard)
	{
		// no matter what we are doing ... hide the zoom controls
		// onScrollChange notification showing the control again ...
		// i think check for "preference_key_ui_hide_zoom_controls" preference should be there
		uiHandler.removeMessages(UIHandler.SHOW_ZOOMCONTROLS);
		uiHandler.sendEmptyMessage(UIHandler.HIDE_ZOOMCONTROLS);

		InputMethodManager mgr = (InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);

		if (showSystemKeyboard)
		{
			// only the main key row above the system keyboard
			setSoftInputState(true);
			keyPanel.setExpanded(false);
			keyPanel.setVisibility(View.VISIBLE);
		}
		else if (showExtendedKeyboard)
		{
			// hide system keyboard
			setSoftInputState(false);

			// show all extra keys
			keyPanel.setExpanded(true);
			keyPanel.setVisibility(View.VISIBLE);
		}
		else
		{
			// hide both
			setSoftInputState(false);
			keyPanel.setVisibility(View.GONE);

			// clear any active key modifiers)
			keyboardMapper.clearlAllModifiers();
		}

		sysKeyboardVisible = showSystemKeyboard;
		extKeyboardVisible = showExtendedKeyboard;
	}

	private void closeSessionActivity(int resultCode)
	{
		// Go back to home activity (and send intent data back to home)
		setResult(resultCode, getIntent());
		finish();
	}

	private void sendDelayedMoveEvent(int x, int y)
	{
		if (uiHandler.hasMessages(UIHandler.SEND_MOVE_EVENT))
		{
			uiHandler.removeMessages(UIHandler.SEND_MOVE_EVENT);
			discardedMoveEvents++;
		}
		else
			discardedMoveEvents = 0;

		if (discardedMoveEvents > MAX_DISCARDED_MOVE_EVENTS)
			LibFreeRDP.sendCursorEvent(session.getInstance(), x, y, Mouse.getMoveEvent());
		else
			uiHandler.sendMessageDelayed(Message.obtain(null, UIHandler.SEND_MOVE_EVENT, x, y),
			                             SEND_MOVE_EVENT_TIMEOUT);
	}

	private void cancelDelayedMoveEvent()
	{
		uiHandler.removeMessages(UIHandler.SEND_MOVE_EVENT);
	}

	@Override public boolean onCreateOptionsMenu(Menu menu)
	{
		getMenuInflater().inflate(R.menu.session_menu, menu);
		return true;
	}

	@Override public boolean onOptionsItemSelected(MenuItem item)
	{
		return handleSessionMenuItem(item.getItemId());
	}

	private boolean handleSessionMenuItem(int itemId)
	{
		// refer to http://tools.android.com/tips/non-constant-fields why we
		// can't use switch/case here ..
		if (itemId == R.id.session_fit_screen)
		{
			fitSessionToScreen();
		}
		else if (itemId == R.id.session_orientation)
		{
			// auto -> landscape -> portrait -> auto
			orientationMode = (orientationMode + 1) % 3;
			getSharedPreferences("session_ui", MODE_PRIVATE)
			    .edit()
			    .putInt(PREF_ORIENTATION, orientationMode)
			    .apply();
			applyOrientationMode();
			Toast.makeText(this, orientationLabel(), Toast.LENGTH_SHORT).show();
		}
		else if (itemId == R.id.session_scale)
		{
			// auto -> 100% -> ... -> 250% -> auto; applied live where the server allows it
			int[] options = SessionIntents.SCALE_OPTIONS;
			int next = 0;
			int current = scalePreference();
			for (int i = 0; i < options.length; i++)
				if (options[i] == current)
					next = options[(i + 1) % options.length];
			SessionIntents.setDesktopScale(this, next);
			Toast.makeText(this, scaleLabel(), Toast.LENGTH_SHORT).show();
			scheduleRemoteResize(REMOTE_RESIZE_DELAY_MS);
		}
		else if (itemId == R.id.session_touch_pointer)
		{
			// toggle touch pointer
			setPointerMode(touchPointerView.getVisibility() != View.VISIBLE);
		}
		else if (itemId == R.id.session_sys_keyboard)
		{
			// toggle on what is actually on screen, not on our flag: if a show request
			// was dropped, the flag would make the next tap "hide" an absent keyboard
			boolean imeVisible = isImeVisible();
			Log.d(TAG, "keyboard toggle: imeVisible=" + imeVisible +
			               " focused=" + sessionView.isFocused());
			showKeyboard(!imeVisible, false);
		}
		else if (itemId == R.id.session_ext_keyboard)
		{
			showKeyboard(false, !extKeyboardVisible);
		}
		else if (itemId == R.id.session_to_list)
		{
			// leave the session running in its own window and show the connection list
			showKeyboard(false, false);
			Intent list = getPackageManager().getLaunchIntentForPackage(getPackageName());
			if (list != null)
			{
				list.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
				              Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
				startActivity(list);
			}
		}
		else if (itemId == R.id.session_disconnect)
		{
			showKeyboard(false, false);
			disconnectRequested = true;
			LibFreeRDP.disconnect(session.getInstance());
		}

		return true;
	}

	@Override public void onBackPressed()
	{
		// hide keyboards (if any visible) or send alt+f4 to the session
		if (sysKeyboardVisible || extKeyboardVisible)
			showKeyboard(false, false);
		else if (ApplicationSettingsActivity.getUseBackAsAltf4(this))
		{
			keyboardMapper.sendAltF4();
		}
	}

	@Override public boolean onKeyLongPress(int keyCode, KeyEvent event)
	{
		if (keyCode == KeyEvent.KEYCODE_BACK)
		{
			disconnectRequested = true;
			LibFreeRDP.disconnect(session.getInstance());
			return true;
		}
		return super.onKeyLongPress(keyCode, event);
	}

	// android keyboard input handling
	// We always use the unicode value to process input from the android
	// keyboard except if key modifiers
	// (like Win, Alt, Ctrl) are activated. In this case we will send the
	// virtual key code to allow key
	// combinations (like Win + E to open the explorer).
	// Handled before the views see it: the scroll view would take the arrow keys and Tab
	// would move the focus.
	@Override public boolean dispatchKeyEvent(KeyEvent event)
	{
		return (session != null && keyboardMapper.processAndroidKeyEvent(event)) ||
		    super.dispatchKeyEvent(event);
	}

	@Override public boolean onKeyDown(int keycode, KeyEvent event)
	{
		return keyboardMapper.processAndroidKeyEvent(event);
	}

	@Override public boolean onKeyUp(int keycode, KeyEvent event)
	{
		return keyboardMapper.processAndroidKeyEvent(event);
	}

	// onKeyMultiple is called for input of some special characters like umlauts
	// and some symbol characters
	@Override public boolean onKeyMultiple(int keyCode, int repeatCount, KeyEvent event)
	{
		return keyboardMapper.processAndroidKeyEvent(event);
	}

	// ****************************************************************************
	// KeyPanel.Listener implementation
	@Override public void onPanelKey(int keyCode)
	{
		keyboardMapper.processPanelKey(keyCode);
	}

	@Override public void onPanelText(char character)
	{
		keyboardMapper.processPanelText(character);
	}

	@Override public void onPanelModifier(int keyCode)
	{
		keyboardMapper.processPanelModifier(keyCode);
	}

	@Override public void onPanelCombo(int[] keyCodes)
	{
		keyboardMapper.processPanelCombo(keyCodes);
	}

	@Override public void onPanelAction(int action)
	{
		if (action != KeyPanel.ACTION_KEYBOARD)
			return;
		if (isImeVisible())
			showKeyRowOnly();
		else
			showKeyboard(true, false);
	}

	@Override public void onPanelExpand(boolean expand)
	{
		if (expand)
			showKeyboard(false, true);
		else
			showKeyRowOnly();
	}

	/** The main key row stays, without the system keyboard and the tabs. */
	private void showKeyRowOnly()
	{
		showKeyboard(false, true);
		keyPanel.setExpanded(false);
	}

	// ****************************************************************************
	// KeyboardMapper.KeyProcessingListener implementation
	@Override public void processVirtualKey(int virtualKeyCode, boolean down)
	{
		if (session == null)
			return;
		LibFreeRDP.sendKeyEvent(session.getInstance(), virtualKeyCode, down);
	}

	@Override public void processUnicodeKey(int unicodeKey)
	{
		if (session == null)
			return;
		LibFreeRDP.sendUnicodeKeyEvent(session.getInstance(), unicodeKey, true);
		LibFreeRDP.sendUnicodeKeyEvent(session.getInstance(), unicodeKey, false);
	}

	@Override public void modifiersChanged()
	{
		for (int keyCode : new int[] { KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_ALT_LEFT,
			                           KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_META_LEFT })
			keyPanel.setModifierState(keyCode, keyboardMapper.getModifierState(keyCode));
	}

	// ****************************************************************************
	// LibFreeRDP UI event listener implementation
	@Override public void OnSettingsChanged(int width, int height, int bpp)
	{

		if (bpp > 16)
			bitmap = Bitmap.createBitmap(width, height, Config.ARGB_8888);
		else
			bitmap = Bitmap.createBitmap(width, height, Config.RGB_565);

		session.setSurface(new BitmapDrawable(getResources(), bitmap));

		if (session.getBookmark() == null)
		{
			// Return immediately if we launch from URI
			return;
		}

		// check this settings and initial settings - if they are not equal the
		// server doesn't support our settings
		// FIXME: the additional check (settings.getWidth() != width + 1) is for
		// the RDVH bug fix to avoid accidental notifications
		// (refer to android_freerdp.c for more info on this problem)
		BookmarkBase.ScreenSettings settings = session.getBookmark().getActiveScreenSettings();
		if ((settings.getWidth() != width && settings.getWidth() != width + 1) ||
		    settings.getHeight() != height || settings.getColors() != bpp)
			uiHandler.sendMessage(
			    Message.obtain(null, UIHandler.DISPLAY_TOAST,
			                   getResources().getText(R.string.info_capabilities_changed)));
	}

	@Override public void OnGraphicsUpdate(int x, int y, int width, int height)
	{
		LibFreeRDP.updateGraphics(session.getInstance(), bitmap, x, y, width, height);

		sessionView.addInvalidRegion(new Rect(x, y, x + width, y + height));

		/*
		 * since sessionView can only be modified from the UI thread any
		 * modifications to it need to be scheduled
		 */

		uiHandler.sendEmptyMessage(UIHandler.REFRESH_SESSIONVIEW);
	}

	@Override public void OnGraphicsResize(int width, int height, int bpp)
	{
		// replace bitmap
		if (bpp > 16)
			bitmap = Bitmap.createBitmap(width, height, Config.ARGB_8888);
		else
			bitmap = Bitmap.createBitmap(width, height, Config.RGB_565);
		session.setSurface(new BitmapDrawable(getResources(), bitmap));

		/*
		 * since sessionView can only be modified from the UI thread any
		 * modifications to it need to be scheduled
		 */
		uiHandler.sendEmptyMessage(UIHandler.GRAPHICS_CHANGED);
	}

	@Override
	public boolean OnAuthenticate(StringBuilder username, StringBuilder domain,
	                              StringBuilder password)
	{
		// this is where the return code of our dialog will be stored
		callbackDialogResult = false;

		// set text fields
		((EditText)userCredView.findViewById(R.id.editTextUsername)).setText(username);
		((EditText)userCredView.findViewById(R.id.editTextDomain)).setText(domain);
		((EditText)userCredView.findViewById(R.id.editTextPassword)).setText(password);

		// start dialog in UI thread
		uiHandler.sendMessage(Message.obtain(null, UIHandler.SHOW_DIALOG, dlgUserCredentials));

		// wait for result
		try
		{
			synchronized (dlgUserCredentials)
			{
				dlgUserCredentials.wait();
			}
		}
		catch (InterruptedException e)
		{
		}

		// clear buffers
		username.setLength(0);
		domain.setLength(0);
		password.setLength(0);

		// read back user credentials
		username.append(
		    ((EditText)userCredView.findViewById(R.id.editTextUsername)).getText().toString());
		domain.append(
		    ((EditText)userCredView.findViewById(R.id.editTextDomain)).getText().toString());
		password.append(
		    ((EditText)userCredView.findViewById(R.id.editTextPassword)).getText().toString());

		return callbackDialogResult;
	}

	@Override
	public boolean OnGatewayAuthenticate(StringBuilder username, StringBuilder domain,
	                                     StringBuilder password)
	{
		// this is where the return code of our dialog will be stored
		callbackDialogResult = false;

		// set text fields
		((EditText)userCredView.findViewById(R.id.editTextUsername)).setText(username);
		((EditText)userCredView.findViewById(R.id.editTextDomain)).setText(domain);
		((EditText)userCredView.findViewById(R.id.editTextPassword)).setText(password);

		// start dialog in UI thread
		uiHandler.sendMessage(Message.obtain(null, UIHandler.SHOW_DIALOG, dlgUserCredentials));

		// wait for result
		try
		{
			synchronized (dlgUserCredentials)
			{
				dlgUserCredentials.wait();
			}
		}
		catch (InterruptedException e)
		{
		}

		// clear buffers
		username.setLength(0);
		domain.setLength(0);
		password.setLength(0);

		// read back user credentials
		username.append(
		    ((EditText)userCredView.findViewById(R.id.editTextUsername)).getText().toString());
		domain.append(
		    ((EditText)userCredView.findViewById(R.id.editTextDomain)).getText().toString());
		password.append(
		    ((EditText)userCredView.findViewById(R.id.editTextPassword)).getText().toString());

		return callbackDialogResult;
	}

	@Override
	public int OnVerifiyCertificateEx(String host, long port, String commonName, String subject,
	                                  String issuer, String fingerprint, long flags)
	{
		boolean pem = (flags & LibFreeRDP.VERIFY_CERT_FLAG_FP_IS_PEM) != 0;
		X509Certificate[] chain =
		    pem ? ServerCertificates.parsePem(fingerprint) : new X509Certificate[0];
		X509Certificate certificate = chain.length > 0 ? chain[0] : null;
		String print = certificate != null ? ServerCertificates.fingerprint(certificate)
		                                   : fingerprint.toUpperCase(Locale.ROOT);
		String endpoint = realEndpoint(host, port);

		if (acceptedOnce.contains(endpoint + ' ' + print))
			return CertificateDialog.ONCE;
		ServerCertificates.Check check = ServerCertificates.check(this, endpoint, print);
		if (check == ServerCertificates.Check.TRUSTED ||
		    ServerCertificates.isPubliclyTrusted(
		        chain, endpoint.substring(0, endpoint.lastIndexOf(':'))))
			return CertificateDialog.ONCE;

		int answer = askCertificate(endpoint, certificate, print,
		                            check == ServerCertificates.Check.CHANGED);
		if (answer == CertificateDialog.ALWAYS)
			ServerCertificates.trust(this, endpoint, print);
		else if (answer == CertificateDialog.ONCE)
			acceptedOnce.add(endpoint + ' ' + print);
		else
		{
			connectCancelledByUser = true;
			return 0;
		}
		// accepted for this connection; remembering is up to ServerCertificates, not FreeRDP
		return CertificateDialog.ONCE;
	}

	/** Through an SSH tunnel FreeRDP sees a local port: the server behind it is meant. */
	private String realEndpoint(String host, long port)
	{
		Uri uri = session != null ? session.getOpenUri() : null;
		String tunnelled = uri != null ? uri.getQueryParameter(LibFreeRDP.PARAM_ENDPOINT) : null;
		if (tunnelled != null && "127.0.0.1".equals(host))
			return tunnelled.toLowerCase(Locale.ROOT);
		return ServerCertificates.endpoint(host, port);
	}

	/** Shows the question and blocks the calling (native) thread until it is answered. */
	private int askCertificate(String server, X509Certificate certificate, String fingerprint,
	                           boolean changed)
	{
		CountDownLatch latch = new CountDownLatch(1);
		certificateAnswer = CertificateDialog.REJECT;
		certificateLatch = latch;
		runOnUiThread(() -> {
			if (isFinishing() || isDestroyed())
			{
				latch.countDown();
				return;
			}
			certificateDialog = CertificateDialog.show(
			    this, server, certificate, fingerprint, changed, answer -> {
				    certificateAnswer = answer;
				    certificateDialog = null;
				    latch.countDown();
			    });
		});
		try
		{
			latch.await();
		}
		catch (InterruptedException e)
		{
			return CertificateDialog.REJECT;
		}
		return certificateAnswer;
	}

	@Override
	public int OnVerifyChangedCertificateEx(String host, long port, String commonName,
	                                        String subject, String issuer, String fingerprint,
	                                        String oldSubject, String oldIssuer,
	                                        String oldFingerprint, long flags)
	{
		// FreeRDP's own store is not used; ServerCertificates knows what changed
		return OnVerifiyCertificateEx(host, port, commonName, subject, issuer, fingerprint, flags);
	}

	/** The connection dropped and FreeRDP is trying again (native thread). */
	@Override public void OnReconnecting()
	{
		runOnUiThread(() -> {
			if (session == null || isFinishing() || isDestroyed() || reconnectDialog != null)
				return;
			showKeyboard(false, false);
			reconnectDialog = new ProgressDialog(this);
			reconnectDialog.setTitle(sessionTitle);
			reconnectDialog.setMessage(getString(R.string.session_reconnecting));
			reconnectDialog.setCancelable(false);
			reconnectDialog.setButton(DialogInterface.BUTTON_NEGATIVE,
			                          getString(R.string.menu_disconnect), (d, w) -> {
				                          disconnectRequested = true;
				                          if (session != null)
					                          LibFreeRDP.disconnect(session.getInstance());
			                          });
			reconnectDialog.show();
		});
	}

	@Override public void OnReconnected()
	{
		runOnUiThread(() -> {
			dismissReconnectDialog();
			if (session == null)
				return;
			// the server starts afresh: tell it the window size and visibility again
			lastRequestedWidth = -1;
			lastRequestedHeight = -1;
			lastRequestedScale = -1;
			scheduleRemoteResize(2500);
			if (!activityVisible)
				updateSuppressOutput();
		});
	}

	private void dismissReconnectDialog()
	{
		if (reconnectDialog != null)
			reconnectDialog.dismiss();
		reconnectDialog = null;
	}

	@Override public void OnRemoteClipboardChanged(String data)
	{
		mClipboardManager.setClipboardData(data);
	}

	// ****************************************************************************
	// ScrollView2DListener implementation
	private void resetZoomControlsAutoHideTimeout()
	{
		uiHandler.removeMessages(UIHandler.HIDE_ZOOMCONTROLS);
		uiHandler.sendEmptyMessageDelayed(UIHandler.HIDE_ZOOMCONTROLS,
		                                  ZOOMCONTROLS_AUTOHIDE_TIMEOUT);
	}

	@Override public void onScrollChanged(ScrollView2D scrollView, int x, int y, int oldx, int oldy)
	{
		zoomControls.setIsZoomInEnabled(!sessionView.isAtMaxZoom());
		zoomControls.setIsZoomOutEnabled(!sessionView.isAtMinZoom());

		if (sysKeyboardVisible || extKeyboardVisible)
			return;

		if (!ApplicationSettingsActivity.getHideZoomControls(this))
		{
			uiHandler.sendEmptyMessage(UIHandler.SHOW_ZOOMCONTROLS);
			resetZoomControlsAutoHideTimeout();
		}
	}

	// ****************************************************************************
	// SessionView.SessionViewListener
	@Override public void onSessionViewBeginTouch()
	{
		scrollView.setScrollEnabled(false);
	}

	@Override public void onSessionViewEndTouch()
	{
		scrollView.setScrollEnabled(true);
	}

	@Override public void onSessionViewLeftTouch(int x, int y, boolean down)
	{
		if (!down)
			cancelDelayedMoveEvent();

		LibFreeRDP.sendCursorEvent(session.getInstance(), x, y,
		                           Mouse.getLeftButtonEvent(this, down));
	}

	@Override public void onSessionViewRightTouch(int x, int y, boolean down)
	{
		if (!down)
			cancelDelayedMoveEvent();

		LibFreeRDP.sendCursorEvent(session.getInstance(), x, y,
		                           Mouse.getRightButtonEvent(this, down));
	}

	@Override public void onSessionViewMove(int x, int y)
	{
		sendDelayedMoveEvent(x, y);
	}

	@Override public void onSessionViewScroll(int x, int y, boolean down)
	{
		// Windows turns the wheel under its own cursor and ignores the wheel event's
		// position, so first move the cursor to where the fingers are (or the pointer)
		if (touchPointerView.getVisibility() == View.VISIBLE)
		{
			Point p = pointerSessionPosition();
			x = p.x;
			y = p.y;
		}
		LibFreeRDP.sendCursorEvent(session.getInstance(), x, y, Mouse.getMoveEvent());
		LibFreeRDP.sendCursorEvent(session.getInstance(), x, y, Mouse.getScrollEvent(this, down));
	}

	@Override public void onSessionViewText(CharSequence text)
	{
		if (session == null || text == null)
			return;
		KeyCharacterMap charMap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
		for (int i = 0; i < text.length(); i++)
		{
			char c = text.charAt(i);
			if (c == '\n' || c == '\r')
			{
				keyboardMapper.processAndroidKeyEvent(
				    new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
				continue;
			}
			// With Ctrl/Alt/Win latched on the function-key bar, send real key events so
			// shortcuts like Ctrl+C reach the server as such.
			if (keyboardMapper.isModifierPressed() && c < 128)
			{
				KeyEvent[] events = charMap.getEvents(new char[] { c });
				if (events != null)
				{
					for (KeyEvent e : events)
						keyboardMapper.processAndroidKeyEvent(e);
					continue;
				}
			}
			// Otherwise send the character itself (works for any layout, e.g. Cyrillic).
			processUnicodeKey(c);
		}
	}

	@Override public void onSessionViewKeyEvent(KeyEvent event)
	{
		if (session != null && event != null)
			keyboardMapper.processAndroidKeyEvent(event);
	}

	// ****************************************************************************
	// Mouse pointer mode: touchpad-style control, the pointer is drawn by touchPointerView
	private void setPointerMode(boolean on)
	{
		uiHandler.removeMessages(UIHandler.SCROLLING_REQUESTED);
		sessionView.setPointerMode(on);
		if (on)
		{
			touchPointerView.setVisibility(View.VISIBLE);
			updatePointerBounds();
			touchPointerView.center();
		}
		else
			touchPointerView.setVisibility(View.INVISIBLE);
	}

	private Point mapScreenCoordToSessionCoord(int x, int y)
	{
		// account for the centering offset used when the desktop is smaller than the screen
		int mappedX = (int)((float)(x + scrollView.getScrollX() - sessionView.getOffsetX()) /
		                    sessionView.getZoom());
		int mappedY = (int)((float)(y + scrollView.getScrollY() - sessionView.getOffsetY()) /
		                    sessionView.getZoom());
		mappedX = Math.max(0, mappedX);
		mappedY = Math.max(0, mappedY);
		if (bitmap != null)
		{
			if (mappedX > bitmap.getWidth())
				mappedX = bitmap.getWidth();
			if (mappedY > bitmap.getHeight())
				mappedY = bitmap.getHeight();
		}
		return new Point(mappedX, mappedY);
	}

	// the pointer stays on the visible part of the desktop
	private void updatePointerBounds()
	{
		if (bitmap == null)
			return;
		float left = sessionView.getOffsetX() - scrollView.getScrollX();
		float top = sessionView.getOffsetY() - scrollView.getScrollY();
		touchPointerView.setBounds(left, top, left + bitmap.getWidth() * sessionView.getZoom(),
		                           top + bitmap.getHeight() * sessionView.getZoom());
	}

	private Point pointerSessionPosition()
	{
		float[] tip = touchPointerView.getTipPosition();
		return mapScreenCoordToSessionCoord((int)tip[0], (int)tip[1]);
	}

	@Override public void onSessionViewPointerMove(float dx, float dy)
	{
		updatePointerBounds();
		touchPointerView.moveBy(dx, dy);
		Point p = pointerSessionPosition();
		LibFreeRDP.sendCursorEvent(session.getInstance(), p.x, p.y, Mouse.getMoveEvent());

		if (ApplicationSettingsActivity.getAutoScrollTouchPointer(this) &&
		    !uiHandler.hasMessages(UIHandler.SCROLLING_REQUESTED))
			uiHandler.sendEmptyMessageDelayed(UIHandler.SCROLLING_REQUESTED, SCROLLING_TIMEOUT);
	}

	@Override public void onSessionViewPointerButton(boolean right, boolean down)
	{
		Point p = pointerSessionPosition();
		if (down)
			touchPointerView.showClick(right);
		LibFreeRDP.sendCursorEvent(session.getInstance(), p.x, p.y,
		                           right ? Mouse.getRightButtonEvent(this, down)
		                                 : Mouse.getLeftButtonEvent(this, down));
	}

	@Override public boolean onGenericMotionEvent(MotionEvent e)
	{
		super.onGenericMotionEvent(e);
		switch (e.getAction())
		{
			case MotionEvent.ACTION_SCROLL:
				// a real mouse wheel turns where the mouse is
				final float vScroll = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
				Point p = mapScreenCoordToSessionCoord((int)e.getX(), (int)e.getY());
				// AXIS_VSCROLL > 0 is the wheel turned away from the user (up)
				if (vScroll < 0)
					onSessionViewScroll(p.x, p.y, true);
				if (vScroll > 0)
					onSessionViewScroll(p.x, p.y, false);
				break;
		}
		return true;
	}

	// ****************************************************************************
	// ClipboardManagerProxy.OnClipboardChangedListener
	@Override public void onClipboardChanged(String data)
	{
		// the clipboard can change before the session starts and after it ends
		if (session != null && sessionConnected)
			LibFreeRDP.sendClipboardData(session.getInstance(), data);
	}

	private class UIHandler extends Handler
	{

		public static final int REFRESH_SESSIONVIEW = 1;
		public static final int DISPLAY_TOAST = 2;
		public static final int HIDE_ZOOMCONTROLS = 3;
		public static final int SEND_MOVE_EVENT = 4;
		public static final int SHOW_DIALOG = 5;
		public static final int GRAPHICS_CHANGED = 6;
		public static final int SCROLLING_REQUESTED = 7;
		public static final int SHOW_ZOOMCONTROLS = 8;

		UIHandler()
		{
			super();
		}

		@Override public void handleMessage(Message msg)
		{
			switch (msg.what)
			{
				case GRAPHICS_CHANGED:
				{
					sessionView.onSurfaceChange(session);
					scrollView.requestLayout();
					scrollView.post(SessionActivity.this::fitSessionToScreen);
					break;
				}
				case REFRESH_SESSIONVIEW:
				{
					sessionView.invalidateRegion();
					break;
				}
				case DISPLAY_TOAST:
				{
					Toast errorToast = Toast.makeText(getApplicationContext(), msg.obj.toString(),
					                                  Toast.LENGTH_LONG);
					errorToast.show();
					break;
				}
				case HIDE_ZOOMCONTROLS:
				{
					if (zoomControls.isShown())
						zoomControls.hide();
					break;
				}
				case SHOW_ZOOMCONTROLS:
				{
					if (!zoomControls.isShown())
						zoomControls.show();

					break;
				}
				case SEND_MOVE_EVENT:
				{
					LibFreeRDP.sendCursorEvent(session.getInstance(), msg.arg1, msg.arg2,
					                           Mouse.getMoveEvent());
					break;
				}
				case SHOW_DIALOG:
				{
					// create and show the dialog
					((Dialog)msg.obj).show();
					break;
				}
				case SCROLLING_REQUESTED:
				{
					int scrollX = 0;
					int scrollY = 0;
					// scroll while the cursor tip rests on an edge of the view
					float[] tip = touchPointerView.getTipPosition();
					final int edge = 2;

					if (tip[0] >= touchPointerView.getWidth() - edge)
						scrollX = SCROLLING_DISTANCE;
					else if (tip[0] <= edge)
						scrollX = -SCROLLING_DISTANCE;

					if (tip[1] >= touchPointerView.getHeight() - edge)
						scrollY = SCROLLING_DISTANCE;
					else if (tip[1] <= edge)
						scrollY = -SCROLLING_DISTANCE;

					scrollView.scrollBy(scrollX, scrollY);
					if (scrollX != 0 || scrollY != 0)
					{
						updatePointerBounds();
						Point p = pointerSessionPosition();
						LibFreeRDP.sendCursorEvent(session.getInstance(), p.x, p.y,
						                           Mouse.getMoveEvent());
					}

					// see if we reached the min/max scroll positions
					if (scrollView.getScrollX() == 0 ||
					    scrollView.getScrollX() == (sessionView.getWidth() - scrollView.getWidth()))
						scrollX = 0;
					if (scrollView.getScrollY() == 0 ||
					    scrollView.getScrollY() ==
					        (sessionView.getHeight() - scrollView.getHeight()))
						scrollY = 0;

					if (scrollX != 0 || scrollY != 0)
						uiHandler.sendEmptyMessageDelayed(SCROLLING_REQUESTED, SCROLLING_TIMEOUT);
					else
						Log.v(TAG, "Stopping auto-scroll");
					break;
				}
			}
		}
	}

	private class PinchZoomListener extends ScaleGestureDetector.SimpleOnScaleGestureListener
	{
		private float scaleFactor = 1.0f;

		@Override public boolean onScaleBegin(ScaleGestureDetector detector)
		{
			scrollView.setScrollEnabled(false);
			// start from the current zoom (it may have been set by fit-to-screen)
			scaleFactor = sessionView.getZoom();
			return true;
		}

		@Override public boolean onScale(ScaleGestureDetector detector)
		{

			// calc scale factor
			scaleFactor *= detector.getScaleFactor();
			scaleFactor = Math.max(sessionView.getMinZoom(),
			                       Math.min(scaleFactor, SessionView.MAX_SCALE_FACTOR));
			sessionView.setZoom(scaleFactor);

			if (!sessionView.isAtMinZoom() && !sessionView.isAtMaxZoom())
			{
				// transform scroll origin to the new zoom space
				float transOriginX = scrollView.getScrollX() * detector.getScaleFactor();
				float transOriginY = scrollView.getScrollY() * detector.getScaleFactor();

				// transform center point to the zoomed space
				float transCenterX =
				    (scrollView.getScrollX() + detector.getFocusX()) * detector.getScaleFactor();
				float transCenterY =
				    (scrollView.getScrollY() + detector.getFocusY()) * detector.getScaleFactor();

				// scroll by the difference between the distance of the
				// transformed center/origin point and their old distance
				// (focusX/Y)
				scrollView.scrollBy((int)((transCenterX - transOriginX) - detector.getFocusX()),
				                    (int)((transCenterY - transOriginY) - detector.getFocusY()));
			}

			return true;
		}

		@Override public void onScaleEnd(ScaleGestureDetector de)
		{
			scrollView.setScrollEnabled(true);
			// manual zoom wins: stop auto-fitting until "Fit to screen" or a rotation
			autoFit = false;
		}
	}

	private class LibFreeRDPBroadcastReceiver extends BroadcastReceiver
	{
		@Override public void onReceive(Context context, Intent intent)
		{
			// still got a valid session?
			if (session == null)
				return;

			// is this event for the current session?
			if (session.getInstance() != intent.getExtras().getLong(GlobalApp.EVENT_PARAM, -1))
				return;

			switch (intent.getExtras().getInt(GlobalApp.EVENT_TYPE, -1))
			{
				case GlobalApp.FREERDP_EVENT_CONNECTION_SUCCESS:
					OnConnectionSuccess(context);
					break;

				case GlobalApp.FREERDP_EVENT_CONNECTION_FAILURE:
					OnConnectionFailure(context);
					break;
				case GlobalApp.FREERDP_EVENT_DISCONNECTED:
					OnDisconnected(context);
					break;
			}
		}

		private void OnConnectionSuccess(Context context)
		{
			Log.v(TAG, "OnConnectionSuccess");
			sessionConnected = true;
			// (the keep-alive service was started with the connect attempt)
			requestNotificationPermissionOnce();

			// bind session
			bindSession();
			// The window may differ from the size we connected with (e.g. a portrait
			// DeX window), and a server that reconnects us to an existing session keeps
			// that session's old scale. Send the layout once in any case, after the
			// server has had time to open the Display Control channel.
			lastRequestedWidth = -1;
			lastRequestedHeight = -1;
			lastRequestedScale = -1;
			scheduleRemoteResize(2500);
			if (!activityVisible)
				updateSuppressOutput();
			// text copied before the session was up
			mClipboardManager.getPrimaryClipManually();

			if (progressDialog != null)
			{
				progressDialog.dismiss();
				progressDialog = null;
			}

			if (session.getBookmark() == null)
			{
				// Return immediately if we launch from URI
				return;
			}

			// add hostname to history if quick connect was used
			Bundle bundle = getIntent().getExtras();
			if (bundle != null && bundle.containsKey(PARAM_CONNECTION_REFERENCE))
			{
				if (ConnectionReference.isHostnameReference(
				        bundle.getString(PARAM_CONNECTION_REFERENCE)))
				{
					assert session.getBookmark().getType() == BookmarkBase.TYPE_MANUAL;
					String item = session.getBookmark().<ManualBookmark>get().getHostname();
					if (!GlobalApp.getQuickConnectHistoryGateway().historyItemExists(item))
						GlobalApp.getQuickConnectHistoryGateway().addHistoryItem(item);
				}
			}
		}

		private void OnConnectionFailure(Context context)
		{
			Log.v(TAG, "OnConnectionFailure");
			SessionKeepAliveService.stop(SessionActivity.this, session.getInstance());

			// remove pending move events
			uiHandler.removeMessages(UIHandler.SEND_MOVE_EVENT);
			dismissReconnectDialog();

			if (progressDialog != null)
			{
				progressDialog.dismiss();
				progressDialog = null;
			}

			// post error message on UI thread. A session that was already up and then
			// failed is a dropped connection, not a failed connect: say so. The native
			// loop also reports a user-requested disconnect as a failure (the disconnect
			// event ends it with an error status) - that is not an error for the user.
			if (!connectCancelledByUser && !disconnectRequested)
				uiHandler.sendMessage(Message.obtain(
				    null, UIHandler.DISPLAY_TOAST,
				    getResources().getText(sessionConnected ? R.string.session_connection_lost
				                                            : R.string.error_connection_failure)));

			closeSessionActivity(RESULT_CANCELED);
		}

		private void OnDisconnected(Context context)
		{
			Log.v(TAG, "OnDisconnected");
			SessionKeepAliveService.stop(SessionActivity.this, session.getInstance());

			// remove pending move events
			uiHandler.removeMessages(UIHandler.SEND_MOVE_EVENT);
			dismissReconnectDialog();

			if (progressDialog != null)
			{
				progressDialog.dismiss();
				progressDialog = null;
			}

			session.setUIEventListener(null);
			closeSessionActivity(RESULT_OK);
		}
	}
}
