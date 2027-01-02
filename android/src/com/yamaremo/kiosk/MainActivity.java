package com.yamaremo.kiosk;

import static com.yamaremo.kiosk.TextLogic.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Kiosk-style MusicCast remote for old Android tablets (built for the
 * Lenovo IdeaPad A3000-H, Android 4.2, 1024x600). Native counterpart of
 * musiccast-remote.html: talks to the speaker's YXC HTTP API directly, so
 * there is no CORS problem and no proxy is needed.
 */
public class MainActivity extends Activity {

    static final String PREFS = "yamaremo";
    static final String PREF_IP = "ip";
    static final String PREF_SCREEN_ON = "screen_on";
    static final String PREF_BOOT = "boot";
    static final String PREF_PIN = "pin";
    static final String DEFAULT_IP = "192.168.1.13"; // prefilled on first setup
    static final String PREF_UPDATE_URL = "update_url";
    static final String PREF_COMPACT_VOLUME = "compact_volume";
    static final String PREF_HIDE_SECS = "hide_controls_secs";
    static final String PREF_HIDE_ON = "hide_controls";
    static final String PREF_FAIL_LIMIT = "fail_limit";
    static final String PREF_HIDE_LOCATION = "hide_station_location";
    static final String PREF_FOLLOWER = "follow_speaker";
    static final String PREF_GESTURES = "swipe_gestures";
    static final String PREF_FONT = "font";
    static final String PREF_HIDE_NAV = "hide_nav_buttons";
    static final String PREF_TEXT_SCALE = "text_scale";
    static final String PREF_DEVICE_ID = "device_id";     // speaker identity, to follow it to a new IP
    static final String PREF_AUTODIM = "autodim";
    static final String PREF_ART_BG = "art_background";      // album art as blurred background
    static final String PREF_VOL_LIMIT = "volume_limit";      // highest volume the tablet sets, % of max
    static final String PREF_WAKE_ON = "wake_on";
    static final String PREF_WAKE_MIN = "wake_minute";        // minutes after midnight
    static final String PREF_WAKE_WEEKDAYS = "wake_weekdays";
    static final String PREF_WAKE_PRESET = "wake_preset";     // favourite number, 0 = last station
    static final String PREF_WAKE_PRESET_NAME = "wake_preset_name";
    static final String PREF_WAKE_VOL = "wake_volume";
    static final String PREF_WAKE_RAMP = "wake_ramp";         // minutes to reach the volume
    static final String PREF_WAKE_LAST = "wake_last";         // yyyymmdd of the last wake-up
    static final String PREF_TABS = "tabs";                   // comma-separated input ids, in order
    static final String PREF_OFF_ON = "autooff_on";
    static final String PREF_OFF_MIN = "autooff_minute";      // minutes after midnight
    static final String PREF_OFF_LAST = "autooff_last";       // yyyymmdd of the last auto-off
    static final String PREF_PLAYING_CLOCK = "playing_clock"; // playing screen shows the clock (double tap)
    static final String PREF_CLOCK_SAFE = "clock_safe";       // keep the clock inside the screen
    static final String PREF_SLEEP_ON = "sleep_on";           // speaker off after inactivity
    static final String PREF_SLEEP_MIN = "sleep_minutes";
    static final String PREF_ART_LEVEL = "art_level";        // its visibility, %
    static final String PREF_DIM_CAMERA = "autodim_camera"; // old (≤1.63): camera allowed
    static final String PREF_DIM_SOURCE = "autodim_source"; // "sensor" or "camera"
    static final String PREF_EXTRA_DIM = "extra_dim";        // % black layer in a dark room, below the backlight minimum
    static final String PREF_NIGHT_LUX = "night_lux";        // light sensor: night below this many lux
    static final String PREF_NIGHT_CAM = "night_cam";        // camera: night below this frame brightness (0-255)
    static final String PREF_NIGHT_BRIGHT = "night_brightness"; // screen backlight at night, %
    static final String PREF_NIGHT_TEXT = "night_text";      // text brightness at night, %
    // auto brightness: PREF_NIGHT_* = dark end (reading, min brightness, text); these = bright end
    static final String PREF_DAY_BRIGHT = "day_brightness";  // max screen brightness, %
    static final String PREF_BRIGHT_LUX = "bright_lux";      // light sensor: full brightness from this many lux
    static final String PREF_BRIGHT_CAM = "bright_cam";      // camera: full brightness from this frame brightness

    /** Follower mode: the speaker's reported state always wins (other apps control it too). */
    boolean follower() { return prefs.getBoolean(PREF_FOLLOWER, true); }
    static final long UPDATE_EVERY_MS = 3600L * 1000; // hourly

    static final int C_BG = 0xFF000000;
    static final int C_TEXT = 0xFFE8E8EA;
    static final int C_GRAY = 0xFF8C8C8C;   // inactive tabs, artist
    static final int C_DIM = 0xFF747474;      // dimmed text: 50 % of the active white
    static final int C_DOT_OFF = 0xFF4E4E4E;  // empty volume dots
    static final int C_TAB_IDLE = C_DIM;      // inactive top tabs
    static final int C_RED = 0xFFC83C3C;
    /** Accent colour: Muted, Update, and messages triggered by gestures (swipe, pinch, double tap). */
    static final int C_ACCENT = 0xFFE0A030;
    static final int C_AMBER = C_ACCENT;

    static final String DEFAULT_TABS = "airplay,aux,optical,bluetooth,net_radio";
    static final int MAX_TABS = 7;
    // the source tabs, chosen and ordered in settings (PREF_TABS)
    static String[] SRC_ID = DEFAULT_TABS.split(",");
    static String[] SRC_LABEL = { "AirPlay", "AUX", "Optical", "Bluetooth", "Radio" };

    static final int POLL_MS = 3000;

    // connection health (worker thread writes, UI reads)
    final AtomicInteger reqTotal = new AtomicInteger(), reqFailed = new AtomicInteger();
    int failStreak, worstStreak;
    long lastFailAt, startedAt = System.currentTimeMillis();
    android.net.wifi.WifiManager.WifiLock wifiLock;

    // speaker state (UI thread only)
    boolean everPolled, connected, powerOn, mute, playing, shuffle;
    String repeatMode = "off";
    int volume, maxVolume = 100;
    String input = "", track = "", artist = "", album = "";
    String playback = "";            // play / pause / stop, from getPlayInfo
    long powerChangedAt, inputChangedAt;
    boolean powerTarget;
    static final long SETTLE_MS = 8000; // how long the speaker gets to apply power/input changes
    long volumeHoldUntil;

    // views
    Btn otherTab, offBtn, prevBtn, shuffleBtn, settingsBtn, playBtn, muteBtn, repeatBtn, nextBtn, volDn, volUp;
    Btn[] srcBtns;
    TextView trackText, artistText, stationText, clockText, dateText, settingsText, ipText, updateText;
    android.widget.FrameLayout bottom;
    boolean transportAllowed = true; // speaker on and the input has tracks (first render() corrects it)
    boolean transportAwake = true; // false while auto-hidden
    boolean swallowGesture;
    LinearLayout playBox, clockBox, transportRow, volRow, offRow;
    VolumeBar volBar;
    boolean clockShown = false;  // first render() switches to the right screen
    Updater.Info pendingUpdate;
    long lastUpdateCheck;
    boolean updateBusy;

    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService net = Executors.newSingleThreadExecutor();
    final AtomicBoolean polling = new AtomicBoolean(false);
    final AtomicInteger pendingVolume = new AtomicInteger(-1);
    SharedPreferences prefs;
    boolean resumed;

    // ------------------------------------------------------------------
    // lifecycle
    // ------------------------------------------------------------------
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Diag.init(getApplicationContext());
        final String crash = Diag.lastCrash();
        Diag.log("APP", "started v" + versionName() + ", speaker IP " + (ip().length() > 0 ? ip() : "not set"));
        Fonts.apply(this, prefs.getString(PREF_FONT, "default"));
        Fonts.scale = prefs.getFloat(PREF_TEXT_SCALE, 1f);
        events = new Events(new Events.Listener() {
            public void onEvent(String json) {
                if (lastEventAt == 0) Diag.log("EVENTS", "push updates from the speaker are working");
                lastEventAt = System.currentTimeMillis();
                ui.post(new Runnable() { public void run() { poll(); } }); // poll() ignores overlapping calls
            }
        });
        events.start();
        new Thread(new Runnable() { public void run() { Updater.init(getApplicationContext()); } }).start();
        Spotify.init(getApplicationContext());
        // Android 4.x reuses dead pooled HTTP connections, which makes random requests fail
        System.setProperty("http.keepAlive", "false");
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "yamaremo");
            wifiLock.setReferenceCounted(false);
        } catch (Exception ignored) { }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        applyScreenOn();
        // album art sits behind the whole UI
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setBackgroundColor(C_BG);
        artView = new android.widget.ImageView(this);
        artView.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        artView.setVisibility(View.GONE);
        frame.addView(artView, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(buildUi(), new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // extra dim: a black layer over everything, for darker than the backlight can go
        dimOverlay = new View(this);
        dimOverlay.setBackgroundColor(0xFF000000);
        dimOverlay.setAlpha(0f);
        frame.addView(dimOverlay, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        edgeBar = new EdgeDimBar(this);
        edgeBar.setVisibility(View.GONE);
        frame.addView(edgeBar, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        contentRoot = frame;
        setContentView(contentRoot);
        autoDim = new AutoDim(this, new AutoDim.Listener() {
            public void onReading(String source, float value) { onLight(source, value); }
        });
        render();
        // the app crashed last time: show why (once), so it can be reported
        if (crash != null && !crash.equals(prefs.getString("crash_shown", ""))) {
            prefs.edit().putString("crash_shown", crash).commit();
            ui.postDelayed(new Runnable() { public void run() {
                showErrorPage("The app stopped last time (now version " + versionName() + ")", crash.replace(" | ", "\n"));
            } }, 800);
        }
        if (TextUtils.isEmpty(ip())) ui.postDelayed(new Runnable() {
            public void run() { showSettings(false); }
        }, 400);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        startAutoDim();
        try { if (wifiLock != null) wifiLock.acquire(); } catch (Exception ignored) { }
        hideSystemBars();
        ui.removeCallbacks(pollLoop);
        ui.post(pollLoop);
        if (clockShown) { ui.removeCallbacks(clockTick); clockTick.run(); }
        if (System.currentTimeMillis() - lastUpdateCheck > UPDATE_EVERY_MS) checkForUpdates(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        flushAutosave();
        resumed = false;
        if (autoDim != null) autoDim.stop();
        if (dimTest) { dimTest = false; ui.removeCallbacks(testTick); if (testBtn != null) testBtn.setText("Test"); }
        try { if (wifiLock != null) wifiLock.release(); } catch (Exception ignored) { }
        ui.removeCallbacks(pollLoop);
        ui.removeCallbacks(clockTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        net.shutdownNow();
        if (events != null) events.shutdown();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    // ------------------------------------------------------------------
    // Auto-hide of the playback controls row
    // ------------------------------------------------------------------
    /** Seconds until the action row hides; 0 = never (checkbox off or 0 entered). */
    int hideSecs() { return prefs.getBoolean(PREF_HIDE_ON, true) ? prefs.getInt(PREF_HIDE_SECS, 10) : 0; }

    int transportRowHeight; // remembered while the row is GONE

    /**
     * Fade the row out while sliding the now-playing text down by half the row's
     * height, then remove the row (GONE) so the text sits in the new middle.
     */
    final Runnable hideTransport = new Runnable() {
        public void run() { if (hideSecs() > 0) hideTransportNow(); }
    };

    /** Fades the row out now (timer or a tap on the now-playing area). */
    void hideTransportNow() {
        if (!transportAllowed || !transportAwake) return;
        ui.removeCallbacks(hideTransport);
        {
            transportAwake = false;
            transportRowHeight = transportRow.getHeight();
            final float shift = transportRowHeight / 2f;
            playBox.animate().translationY(shift).setDuration(400).setListener(null);
            transportRow.animate().alpha(0f).setDuration(400).setListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    if (transportAwake) return;
                    transportRow.setVisibility(View.GONE);
                    playBox.animate().cancel();
                    playBox.setTranslationY(0); // the re-layout now centres it at the same spot
                }
            });
        }
    }

    /** Shows the row (if allowed) and restarts the hide timer. */
    void wakeTransport() {
        ui.removeCallbacks(hideTransport);
        if (!transportAwake) {
            transportAwake = true;
            transportRow.animate().cancel();
            playBox.animate().cancel();
            if (transportAllowed) {
                boolean wasGone = transportRow.getVisibility() == View.GONE;
                transportRow.setVisibility(View.VISIBLE);
                // the centre shrinks back: start the text where it is now and slide it up
                if (wasGone) playBox.setTranslationY(transportRowHeight / 2f);
                playBox.animate().translationY(0).setDuration(250).setListener(null);
                transportRow.animate().alpha(1f).setDuration(250).setListener(null);
            } else {
                playBox.setTranslationY(0);
            }
        }
        if (transportAllowed && hideSecs() > 0) ui.postDelayed(hideTransport, hideSecs() * 1000L);
    }

    void setTransportAllowed(boolean allowed) {
        if (allowed == transportAllowed) return;
        transportAllowed = allowed;
        transportRow.animate().cancel();
        playBox.animate().cancel();
        playBox.setTranslationY(0);
        if (!allowed) {
            ui.removeCallbacks(hideTransport);
            transportRow.setVisibility(View.GONE);
        } else {
            transportAwake = true;
            transportRow.setAlpha(1f);
            transportRow.setVisibility(View.VISIBLE);
            wakeTransport();
        }
    }

    // swipes anywhere on the playing screen: drag up/down = volume, swipe right/left = next/previous
    float gx0, gy0, gStepY;
    int gMode;          // 0 undecided, 1 volume drag, 2 horizontal swipe, 3 extra dim (screen edge), -1 not a swipe
    boolean gNormal, gEdge; // volume/next/previous allowed; touch started on the left or right tenth
    int edgeDimStart;
    EdgeDimBar edgeBar;
    final Runnable hideEdgeBar = new Runnable() { public void run() {
        edgeBar.animate().alpha(0f).setDuration(400).setListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator an) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator an) { if (!cancelled) edgeBar.setVisibility(View.GONE); }
        });
    } };

    /** Drag along the left or right edge: down = darker (more extra dim), up = less. */
    void edgeDim(float dy, boolean done) {
        float h = Math.max(1, contentRoot.getHeight());
        int v = Math.round(edgeDimStart + dy / (h * 0.5f) * MAX_EXTRA_DIM);
        v = Math.max(0, Math.min(MAX_EXTRA_DIM, v));
        if (v != prefs.getInt(PREF_EXTRA_DIM, 0) || done) prefs.edit().putInt(PREF_EXTRA_DIM, v).commit();
        // show it at full strength while dragging, then back to what the room light gives
        previewing = true;
        dimOverlay.setAlpha(v / 100f);
        ui.removeCallbacks(endPreview);
        ui.removeCallbacks(hideEdgeBar);
        edgeBar.animate().cancel();
        edgeBar.right = gx0 > contentRoot.getWidth() / 2f;
        edgeBar.value = v / (float) MAX_EXTRA_DIM;
        edgeBar.label = v == 0 ? "Off" : v + " %";
        edgeBar.setAlpha(1f);
        edgeBar.setVisibility(View.VISIBLE);
        edgeBar.bringToFront();
        edgeBar.invalidate();
        if (done) {
            Diag.log("BRIGHTNESS", "extra dim set to " + v + " % by the edge gesture");
            ui.postDelayed(endPreview, 1500);
            ui.postDelayed(hideEdgeBar, 1500);
        }
    }

    /** Returns true while a swipe owns the gesture (the views below got ACTION_CANCEL). */
    boolean swipeGesture(android.view.MotionEvent e) {
        int a = e.getActionMasked();
        if (a == android.view.MotionEvent.ACTION_DOWN) {
            gx0 = e.getRawX(); gy0 = e.getRawY(); gStepY = gy0;
            lastActivityAt = System.currentTimeMillis(); // a touch counts as activity for the sleep timer
            boolean gestures = prefs.getBoolean(PREF_GESTURES, true);
            boolean enabled = gestures && connected && powerOn && !clockShown;
            // dragging on the volume dots sets the volume directly, so leave that alone
            gNormal = enabled && !(volRow.getVisibility() == View.VISIBLE && inView(volBar, e));
            // the outer tenth on each side: extra dim (works on every screen, also the clock)
            float w = contentRoot.getWidth();
            gEdge = gestures && w > 0 && (gx0 < w * 0.1f || gx0 > w * 0.9f);
            gMode = gNormal || gEdge ? 0 : -1;
            return false;
        }
        if (gMode < 0) return false;
        float dx = e.getRawX() - gx0, dy = e.getRawY() - gy0, slop = dp(16);
        if (a == android.view.MotionEvent.ACTION_MOVE) {
            if (gMode == 0) {
                if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) gMode = gEdge ? 3 : (gNormal ? 1 : -1);
                else if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) gMode = gNormal ? 2 : -1;
                if (gMode <= 0) return false;
                if (gMode == 3) { edgeDimStart = prefs.getInt(PREF_EXTRA_DIM, 0); gy0 = e.getRawY(); dy = 0; }
                gStepY = e.getRawY();
                swallowGesture = false;
                android.view.MotionEvent c = android.view.MotionEvent.obtain(e);
                c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(c); // buttons under the finger are released, not pressed
                c.recycle();
            }
            if (gMode == 2) {
                // slider: the now-playing text follows the finger (with resistance if there are no tracks)
                float w = Math.max(1, playBox.getWidth());
                float x = isLineIn(input) ? dx * 0.3f : dx;
                playBox.animate().cancel();
                playBox.setTranslationX(x);
                playBox.setAlpha(1f - Math.min(0.6f, Math.abs(x) / w));
            }
            if (gMode == 3) edgeDim(dy, false);
            if (gMode == 1) {
                // volume goes down faster than up: finger distance per volume step
                float stepUp = dp(16), stepDown = dp(5);
                while (gStepY - e.getRawY() >= stepUp) { flashHint = "(swiping up)"; changeVolume(+1); gStepY -= stepUp; }
                while (e.getRawY() - gStepY >= stepDown) { flashHint = "(swiping down)"; changeVolume(-1); gStepY += stepDown; }
                flashHint = null;
            }
            return true;
        }
        if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
            int m = gMode;
            gMode = -1;
            if (m == 3) edgeDim(dy, true);
            if (m == 2) {
                boolean commit = a == android.view.MotionEvent.ACTION_UP && Math.abs(dx) > dp(60);
                if (commit && !isLineIn(input)) slideTo(dx > 0 ? +1 : -1); // swipe left = next, right = previous
                else {
                    playBox.animate().translationX(0).alpha(1f).setDuration(200).setListener(null);
                    if (commit) { flashHint = dx > 0 ? "(swiping right)" : "(swiping left)"; skip(dx > 0 ? -1 : +1); flashHint = null; }
                }
            }
            return m > 0;
        }
        return gMode > 0;
    }

    /** Slides the current text out in the swipe direction, skips, and slides the new one in. */
    /** move: +1 = finger went right. Swipe left = next, swipe right = previous. */
    void slideTo(final int move) {
        final int dir = -move; // skip direction
        final float w = Math.max(1, playBox.getWidth());
        playBox.animate().translationX(move * w).alpha(0f).setDuration(180)
                .setListener(new android.animation.AnimatorListenerAdapter() {
                    boolean cancelled;
                    @Override public void onAnimationCancel(android.animation.Animator an) { cancelled = true; }
                    @Override public void onAnimationEnd(android.animation.Animator an) {
                        if (cancelled) return;
                        flashHint = move > 0 ? "(swiping right)" : "(swiping left)";
                        skip(dir);
                        flashHint = null;
                        // the new one comes in from the other side
                        playBox.setTranslationX(-move * w);
                        playBox.animate().translationX(0).alpha(1f).setDuration(260).setListener(null);
                    }
                });
    }

    static boolean inView(View v, android.view.MotionEvent e) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        float x = e.getRawX(), y = e.getRawY();
        return x >= loc[0] && x < loc[0] + v.getWidth() && y >= loc[1] && y < loc[1] + v.getHeight();
    }

    /** True if the touch lands where the (hidden) action row normally sits: just above the bottom row. */
    boolean hitsHiddenRow(android.view.MotionEvent e) {
        int[] loc = new int[2];
        bottom.getLocationOnScreen(loc);
        float y = e.getRawY();
        int h = transportRowHeight > 0 ? transportRowHeight : dp(104);
        return y >= loc[1] - h && y < loc[1];
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (settingsOpen()) { // no swipes / pinch in settings
            touchSettings();
            boolean r = super.dispatchTouchEvent(e);
            int sa = e.getActionMasked();
            if (sa == android.view.MotionEvent.ACTION_UP || sa == android.view.MotionEvent.ACTION_CANCEL) autosaveSettings();
            return r;
        }
        int a = e.getActionMasked();
        // two fingers: pinch scales the text; the views stop getting this gesture
        scaleDetector().onTouchEvent(e);
        if (a == android.view.MotionEvent.ACTION_POINTER_DOWN && !pinching) {
            pinching = true;
            android.view.MotionEvent c = android.view.MotionEvent.obtain(e);
            c.setAction(android.view.MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(c);
            c.recycle();
        }
        if (pinching) {
            if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) pinching = false;
            return true;
        }
        if (swipeGesture(e)) return true;
        if (a == android.view.MotionEvent.ACTION_DOWN) {
            // a tap where the hidden row is only reveals it, it doesn't press a button
            boolean hiddenHit = transportAllowed && !transportAwake && hitsHiddenRow(e);
            // taps on the now-playing area toggle the row (handled by its click listener)
            boolean onNowPlaying = transportAllowed && !hiddenHit && inView((View) playBox.getParent(), e);
            if (!onNowPlaying) wakeTransport();
            if (hiddenHit) { swallowGesture = true; return true; }
        }
        if (swallowGesture) {
            if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) swallowGesture = false;
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    /** Kiosk: Back does nothing. */
    @Override
    public void onBackPressed() {
        if (spotifyScreen != null) { closeSpotify(); return; }
        if (settingsOpen() && settingsSave != null) settingsSave.run();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // hardware volume keys control the speaker, not the tablet
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) { changeVolume(+1); return true; }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) { changeVolume(-1); return true; }
        return super.onKeyDown(keyCode, event);
    }

    final Runnable pollLoop = new Runnable() {
        public void run() {
            poll();
            // the kiosk app stays in front for days, so the update check runs from here too
            if (System.currentTimeMillis() - lastUpdateCheck > UPDATE_EVERY_MS) checkForUpdates(false);
            checkWake();
            checkAutoOff();
            checkSleep();
            // with push events working, a slow poll is enough (it also keeps the events subscription alive)
            boolean pushing = System.currentTimeMillis() - lastEventAt < 5 * 60 * 1000;
            if (resumed) ui.postDelayed(this, pushing ? 10000 : POLL_MS);
        }
    };

    void hideSystemBars() {
        View d = getWindow().getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LOW_PROFILE | View.SYSTEM_UI_FLAG_FULLSCREEN;
        if (Build.VERSION.SDK_INT >= 19) {
            // immersive sticky: bars stay hidden until swiped in
            flags |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | 0x00001000
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        }
        else if (prefs.getBoolean(PREF_HIDE_NAV, false)) {
            // Android 4.1-4.3: hidden until the next touch, and that first touch only brings the
            // buttons back. Layout flags keep the screen from jumping when they come and go.
            flags |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        }
        // Otherwise on 4.2 the navigation bar is only dimmed (low profile).
        d.setSystemUiVisibility(flags);
        if (!navListenerSet) {
            navListenerSet = true;
            d.setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
                public void onSystemUiVisibilityChange(int vis) {
                    // buttons came back after a tap: hide them again after 3 s
                    ui.removeCallbacks(rehideBars);
                    if (Build.VERSION.SDK_INT < 19 && prefs.getBoolean(PREF_HIDE_NAV, false)
                            && (vis & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0)
                        ui.postDelayed(rehideBars, 3000);
                }
            });
        }
    }

    boolean navListenerSet;
    final Runnable rehideBars = new Runnable() { public void run() { if (resumed) hideSystemBars(); } };

    void applyScreenOn() {
        if (prefs.getBoolean(PREF_SCREEN_ON, true))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    String ip() { return prefs.getString(PREF_IP, "").trim(); }

    int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    // ------------------------------------------------------------------
    // UI
    // ------------------------------------------------------------------
    View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0); // the frame behind it is black (and may show album art)

        // --- source tabs + OFF
        LinearLayout tabs = row();
        tabsRow = tabs;
        loadTabs();
        srcBtns = new Btn[SRC_ID.length];
        for (int i = 0; i < SRC_ID.length; i++) {
            final int idx = i;
            Btn t = new Btn(this);
            t.label = SRC_LABEL[i];
            t.fullLabel = SRC_LABEL[i];
            t.shortLabel = tabShortLabel(SRC_ID[i]);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { selectInput(idx); }
            });
            srcBtns[i] = t;
            tabs.addView(t, weight());
        }
        // shows the current source when it isn't one of the tabs (Spotify, Server, USB...)
        otherTab = new Btn(this);
        otherTab.fg = C_TEXT;
        otherTab.setVisibility(View.GONE);
        tabs.addView(otherTab, weight());
        offBtn = new Btn(this);
        offBtn.label = "OFF";
        offBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (powerOn) togglePower(); }
        });
        tabs.addView(offBtn, weight());
        root.addView(tabs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76)));

        // --- centre: now playing or clock
        android.widget.FrameLayout centre = new android.widget.FrameLayout(this);
        playBox = new LinearLayout(this);
        playBox.setOrientation(LinearLayout.VERTICAL);
        playBox.setGravity(Gravity.CENTER);
        playBox.setPadding(dp(40), 0, dp(40), 0);
        trackText = text("", 68, C_TEXT, true);
        artistText = text("", 48, C_GRAY, true);
        trackText.setGravity(Gravity.CENTER);
        artistText.setGravity(Gravity.CENTER);
        playBox.addView(trackText, matchWrap());
        playBox.addView(artistText, matchWrap());
        // radio only: station name, small, under the artist
        stationText = text("", 20, C_DIM, true);
        stationText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = matchWrap();
        slp.topMargin = dp(10);
        playBox.addView(stationText, slp);
        playBox.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                poll();
                // tap toggles the action row
                if (transportAwake) hideTransportNow(); else wakeTransport();
            }
        });
        // taps on the song area: single = toggle action row, double = reset text size
        // (swipes anywhere on the screen are handled in dispatchTouchEvent)
        playBox.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) {
                int a = e.getActionMasked();
                if (a == android.view.MotionEvent.ACTION_DOWN) return true;
                if (a == android.view.MotionEvent.ACTION_UP) { tapOnNowPlaying(v, e); return true; }
                return a == android.view.MotionEvent.ACTION_CANCEL;
            }
        });
        centre.addView(playBox, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        clockBox = new LinearLayout(this);
        clockBox.setOrientation(LinearLayout.VERTICAL);
        clockBox.setGravity(Gravity.CENTER);
        clockText = text("", 300, C_TEXT, true);
        clockText.setEllipsize(null); // a clock bigger than the screen is cut at the edges, not "14:…"
        clockText.setIncludeFontPadding(false);
        clockText.setGravity(Gravity.CENTER);
        dateText = text("", 46, C_TEXT, true);
        dateText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dlp = matchWrap();
        dlp.topMargin = dp(14);
        clockBox.addView(clockText, matchWrap());
        clockBox.addView(dateText, dlp);
        // double-tap the clock: settings (PIN-protected if a PIN is set)
        final android.view.GestureDetector gd = new android.view.GestureDetector(this,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(android.view.MotionEvent e) { return true; }
                    @Override public boolean onDoubleTap(android.view.MotionEvent e) {
                        if (clockShown) showSettings(true);   // speaker off: settings
                        else togglePlayingClock();            // playing: back to the song view
                        return true;
                    }
                    @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e) {
                        if (clockShown) toggleChrome();
                        else { poll(); if (transportAwake) hideTransportNow(); else wakeTransport(); }
                        return true;
                    }
                });
        clockBox.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) { return gd.onTouchEvent(e); }
        });
        centre.addView(clockBox, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // fit the big texts to whatever space the centre gets
        centre.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) ui.post(new Runnable() { public void run() { fitTexts(); } });
            }
        });
        root.addView(centre, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // --- transport: icon + caption
        transportRow = row();
        prevBtn = iconBtn(Btn.ICON_PREV, "Prev", null);
        prevBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { skip(-1); }
        });
        shuffleBtn = iconBtn(Btn.ICON_SHUFFLE, "Shuffle", null);
        playBtn = iconBtn(Btn.ICON_PAUSE, "Pause", null);
        repeatBtn = iconBtn(Btn.ICON_REPEAT, "Repeat", null);
        nextBtn = iconBtn(Btn.ICON_NEXT, "Next", null);
        nextBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { skip(+1); }
        });
        shuffleBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shuffle = !shuffle;
                flash(shuffle ? "Shuffle on" : "Shuffle off", C_TEXT, 1500);
                send("netusb/toggleShuffle", true);
            }
        });
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                repeatMode = "off".equals(repeatMode) ? "all" : ("all".equals(repeatMode) ? "one" : "off");
                flash("off".equals(repeatMode) ? "Repeat off" : ("one".equals(repeatMode) ? "Repeat one" : "Repeat all"), C_TEXT, 1500);
                send("netusb/toggleRepeat", true);
            }
        });
        playBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // follower: explicit play/pause for what the speaker reported, not a blind toggle
                String cmd = follower() ? (playing ? "pause" : "play") : "play_pause";
                playing = !playing; render();
                send("netusb/setPlayback?playback=" + cmd, true);
            }
        });
        settingsBtn = iconBtn(Btn.ICON_SETTINGS, "Settings", null);
        settingsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(true); }
        });
        muteBtn = iconBtn(Btn.ICON_SPEAKER, "Mute", null);
        muteBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mute = !mute;
                if (mute) { flashUntil = 0; render(); } else flash("Unmuted", C_TEXT, 1200);
                send("main/setMute?enable=" + (mute ? "true" : "false"), true);
            }
        });
        for (Btn b : actionButtons()) transportRow.addView(b, weight());
        root.addView(transportRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(104)));
        View.OnLayoutChangeListener relabel = new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol) { ui.removeCallbacks(equalizeLater); ui.post(equalizeLater); }
            }
        };
        tabs.addOnLayoutChangeListener(relabel);
        transportRow.addOnLayoutChangeListener(relabel);

        // --- bottom: volume when on; Settings / update / IP when off
        bottom = new android.widget.FrameLayout(this);
        volRow = row();
        volDn = new Btn(this);
        volDn.label = "−"; volDn.textSize = 34; volDn.bold = false;
        volDn.repeat = new Runnable() { public void run() { changeVolume(-1); } };
        volUp = new Btn(this);
        volUp.label = "+"; volUp.textSize = 34; volUp.bold = false;
        volUp.repeat = new Runnable() { public void run() { changeVolume(+1); } };
        volBar = new VolumeBar(this);
        volBar.listener = new VolumeBar.Listener() {
            public void onPick(int fraction1000) { changeVolume(Math.round(fraction1000 * maxVolume / 1000f) - volume); }
        };
        volRow.addView(volDn, new LinearLayout.LayoutParams(dp(128), ViewGroup.LayoutParams.MATCH_PARENT));
        volRow.addView(volBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        volRow.addView(volUp, new LinearLayout.LayoutParams(dp(128), ViewGroup.LayoutParams.MATCH_PARENT));
        bottom.addView(volRow);

        // clock-screen footer: "Settings · v1.29 · IP …" centred, one text style, each part tappable
        offRow = row();
        // sits on the bottom edge of the app area (the very bottom of the screen when the
        // navigation buttons are hidden)
        offRow.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        offRow.setPadding(0, 0, 0, dp(6));
        settingsText = footerText();
        settingsText.setText("Settings");
        settingsText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(true); }
        });
        updateText = footerText();
        updateText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // "Update x.y" when one is waiting, otherwise the installed version (tap = check)
                if (pendingUpdate != null) downloadAndInstall(pendingUpdate); else checkForUpdates(true);
            }
        });
        ipText = footerText();
        ipText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(false); }
        });
        offRow.addView(settingsText, wrapFull());
        offRow.addView(footerDot(), wrapFull());
        offRow.addView(updateText, wrapFull());
        offRow.addView(footerDot(), wrapFull());
        offRow.addView(ipText, wrapFull());
        bottom.addView(offRow);
        root.addView(bottom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, bottomHeight()));

        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (b - t != ob - ot || r - l != or - ol) ui.post(new Runnable() { public void run() { placeVolumeDots(); } });
            }
        });
        return root;
    }

    /** Bottom row height: compact (no padding under the volume bar) is the default. */
    int bottomHeight() {
        return prefs.getBoolean(PREF_COMPACT_VOLUME, true) ? dp(48) : dp(88);
    }

    void applyLayoutPrefs() {
        ViewGroup.LayoutParams lp = bottom.getLayoutParams();
        lp.height = bottomHeight();
        bottom.setLayoutParams(lp);
        ui.post(new Runnable() { public void run() { placeVolumeDots(); } });
    }

    /**
     * Puts the volume dots so the empty space above them (from the action-row captions) equals
     * the space below them down to the physical screen edge, including the navigation bar that
     * Android 4.x can only dim, not hide.
     */
    void placeVolumeDots() {
        View root = (View) bottom.getParent();
        if (root == null || bottom.getHeight() == 0) return;
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        android.util.DisplayMetrics real = new android.util.DisplayMetrics();
        if (Build.VERSION.SDK_INT >= 17) getWindowManager().getDefaultDisplay().getRealMetrics(real);
        else getWindowManager().getDefaultDisplay().getMetrics(real);
        float navBar = Math.max(0, real.heightPixels - (loc[1] + root.getHeight()));
        float h = bottom.getHeight();
        float captionGap = dp(23);   // action-row caption baseline to the row's bottom edge
        float d = (captionGap + h - navBar) / 2f;          // dots' distance from the app's bottom edge
        d = Math.max(dp(8), Math.min(h - dp(8), d));
        float shift = h / 2f - d;
        volBar.offsetY = shift; volBar.invalidate();
        volDn.offsetY = shift; volDn.invalidate();
        volUp.offsetY = shift; volUp.invalidate();
    }

    TextView footerText() {
        TextView t = text("", 20, C_DIM, true);
        t.setGravity(Gravity.BOTTOM);
        t.setPadding(dp(10), 0, dp(10), 0); // generous touch area
        return t;
    }

    TextView footerDot() {
        TextView t = text("\u00b7", 20, C_DIM, true);
        t.setGravity(Gravity.BOTTOM);
        return t;
    }

    LinearLayout.LayoutParams wrapFull() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    long lastTapAt;
    float lastTapX, lastTapY;
    Runnable pendingTap;

    /** Single tap toggles the action row (after the double-tap window); double tap resets text size. */
    void tapOnNowPlaying(final View v, android.view.MotionEvent e) {
        long now = android.os.SystemClock.uptimeMillis();
        int timeout = android.view.ViewConfiguration.getDoubleTapTimeout();
        if (pendingTap != null && now - lastTapAt < timeout
                && Math.abs(e.getX() - lastTapX) < dp(40) && Math.abs(e.getY() - lastTapY) < dp(40)) {
            ui.removeCallbacks(pendingTap);
            pendingTap = null;
            togglePlayingClock();
            return;
        }
        lastTapAt = now; lastTapX = e.getX(); lastTapY = e.getY();
        pendingTap = new Runnable() { public void run() { pendingTap = null; v.performClick(); } };
        ui.postDelayed(pendingTap, timeout);
    }

    /** Next (+1) / previous (-1): radio stations on Radio, tracks elsewhere. */
    void skip(int dir) {
        if (!connected || !powerOn) return;
        if (isLineIn(input)) { flash("No tracks on " + sourceLabel(input), C_DIM, 1500); return; }
        if ("net_radio".equals(input)) {
            if (flashHint != null) flash(dir > 0 ? "Next station" : "Previous station", C_TEXT, 900);
            stepStation(dir);
            return;
        }
        flash(dir > 0 ? "Next" : "Previous", C_TEXT, 800);
        send("netusb/setPlayback?playback=" + (dir > 0 ? "next" : "previous"), true);
    }

    Btn[] actionButtons() {
        return new Btn[] { prevBtn, shuffleBtn, settingsBtn, playBtn, muteBtn, repeatBtn, nextBtn };
    }

    /** Same text size for all tabs, and for all action captions: the smallest size any of them needs. */
    void equalizeLabels() {
        if (srcBtns == null) return;
        java.util.List<Btn> tabs = new java.util.ArrayList<Btn>(java.util.Arrays.asList(srcBtns));
        if (otherTab.getVisibility() == View.VISIBLE) tabs.add(otherTab);
        tabs.add(offBtn);
        // a tab whose name doesn't fit at the normal size uses its short name ("BT", "Opt")
        for (Btn b : tabs) {
            if (b.fullLabel == null || b.getWidth() <= 0) continue;
            String before = b.label;
            b.label = b.fullLabel;
            if (b.shortLabel != null && b.fittingTextPx(false) < b.normalTextPx() - 0.5f) b.label = b.shortLabel;
            if (!b.label.equals(before)) b.invalidate();
        }
        float min = Float.MAX_VALUE;
        for (Btn b : tabs) if (b.getWidth() > 0) min = Math.min(min, b.fittingTextPx(false));
        if (min < Float.MAX_VALUE) for (Btn b : tabs) if (b.fixedTextPx != min) { b.fixedTextPx = min; b.invalidate(); }
        min = Float.MAX_VALUE;
        for (Btn b : actionButtons())
            if (b.getVisibility() == View.VISIBLE && b.getWidth() > 0) min = Math.min(min, b.fittingTextPx(true));
        if (min < Float.MAX_VALUE) for (Btn b : actionButtons()) if (b.fixedCaptionPx != min) { b.fixedCaptionPx = min; b.invalidate(); }
    }

    final Runnable equalizeLater = new Runnable() { public void run() { equalizeLabels(); } };

    Btn iconBtn(int icon, String caption, final String cmd) {
        Btn b = new Btn(this);
        b.icon = icon;
        b.label = caption;
        if (cmd != null) b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { send(cmd, true); }
        });
        return b;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
    }

    LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // every text with its base size, so a new text scale can be applied live
    final java.util.List<TextView> scaledTexts = new java.util.ArrayList<TextView>();
    final java.util.List<Float> baseSizes = new java.util.ArrayList<Float>();

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * Fonts.scale);
        scaledTexts.add(t);
        baseSizes.add(sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTypeface(bold ? Fonts.bold : Fonts.regular);
        return t;
    }


    String sourceLabel(String id) {
        for (int i = 0; i < SRC_ID.length; i++) if (SRC_ID[i].equals(id)) return SRC_LABEL[i];
        for (String[] o : OTHER_SOURCES) if (o[0].equals(id)) return o[1];
        if (id == null || id.length() == 0) return "";
        // unknown id: "some_input" -> "Some input"
        String t = id.replace('_', ' ');
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }


    /** Once Spotify is connected, the Spotify tab appears by itself (once: it can be removed in Settings → Tabs). */
    boolean addSpotifyTab() {
        if (prefs.getString(Spotify.P_REFRESH, "").length() == 0 || prefs.getBoolean("sp_tab_added", false)) return false;
        String tabs = prefs.getString(PREF_TABS, DEFAULT_TABS);
        java.util.List<String> ids = new java.util.ArrayList<String>(java.util.Arrays.asList(tabs.split(",")));
        boolean added = false;
        if (!ids.contains("spotify")) {
            if (ids.size() >= MAX_TABS) ids.remove(ids.size() - 1); // full: Spotify takes the last place
            ids.add("spotify");
            added = true;
        }
        prefs.edit().putString(PREF_TABS, TextUtils.join(",", ids)).putBoolean("sp_tab_added", true).commit();
        return added;
    }

    void loadTabs() {
        addSpotifyTab();
        String[] ids = prefs.getString(PREF_TABS, DEFAULT_TABS).split(",");
        java.util.List<String> keep = new java.util.ArrayList<String>();
        for (String id : ids) if (id.trim().length() > 0 && keep.size() < MAX_TABS) keep.add(id.trim());
        if (keep.isEmpty()) keep.add("net_radio");
        SRC_ID = keep.toArray(new String[0]);
        SRC_LABEL = new String[SRC_ID.length];
        for (int i = 0; i < SRC_ID.length; i++) SRC_LABEL[i] = tabLabel(SRC_ID[i]);
    }

    /** Settings: pick and order the tabs from the inputs the speaker reports. */
    void chooseTabs(final android.widget.Button summary, final LinearLayout panel) {
        fillPanel(panel, note("Asking the speaker for its inputs\u2026", C_GRAY));
        final String ipNow = ip();
        net.execute(new Runnable() { public void run() {
            final java.util.List<String> all = new java.util.ArrayList<String>();
            try {
                JSONObject f = new JSONObject(requestRetry("system/getFeatures"));
                org.json.JSONArray list = f.getJSONObject("system").getJSONArray("input_list");
                for (int i = 0; i < list.length(); i++) all.add(list.getJSONObject(i).getString("id"));
            } catch (Exception ignored) { /* speaker not reachable: offer the known inputs */ }
            ui.post(new Runnable() { public void run() { tabsPanel(all, summary, panel); } });
        } });
    }

    void tabsPanel(java.util.List<String> fromSpeaker, final android.widget.Button summary, final LinearLayout list) {
        // current tabs first (in their order, ticked), then the other inputs
        final java.util.List<String> order = new java.util.ArrayList<String>();
        final java.util.Set<String> on = new java.util.HashSet<String>();
        for (String id : SRC_ID) { order.add(id); on.add(id); }
        java.util.List<String> extra = new java.util.ArrayList<String>(fromSpeaker);
        if (extra.isEmpty()) for (String id : new String[] { "airplay", "aux", "optical", "bluetooth", "usb", "net_radio", "spotify", "server" }) extra.add(id);
        for (String id : extra) if (!order.contains(id)) order.add(id);

        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = new Runnable() { public void run() {
            list.removeAllViews();
            // the choice applies live to the summary and is saved right away; the tabs change when settings close
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (String id : order) if (on.contains(id) && n < MAX_TABS) { sb.append(n++ > 0 ? "," : "").append(id); }
            if (n > 0) {
                pendingTabs = sb.toString();
                summary.setText("Tabs: " + tabsSummary(pendingTabs));
            }
            TextView hint = note("Tick up to " + MAX_TABS + " tabs; \u25b2 \u25bc change the order. "
                    + (on.isEmpty() ? "Tick at least one!" : on.size() > MAX_TABS ? "Too many ticked: only the first "
                    + MAX_TABS + " are used." : on.size() + " ticked."), on.isEmpty() || on.size() > MAX_TABS ? C_AMBER : C_GRAY);
            list.addView(hint);
            for (int i = 0; i < order.size(); i++) {
                final int idx = i;
                final String id = order.get(i);
                LinearLayout r = new LinearLayout(MainActivity.this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                CheckBox cb = new CheckBox(MainActivity.this);
                cb.setText(tabLabel(id) + "   (" + id + ")");
                cb.setChecked(on.contains(id));
                cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(android.widget.CompoundButton b, boolean c) {
                        if (c) on.add(id); else on.remove(id);
                        rebuild[0].run();
                    }
                });
                r.addView(cb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                android.widget.Button up = new android.widget.Button(MainActivity.this);
                up.setText("\u25b2");
                up.setEnabled(i > 0);
                up.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    java.util.Collections.swap(order, idx, idx - 1); rebuild[0].run(); } });
                android.widget.Button dn = new android.widget.Button(MainActivity.this);
                dn.setText("\u25bc");
                dn.setEnabled(i < order.size() - 1);
                dn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    java.util.Collections.swap(order, idx, idx + 1); rebuild[0].run(); } });
                r.addView(up);
                r.addView(dn);
                list.addView(r);
            }
            styleSettings(list);
            list.setVisibility(View.VISIBLE);
        } };
        rebuild[0].run();
    }

    String pendingTabs; // chosen in the open settings dialog, saved with Save


    boolean isTabSource(String id) {
        for (String t : SRC_ID) if (t.equals(id)) return true;
        return false;
    }

    final Runnable rerender = new Runnable() { public void run() { render(); } };

    // short message shown in the top (song) row, then the song comes back
    String flashText = "";
    int flashColor;
    long flashUntil;
    final Runnable flashEnd = new Runnable() { public void run() { render(); } };

    String flashHint;   // set while a gesture triggers a message: explains it in the artist row
    String flashSub;    // the hint of the message currently shown

    void flash(String text, int color, long ms) {
        flashSub = flashHint;
        flashText = text;
        flashColor = flashHint != null ? C_ACCENT : color; // gesture messages in the accent colour
        flashUntil = System.currentTimeMillis() + ms;
        ui.removeCallbacks(flashEnd);
        ui.postDelayed(flashEnd, ms + 20);
        render();
    }

    // ------------------------------------------------------------------
    // Radio: Prev/Next step through the speaker's saved radio presets
    // ------------------------------------------------------------------
    java.util.List<String[]> radioPresets;   // {num, name}
    long presetsLoadedAt, stationChangedAt;
    String pendingStation = "", trackAtSwitch = "";
    int presetIndex = -1;

    /** True while a new station is starting and the speaker may still report the old song. */
    boolean stationChanging() {
        return System.currentTimeMillis() - stationChangedAt < SETTLE_MS && track.equals(trackAtSwitch);
    }

    String cleanStation(String st) {
        return prefs.getBoolean(PREF_HIDE_LOCATION, true) ? stripLocation(st) : st;
    }

    volatile String presetDiag = "";


    volatile String presetReadError;
    volatile int freePresetSlot = -1;

    /** Worker thread: saves the station playing now as a speaker favourite. */
    void saveCurrentStation() {
        loadPresets();
        final int slot = freePresetSlot;
        if (slot < 0) {
            ui.post(new Runnable() { public void run() {
                flash("All favourite slots are full \u2013 remove one first", C_AMBER, 4000); } });
            return;
        }
        String resp = request("netusb/storePreset?num=" + slot);
        int code = -1;
        try { code = resp == null ? -1 : new JSONObject(resp).optInt("response_code", 0); } catch (Exception ignored) { }
        final int fc = code;
        ui.post(new Runnable() { public void run() {
            if (fc == 0) { flash("Saved as favourite " + slot, C_TEXT, 2500); showStationPicker(); }
            else flash(fc < 0 ? "Couldn't reach the speaker" : "Speaker refused to save (code " + fc + ")", C_AMBER, 4000);
        } });
    }

    /** Worker thread: removes a favourite (needs a speaker firmware that supports clearPreset). */
    void removeStation(final String[] preset) {
        String resp = request("netusb/clearPreset?num=" + preset[0]);
        int code = -1;
        try { code = resp == null ? -1 : new JSONObject(resp).optInt("response_code", 0); } catch (Exception ignored) { }
        final int fc = code;
        ui.post(new Runnable() { public void run() {
            if (fc == 0) { flash("Removed " + cleanStation(preset[1]), C_TEXT, 2500); showStationPicker(); }
            else flash(fc < 0 ? "Couldn't reach the speaker"
                    : "This speaker can't remove favourites from apps \u2013 remove it in the MusicCast app", C_AMBER, 5000);
        } });
    }

    /** Worker thread: reads the radio favourites fresh from the speaker ({number, name} each). */
    java.util.List<String[]> loadPresets() {
        java.util.List<String[]> list = new java.util.ArrayList<String[]>();
        String r = requestRetry("netusb/getPresetInfo");
        String readError = null;
        try {
            JSONObject j = new JSONObject(r);
            if (j.optInt("response_code", 0) != 0) readError = "code " + j.optInt("response_code");
            org.json.JSONArray arr = j.getJSONArray("preset_info");
            freePresetSlot = -1;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.getJSONObject(i);
                String name = p.optString("text", "");
                if (freePresetSlot < 0 && name.length() == 0) freePresetSlot = i + 1; // first empty favourite
                if ("net_radio".equals(p.optString("input")) && name.length() > 0)
                    list.add(new String[] { String.valueOf(i + 1), name });
            }
            radioPresets = list;
            presetsLoadedAt = System.currentTimeMillis();
        } catch (Exception e) {
            if (readError == null) readError = r == null ? "no answer" : "unexpected answer";
            if (radioPresets != null) list = radioPresets;
        }
        presetReadError = readError;
        StringBuilder names = new StringBuilder();
        for (String[] p : list) names.append(names.length() > 0 ? ", " : "").append(p[0]).append(": ").append(p[1]);
        presetDiag = "Radio favourites on the speaker: " + list.size()
                + (list.isEmpty() ? "" : " (" + names + ")")
                + (readError != null ? " \u2013 last read failed: " + readError : "");
        return list;
    }

    /** Index of the playing station among the favourites, or -1. */
    static int currentPreset(java.util.List<String[]> presets, String currentStation) {
        String b = norm(currentStation);
        for (int i = 0; i < presets.size() && b.length() > 0; i++) {
            String a = norm(presets.get(i)[1]);
            if (a.length() > 0 && (a.equals(b) || a.contains(b) || b.contains(a))) return i;
        }
        return -1;
    }

    void noPresetsMessage() {
        final String re = presetReadError;
        ui.post(new Runnable() { public void run() {
            flash(re != null ? "Couldn't read saved stations (" + re + ")"
                    : "No saved stations \u2013 add favourites in MusicCast", C_AMBER, 4000);
        } });
    }

    /** Worker thread: switches to a favourite and reports a refusal. */
    void recallPreset(final String[] target, final String message) {
        ui.post(new Runnable() { public void run() {
            pendingStation = target[1];
            stationChangedAt = System.currentTimeMillis();
            trackAtSwitch = track;
            if (message != null) flash(message, C_TEXT, 1500); else render();
            ui.removeCallbacks(rerender);
            ui.postDelayed(rerender, SETTLE_MS + 100);
        } });
        String resp = request("netusb/recallPreset?zone=main&num=" + target[0]);
        int code = -1;
        try { code = resp == null ? -1 : new JSONObject(resp).optInt("response_code", 0); } catch (Exception ignored) { }
        final int fc = code;
        ui.post(new Runnable() { public void run() {
            if (fc != 0) {
                stationChangedAt = 0;
                flash(fc < 0 ? "Couldn't reach the speaker"
                        : "Speaker refused " + cleanStation(target[1]) + " (code " + fc + ")", C_AMBER, 4000);
                Diag.log("RADIO", "switch to favourite " + target[0] + " failed (code " + fc + ")");
            }
            render();
            ui.postDelayed(new Runnable() { public void run() { poll(); } }, 1200);
        } });
    }

    void stepStation(final int step) {
        if (TextUtils.isEmpty(ip())) return;
        final String currentStation = !TextUtils.isEmpty(artist) ? artist : album;
        net.execute(new Runnable() {
            public void run() {
                java.util.List<String[]> presets = loadPresets(); // fresh: may have changed in MusicCast
                if (presets.isEmpty()) { noPresetsMessage(); return; }
                int cur = currentPreset(presets, currentStation);
                if (cur < 0) cur = presetIndex >= 0 && presetIndex < presets.size() ? presetIndex : -1;
                int n = presets.size();
                if (n == 1 && cur == 0) {
                    ui.post(new Runnable() { public void run() {
                        flash("Only one saved station \u2013 add more favourites in MusicCast", C_AMBER, 4000);
                    } });
                    return;
                }
                int next = cur < 0 ? (step > 0 ? 0 : n - 1) : ((cur + step) % n + n) % n;
                presetIndex = next;
                recallPreset(presets.get(next), (step > 0 ? "Next station " : "Previous station ") + (next + 1) + "/" + n);
            }
        });
    }

    /** Tap on the active Radio tab: a grid of the saved stations to pick from. */
    // ------------------------------------------------------------------
    // Spotify
    // ------------------------------------------------------------------
    /**
     * Number of the newest Spotify action: a newer tap, or another tab, cancels older ones. Each
     * action runs on its own thread, so one slow Spotify call can't hold up the next tap.
     */
    volatile int spotGen;

    /** Cancels a Spotify action still running (it stops at its next step and says nothing). */
    void cancelSpotify() { spotGen++; }

    void spotifyThread(final Runnable r) {
        Thread t = new Thread(r, "spotify");
        t.setDaemon(true);
        t.start();
    }

    /** Progress text for a running Spotify action, unless it was cancelled meanwhile. */
    void spotifyProgress(final int gen, final String text) {
        ui.post(new Runnable() { public void run() { if (gen == spotGen) flash(text, C_TEXT, 20000); } });
    }

    void showSpotifyPicker() {
        final int gen = ++spotGen;
        flash("Loading Spotify\u2026", C_TEXT, 20000);
        spotifyThread(new Runnable() { public void run() {
            long t0 = System.currentTimeMillis();
            try {
                final java.util.List<String[]> items = Spotify.library();
                Diag.log("SPOTIFY", "library in " + (System.currentTimeMillis() - t0) + " ms, connections so far " + HttpKeepAlive.opened);
                ui.post(new Runnable() { public void run() {
                    if (gen != spotGen) return;
                    flash("", C_TEXT, 1);
                    spotifyGrid(items);
                } });
            } catch (final Exception e) {
                Diag.log("SPOTIFY", "library: " + e);
                ui.post(new Runnable() { public void run() { if (gen == spotGen) flash(spotifyError(e), C_AMBER, 6000); } });
            }
        } });
    }

    static String spotifyError(Exception e) {
        if (e instanceof Spotify.Problem) return e.getMessage();
        return "Spotify not reachable (" + e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "") + ")";
    }

    static final int REQ_SPEECH = 41;
    /** The open Spotify picker's search field and search action, for the voice result. */
    EditText spotifyQuery;
    Runnable spotifySearch;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SPEECH) return;
        java.util.ArrayList<String> said = data != null ? data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS) : null;
        if (res != RESULT_OK || said == null || said.isEmpty()) {
            if (res != RESULT_CANCELED) flash("Didn't catch that \u2013 try again or type it", C_AMBER, 3000);
            return;
        }
        Diag.log("SPOTIFY", "voice: " + said.get(0));
        if (spotifyQuery != null && spotifySearch != null) {
            spotifyQuery.setText(said.get(0));
            spotifySearch.run();
        }
    }

    /** The open Spotify page (full screen, like Settings), or null. */
    View spotifyScreen;

    void closeSpotify() {
        if (spotifyScreen == null) return;
        View v = spotifyScreen;
        spotifyScreen = null;
        spotifyQuery = null;
        spotifySearch = null;
        try {
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Exception ignored) { }
        ((ViewGroup) contentRoot).removeView(v);
        hideSystemBars();
    }

    /** A flat rounded text button in the app's style. */
    TextView pill(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(Fonts.bold);
        t.setTextColor(C_TEXT);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(60));
        t.setPadding(dp(22), 0, dp(22), 0);
        t.setBackgroundDrawable(roundedBg(0xFF262626));
        return t;
    }

    /** Layout for a pill in the Spotify title row. (No copy constructor: that one needs Android 4.4.) */
    LinearLayout.LayoutParams pillParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(60));
        lp.leftMargin = dp(10);
        return lp;
    }

    void spotifyGrid(final java.util.List<String[]> library) {
        closeSpotify();
        final java.util.List<String[]> items = new java.util.ArrayList<String[]>(library);
        final SafeFrame screen = new SafeFrame(this);
        screen.onError = new SafeFrame.OnError() { public void onError(Throwable t) { closeSpotify(); flash("Spotify page failed: " + t, C_AMBER, 6000); } };
        screen.setBackgroundColor(C_BG);
        screen.setClickable(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(28), dp(18), dp(28), 0);

        // title row: "Spotify", search field, Search, Speak, Library; the X sits in the corner
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, dp(72), 0);
        TextView title = new TextView(this);
        title.setText("Spotify");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        title.setTypeface(Fonts.bold);
        title.setTextColor(C_TEXT);
        title.setPadding(0, 0, dp(20), 0);
        row.addView(title);
        final EditText q = new EditText(this);
        q.setHint("Song or artist");
        q.setHintTextColor(C_DIM);
        q.setTextColor(C_TEXT);
        q.setTypeface(Fonts.regular);
        q.setSingleLine(true);
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        q.setBackgroundDrawable(roundedBg(0xFF1A1A1A));
        q.setPadding(dp(18), 0, dp(18), 0);
        q.setMinHeight(dp(60));
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        row.addView(q, new LinearLayout.LayoutParams(0, dp(60), 1));
        final TextView go = pill("Search");
        row.addView(go, pillParams());
        // voice: Android's speech recognition (Google app), only shown when the tablet has it
        final Intent speech = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        speech.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say a song or an artist");
        speech.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        boolean canSpeak = false;
        try { canSpeak = !getPackageManager().queryIntentActivities(speech, 0).isEmpty(); } catch (Exception ignored) { }
        if (canSpeak) {
            TextView mic = pill("Speak");
            mic.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                try { startActivityForResult(speech, REQ_SPEECH); }
                catch (Exception e) { Diag.log("SPOTIFY", "voice: " + e); flash("Voice input didn't start", C_AMBER, 3000); }
            } });
            row.addView(mic, pillParams());
        }
        final TextView lib = pill("Library");
        lib.setVisibility(View.GONE);
        row.addView(lib, pillParams());
        root.addView(row);

        final TextView info = new TextView(this);
        info.setTextColor(C_GRAY);
        info.setTypeface(Fonts.regular);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        info.setPadding(dp(4), dp(10), 0, 0);
        info.setText("Liked Songs and playlists play shuffled.");
        root.addView(info);

        final android.widget.GridView grid = new android.widget.GridView(this);
        grid.setNumColumns(3);
        grid.setVerticalSpacing(dp(10));
        grid.setHorizontalSpacing(dp(10));
        grid.setPadding(0, dp(12), 0, dp(24));
        grid.setClipToPadding(false);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setVerticalScrollBarEnabled(false);
        final android.widget.BaseAdapter adapter = new android.widget.BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int i) { return items.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup parent) {
                TextView t = cv instanceof TextView ? (TextView) cv : new TextView(MainActivity.this);
                String[] it = items.get(i);
                boolean liked = Spotify.LIKED.equals(it[1]), artist = it.length > 2 && "artist".equals(it[2]);
                // first line bold, second line (artist of a song / "Artist") small and gray
                String main = it[0], sub = artist ? "Artist" : "";
                int nl = main.indexOf('\n');
                if (nl >= 0) { sub = main.substring(nl + 1); main = main.substring(0, nl); }
                if (liked) main = "Liked Songs";
                android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(main);
                if (sub.length() > 0) {
                    int from = sb.length();
                    sb.append("\n").append(sub);
                    sb.setSpan(new android.text.style.ForegroundColorSpan(liked ? C_BG : C_GRAY), from, sb.length(), 0);
                    sb.setSpan(new android.text.style.RelativeSizeSpan(0.75f), from, sb.length(), 0);
                }
                t.setText(sb);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22 * Fonts.scale);
                t.setTypeface(Fonts.bold);
                t.setGravity(Gravity.CENTER);
                t.setMinHeight(dp(96));
                t.setPadding(dp(12), dp(8), dp(12), dp(8));
                t.setMaxLines(3);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setTextColor(liked ? C_BG : C_TEXT);
                t.setBackgroundDrawable(roundedBg(liked ? C_ACCENT : artist ? 0xFF222222 : 0xFF161616));
                return t;
            }
        };
        grid.setAdapter(adapter);
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        screen.addView(root, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Btn x = new Btn(this);
        x.label = "\u2715";
        x.textSize = 30;
        x.bold = false;
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeSpotify(); } });
        android.widget.FrameLayout.LayoutParams xl = new android.widget.FrameLayout.LayoutParams(dp(80), dp(80));
        xl.gravity = Gravity.TOP | Gravity.RIGHT;
        screen.addView(x, xl);

        final Runnable doSearch = new Runnable() { public void run() {
            final String text = q.getText().toString().trim();
            if (text.length() == 0) return;
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(q.getWindowToken(), 0);
            hideSystemBars();
            info.setText("Searching\u2026");
            spotifyThread(new Runnable() { public void run() {
                java.util.List<String[]> r = null;
                String err = null;
                try { r = Spotify.search(text); } catch (Exception e) { Diag.log("SPOTIFY", "search: " + e); err = spotifyError(e); }
                final java.util.List<String[]> res = r;
                final String error = err;
                ui.post(new Runnable() { public void run() {
                    if (error != null) { info.setText(error); return; }
                    items.clear();
                    items.addAll(res);
                    adapter.notifyDataSetChanged();
                    grid.setSelection(0);
                    info.setText(res.isEmpty() ? "Nothing found for \u201c" + text + "\u201d"
                            : "\u201c" + text + "\u201d \u2013 a song plays on with the rest of its album.");
                    lib.setVisibility(View.VISIBLE);
                } });
            } });
        } };
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { doSearch.run(); } });
        q.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent e) { doSearch.run(); return true; }
        });
        lib.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            items.clear();
            items.addAll(library);
            adapter.notifyDataSetChanged();
            info.setText("Liked Songs and playlists play shuffled.");
            lib.setVisibility(View.GONE);
            q.setText("");
        } });
        grid.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int i, long id) {
                String[] it = items.get(i);
                closeSpotify();
                startSpotify(Spotify.LIKED.equals(it[1]) ? "Liked Songs" : it[0].replace("\n", " \u2013 "), it[1]);
            }
        });
        spotifyQuery = q;
        spotifySearch = doSearch;
        spotifyScreen = screen;
        ((ViewGroup) contentRoot).addView(screen, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (dimOverlay != null) dimOverlay.bringToFront();
        screen.setFocusableInTouchMode(true);
        screen.requestFocus(); // keeps the keyboard closed until the field is tapped
    }

    /** Turns the speaker on, switches it to Spotify, waits until Spotify sees it, then plays. */
    void startSpotify(final String name, final String uri) {
        final String label = name.replace("\u2665", "").trim();
        final int gen = ++spotGen;
        if (!powerOn) { powerOn = true; powerTarget = true; powerChangedAt = System.currentTimeMillis(); }
        if (!"spotify".equals(input)) { inputChangedAt = System.currentTimeMillis(); track = ""; artist = ""; album = ""; playback = ""; }
        input = "spotify";
        render();
        flash("Starting " + label + "\u2026", C_TEXT, 20000);
        spotifyThread(new Runnable() { public void run() {
            long t0 = System.currentTimeMillis();
            String msg;
            int color = C_AMBER;
            try {
                request("main/setPower?power=on");
                request("main/setInput?input=spotify");
                String speaker = "";
                try {
                    JSONObject ns = new JSONObject(requestRetry("system/getNetworkStatus"));
                    speaker = ns.optString("network_name", "");
                } catch (Exception ignored) { }
                String[] dev = null;
                java.util.List<String[]> devs = null;
                for (int k = 0; k < 8 && dev == null; k++) {
                    if (gen != spotGen) return; // cancelled: another tab or a newer Spotify tap
                    if (k > 0) {
                        spotifyProgress(gen, "Waiting for the speaker to appear in Spotify\u2026 (" + (k + 1) + "/8)");
                        Thread.sleep(1500); // a speaker that just woke up needs a moment to log in to Spotify
                    }
                    devs = Spotify.devices();
                    dev = Spotify.findSpeaker(devs, speaker);
                }
                if (gen != spotGen) return;
                if (dev == null) {
                    StringBuilder seen = new StringBuilder();
                    for (String[] d : devs) seen.append(seen.length() > 0 ? ", " : "").append(d[1]);
                    Diag.log("SPOTIFY", "speaker \"" + speaker + "\" not among devices: " + seen);
                    msg = "Spotify doesn't see \"" + (Spotify.chosenDevice().length() > 0 ? Spotify.chosenDevice() : speaker) + "\""
                            + (seen.length() > 0 ? " (it sees: " + seen + ")" : "")
                            + ". Play to it once from the phone, or pick it in Settings \u2192 Spotify.";
                } else {
                    // someone may have switched the speaker meanwhile (AirPlay from a phone): then don't take it back
                    String now = null;
                    try { now = new JSONObject(requestRetry("main/getStatus")).optString("input", null); } catch (Exception ignored) { }
                    if (now != null && !"spotify".equals(now)) {
                        Diag.log("SPOTIFY", "not started: the speaker switched to " + now);
                        msg = "Spotify not started: the speaker switched to " + sourceLabel(now);
                    } else {
                        spotifyProgress(gen, "Starting " + label + "\u2026");
                        Spotify.play(uri, dev[0]);
                        msg = "\u25b6  " + label;
                        color = C_TEXT;
                    }
                }
                Diag.log("SPOTIFY", label + ": " + msg + " (" + (System.currentTimeMillis() - t0) + " ms, connections so far "
                        + HttpKeepAlive.opened + ")");
            } catch (Exception e) {
                Diag.log("SPOTIFY", "play: " + e);
                msg = spotifyError(e);
            }
            final String m = msg;
            final int c = color;
            ui.post(new Runnable() { public void run() {
                if (gen != spotGen) return;
                flash(m, c, c == C_TEXT ? 2500 : 8000);
                poll();
            } });
        } });
    }

    /** Settings → Spotify: connect (with a phone), choose the speaker's Spotify device, disconnect. */
    void spotifySettings(LinearLayout box) {
        box.addView(sectionHeader("SPOTIFY"));
        final TextView status = note(spotifyStatus(), C_GRAY);
        box.addView(status);
        final LinearLayout panel = inlinePanel();
        android.widget.Button connect = new android.widget.Button(this);
        connect.setText(Spotify.connected() ? "Connect again (with your phone)" : "Connect Spotify (with your phone)");
        connect.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String addr = SpotifyLogin.start(new SpotifyLogin.Listener() {
                public void onLoginStatus(final String text, final boolean done) {
                    ui.post(new Runnable() { public void run() {
                        status.setText(done ? spotifyStatus() : text);
                        if (done) {
                            boolean added = addSpotifyTab();
                            fillPanel(panel, note(added ? "Done. The Spotify tab is added: it appears when you close the settings."
                                    : "Done. Tap the Spotify tab to start Liked Songs or a playlist.", C_TEXT));
                            if (!settingsOpen() && added) recreate(); // settings closed meanwhile: show the new tab now
                            else if (!settingsOpen()) flash("Spotify connected", C_TEXT, 3000);
                        }
                    } });
                }
            });
            if (addr == null) {
                fillPanel(panel, note("The tablet isn't on Wi-Fi (or port " + SpotifyLogin.PORT + " is busy). Restart the app and try again.", C_AMBER));
                return;
            }
            TextView big = new TextView(MainActivity.this);
            big.setTag("keep");
            big.setText(addr);
            big.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
            big.setTypeface(Fonts.bold);
            big.setTextColor(0xFF1ED760);
            big.setPadding(0, dp(8), 0, dp(8));
            fillPanel(panel,
                    note("On your phone (on the same Wi-Fi) open this address in the browser:", C_TEXT),
                    big,
                    note("The page there walks you through it (about 3 minutes, once): a free Spotify developer \u201capp\u201d, "
                            + "then logging in. Spotify allows it only with Premium. The address works for 20 minutes.", C_GRAY));
        } });
        box.addView(connect);
        box.addView(panel);

        final LinearLayout devPanel = inlinePanel();
        final android.widget.Button devBtn = new android.widget.Button(this);
        devBtn.setText(spotifyDeviceLabel());
        devBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!Spotify.connected()) { fillPanel(devPanel, note("Connect Spotify first.", C_AMBER)); return; }
            fillPanel(devPanel, note("Asking Spotify for its devices\u2026", C_GRAY));
            spotifyThread(new Runnable() { public void run() {
                java.util.List<String[]> d = null;
                String err = null;
                try { d = Spotify.devices(); } catch (Exception e) { err = spotifyError(e); }
                final java.util.List<String[]> devs = d;
                final String error = err;
                ui.post(new Runnable() { public void run() {
                    if (error != null) { fillPanel(devPanel, note(error, C_AMBER)); return; }
                    java.util.List<View> rows = new java.util.ArrayList<View>();
                    rows.add(note("Where Spotify plays. Only devices that are on and logged in to Spotify are listed.", C_GRAY));
                    rows.add(choiceRow("Automatic (same name as the speaker)", null, Spotify.chosenDevice().length() == 0,
                            new View.OnClickListener() { public void onClick(View v) {
                                Spotify.prefs.edit().remove(Spotify.P_DEVICE).commit();
                                devBtn.setText(spotifyDeviceLabel());
                                devPanel.setVisibility(View.GONE);
                            } }));
                    for (final String[] dv : devs)
                        rows.add(choiceRow(dv[1] + "   (" + dv[2] + ")", null, dv[1].equals(Spotify.chosenDevice()),
                                new View.OnClickListener() { public void onClick(View v) {
                                    Spotify.prefs.edit().putString(Spotify.P_DEVICE, dv[1]).commit();
                                    devBtn.setText(spotifyDeviceLabel());
                                    devPanel.setVisibility(View.GONE);
                                } }));
                    if (devs.isEmpty()) rows.add(note("Spotify sees no device now. Turn the speaker on and switch it to Spotify, then try again.", C_AMBER));
                    fillPanel(devPanel, rows.toArray(new View[0]));
                } });
            } });
        } });
        box.addView(devBtn);
        box.addView(devPanel);

        final android.widget.Button disc = new android.widget.Button(this);
        disc.setText("Disconnect Spotify");
        disc.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Spotify.disconnect();
            prefs.edit().remove("sp_tab_added").commit(); // a new connection adds the tab again if it's missing
            status.setText(spotifyStatus());
            Diag.log("SPOTIFY", "disconnected");
        } });
        box.addView(disc);
    }

    String spotifyStatus() {
        if (!Spotify.connected()) return "Not connected. Once connected, the Spotify tab starts Liked Songs or a playlist on the speaker, without a phone.";
        String u = Spotify.user();
        return "Connected" + (u.length() > 0 ? " as " + u : "") + ". The Spotify tab starts Liked Songs or a playlist.";
    }

    String spotifyDeviceLabel() {
        String d = Spotify.chosenDevice();
        return "Speaker in Spotify: " + (d.length() > 0 ? d : "automatic");
    }

    void showStationPicker() {
        if (TextUtils.isEmpty(ip())) return;
        final String currentStation = !TextUtils.isEmpty(artist) ? artist : album;
        net.execute(new Runnable() {
            public void run() {
                final java.util.List<String[]> presets = loadPresets();
                if (presets.isEmpty()) { noPresetsMessage(); return; }
                final int cur = currentPreset(presets, currentStation);
                ui.post(new Runnable() { public void run() { stationGrid(presets, cur); } });
            }
        });
    }

    void stationGrid(final java.util.List<String[]> presets, final int cur) {
        final android.widget.GridView grid = new android.widget.GridView(this);
        grid.setNumColumns(3);
        grid.setVerticalSpacing(dp(8));
        grid.setHorizontalSpacing(dp(8));
        grid.setPadding(dp(12), dp(12), dp(12), dp(12));
        grid.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return presets.size(); }
            public Object getItem(int i) { return presets.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup parent) {
                TextView t = cv instanceof TextView ? (TextView) cv : new TextView(MainActivity.this);
                t.setText(cleanStation(presets.get(i)[1]));
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20 * Fonts.scale);
                t.setTypeface(Fonts.bold);
                t.setGravity(Gravity.CENTER);
                t.setMinHeight(dp(84));
                t.setPadding(dp(8), dp(8), dp(8), dp(8));
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setTextColor(i == cur ? C_BG : C_TEXT);
                t.setBackgroundColor(i == cur ? C_ACCENT : 0xFF2A2A2A);
                return t;
            }
        });
        AlertDialog.Builder bld = new AlertDialog.Builder(this)
                .setTitle("Radio stations  (long-press one to remove it)")
                .setView(grid)
                .setNegativeButton("Close", null);
        if (cur < 0 && "net_radio".equals(input) && connected && powerOn) {
            // the station playing now isn't a favourite yet: offer to save it
            bld.setPositiveButton("Save current station", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    net.execute(new Runnable() { public void run() { saveCurrentStation(); } });
                }
            });
        }
        final AlertDialog dlg = bld.create();
        grid.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> p, View v, final int i, long id) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage("Remove \"" + cleanStation(presets.get(i)[1]) + "\" from the favourites?")
                        .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                dlg.dismiss();
                                net.execute(new Runnable() { public void run() { removeStation(presets.get(i)); } });
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                return true;
            }
        });
        grid.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, final int i, long id) {
                dlg.dismiss();
                presetIndex = i;
                net.execute(new Runnable() { public void run() {
                    recallPreset(presets.get(i), "Station " + (i + 1) + "/" + presets.size());
                } });
            }
        });
        dlg.show();
    }


    /** {headline, hint} when there is no song to show, based on what the speaker reports. */
    String[] situation(String station) {
        long now = System.currentTimeMillis();
        String src = sourceLabel(input);
        boolean playingNow = "play".equals(playback);
        if (now - powerChangedAt < SETTLE_MS && powerTarget)
            return new String[] { "Turning on\u2026", src };
        if ("net_radio".equals(input) && stationChanging())
            return new String[] { "Tuning in\u2026", cleanStation(pendingStation) };
        if (now - inputChangedAt < SETTLE_MS)
            return new String[] { "Switching to " + src + "\u2026", "" };
        if ("net_radio".equals(input)) {
            if (playingNow) return new String[] { "No track info", TextUtils.isEmpty(station) ? "Radio" : station };
            if (!TextUtils.isEmpty(station)) return new String[] { station, "Stopped \u2013 tap Play to resume" };
            return new String[] { "Radio", "Choose a station in the MusicCast app" };
        }
        if ("airplay".equals(input)) {
            if (playingNow) return new String[] { "AirPlay", "Playing \u2013 no song info" };
            return new String[] { "Waiting for AirPlay", "Choose this speaker on your iPhone, iPad or Mac" };
        }
        if ("bluetooth".equals(input)) {
            if (playingNow) return new String[] { "Bluetooth", "Playing \u2013 no song info" };
            return new String[] { "Waiting for Bluetooth", "Connect your phone to the speaker" };
        }
        if ("spotify".equals(input) && !playingNow && !"pause".equals(playback))
            return new String[] { "Spotify", Spotify.connected() ? "Tap the Spotify tab to choose Liked Songs or a playlist"
                    : "Connect the tablet in Settings \u2192 Spotify to start music from here" };
        if ("pause".equals(playback)) return new String[] { "Paused", src };
        return new String[] { "Not playing", src };
    }




    /** Shrinks text so it fits in one line of the given width, between max and min sp. */
    void fit(TextView t, float maxSp, float minSp, float widthPx) {
        if (widthPx <= 0) return;
        android.graphics.Paint p = new android.graphics.Paint(t.getPaint());
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, maxSp, getResources().getDisplayMetrics());
        float min = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, minSp, getResources().getDisplayMetrics());
        String s = t.getText().toString();
        p.setTextSize(px);
        while (px > min && p.measureText(s) > widthPx) { px -= 2; p.setTextSize(px); }
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
    }

    void fitTexts() {
        View centre = (View) clockBox.getParent();
        float w = centre.getWidth(), h = centre.getHeight();
        if (w <= 0) return;
        float k = Fonts.scale;
        fit(trackText, 68 * k, 30 * Math.min(1f, k), w - dp(80));
        fit(artistText, 48 * k, 24 * Math.min(1f, k), w - dp(80));
        // the date doesn't grow above 100 %: the space goes to the clock
        fit(dateText, 46 * Math.min(1f, k), 20 * Math.min(1f, k), w - dp(80));
        float dateH = lineHeight(dateText, true);
        // 1. largest clock that fits: 98 % of the width, and clock + gap + date within the height
        //    (fonts differ a lot in line height, so this is measured, not estimated)
        float px = Math.min(h, 600 * getResources().getDisplayMetrics().density);
        clockText.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        fit(clockText, px / getResources().getDisplayMetrics().scaledDensity, 20, w * 0.98f);
        px = clockText.getTextSize();
        float min = dp(40);
        android.graphics.Paint p = new android.graphics.Paint(clockText.getPaint());
        while (px > min) {
            p.setTextSize(px);
            android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
            if ((fm.descent - fm.ascent) + dateGap(fm) + dateH <= h - dp(4)) break;
            px -= 4;
        }
        // 2. text size picks a share of it: 100 % = 70 % of the largest. With "keep the clock inside the
        //    screen" it stops at the largest (about 143 %); without, it keeps growing and may overflow.
        //    (px from step 1 already depends on k only through nothing: base size at 100 %)
        boolean safe = prefs.getBoolean(PREF_CLOCK_SAFE, false);
        px = Math.max(min, px * (safe ? Math.min(1f, 0.7f * k) : 0.7f * k));
        // overflowing clock: let it be wider than its box (negative margins) so it stays centred
        float textW = p.measureText(clockText.getText().toString()) * px / Math.max(1f, p.getTextSize());
        int over = safe ? 0 : (int) Math.max(0, (textW - w) / 2 + dp(4));
        LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) clockText.getLayoutParams();
        if (clp.leftMargin != -over) { clp.leftMargin = -over; clp.rightMargin = -over; clockText.setLayoutParams(clp); }
        clockText.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        LinearLayout.LayoutParams dlp = (LinearLayout.LayoutParams) dateText.getLayoutParams();
        android.graphics.Paint.FontMetrics cfm = clockText.getPaint().getFontMetrics();
        float gapNow = dateGap(cfm);
        // too tall for the space (big clock): first narrow the gap to a small minimum, then move the
        // clock up into its own empty space above the digits, so the line under it is never cut
        float total = (cfm.descent - cfm.ascent) + gapNow + dateH;
        float minGap = dp(6) - cfm.descent * 0.85f;
        if (total > h && gapNow > minGap) {
            float cut = Math.min(total - h, gapNow - minGap);
            gapNow -= cut;
            total -= cut;
        }
        int lift = total > h ? (int) Math.ceil(total - h) : 0;
        int dateMargin = (int) gapNow;
        if (dlp.topMargin != dateMargin) { dlp.topMargin = dateMargin; dateText.setLayoutParams(dlp); }
        LinearLayout.LayoutParams lifted = (LinearLayout.LayoutParams) clockText.getLayoutParams();
        if (lifted.topMargin != -lift) { lifted.topMargin = -lift; clockText.setLayoutParams(lifted); }
        // same check for the playing screen: song + artist + station rows
        float rows = lineHeight(trackText, true) + lineHeight(artistText, true) + lineHeight(stationText, true) + dp(26);
        if (rows > h) {
            float shrink = Math.max(0.5f, h / rows);
            trackText.setTextSize(TypedValue.COMPLEX_UNIT_PX, trackText.getTextSize() * shrink);
            artistText.setTextSize(TypedValue.COMPLEX_UNIT_PX, artistText.getTextSize() * shrink);
        }
    }

    /** Applies Fonts.scale to every text and button now (pinch, settings, reset). */
    void applyTextScale() {
        for (int i = 0; i < scaledTexts.size(); i++) {
            TextView t = scaledTexts.get(i);
            if (t == trackText || t == artistText || t == clockText || t == dateText) continue; // fitTexts() sizes these
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSizes.get(i) * Fonts.scale);
        }
        fitTexts();
        for (Btn b : actionButtons()) b.invalidate();
        for (Btn b : srcBtns) b.invalidate();
        otherTab.invalidate(); offBtn.invalidate(); volDn.invalidate(); volUp.invalidate();
    }

    void setTextScale(float k, boolean save) {
        Fonts.scale = Math.max(0.6f, Math.min(4.0f, k));
        applyTextScale();
        if (save) prefs.edit().putFloat(PREF_TEXT_SCALE, Fonts.scale).commit();
    }

    // pinch anywhere: scale all text
    boolean pinching;
    android.view.ScaleGestureDetector scaleDetector;

    android.view.ScaleGestureDetector scaleDetector() {
        if (scaleDetector == null) scaleDetector = new android.view.ScaleGestureDetector(this,
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScale(android.view.ScaleGestureDetector d) {
                        setTextScale(Fonts.scale * d.getScaleFactor(), false);
                        flashHint = "(pinching)";
                        flash("Text size " + Math.round(Fonts.scale * 100) + " %", C_TEXT, 1200);
                        flashHint = null;
                        return true;
                    }
                    @Override public void onScaleEnd(android.view.ScaleGestureDetector d) {
                        setTextScale(Fonts.scale, true);
                    }
                });
        return scaleDetector;
    }

    /**
     * Space between clock and the line under it (date / now playing): one line height of that line.
     * The clock's descent is empty (digits have none), so it is counted as part of the gap.
     */
    float dateGap(android.graphics.Paint.FontMetrics clock) {
        return lineHeight(dateText, false) - clock.descent * 0.85f;
    }

    /** Height a single-line TextView needs with its current font and size. */
    static float lineHeight(TextView t, boolean withPadding) {
        android.graphics.Paint.FontMetrics fm = t.getPaint().getFontMetrics();
        return withPadding ? fm.bottom - fm.top : fm.descent - fm.ascent;
    }

    // ------------------------------------------------------------------
    // Playing screen as a clock (double tap): time big, now-playing info in the date row
    // ------------------------------------------------------------------
    boolean playingClock() { return prefs.getBoolean(PREF_PLAYING_CLOCK, false); }
    boolean playingClockShown;

    void togglePlayingClock() {
        prefs.edit().putBoolean(PREF_PLAYING_CLOCK, !playingClock()).commit();
        render();
    }

    /** "Song – Artist" as shown in the song rows (so Muted / Volume messages show here too). */
    String nowPlayingLine() {
        String a = trackText.getText().toString(), b = artistText.getText().toString();
        return b.length() > 0 && !b.equals(a) ? a + "  \u2013  " + b : a;
    }

    /** Called from render(): on the playing screen, swap the song rows for the clock if chosen. */
    void applyPlayingClock() {
        if (clockShown || switching) {
            if (playingClockShown) dateText.setTextColor(C_TEXT);
            playingClockShown = false;
            return;
        }
        boolean pc = playingClock();
        int pv = pc ? View.GONE : View.VISIBLE, cv = pc ? View.VISIBLE : View.GONE;
        if (playBox.getVisibility() != pv) playBox.setVisibility(pv);
        if (clockBox.getVisibility() != cv) clockBox.setVisibility(cv);
        if (pc) {
            dateText.setText(nowPlayingLine());
            dateText.setTextColor(trackText.getCurrentTextColor());
            if (!playingClockShown) { ui.removeCallbacks(clockTick); clockTick.run(); } // start the minute tick
        } else {
            dateText.setTextColor(C_TEXT);
            if (playingClockShown) ui.removeCallbacks(clockTick);
        }
        playingClockShown = pc;
    }

    void updateClock() {
        Date now = new Date();
        clockText.setText(android.text.format.DateFormat.getTimeFormat(this).format(now));
        if (clockShown || !playingClock())
            dateText.setText(new SimpleDateFormat("EEEE, yyyy / MM / dd", Locale.getDefault()).format(now).toUpperCase(Locale.getDefault()));
        else dateText.setText(nowPlayingLine());
        fitTexts();
    }

    final Runnable clockTick = new Runnable() {
        public void run() {
            updateClock();
            long ms = System.currentTimeMillis();
            ui.postDelayed(this, 60000 - (ms % 60000) + 50);
        }
    };

    boolean switching; // crossfade between the playing screen and the clock in progress
    LinearLayout tabsRow;
    boolean chromeHidden; // clock screen: tabs and footer hidden by a tap

    /** Clock screen: a tap on the time/date fades the tabs and the footer out or back in. */
    void toggleChrome() {
        chromeHidden = !chromeHidden;
        for (final View v : new View[] { tabsRow, bottom }) {
            v.animate().cancel();
            if (!chromeHidden) {
                if (v.getVisibility() != View.VISIBLE) { v.setAlpha(0f); v.setVisibility(View.VISIBLE); }
                v.animate().alpha(1f).setDuration(250).setListener(null);
            } else {
                v.animate().alpha(0f).setDuration(250).setListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator a) {
                        // GONE releases their space: the clock grows into it (fitTexts runs on the new size)
                        if (chromeHidden) v.setVisibility(View.GONE);
                    }
                });
            }
        }
    }

    /** Switches between the playing screen and the clock with a short crossfade. */
    void showClock(final boolean show) {
        if (show == clockShown) return;
        clockShown = show;
        final View centre = (View) clockBox.getParent();
        final View[] parts = { centre, bottom, transportRow };
        if (centre.getWidth() == 0 || !resumed) { applyScreen(show); return; } // first draw: no animation
        switching = true;
        for (View v : parts) v.animate().cancel();
        bottom.animate().alpha(0f).setDuration(180).setListener(null);
        transportRow.animate().alpha(0f).setDuration(180).setListener(null);
        centre.animate().alpha(0f).setDuration(180).setListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (cancelled || clockShown != show) return; // a newer switch took over
                applyScreen(show);
                switching = false;
                render();
                for (View v : parts) {
                    v.setAlpha(0f);
                    v.animate().alpha(1f).setDuration(280).setListener(null);
                }
            }
        });
    }

    void applyScreen(boolean show) {
        if (!show && chromeHidden) {
            // speaker on: the tabs are needed again
            chromeHidden = false;
            for (View v : new View[] { tabsRow, bottom, offRow }) { v.animate().cancel(); v.setAlpha(1f); v.setVisibility(View.VISIBLE); }
        }
        playBox.setVisibility(show ? View.GONE : View.VISIBLE);
        clockBox.setVisibility(show ? View.VISIBLE : View.GONE);
        volRow.setVisibility(show ? View.GONE : View.VISIBLE);
        offRow.setVisibility(show ? View.VISIBLE : View.GONE);
        ui.removeCallbacks(clockTick);
        if (show) clockTick.run();
    }

    void render() {
        boolean on = connected && powerOn;

        // tabs: active source white, others grey; when off everything dim except OFF
        for (int i = 0; i < SRC_ID.length; i++) {
            srcBtns[i].fg = on && SRC_ID[i].equals(input) ? C_TEXT : C_TAB_IDLE;
            srcBtns[i].invalidate();
        }
        offBtn.fg = on ? C_TAB_IDLE : C_TEXT;
        boolean other = on && !TextUtils.isEmpty(input) && !isTabSource(input);
        if (other) { otherTab.label = sourceLabel(input); otherTab.invalidate(); }
        int ov = other ? View.VISIBLE : View.GONE;
        if (otherTab.getVisibility() != ov) otherTab.setVisibility(ov);
        offBtn.invalidate();

        showClock(!on);
        boolean showArt = on && artReady && prefs.getBoolean(PREF_ART_BG, true) && !"".equals(artUrl);
        int av = showArt ? View.VISIBLE : View.GONE;
        if (artView.getVisibility() != av) artView.setVisibility(av);
        artView.setAlpha(prefs.getInt(PREF_ART_LEVEL, 35) / 100f);
        // line-in inputs have no tracks: only Settings and Mute stay in the row
        if (!switching) setTransportAllowed(on); // applied after the crossfade's fade-out
        int trackCtl = isLineIn(input) ? View.INVISIBLE : View.VISIBLE; // keep Settings/Mute in place
        for (Btn b : new Btn[] { prevBtn, shuffleBtn, playBtn, repeatBtn, nextBtn })
            if (b.getVisibility() != trackCtl) b.setVisibility(trackCtl);

        if (on) {
            String song = track, by = artist, station = "";
            if ("net_radio".equals(input)) {
                // radio sends one "Artist - Song" text; the artist field holds the station
                station = !TextUtils.isEmpty(artist) ? artist : album;
                if (prefs.getBoolean(PREF_HIDE_LOCATION, true)) station = stripLocation(station);
                String[] parts = splitArtistSong(track);
                by = parts[0];
                song = parts[1];
                // song but no artist: the station name takes the artist row
                if (TextUtils.isEmpty(by) && hasText(song)) { by = station; station = ""; }
                if (stationChanging()) { song = ""; station = ""; } // old song still reported
            }
            if (!hasText(song)) song = ""; // stations send "-" or similar when they have no info
            stationText.setText(station);
            stationText.setVisibility(TextUtils.isEmpty(station) ? View.GONE : View.VISIBLE);
            int artistColor = C_GRAY;
            if (!TextUtils.isEmpty(song)) {
                // song and artist both full white
                trackText.setText(song);
                trackText.setTextColor(C_TEXT);
                artistColor = C_TEXT;
                artistText.setText(TextUtils.isEmpty(by) ? sourceLabel(input) : by);
            } else if (isLineIn(input)) {
                trackText.setText(sourceLabel(input));
                trackText.setTextColor(C_TEXT);
                artistText.setText("External input");
            } else {
                // nothing to show yet: say what the speaker is doing
                String[] st = situation(station);
                trackText.setText(st[0]);
                trackText.setTextColor(C_GRAY);
                artistText.setText(st[1]);
                stationText.setVisibility(View.GONE);
                // a "Turning on" / "Switching" message expires on its own
                ui.removeCallbacks(rerender);
                if (System.currentTimeMillis() - Math.max(powerChangedAt, inputChangedAt) < SETTLE_MS)
                    ui.postDelayed(rerender, 1000);
            }
            artistText.setTextColor(artistColor);
            // the top row also carries short messages: volume, shuffle/repeat, radio notices, Muted
            if (System.currentTimeMillis() < flashUntil) {
                trackText.setText(flashText);
                trackText.setTextColor(flashColor);
                if (flashSub != null) { artistText.setText(flashSub); artistText.setTextColor(C_ACCENT); }
            } else if (mute) {
                trackText.setText("Muted");
                trackText.setTextColor(C_AMBER);
            }
            fitTexts();
        }

        playBtn.icon = playing ? Btn.ICON_PAUSE : Btn.ICON_PLAY;
        playBtn.label = playing ? "Pause" : "Play";
        boolean radio = "net_radio".equals(input);
        prevBtn.label = radio ? "Prev station" : "Prev";
        nextBtn.label = radio ? "Next station" : "Next";
        shuffleBtn.fg = shuffle ? C_TEXT : C_DIM;
        repeatBtn.fg = "off".equals(repeatMode) ? C_DIM : C_TEXT;
        repeatBtn.icon = "one".equals(repeatMode) ? Btn.ICON_REPEAT_ONE : Btn.ICON_REPEAT;
        muteBtn.icon = mute ? Btn.ICON_MUTED : Btn.ICON_SPEAKER;
        muteBtn.label = mute ? "Unmute" : "Mute";
        muteBtn.fg = mute ? C_AMBER : C_TEXT;
        for (Btn b : actionButtons()) b.invalidate();

        int maxv = maxVolume > 0 ? maxVolume : 100;
        volBar.steps = maxv;
        volBar.limit = volumeLimit() / (float) maxv;
        volBar.fraction = Math.max(0, Math.min(maxv, volume)) / (float) maxv;
        volBar.color = mute ? C_AMBER : C_TEXT;
        volBar.invalidate();

        // bottom row (off screen)
        if (TextUtils.isEmpty(ip())) { ipText.setText("Set speaker IP"); ipText.setTextColor(C_AMBER); }
        else if (!everPolled) { ipText.setText("IP " + ip() + " · connecting…"); ipText.setTextColor(C_DIM); }
        else if (!connected) { ipText.setText("IP " + ip() + " · not connected"); ipText.setTextColor(C_RED); }
        else { ipText.setText("IP " + ip()); ipText.setTextColor(C_DIM); }
        applyPlayingClock();
        ui.removeCallbacks(equalizeLater);
        ui.post(equalizeLater); // labels may have changed (Play/Pause, Mute/Unmute, extra tab)
        if (!updateBusy || pendingUpdate == null) {
            updateText.setText(pendingUpdate != null ? "Update " + pendingUpdate.versionName : "v" + versionName());
            updateText.setTextColor(pendingUpdate != null ? C_AMBER : C_DIM);
        }
    }

    // ------------------------------------------------------------------
    // Settings / kiosk exit
    // ------------------------------------------------------------------
    void showSettings(final boolean admin) {
        try {
            showSettingsUnsafe(admin);
        } catch (Throwable t) {
            settingsFailed(t);
        }
    }

    /** Settings could not be built or shown: report it on a plain page instead of crashing. */
    void settingsFailed(Throwable t) {
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        String trace = sw.toString();
        Diag.log("CRASH", "settings: " + (trace.length() > 1500 ? trace.substring(0, 1500) : trace).replace("\n", " | "));
        try { if (settingsScreen != null) ((ViewGroup) settingsScreen.getParent()).removeView(settingsScreen); } catch (Throwable ignored) { }
        settingsScreen = null;
        showErrorPage("Settings hit an error (version " + versionName() + ")", trace);
    }

    /** Plain full-screen report (no fancy views, so it can't fail the same way), with a way out. */
    void showErrorPage(String title, String trace) {
        final android.widget.FrameLayout screen = new android.widget.FrameLayout(this);
        screen.setBackgroundColor(C_BG);
        screen.setClickable(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(28), dp(20), dp(28), dp(20));
        TextView h = new TextView(this);
        h.setText(title);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        h.setTypeface(Fonts.bold);
        h.setTextColor(C_TEXT);
        col.addView(h);
        TextView x = new TextView(this);
        x.setText("Please send a photo of this screen.\n\n" + trace);
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        x.setTypeface(Typeface.MONOSPACE);
        x.setTextColor(C_GRAY);
        x.setPadding(0, dp(12), 0, dp(12));
        col.addView(x);
        LinearLayout btns = new LinearLayout(this);
        String[] labels = { "Close", "Check for updates", "Leave kiosk" };
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            android.widget.Button b = new android.widget.Button(this);
            b.setText(labels[i]);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                try { ((ViewGroup) screen.getParent()).removeView(screen); } catch (Throwable ignored) { }
                if (k == 1) checkForUpdates(true);
                if (k == 2) leaveKiosk();
                hideSystemBars();
            } });
            btns.addView(b, new LinearLayout.LayoutParams(0, dp(64), 1f));
        }
        col.addView(btns);
        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        sc.addView(col);
        screen.addView(sc);
        ((ViewGroup) contentRoot).addView(screen, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void showSettingsUnsafe(final boolean admin) {
        final String pin = prefs.getString(PREF_PIN, "");
        if (admin && !TextUtils.isEmpty(pin)) {
            // PIN on its own settings-style page (no pop-up); no "Leave kiosk" before it is entered
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.addView(sectionHeader("PIN"));
            final EditText pe = new EditText(this);
            pe.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            pe.setHint("PIN");
            pe.setSingleLine(true);
            box.addView(pe);
            final TextView err = note("", C_RED);
            err.setVisibility(View.GONE);
            final android.widget.Button ok = new android.widget.Button(this);
            ok.setText("Unlock settings");
            final Runnable check = new Runnable() { public void run() {
                if (pin.equals(pe.getText().toString())) {
                    try { settingsDialog(true); } catch (Throwable t) { settingsFailed(t); }
                    return;
                }
                Diag.log("SETTINGS", "wrong PIN entered");
                err.setText("Wrong PIN");
                err.setVisibility(View.VISIBLE);
                pe.setText("");
            } };
            ok.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { check.run(); } });
            pe.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                public boolean onEditorAction(TextView v, int id, android.view.KeyEvent ev) { check.run(); return true; }
            });
            box.addView(ok);
            box.addView(err);
            openSettingsScreen(box, false, new Runnable() { public void run() { closeSettings(); } });
            ui.postDelayed(new Runnable() { public void run() {
                if (!settingsOpen()) return;
                pe.requestFocus();
                ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .showSoftInput(pe, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            } }, 300);
            return;
        }
        settingsDialog(admin);
    }

    void settingsDialog(final boolean admin) {
        fontPick = null;
        LinearLayout box = new LinearLayout(this);
        // the container takes the initial focus, so no text field grabs it and opens the keyboard
        box.setFocusable(true);
        box.setFocusableInTouchMode(true);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        box.setPadding(p, dp(10), p, 0);

        TextView l1 = new TextView(this);
        l1.setText("Speaker IP address (MusicCast app → device info, or your router's device list)");
        box.addView(l1);
        final EditText ipEdit = new EditText(this);
        ipEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ipEdit.setSingleLine(true);
        ipEdit.setText(TextUtils.isEmpty(ip()) ? DEFAULT_IP : ip());
        ipEdit.setHint(DEFAULT_IP);
        box.addView(ipEdit);
        final TextView ipErr = note("", C_RED);
        ipErr.setVisibility(View.GONE);
        box.addView(ipErr);
        final android.widget.Button findBtn = new android.widget.Button(this);
        findBtn.setText("Find speaker on this Wi-Fi");
        final LinearLayout findPanel = inlinePanel();
        findBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { findSpeakers(findBtn, ipEdit, findPanel); }
        });
        box.addView(findBtn);
        box.addView(findPanel);

        final CheckBox screenOn = new CheckBox(this);
        final CheckBox boot = new CheckBox(this);
        final EditText pinEdit = new EditText(this);
        final EditText updateUrlEdit = new EditText(this);
        final CheckBox compactVol = new CheckBox(this);
        final CheckBox artCb = new CheckBox(this);
        final EditText artLevelEdit = new EditText(this);
        final CheckBox hideLoc = new CheckBox(this);
        final CheckBox followCb = new CheckBox(this);
        final CheckBox gestCb = new CheckBox(this);
        final CheckBox hideNavCb = new CheckBox(this);
        final CheckBox clockSafeCb = new CheckBox(this);
        final EditText textScaleEdit = new EditText(this);
        final CheckBox dimCb = new CheckBox(this);
        final EditText volLimitEdit = new EditText(this);
        final CheckBox wakeCb = new CheckBox(this);
        final CheckBox offCb = new CheckBox(this);
        final CheckBox sleepCb = new CheckBox(this);
        final EditText sleepMinEdit = new EditText(this);
        final EditText extraDimEdit = new EditText(this);
        final int[] offMin = { prefs.getInt(PREF_OFF_MIN, 60) };
        final CheckBox wakeWdCb = new CheckBox(this);
        final EditText wakeVolEdit = new EditText(this);
        final EditText wakeRampEdit = new EditText(this);
        final int[] wakeMin = { prefs.getInt(PREF_WAKE_MIN, 7 * 60) };
        final String[] wakeStation = { String.valueOf(prefs.getInt(PREF_WAKE_PRESET, 0)),
                prefs.getString(PREF_WAKE_PRESET_NAME, "Last played station") };
        final BrightnessCurve[] curveHolder = { null };
        final String[] dimSrc = { dimSource() };
        // reference points per source: dark lux, bright lux, dark camera, bright camera
        final int[] dimPts = { prefs.getInt(PREF_NIGHT_LUX, 5), prefs.getInt(PREF_BRIGHT_LUX, 300),
                prefs.getInt(PREF_NIGHT_CAM, 40), prefs.getInt(PREF_BRIGHT_CAM, 150) };
        final EditText hideSecsEdit = new EditText(this);
        final CheckBox hideOn = new CheckBox(this);
        final EditText failLimitEdit = new EditText(this);
        if (admin) {
            screenOn.setText("Keep screen on");
            screenOn.setChecked(prefs.getBoolean(PREF_SCREEN_ON, true));
            box.addView(screenOn);
            boot.setText("Start after reboot");
            boot.setChecked(prefs.getBoolean(PREF_BOOT, true));
            box.addView(boot);

            // font picker: each option is shown in its own font
            TextView fl0 = new TextView(this);
            fl0.setText("Font");
            fl0.setPadding(0, dp(8), 0, 0);
            box.addView(fl0);
            final int[] fontChoice = { Fonts.index(prefs.getString(PREF_FONT, "default")) };
            final android.widget.Button fontBtn = new android.widget.Button(this);
            fontBtn.setText(Fonts.LIST[fontChoice[0]][1]);
            fontBtn.setTypeface(Fonts.load(this, fontChoice[0])[0]);
            final LinearLayout fontPanel = inlinePanel();
            fontBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { pickFont(fontChoice, fontBtn, fontPanel); }
            });
            box.addView(fontBtn);
            box.addView(fontPanel);
            fontPick = fontChoice;

            pendingTabs = null;
            final android.widget.Button tabsBtn = new android.widget.Button(this);
            tabsBtn.setText("Tabs: " + tabsSummary(prefs.getString(PREF_TABS, DEFAULT_TABS)));
            final LinearLayout tabsPanel = inlinePanel();
            tabsBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (tabsPanel.getVisibility() == View.VISIBLE) tabsPanel.setVisibility(View.GONE);
                    else chooseTabs(tabsBtn, tabsPanel);
                }
            });
            box.addView(tabsBtn);
            box.addView(tabsPanel);
            TextView l2 = new TextView(this);
            l2.setText("Admin PIN for this screen (empty = no PIN)");
            box.addView(l2);
            pinEdit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            pinEdit.setText(prefs.getString(PREF_PIN, ""));
            box.addView(pinEdit);

            TextView l3 = new TextView(this);
            l3.setText("Update URL (version.json) \u2013 leave empty for automatic");
            l3.setTag("update");
            box.addView(l3);
            updateUrlEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            updateUrlEdit.setSingleLine(true);
            updateUrlEdit.setText(updateUrl());
            updateUrlEdit.setHint("Automatic (jsDelivr, GitHub)");
            updateUrlEdit.setTag("update");
            box.addView(updateUrlEdit);
            android.widget.Button chk = new android.widget.Button(this);
            chk.setText("Check for updates now  (installed: " + versionName() + ")");
            final LinearLayout updPanel = inlinePanel();
            updPanel.setTag("update-result");
            chk.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.edit().putString(PREF_UPDATE_URL, updateUrlEdit.getText().toString().trim()).commit();
                    checkForUpdates(true, (android.widget.Button) v, updPanel);
                }
            });
            chk.setTag("update");
            box.addView(chk);
            box.addView(updPanel);

            TextView adv = new TextView(this);
            adv.setText("ADVANCED");
            adv.setTag("section");
            adv.setTextColor(0xFF33B5E5);
            adv.setTypeface(Typeface.DEFAULT_BOLD);
            adv.setPadding(0, dp(18), 0, dp(4));
            box.addView(adv);
            compactVol.setText("Volume bar without bottom padding");
            compactVol.setChecked(prefs.getBoolean(PREF_COMPACT_VOLUME, true));
            box.addView(compactVol);
            artCb.setText("Album art / station logo as a blurred background");
            artCb.setChecked(prefs.getBoolean(PREF_ART_BG, true));
            box.addView(artCb);
            TextView all = new TextView(this);
            all.setText("Background visibility (%)");
            box.addView(all);
            artLevelEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            artLevelEdit.setText(String.valueOf(prefs.getInt(PREF_ART_LEVEL, 35)));
            box.addView(sliderRow(artLevelEdit, 5, 80));
            hideLoc.setText("Hide location in radio station names, e.g. \"(Bratislava/Slovak)\"");
            hideLoc.setChecked(prefs.getBoolean(PREF_HIDE_LOCATION, true));
            box.addView(hideLoc);
            followCb.setText("Follow the speaker (also controlled from a phone): its state always wins, "
                    + "Play and Pause are sent separately");
            followCb.setChecked(follower());
            box.addView(followCb);
            gestCb.setText("Swipe gestures on the whole screen: drag up/down = volume, swipe left/right = next/previous");
            gestCb.setChecked(prefs.getBoolean(PREF_GESTURES, true));
            box.addView(gestCb);
            if (Build.VERSION.SDK_INT < 19) {
                hideNavCb.setText("Hide navigation buttons (Home, Back, Recent). The first tap only brings them "
                        + "back; they hide again 3 s later");
                hideNavCb.setChecked(prefs.getBoolean(PREF_HIDE_NAV, false));
                box.addView(hideNavCb);
            }
            box.addView(sectionHeader("BRIGHTNESS"));
            // one screen, no scrolling: the chart on the left, the controls on the right, texts behind (i)
            final BrightnessCurve curve = new BrightnessCurve(this);
            curve.y1 = prefs.getInt(PREF_NIGHT_BRIGHT, 5);
            curve.y2 = prefs.getInt(PREF_DAY_BRIGHT, 100);
            int avail = contentRoot.getHeight() > 0 ? contentRoot.getHeight() : getResources().getDisplayMetrics().heightPixels;
            int availW = (contentRoot.getWidth() > 0 ? contentRoot.getWidth() : getResources().getDisplayMetrics().widthPixels)
                    - dp(250 + 28 + 96); // sidebar + page padding
            // fits the height (page padding + title) and leaves ~290 dp beside it for the controls
            curve.maxSide = Math.max(dp(220), Math.min(avail - dp(20 + 40 + 62 + 112), availW - dp(290))); // 112: extra-dim slider
            brightnessCurve = curve;
            curveHolder[0] = curve;

            LinearLayout chartRow = new LinearLayout(this);
            chartRow.setOrientation(LinearLayout.HORIZONTAL);
            chartRow.addView(curve, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout side = new LinearLayout(this);
            side.setOrientation(LinearLayout.VERTICAL);
            side.setPadding(dp(16), 0, 0, 0);

            // auto on/off + (i)
            dimCb.setText("Auto brightness");
            dimCb.setChecked(prefs.getBoolean(PREF_AUTODIM, true));
            side.addView(withInfo(dimCb, "Auto brightness",
                    "The screen brightness follows the room light along the curve.\n\n"
                    + "Drag the two points: left = dark room, right = full light; higher = brighter screen. "
                    + "The grey line is the room light now, the white dot what the screen gets.\n\n"
                    + "Android's own brightness settings:\n" + brightnessAdvice()));

            // sensor | camera + (i)
            LinearLayout srcRow = new LinearLayout(this);
            srcRow.setOrientation(LinearLayout.HORIZONTAL);
            final android.widget.Button[] srcBtns = { new android.widget.Button(this), new android.widget.Button(this) };
            final String[] srcKeys = { "sensor", "camera" };
            final boolean[] srcAvail = { autoDim.hasSensor(), autoDim.hasCamera() };
            final String[] srcNames = { "Sensor", "Camera" };
            for (int i = 0; i < 2; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(60), 1f);
                if (i == 1) lp.leftMargin = dp(8);
                srcRow.addView(srcBtns[i], lp);
            }
            side.addView(withInfo(srcRow, "Light sensor or camera",
                    "Light sensor: " + (srcAvail[0] ? "this tablet has one; it measures lux continuously."
                                                    : "this tablet doesn't have one.") + "\n\n"
                    + "Front camera: " + (srcAvail[1] ? "one tiny frame per minute, analysed and discarded, never stored. "
                          + "It gives relative brightness (0\u2013255), so set the points with Test."
                                                    : "not available (no camera or no permission).") + "\n\n"
                    + "Each one keeps its own points on the chart."));

            // test + (i)
            final android.widget.Button testB = new android.widget.Button(this);
            testB.setText("Test");
            testB.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (dimTest) stopDimTest(); else startDimTest(dimSrc[0]); }
            });
            side.addView(withInfo(testB, "Test",
                    "Tap Test, then shine a flashlight at the light sensor (top edge, near the front camera) or "
                    + "into the camera, or cover it with a finger.\n\n"
                    + "For 60 s the reading updates several times a second, the grey line moves and the screen "
                    + "follows the curve as you drag it, even before saving. Tap again to stop.\n\n"
                    + "Camera: it stays on during the test and locks its exposure after a second, so more light "
                    + "shows as a clear jump."));

            final TextView reading = new TextView(this);
            reading.setTag("keep");
            reading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            reading.setTypeface(Fonts.bold);
            reading.setTextColor(C_TEXT);
            reading.setPadding(0, dp(14), 0, 0);
            side.addView(reading);
            chartRow.addView(side, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            box.addView(chartRow);

            // extra dim, full width under the chart
            TextView edl = new TextView(this);
            edl.setText("Extra dim in a dark room");
            edl.setPadding(0, dp(4), 0, 0);
            box.addView(edl);
            extraDimEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            extraDimEdit.setText(String.valueOf(prefs.getInt(PREF_EXTRA_DIM, 0)));
            extraDimLive = prefs.getInt(PREF_EXTRA_DIM, 0);
            extraDimEdit.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
                public void onTextChanged(CharSequence a, int b, int c, int d) { }
                public void afterTextChanged(android.text.Editable ed) {
                    try { extraDimLive = Math.max(0, Math.min(MAX_EXTRA_DIM, Integer.parseInt(ed.toString().trim()))); }
                    catch (NumberFormatException e) { return; }
                    previewExtraDim();
                }
            });
            View edRow = sliderRow(extraDimEdit, 0, MAX_EXTRA_DIM);
            box.addView(withInfo(edRow, "Extra dim",
                    "Android can't turn the backlight below its minimum. This lays a black layer over the app "
                    + "to make it darker still, down to " + (100 - MAX_EXTRA_DIM) + " % of the minimum.\n\n"
                    + "The value is the strength in a dark room (at the left point of the chart); it fades out "
                    + "towards the right point, so a bright room gets none. 0 = off.\n\n"
                    + "With Auto brightness off it is always on at this strength.\n\n"
                    + "While you move the slider the screen shows it at full strength for a moment.\n\n"
                    + "On the live screen and the clock: drag up or down along the left or right edge "
                    + "(outer tenth of the screen) to change it; down = darker.\n\n"
                    + "Black areas still glow a little: that is the backlight itself, which only a lower "
                    + "backlight could fix."));
            testBtn = testB;
            testReading = reading;

            final Runnable showSrc = new Runnable() { public void run() {
                boolean sensor = "sensor".equals(dimSrc[0]);
                curve.logX = sensor;
                curve.xMax = sensor ? 2000 : 255;
                curve.x1 = dimPts[sensor ? 0 : 2];
                curve.x2 = dimPts[sensor ? 1 : 3];
                curve.unit = sensor ? " lux" : "";
                String want = sensor ? AutoDim.SENSOR : AutoDim.CAMERA;
                curve.now = want.equals(lightSource) ? lightValue : -1;
                curve.invalidate();
                for (int i = 0; i < 2; i++) {
                    boolean on = srcKeys[i].equals(dimSrc[0]);
                    srcBtns[i].setText(srcNames[i]);
                    srcBtns[i].setEnabled(srcAvail[i]);
                    srcBtns[i].setTextColor(on ? 0xFF000000 : (srcAvail[i] ? C_TEXT : 0xFF555555));
                    srcBtns[i].setBackgroundDrawable(roundedBg(on ? C_TEXT : 0xFF2A2A2A));
                }
                updateTestReading();
            } };
            for (int i = 0; i < 2; i++) {
                final int k = i;
                srcBtns[i].setTag("keep");
                srcBtns[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                srcBtns[i].setTypeface(Fonts.bold);
                srcBtns[i].setAllCaps(false);
                srcBtns[i].setPadding(0, 0, 0, 0);
                srcBtns[i].setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    if (srcKeys[k].equals(dimSrc[0])) return;
                    boolean wasSensor = "sensor".equals(dimSrc[0]);
                    dimPts[wasSensor ? 0 : 2] = Math.round(curve.x1);
                    dimPts[wasSensor ? 1 : 3] = Math.round(curve.x2);
                    dimSrc[0] = srcKeys[k];
                    testSource = dimSrc[0];
                    if (dimTest) startDimTest(dimSrc[0]); // keep testing with the new source
                    showSrc.run();
                } });
            }
            testSource = dimSrc[0];
            showSrc.run();

            box.addView(sectionHeader("VOLUME"));
            TextView vlh = new TextView(this);
            vlh.setText("Volume limit (%): the tablet won't set the volume above this");
            vlh.setPadding(0, dp(8), 0, 0);
            box.addView(vlh);
            volLimitEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            volLimitEdit.setText(String.valueOf(prefs.getInt(PREF_VOL_LIMIT, 100)));
            box.addView(sliderRow(volLimitEdit, 1, 100));

            box.addView(sectionHeader("WAKE-UP RADIO"));
            wakeCb.setText("Wake up with the radio");
            wakeCb.setChecked(prefs.getBoolean(PREF_WAKE_ON, false));
            box.addView(wakeCb);
            box.addView(timeRow(wakeMin));
            wakeWdCb.setText("Weekdays only (Monday to Friday)");
            wakeWdCb.setChecked(prefs.getBoolean(PREF_WAKE_WEEKDAYS, false));
            box.addView(wakeWdCb);
            final android.widget.Button wakeSt = new android.widget.Button(this);
            wakeSt.setText("Station: " + wakeStation[1]);
            final LinearLayout wakePanel = inlinePanel();
            wakeSt.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (wakePanel.getVisibility() == View.VISIBLE) { wakePanel.setVisibility(View.GONE); return; }
                    fillPanel(wakePanel, note("Loading favourite stations\u2026", C_GRAY));
                    net.execute(new Runnable() { public void run() {
                        final java.util.List<String[]> presets = loadPresets();
                        ui.post(new Runnable() { public void run() {
                            View[] rows = new View[presets.size() + 1];
                            for (int i = 0; i <= presets.size(); i++) {
                                final String id = i == 0 ? "0" : presets.get(i - 1)[0];
                                final String name = i == 0 ? "Last played station" : cleanStation(presets.get(i - 1)[1]);
                                rows[i] = choiceRow(name, null, id.equals(wakeStation[0]), new View.OnClickListener() { public void onClick(View v) {
                                    wakeStation[0] = id;
                                    wakeStation[1] = name;
                                    wakeSt.setText("Station: " + name);
                                    wakePanel.setVisibility(View.GONE);
                                } });
                            }
                            fillPanel(wakePanel, rows);
                        } });
                    } });
                }
            });
            box.addView(wakeSt);
            box.addView(wakePanel);
            TextView wvl = new TextView(this);
            wvl.setText("Wake-up volume");
            box.addView(wvl);
            wakeVolEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            wakeVolEdit.setText(String.valueOf(prefs.getInt(PREF_WAKE_VOL, 25)));
            box.addView(sliderRow(wakeVolEdit, 1, 100));
            TextView wrl = new TextView(this);
            wrl.setText("Raise the volume slowly over (minutes, 0 = start at full wake-up volume)");
            box.addView(wrl);
            wakeRampEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            wakeRampEdit.setText(String.valueOf(prefs.getInt(PREF_WAKE_RAMP, 3)));
            box.addView(sliderRow(wakeRampEdit, 0, 15));

            box.addView(sectionHeader("SLEEP"));
            sleepCb.setText("Switch the speaker off when nothing has played for a while");
            sleepCb.setChecked(prefs.getBoolean(PREF_SLEEP_ON, true));
            box.addView(sleepCb);
            TextView sll = new TextView(this);
            sll.setText("After (minutes) without music, a new song or a touch on the tablet. "
                    + "AUX and Optical are never switched off (the speaker can't tell if sound is coming in). "
                    + "The screen then shows the plain clock.");
            box.addView(sll);
            sleepMinEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            sleepMinEdit.setText(String.valueOf(prefs.getInt(PREF_SLEEP_MIN, 60)));
            box.addView(sliderRow(sleepMinEdit, 15, 240));

            box.addView(sectionHeader("AUTO-OFF AT NIGHT"));
            offCb.setText("Switch the speaker off if it is still on at");
            offCb.setChecked(prefs.getBoolean(PREF_OFF_ON, false));
            box.addView(offCb);
            box.addView(timeRow(offMin));

            spotifySettings(box);

            box.addView(sectionHeader("DIAGNOSTICS"));
            // the log right on the page: status on top, then the events, newest first
            LinearLayout diagBtns = new LinearLayout(this);
            diagBtns.setOrientation(LinearLayout.HORIZONTAL);
            final android.widget.Button diagRefresh = new android.widget.Button(this);
            diagRefresh.setText("Refresh");
            final android.widget.Button diagClear = new android.widget.Button(this);
            diagClear.setText("Clear log");
            diagBtns.addView(diagRefresh, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams dcl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            dcl.leftMargin = dp(12);
            diagBtns.addView(diagClear, dcl);
            box.addView(diagBtns);
            final TextView diagText = new TextView(this);
            diagText.setTag("keep");
            diagText.setTypeface(Typeface.MONOSPACE);
            diagText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            diagText.setTextColor(C_GRAY);
            diagText.setLineSpacing(dp(2), 1f);
            diagText.setPadding(dp(14), dp(12), dp(14), dp(12));
            diagText.setBackgroundDrawable(roundedBg(0xFF161616));
            diagText.setTextIsSelectable(true);
            diagText.setText(diagnosticsText());
            LinearLayout.LayoutParams dtl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dtl.topMargin = dp(8);
            box.addView(diagText, dtl);
            diagRefresh.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { diagText.setText(diagnosticsText()); } });
            diagClear.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Diag.clear();
                Diag.log("APP", "log cleared");
                diagText.setText(diagnosticsText());
            } });

            box.addView(sectionHeader("BACKUP"));
            TextView bkl = new TextView(this);
            bkl.setText("All settings as one file: " + backupFile().getAbsolutePath());
            box.addView(bkl);
            android.widget.Button exp = new android.widget.Button(this);
            exp.setText("Export settings");
            final TextView bkStatus = note("", C_GRAY);
            bkStatus.setVisibility(View.GONE);
            exp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { exportSettings(bkStatus); } });
            box.addView(exp);
            android.widget.Button imp = new android.widget.Button(this);
            imp.setText("Import settings (replaces the current ones)");
            imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { importSettings(bkStatus); } });
            box.addView(imp);
            box.addView(bkStatus);

            box.addView(sectionHeader("RESTART"));
            android.widget.Button restartBtn = new android.widget.Button(this);
            restartBtn.setText("Kill and restart the app");
            restartBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                closeSettings();
                hardRestart("restart from settings");
            } });
            box.addView(restartBtn);
            final android.widget.Button resetBtn = new android.widget.Button(this);
            resetBtn.setText("Hard reset: erase all settings and restart");
            final boolean[] armed = { false };
            resetBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (!armed[0]) {
                    // a second tap confirms, no pop-up; it disarms itself after 5 s
                    armed[0] = true;
                    resetBtn.setText("Tap again to erase everything (speaker IP, PIN, stations, \u2026)");
                    resetBtn.setTextColor(0xFFFF6E6E);
                    ui.postDelayed(new Runnable() { public void run() {
                        armed[0] = false;
                        resetBtn.setText("Hard reset: erase all settings and restart");
                        resetBtn.setTextColor(C_TEXT);
                    } }, 5000);
                    return;
                }
                hardReset();
            } });
            box.addView(resetBtn);
            android.widget.Button rebootBtn = new android.widget.Button(this);
            rebootBtn.setText("Reboot the tablet");
            final TextView rebootNote = note("", C_AMBER);
            rebootNote.setVisibility(View.GONE);
            rebootBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                rebootNote.setText("Rebooting\u2026");
                rebootNote.setTextColor(C_GRAY);
                rebootNote.setVisibility(View.VISIBLE);
                flushAutosave();
                new Thread(new Runnable() { public void run() {
                    final String why = rebootTablet();
                    ui.post(new Runnable() { public void run() {
                        rebootNote.setText(why);
                        rebootNote.setTextColor(C_AMBER);
                    } });
                } }).start();
            } });
            box.addView(rebootBtn);
            box.addView(rebootNote);

            clockSafeCb.setText("Keep the clock inside the screen (stops growing at the largest size that fits)");
            clockSafeCb.setChecked(prefs.getBoolean(PREF_CLOCK_SAFE, false));
            box.addView(clockSafeCb);
            TextView tsl = new TextView(this);
            tsl.setText("Text size (%) \u2013 also pinch the screen");
            tsl.setPadding(0, dp(8), 0, 0);
            box.addView(tsl);
            LinearLayout tsRow = new LinearLayout(this);
            tsRow.setOrientation(LinearLayout.HORIZONTAL);
            textScaleEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            textScaleEdit.setSingleLine(true);
            textScaleEdit.setText(String.valueOf(Math.round(Fonts.scale * 100)));
            tsRow.addView(slider(textScaleEdit, 60, 400), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            tsRow.addView(textScaleEdit, new LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.WRAP_CONTENT));
            android.widget.Button tsReset = new android.widget.Button(this);
            tsReset.setText("Reset to 100 %");
            tsReset.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { textScaleEdit.setText("100"); }
            });
            tsRow.addView(tsReset, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            box.addView(tsRow);
            TextView hl = new TextView(this);
            hideOn.setText("Hide playback controls when not touched");
            hideOn.setChecked(prefs.getBoolean(PREF_HIDE_ON, true));
            hideOn.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { hideSecsEdit.setEnabled(on); }
            });
            box.addView(hideOn);
            hl.setText("Hide them after (seconds)");
            box.addView(hl);
            hideSecsEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            hideSecsEdit.setSingleLine(true);
            hideSecsEdit.setText(String.valueOf(prefs.getInt(PREF_HIDE_SECS, 10)));
            hideSecsEdit.setEnabled(hideOn.isChecked());
            box.addView(sliderRow(hideSecsEdit, 1, 120));
            TextView fl = new TextView(this);
            fl.setText("Show \"not connected\" after this many failed checks in a row (one check every 3 s)");
            box.addView(fl);
            failLimitEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
            failLimitEdit.setSingleLine(true);
            failLimitEdit.setText(String.valueOf(failLimit()));
            box.addView(sliderRow(failLimitEdit, 1, 20));
            TextView health = new TextView(this);
            health.setText(healthText());
            health.setPadding(0, dp(8), 0, dp(8));
            box.addView(health);
        }

        // Every change is saved right away (a moment after the touch or typing ends, see autosaveSettings);
        // X, Back and the 5-minute idle close then apply what needs a rebuild or a reconnect.
        final String openIp = ip(), openTabs = prefs.getString(PREF_TABS, DEFAULT_TABS), openFont = prefs.getString(PREF_FONT, "default");
        final float openScale = Fonts.scale;
        class Persist implements Runnable {
            final boolean close;
            Persist(boolean close) { this.close = close; }
            public void run() {
                        SharedPreferences.Editor e = prefs.edit();
                        String newIp = ipEdit.getText().toString().trim();
                        boolean ipOk = validIp(newIp);
                        if (ipOk) {
                            ipErr.setVisibility(View.GONE);
                            e.putString(PREF_IP, newIp);
                        } else if (close) {
                            // the other settings are saved; this one isn't: show why under the field, on its page
                            ipErr.setText("Not saved: \"" + newIp + "\" isn't a complete address. It needs four numbers "
                                    + "from 0 to 255 separated by dots, e.g. " + DEFAULT_IP + ".");
                            ipErr.setVisibility(View.VISIBLE);
                        }
                        String dimBefore = dimPrefsKey(), artBefore = prefs.getBoolean(PREF_ART_BG, false) + "/" + prefs.getInt(PREF_ART_LEVEL, 35);
                        if (admin) {
                            e.putBoolean(PREF_SCREEN_ON, screenOn.isChecked());
                            e.putBoolean(PREF_BOOT, boot.isChecked());
                            e.putString(PREF_PIN, pinEdit.getText().toString().trim());
                            e.putString(PREF_UPDATE_URL, updateUrlEdit.getText().toString().trim());
                            e.putBoolean(PREF_COMPACT_VOLUME, compactVol.isChecked());
                            e.putBoolean(PREF_ART_BG, artCb.isChecked());
                            e.putInt(PREF_ART_LEVEL, intOf(artLevelEdit, 5, 80, prefs.getInt(PREF_ART_LEVEL, 35)));
                            e.putBoolean(PREF_HIDE_LOCATION, hideLoc.isChecked());
                            e.putBoolean(PREF_FOLLOWER, followCb.isChecked());
                            e.putBoolean(PREF_GESTURES, gestCb.isChecked());
                            if (Build.VERSION.SDK_INT < 19) e.putBoolean(PREF_HIDE_NAV, hideNavCb.isChecked());
                            e.putBoolean(PREF_CLOCK_SAFE, clockSafeCb.isChecked());
                            e.putBoolean(PREF_AUTODIM, dimCb.isChecked());
                            e.putInt(PREF_EXTRA_DIM, intOf(extraDimEdit, 0, MAX_EXTRA_DIM, prefs.getInt(PREF_EXTRA_DIM, 0)));
                            e.putInt(PREF_VOL_LIMIT, intOf(volLimitEdit, 1, 100, prefs.getInt(PREF_VOL_LIMIT, 100)));
                            e.putBoolean(PREF_WAKE_ON, wakeCb.isChecked());
                            e.putBoolean(PREF_OFF_ON, offCb.isChecked());
                            e.putBoolean(PREF_SLEEP_ON, sleepCb.isChecked());
                            e.putInt(PREF_SLEEP_MIN, intOf(sleepMinEdit, 5, 720, prefs.getInt(PREF_SLEEP_MIN, 60)));
                            e.putInt(PREF_OFF_MIN, offMin[0]);
                            if (pendingTabs != null) e.putString(PREF_TABS, pendingTabs);
                            e.putInt(PREF_WAKE_MIN, wakeMin[0]);
                            e.putBoolean(PREF_WAKE_WEEKDAYS, wakeWdCb.isChecked());
                            e.putInt(PREF_WAKE_PRESET, Integer.parseInt(wakeStation[0]));
                            e.putString(PREF_WAKE_PRESET_NAME, wakeStation[1]);
                            e.putInt(PREF_WAKE_VOL, intOf(wakeVolEdit, 1, 100, prefs.getInt(PREF_WAKE_VOL, 25)));
                            e.putInt(PREF_WAKE_RAMP, intOf(wakeRampEdit, 0, 15, prefs.getInt(PREF_WAKE_RAMP, 3)));
                            if (wakeCb.isChecked() && wakeMin[0] != prefs.getInt(PREF_WAKE_MIN, -1)) e.remove(PREF_WAKE_LAST); // new time: may fire today
                            e.putString(PREF_DIM_SOURCE, dimSrc[0]);
                            BrightnessCurve bc = curveHolder[0];
                            if (bc != null) {
                                boolean sensorPts = "sensor".equals(dimSrc[0]);
                                dimPts[sensorPts ? 0 : 2] = Math.round(bc.x1);
                                dimPts[sensorPts ? 1 : 3] = Math.round(bc.x2);
                                e.putInt(PREF_NIGHT_LUX, dimPts[0]);
                                e.putInt(PREF_BRIGHT_LUX, dimPts[1]);
                                e.putInt(PREF_NIGHT_CAM, dimPts[2]);
                                e.putInt(PREF_BRIGHT_CAM, dimPts[3]);
                                e.putInt(PREF_NIGHT_BRIGHT, Math.round(bc.y1));
                                e.putInt(PREF_DAY_BRIGHT, Math.round(bc.y2));
                            }
                            try {
                                int pct = Math.max(60, Math.min(400, Integer.parseInt(textScaleEdit.getText().toString().trim())));
                                e.putFloat(PREF_TEXT_SCALE, pct / 100f);
                                Fonts.scale = pct / 100f;
                            } catch (NumberFormatException ignored) { }
                            if (fontPick != null) e.putString(PREF_FONT, Fonts.LIST[fontPick[0]][0]);
                            e.putBoolean(PREF_HIDE_ON, hideOn.isChecked());
                            int hs = prefs.getInt(PREF_HIDE_SECS, 10);
                            try { hs = Math.max(0, Math.min(3600, Integer.parseInt(hideSecsEdit.getText().toString().trim()))); }
                            catch (NumberFormatException ignored) { }
                            e.putInt(PREF_HIDE_SECS, hs);
                            int fl = failLimit();
                            try { fl = Math.max(1, Math.min(100, Integer.parseInt(failLimitEdit.getText().toString().trim()))); }
                            catch (NumberFormatException ignored) { }
                            e.putInt(PREF_FAIL_LIMIT, fl);
                        }
                        e.commit();
                        boolean dimChanged = !dimBefore.equals(dimPrefsKey());
                        if ((prefs.getBoolean(PREF_ART_BG, false) + "/" + prefs.getInt(PREF_ART_LEVEL, 35)).equals(artBefore) == false)
                            artUrl = "\u0000"; // reload/refresh the background with the new setting on the next poll
                        if (!close) {
                            // live: the brightness follows the saved curve now (the Test keeps its own curve)
                            if (dimChanged && !dimTest) { lastLevel = -1; startAutoDim(); if (lightValue >= 0) onLight(lightSource, lightValue); }
                            return;
                        }
                        if (!ipOk && settingsOpen()) { if (showFirstPage != null) showFirstPage.run(); return; }
                        if (!prefs.getString(PREF_TABS, DEFAULT_TABS).equals(openTabs) || !prefs.getString(PREF_FONT, "default").equals(openFont)) {
                            recreate(); // rebuild all views in the new font / with the new tabs
                            return;
                        }
                        applyScreenOn();
                        applyLayoutPrefs();
                        if (Fonts.scale != openScale) applyTextScale();
                        if (dimTest) stopDimTest();
                        lastLevel = -1; startAutoDim(); if (lightValue >= 0) onLight(lightSource, lightValue);
                        wakeTransport();
                        if (!ip().equals(openIp)) { everPolled = false; connected = false; failStreak = 0; speakerChecked = false; track = ""; artist = ""; input = ""; }
                        render();
                        poll();
                        hideSystemBars();
                        closeSettings();
            }
        }
        final Runnable saveAction = new Persist(true);
        final Runnable autosave = new Persist(false);
        // the update controls go first in General: "Check for updates" on top, then the URL field
        java.util.List<View> upd = new java.util.ArrayList<View>();
        for (int i = 0; i < box.getChildCount(); i++) {
            Object tg = box.getChildAt(i).getTag();
            if ("update".equals(tg) || "update-result".equals(tg)) upd.add(box.getChildAt(i));
        }
        for (View v : upd) box.removeView(v);
        int at = 0;
        for (View v : upd) if (v instanceof android.widget.Button) box.addView(v, at++);
        for (View v : upd) if ("update-result".equals(v.getTag())) box.addView(v, at++); // the check's result, under the button
        for (View v : upd) if (!(v instanceof android.widget.Button) && !"update-result".equals(v.getTag())) box.addView(v, at++);
        openSettingsScreen(box, admin, saveAction);
        settingsAutosave = autosave;
    }

    /** All brightness settings in one string, to see whether a save changed any of them. */
    String dimPrefsKey() {
        return prefs.getBoolean(PREF_AUTODIM, true) + "/" + dimSource() + "/" + prefs.getInt(PREF_NIGHT_LUX, -1) + "/"
                + prefs.getInt(PREF_BRIGHT_LUX, -1) + "/" + prefs.getInt(PREF_NIGHT_CAM, -1) + "/" + prefs.getInt(PREF_BRIGHT_CAM, -1) + "/"
                + prefs.getInt(PREF_NIGHT_BRIGHT, -1) + "/" + prefs.getInt(PREF_DAY_BRIGHT, -1) + "/" + prefs.getInt(PREF_EXTRA_DIM, 0);
    }

    /** Saves the open settings (all of them) shortly after the last touch or keystroke. */
    Runnable settingsAutosave;
    boolean autosavePending;
    final Runnable runAutosave = new Runnable() { public void run() {
        autosavePending = false;
        if (settingsOpen() && settingsAutosave != null) settingsAutosave.run();
    } };
    void autosaveSettings() {
        ui.removeCallbacks(runAutosave);
        autosavePending = settingsOpen() && settingsAutosave != null;
        if (autosavePending) ui.postDelayed(runAutosave, 400);
    }
    /** A save still waiting: do it now (app paused, settings closing). */
    void flushAutosave() {
        if (!autosavePending) return;
        ui.removeCallbacks(runAutosave);
        runAutosave.run();
    }

    View scroll(View v) {
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        return sv;
    }

    /** Custom update URL, or "" for automatic (jsDelivr, then GitHub, then plain HTTP). */
    String updateUrl() {
        String u = prefs.getString(PREF_UPDATE_URL, "").trim();
        return u.equals(Updater.OLD_DEFAULT_URL) ? "" : u;
    }

    String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }


    int[] fontPick; // choice in the open settings dialog

    /** List of fonts under the button, each name drawn in its own font. */
    void pickFont(final int[] choice, final android.widget.Button target, final LinearLayout panel) {
        togglePanel(panel, new Runnable() { public void run() {
            View[] rows = new View[Fonts.LIST.length];
            for (int i = 0; i < rows.length; i++) {
                final int k = i;
                final Typeface tf = Fonts.load(MainActivity.this, i)[0];
                rows[i] = choiceRow(Fonts.LIST[i][1], tf, i == choice[0], new View.OnClickListener() { public void onClick(View v) {
                    choice[0] = k;
                    target.setText(Fonts.LIST[k][1]);
                    target.setTypeface(tf);
                    panel.setVisibility(View.GONE);
                } });
            }
            fillPanel(panel, rows);
        } });
    }

    /** A SeekBar kept in sync with a number field, both ways. Typed values outside min..max are allowed. */
    android.widget.SeekBar slider(final EditText field, final int min, final int max) {
        final android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(max - min);
        whiteSlider(sb);
        final boolean[] syncing = { false };
        Runnable fromField = new Runnable() { public void run() {
            try {
                int v = Integer.parseInt(field.getText().toString().trim());
                syncing[0] = true;
                sb.setProgress(Math.max(min, Math.min(max, v)) - min);
                syncing[0] = false;
            } catch (NumberFormatException ignored) { }
        } };
        fromField.run();
        final Runnable ff = fromField;
        field.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            public void onTextChanged(CharSequence c, int a, int b, int d) { }
            public void afterTextChanged(android.text.Editable e) { if (!syncing[0]) ff.run(); }
        });
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar b, int p, boolean fromUser) {
                if (!fromUser || syncing[0]) return;
                syncing[0] = true;
                field.setText(String.valueOf(min + p));
                syncing[0] = false;
            }
            public void onStartTrackingTouch(android.widget.SeekBar b) { }
            public void onStopTrackingTouch(android.widget.SeekBar b) { }
        });
        return sb;
    }

    /** White instead of Holo blue: the filled part of the line and the knob; the grey track stays. */
    static void whiteSlider(android.widget.SeekBar sb) {
        android.graphics.PorterDuff.Mode in = android.graphics.PorterDuff.Mode.SRC_IN;
        android.graphics.drawable.Drawable pd = sb.getProgressDrawable();
        if (pd != null) {
            pd = pd.mutate(); // the theme's drawable is shared; tint only this one
            android.graphics.drawable.Drawable fill = pd instanceof android.graphics.drawable.LayerDrawable
                    ? ((android.graphics.drawable.LayerDrawable) pd).findDrawableByLayerId(android.R.id.progress) : null;
            (fill != null ? fill : pd).setColorFilter(C_TEXT, in);
        }
        if (Build.VERSION.SDK_INT >= 16 && sb.getThumb() != null) sb.getThumb().mutate().setColorFilter(C_TEXT, in);
    }

    /** Slider + number field side by side. */
    View sliderRow(EditText field, int min, int max) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(slider(field, min, max), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(field, new LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    // ------------------------------------------------------------------
    // Full-screen settings: sidebar of sections, big controls, X = save & close
    // ------------------------------------------------------------------
    android.widget.FrameLayout settingsScreen;

    boolean settingsOpen() { return settingsScreen != null; }

    static final long SETTINGS_IDLE_MS = 5 * 60 * 1000;
    /** Nothing touched in settings for 5 minutes: back to the live screen (the settings are already saved). */
    final Runnable settingsIdle = new Runnable() { public void run() {
        if (!settingsOpen()) return;
        if (settingsSave != null) settingsSave.run(); // applies what needs it, like X
        if (settingsOpen()) closeSettings();
        Diag.log("SETTINGS", "closed after 5 minutes without a touch");
    } };

    void touchSettings() {
        ui.removeCallbacks(settingsIdle);
        if (settingsOpen()) ui.postDelayed(settingsIdle, SETTINGS_IDLE_MS);
    }

    void closeSettings() {
        flushAutosave(); // nothing is lost, whoever closes the settings (Leave kiosk, Update now, …)
        settingsAutosave = null;
        ui.removeCallbacks(settingsIdle);
        boolean wasOpen = settingsScreen != null;
        if (dimTest) stopDimTest();
        brightnessCurve = null;
        testReading = null;
        testBtn = null;
        if (settingsScreen == null) return;
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(settingsScreen.getWindowToken(), 0);
        ((ViewGroup) settingsScreen.getParent()).removeView(settingsScreen);
        settingsScreen = null;
        if (wasOpen) { extraDimLive = -1; previewing = false; ui.removeCallbacks(endPreview); applyExtraDim(dimLevelNow); }
        hideSystemBars();
    }

    /** Splits the settings controls into sections at the "section" headers and shows them full screen. */
    void openSettingsScreen(LinearLayout box, boolean admin, final Runnable save) {
        // closeSettings() clears the links to the brightness chart and test controls just built: keep them
        BrightnessCurve keepCurve = brightnessCurve;
        TextView keepReading = testReading;
        android.widget.Button keepTest = testBtn;
        closeSettings();
        brightnessCurve = keepCurve;
        testReading = keepReading;
        testBtn = keepTest;
        // sections: everything before the first header is "General" (or "Speaker" for the IP-only view)
        final java.util.List<String> names = new java.util.ArrayList<String>();
        final java.util.List<LinearLayout> pages = new java.util.ArrayList<LinearLayout>();
        java.util.List<View> children = new java.util.ArrayList<View>();
        for (int i = 0; i < box.getChildCount(); i++) children.add(box.getChildAt(i));
        box.removeAllViews();
        LinearLayout page = null;
        for (View v : children) {
            if (page == null || "section".equals(v.getTag())) {
                String title = "section".equals(v.getTag()) ? ((TextView) v).getText().toString() : (admin ? "General" : "Speaker");
                // "WAKE-UP RADIO" -> "Wake-up radio"; short abbreviations like "PIN" stay as they are
                names.add(title.length() <= 3 ? title : title.substring(0, 1) + title.substring(1).toLowerCase(Locale.getDefault()));
                page = new LinearLayout(this);
                page.setOrientation(LinearLayout.VERTICAL);
                pages.add(page);
                TextView h = new TextView(this);
                h.setText(names.get(names.size() - 1));
                h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
                h.setTypeface(Fonts.bold);
                h.setTextColor(C_TEXT);
                h.setPadding(0, 0, 0, dp(12));
                h.setTag("keep"); // styleSettings must not shrink the page title to body text
                page.addView(h);
                if ("section".equals(v.getTag())) continue;
            }
            page.addView(v);
        }
        for (LinearLayout pg : pages) styleSettings(pg);

        final SafeFrame screen = new SafeFrame(this);
        screen.onError = new SafeFrame.OnError() { public void onError(Throwable t) { settingsFailed(t); } };
        screen.setBackgroundColor(C_BG);
        screen.setClickable(true); // nothing underneath reacts
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        // sidebar
        final LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(dp(12), dp(12), dp(12), dp(12));
        final android.widget.ScrollView content = new android.widget.ScrollView(this);
        content.setFillViewport(true);
        final LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(dp(28), dp(20), dp(96), dp(40)); // right padding leaves room for the X
        holder.setFocusableInTouchMode(true); // keeps the keyboard closed until a field is tapped
        content.addView(holder);
        final java.util.List<TextView> items = new java.util.ArrayList<TextView>();
        for (int i = 0; i < names.size(); i++) {
            final int idx = i;
            TextView it = sideItem(names.get(i));
            it.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                holder.removeAllViews();
                holder.addView(pages.get(idx));
                content.scrollTo(0, 0);
                for (int k = 0; k < items.size(); k++) {
                    items.get(k).setTextColor(k == idx ? C_BG : C_TEXT);
                    items.get(k).setBackgroundDrawable(roundedBg(k == idx ? C_ACCENT : 0x00000000));
                }
            } });
            items.add(it);
            side.addView(it);
        }
        View spacer = new View(this);
        side.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1));
        if (admin) {
            TextView leave = sideItem("Leave kiosk");
            leave.setTextColor(C_DIM);
            leave.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeSettings(); leaveKiosk(); } });
            side.addView(leave);
        }
        android.widget.ScrollView sideScroll = new android.widget.ScrollView(this);
        sideScroll.setFillViewport(true);
        sideScroll.addView(side);
        sideScroll.setBackgroundColor(0xFF141414);
        body.addView(sideScroll, new LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.MATCH_PARENT));
        body.addView(content, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        screen.addView(body, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // X: always visible in the top-right corner; closes (everything is already saved) and applies
        Btn x = new Btn(this);
        x.label = "\u2715";
        x.textSize = 30;
        x.bold = false;
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { save.run(); } });
        android.widget.FrameLayout.LayoutParams xl = new android.widget.FrameLayout.LayoutParams(dp(80), dp(80));
        xl.gravity = Gravity.TOP | Gravity.RIGHT;
        screen.addView(x, xl);

        settingsScreen = screen;
        settingsSave = save;
        ((ViewGroup) contentRoot).addView(screen, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (dimOverlay != null) dimOverlay.bringToFront(); // the extra dim covers settings too (to see it while testing)
        showFirstPage = new Runnable() { public void run() { items.get(0).performClick(); } };
        items.get(0).performClick();
        holder.requestFocus();
        touchSettings(); // start the 5-minute idle timer
    }

    Runnable settingsSave;
    Runnable showFirstPage; // switches the open settings to their first page

    TextView sideItem(String name) {
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(Fonts.bold);
        t.setTextColor(C_TEXT);
        t.setMinHeight(dp(64));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), 0, dp(12), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    android.graphics.drawable.GradientDrawable roundedBg(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(12));
        return g;
    }

    final java.util.Set<View> autosaveFields = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<View, Boolean>());

    /** Big, app-styled controls: applied to every view of a settings page. */
    void styleSettings(View v) {
        if ("keep".equals(v.getTag())) return; // views with their own style (info boxes)
        if (v instanceof CheckBox) {
            CheckBox c = (CheckBox) v;
            c.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
            c.setTextColor(C_TEXT);
            c.setTypeface(Fonts.regular);
            c.setButtonDrawable(new CheckDrawable(getResources().getDisplayMetrics().density, C_TEXT, C_ACCENT));
            c.setMinHeight(dp(64));
            c.setPadding(c.getPaddingLeft() + dp(8), dp(10), 0, dp(10));
        } else if (v instanceof EditText) {
            EditText e = (EditText) v;
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            e.setTextColor(C_TEXT);
            e.setHintTextColor(C_DIM);
            e.setTypeface(Fonts.regular);
            e.setMinHeight(dp(64));
            if (autosaveFields.add(e)) { // typing saves too (one listener per field)
                e.addTextChangedListener(new android.text.TextWatcher() {
                    public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
                    public void onTextChanged(CharSequence c, int a, int b, int d) { }
                    public void afterTextChanged(android.text.Editable ed) { autosaveSettings(); }
                });
            }
        } else if (v instanceof android.widget.Button) {
            android.widget.Button b = (android.widget.Button) v;
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
            b.setTextColor(C_TEXT);
            b.setTypeface(Fonts.bold);
            b.setAllCaps(false);
            b.setMinHeight(dp(68));
            b.setPadding(dp(20), dp(12), dp(20), dp(12));
            b.setBackgroundDrawable(roundedBg(0xFF2A2A2A));
            ViewGroup.LayoutParams lp0 = b.getLayoutParams();
            if (lp0 == null || lp0 instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams lp = lp0 == null
                        ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        : (LinearLayout.LayoutParams) lp0;
                lp.topMargin = dp(8);
                lp.bottomMargin = dp(8);
                if (lp.leftMargin == 0 && lp0 != null && lp.width == ViewGroup.LayoutParams.WRAP_CONTENT) lp.leftMargin = dp(10);
                b.setLayoutParams(lp);
            }
        } else if (v instanceof android.widget.SeekBar) {
            v.setMinimumHeight(dp(64));
            v.setPadding(dp(24), dp(20), dp(24), dp(20));
        } else if (v instanceof TextView) {
            TextView t = (TextView) v;
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
            t.setTextColor(C_GRAY);
            t.setTypeface(Fonts.regular);
            t.setPadding(t.getPaddingLeft(), Math.max(t.getPaddingTop(), dp(14)), t.getPaddingRight(), t.getPaddingBottom());
        }
        if (v instanceof ViewGroup && !(v instanceof android.widget.AdapterView)) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) styleSettings(g.getChildAt(i));
        }
    }

    /** Everything useful for a remote diagnosis on one screen (photo-friendly). */
    String diagnosticsText() {
        StringBuilder sb = new StringBuilder();
        sb.append("App ").append(versionName()).append(" \u00b7 Android ").append(Build.VERSION.RELEASE)
          .append(" \u00b7 ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("Speaker ").append(ip()).append(connected ? " connected" : " NOT connected")
          .append(", input ").append(input).append(", power ").append(powerOn ? "on" : "standby")
          .append(", volume ").append(volume).append('/').append(maxVolume).append('\n');
        sb.append("Push events: ").append(lastEventAt == 0 ? "none received" : "last " + (System.currentTimeMillis() - lastEventAt) / 1000 + " s ago").append('\n');
        sb.append(healthText()).append('\n').append(lightText()).append("\n\n");
        sb.append(Diag.text());
        return sb.toString();
    }

    TextView sectionHeader(String title) {
        TextView t = new TextView(this);
        t.setTag("section"); // starts a new section in the settings sidebar
        t.setText(title);
        t.setTextColor(0xFF33B5E5);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(18), 0, dp(4));
        return t;
    }

    static int intOf(EditText f, int min, int max, int def) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(f.getText().toString().trim()))); }
        catch (NumberFormatException e) { return def; }
    }

    void info(String title, String msg) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    void toast(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); }

    void checkForUpdates(boolean manual) { checkForUpdates(manual, null, null); }

    /** btn (optional): the button that started the check; it shows the progress instead of a toast. */
    void checkForUpdates(final boolean manual, final android.widget.Button btn, final LinearLayout panel) {
        if (updateBusy) return;
        updateBusy = true;
        lastUpdateCheck = System.currentTimeMillis();
        final String url = updateUrl();
        final CharSequence btnText = btn != null ? btn.getText() : null;
        if (btn != null) { btn.setText("Checking for updates\u2026"); btn.setEnabled(false); }
        else if (manual) toast("Checking for updates\u2026");
        new Thread(new Runnable() {
            public void run() {
                Updater.Info info = null;
                String err = null;
                try { info = Updater.check(MainActivity.this, url); }
                catch (Exception e) { err = e.getClass().getSimpleName() + ": " + e.getMessage(); }
                final Updater.Info fi = info;
                final String fe = err;
                ui.post(new Runnable() {
                    public void run() {
                        updateBusy = false;
                        if (btn != null) { btn.setText(btnText); btn.setEnabled(true); }
                        String before = pendingUpdate != null ? pendingUpdate.versionName : "";
                        pendingUpdate = fi != null && fi.newer ? fi : null;
                        if (fe != null) Diag.log("UPDATE", (manual ? "check" : "automatic check") + " failed: " + fe);
                        else if (pendingUpdate != null && !pendingUpdate.versionName.equals(before))
                            Diag.log("UPDATE", pendingUpdate.versionName + " available (" + pendingUpdate.source + ")");
                        render();
                        if (!manual) return;
                        if (panel != null) { // in settings: the result opens under the button
                            if (fe != null) fillPanel(panel, note("Update check failed: " + fe, C_RED));
                            else if (fi != null && fi.newer) {
                                android.widget.Button go = new android.widget.Button(MainActivity.this);
                                go.setText("Update now to " + fi.versionName);
                                go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                                    closeSettings();
                                    downloadAndInstall(fi);
                                } });
                                fillPanel(panel, note("Version " + fi.versionName + " is available (installed " + versionName() + ").", C_AMBER),
                                        go, note("Sources:" + fi.report, C_DIM));
                            }
                            else if (fi != null) fillPanel(panel, note("Up to date: no newer version (installed " + versionName() + ").", C_TEXT),
                                        note("Sources:" + fi.report, C_DIM));
                            return;
                        }
                        if (fe != null) info("Update check failed", fe);
                        else if (fi != null && fi.newer) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Update available")
                                    .setMessage("Version " + fi.versionName + " is available (installed " + versionName() + ").\n\nSources:" + fi.report)
                                    .setPositiveButton("Update now", new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface d, int w) { downloadAndInstall(fi); }
                                    })
                                    .setNegativeButton("Later", null)
                                    .show();
                        }
                        else if (fi != null) info("Up to date", "No newer version (installed " + versionName() + ")\n\nSources:" + fi.report);
                    }
                });
            }
        }).start();
    }

    void downloadAndInstall(final Updater.Info info) {
        if (updateBusy) return;
        updateBusy = true;
        updateText.setText("Downloading\u2026");
        new Thread(new Runnable() {
            public void run() {
                java.io.File f = null;
                String err = null;
                try { f = Updater.download(MainActivity.this, info); }
                catch (Exception e) { err = e.getClass().getSimpleName() + ": " + e.getMessage(); }
                final java.io.File ff = f;
                final String fe = err;
                ui.post(new Runnable() {
                    public void run() {
                        updateBusy = false;
                        updateText.setText("Update " + info.versionName);
                        if (fe != null) { toast("Download failed: " + fe); Diag.log("UPDATE", "download failed: " + fe); return; }
                        Diag.log("UPDATE", "downloaded " + info.versionName + ", installer opened");
                        try { Updater.install(MainActivity.this, ff); }
                        catch (Exception e) { toast("Can't open the installer: " + e.getMessage()); }
                    }
                });
            }
        }).start();
    }

    /** Ends this process and starts the app again a moment later (AlarmManager survives the kill). */
    void hardRestart(String why) {
        Diag.log("APP", "hard restart: " + why);
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(this, 4711, i,
                    android.app.PendingIntent.FLAG_CANCEL_CURRENT);
            android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(Context.ALARM_SERVICE);
            am.set(android.app.AlarmManager.RTC, System.currentTimeMillis() + 800, pi);
        } catch (Throwable t) {
            Diag.log("APP", "restart alarm failed: " + t);
        }
        finish();
        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(0);
    }

    /**
     * Restarts Android. An ordinary app may not do that: it works only if the tablet is rooted
     * (su) or the app is a system app. Returns why it didn't work (when it returns at all).
     */
    String rebootTablet() {
        Diag.log("APP", "reboot requested");
        try {
            ((android.os.PowerManager) getSystemService(POWER_SERVICE)).reboot(null);
        } catch (Throwable t) { /* SecurityException: not a system app */ }
        try {
            Process p = Runtime.getRuntime().exec(new String[] { "su", "-c", "reboot" });
            long end = System.currentTimeMillis() + 20000; // time to answer a root prompt
            while (System.currentTimeMillis() < end) {
                try { int code = p.exitValue(); Diag.log("APP", "su reboot exit " + code); break; }
                catch (IllegalThreadStateException running) { Thread.sleep(300); }
            }
            p.destroy();
        } catch (Throwable t) {
            Diag.log("APP", "reboot: " + t);
        }
        return "The tablet didn't restart: Android lets an app do this only on a rooted tablet. "
                + "Instead: hold the power button \u2192 Power off, then switch it on. "
                + "\u201cKill and restart the app\u201d above fixes most problems too.";
    }

    /** Erases every setting (back to a fresh install) and restarts. */
    void hardReset() {
        ui.removeCallbacks(runAutosave);
        autosavePending = false;
        settingsAutosave = null; // closeSettings must not save the old values back
        closeSettings();
        prefs.edit().clear().commit();
        hardRestart("hard reset, all settings erased");
    }

    /** Opens this app's system page, where "Clear defaults" stops it being the Home app. */
    void leaveKiosk() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------
    void togglePower() {
        powerOn = !powerOn;
        powerTarget = powerOn;
        powerChangedAt = System.currentTimeMillis();
        render();
        send(powerOn ? "main/setPower?power=on" : "main/setPower?power=standby", true);
    }

    void selectInput(int idx) {
        if (!"spotify".equals(SRC_ID[idx])) cancelSpotify();
        // the Radio tab while already on Radio: pick a station
        if ("net_radio".equals(SRC_ID[idx]) && "net_radio".equals(input) && connected && powerOn) { showStationPicker(); return; }
        // the Spotify tab: pick Liked Songs or a playlist (when the tablet is connected to Spotify)
        if ("spotify".equals(SRC_ID[idx]) && Spotify.connected()) {
            showSpotifyPicker();
            if ("spotify".equals(input) && powerOn) return;
        }
        long now = System.currentTimeMillis();
        if (!powerOn) {
            powerOn = true; powerTarget = true; powerChangedAt = now;
            send("main/setPower?power=on", false);
        }
        if (!SRC_ID[idx].equals(input)) { inputChangedAt = now; track = ""; artist = ""; album = ""; playback = ""; }
        input = SRC_ID[idx];
        render();
        send("main/setInput?input=" + SRC_ID[idx], true);
    }

    /** Highest volume (speaker steps) the tablet may set. */
    int volumeLimit() {
        int maxv = maxVolume > 0 ? maxVolume : 100;
        return Math.max(1, Math.round(maxv * prefs.getInt(PREF_VOL_LIMIT, 100) / 100f));
    }

    void changeVolume(int delta) {
        wakeRampActive = false; // the user takes over from a running wake-up ramp
        int maxv = maxVolume > 0 ? maxVolume : 100;
        int lim = volumeLimit();
        int v = Math.max(0, Math.min(lim, volume + delta));
        if (volume > lim && delta < 0) v = Math.max(0, volume + delta); // above the limit (set elsewhere): allow going down
        volume = v;
        // follower: only a short hold so the bar doesn't jump while −/+ is held
        volumeHoldUntil = System.currentTimeMillis() + (follower() ? 600 : 2500);
        flash("Volume " + v + (v == maxv ? " \u00b7 max" : (v == lim && delta > 0 ? " \u00b7 limit" : "")) + (mute ? " \u00b7 muted" : ""),
                mute ? C_AMBER : C_TEXT, 1500);
        // coalesce: only the latest value is sent
        if (pendingVolume.getAndSet(v) < 0) {
            net.execute(new Runnable() {
                public void run() {
                    int val = pendingVolume.getAndSet(-1);
                    if (val >= 0) request("main/setVolume?volume=" + val);
                }
            });
        }
    }

    void send(final String path, final boolean thenPoll) {
        final String ipNow = ip();
        if (TextUtils.isEmpty(ipNow)) return;
        net.execute(new Runnable() {
            public void run() {
                final boolean ok = request(path) != null;
                ui.post(new Runnable() {
                    public void run() {
                        if (ok) { connected = true; failStreak = 0; }
                        else noteFailure();
                        everPolled = true;
                        render();
                        if (thenPoll) ui.postDelayed(new Runnable() { public void run() { poll(); } }, 250);
                    }
                });
            }
        });
    }

    void poll() {
        final String ipNow = ip();
        if (TextUtils.isEmpty(ipNow)) { render(); return; }
        if (!polling.compareAndSet(false, true)) return;
        net.execute(new Runnable() {
            public void run() {
                final String st = requestRetry("main/getStatus");
                String pi = null;
                try {
                    if (st != null && "on".equals(new JSONObject(st).optString("power"))) pi = requestRetry("netusb/getPlayInfo");
                } catch (Exception ignored) { }
                final String playInfo = pi;
                polling.set(false);
                ui.post(new Runnable() {
                    public void run() { applyPoll(st, playInfo); }
                });
            }
        });
    }

    void applyPoll(String st, String pi) {
        everPolled = true;
        if (st == null) {
            // one lost check isn't a disconnect: keep the screen until several fail in a row
            noteFailure();
            render();
            return;
        }
        if (!connected && everPolledOnce) Diag.log("CONNECTION", "restored");
        everPolledOnce = true;
        connected = true;
        failStreak = 0;
        rememberSpeaker();
        if (st != null) {
            try {
                JSONObject j = new JSONObject(st);
                if (j.optInt("response_code", 0) == 0) {
                    boolean polledOn = "on".equals(j.optString("power"));
                    // right after a power change the speaker may still report the old state
                    if (follower() || System.currentTimeMillis() - powerChangedAt > SETTLE_MS || polledOn == powerTarget) powerOn = polledOn;
                    maxVolume = j.optInt("max_volume", maxVolume);
                    if (System.currentTimeMillis() > volumeHoldUntil && pendingVolume.get() < 0)
                        volume = j.optInt("volume", volume);
                    mute = j.optBoolean("mute", mute);
                    String polledInput = j.optString("input", input);
                    if (follower() || System.currentTimeMillis() - inputChangedAt > SETTLE_MS || polledInput.equals(input)) input = polledInput;
                }
            } catch (Exception ignored) { }
        }
        if (!powerOn) { playing = false; playback = ""; track = ""; artist = ""; }
        else if (pi != null) {
            try {
                JSONObject j = new JSONObject(pi);
                String pb = j.optString("playback");
                playback = pb;
                playing = "play".equals(pb);
                String sh = j.optString("shuffle", "");
                if (sh.length() > 0) shuffle = !"off".equals(sh);
                String rp = j.optString("repeat", "");
                if (rp.length() > 0) repeatMode = rp;
                if ("play".equals(pb) || "pause".equals(pb)) {
                    track = j.optString("track", "");
                    artist = j.optString("artist", "");
                    album = j.optString("album", "");
                    updateArt(j.optString("albumart_url", ""));
                } else {
                    track = "";
                    // stopped radio: keep the station name for "Stopped" text
                    if (!"net_radio".equals(input)) { artist = ""; album = ""; }
                }
            } catch (Exception ignored) { }
        }
        noteActivityFromStatus();
        render();
    }

    /** Blocking GET on the worker thread. Returns the body, or null on failure. */
    volatile String lastNetError = "";

    // ------------------------------------------------------------------
    // Speaker discovery and push events
    // ------------------------------------------------------------------
    Events events;
    boolean everPolledOnce;
    volatile long lastEventAt;
    boolean speakerChecked;
    long lastFollowAt;

    /** Once per IP: store the speaker's device id, so it can be found again if its IP changes. */
    void rememberSpeaker() {
        if (speakerChecked) return;
        speakerChecked = true;
        final String ipNow = ip();
        new Thread(new Runnable() { public void run() {
            Discovery.Speaker sp = Discovery.info(ipNow);
            if (sp != null && sp.deviceId.length() > 0) prefs.edit().putString(PREF_DEVICE_ID, sp.deviceId).commit();
        } }).start();
    }

    /** Speaker unreachable: look for the same device id on the network and switch to its new IP. */
    void followSpeaker() {
        final String id = prefs.getString(PREF_DEVICE_ID, "");
        if (id.length() == 0 || System.currentTimeMillis() - lastFollowAt < 60000) return;
        lastFollowAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            for (final Discovery.Speaker sp : Discovery.search(MainActivity.this)) {
                if (id.equals(sp.deviceId) && !sp.ip.equals(ip())) {
                    ui.post(new Runnable() { public void run() {
                        prefs.edit().putString(PREF_IP, sp.ip).commit();
                        everPolled = false; failStreak = 0; speakerChecked = true;
                        toast("Speaker found at its new address " + sp.ip);
                        Diag.log("SPEAKER", "found at new address " + sp.ip);
                        render();
                        poll();
                    } });
                    return;
                }
            }
        } }).start();
    }

    /** Settings button: search the Wi-Fi and let the user pick a speaker. */
    void findSpeakers(final android.widget.Button btn, final EditText ipEdit, final LinearLayout panel) {
        final CharSequence label = btn.getText();
        btn.setText("Searching\u2026 (up to 10 s)");
        btn.setEnabled(false);
        new Thread(new Runnable() { public void run() {
            final java.util.List<Discovery.Speaker> list = Discovery.search(MainActivity.this);
            ui.post(new Runnable() { public void run() {
                btn.setText(label);
                btn.setEnabled(true);
                if (list.isEmpty()) {
                    fillPanel(panel, note("No MusicCast speaker answered on this Wi-Fi. Check that the speaker is on "
                            + "and on the same network as the tablet, or type its IP address.", C_AMBER));
                    return;
                }
                java.util.List<View> rows = new java.util.ArrayList<View>();
                rows.add(note("Speakers on this Wi-Fi \u2013 tap one to use it:", C_GRAY));
                String cur = ipEdit.getText().toString().trim();
                for (final Discovery.Speaker sp : list) {
                    rows.add(choiceRow(sp.toString(), null, sp.ip.equals(cur), new View.OnClickListener() { public void onClick(View v) {
                        ipEdit.setText(sp.ip);
                        if (sp.deviceId.length() > 0) prefs.edit().putString(PREF_DEVICE_ID, sp.deviceId).commit();
                        panel.setVisibility(View.GONE);
                    } }));
                }
                fillPanel(panel, rows.toArray(new View[0]));
            } });
        } }).start();
    }

    // ------------------------------------------------------------------
    // Auto-dim from room light
    // ------------------------------------------------------------------
    View contentRoot;
    AutoDim autoDim;
    String lightSource;
    float lightValue = -1;
    boolean night;

    void startAutoDim() {
        if (autoDim == null) return;
        autoDim.stop();
        if (prefs.getBoolean(PREF_AUTODIM, true)) autoDim.start(dimSource(), false);
        else clearAutoBrightness();
    }

    float smoothedLight = -1, lastLevel = -1;
    BrightnessCurve brightnessCurve; // the chart in open settings, for the live room-light marker

    /** "sensor" or "camera": the chosen room-light source (default: the sensor if the tablet has one). */
    String dimSource() {
        String def = autoDim == null || autoDim.hasSensor() ? "sensor" : "camera";
        return prefs.getString(PREF_DIM_SOURCE, def);
    }

    // ---- brightness test: live readings for 60 s, screen follows the (unsaved) curve ----
    boolean dimTest;
    String testSource = "sensor";
    long testEnds;
    TextView testReading;
    android.widget.Button testBtn;

    final Runnable testTick = new Runnable() { public void run() {
        long left = (testEnds - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) { stopDimTest(); return; }
        if (testBtn != null) testBtn.setText("Stop \u00b7 " + left + " s");
        ui.postDelayed(this, 1000);
    } };

    void startDimTest(String src) {
        testSource = src;
        if (autoDim.source(src) == null) { flash("No " + ("camera".equals(src) ? "camera" : "light sensor") + " on this tablet", C_DIM, 2000); return; }
        dimTest = true;
        testEnds = System.currentTimeMillis() + 60000;
        autoDim.start(src, true);
        Diag.log("BRIGHTNESS", "test started (" + src + ")");
        ui.removeCallbacks(testTick);
        testTick.run();
        updateTestReading();
    }

    void stopDimTest() {
        dimTest = false;
        ui.removeCallbacks(testTick);
        if (testBtn != null) testBtn.setText("Test");
        smoothedLight = -1;
        lastLevel = -1;
        startAutoDim(); // back to normal measuring with the saved settings
        updateTestReading();
    }

    void updateTestReading() {
        if (testReading == null) return;
        boolean sensor = "sensor".equals(testSource);
        String want = sensor ? AutoDim.SENSOR : AutoDim.CAMERA;
        BrightnessCurve c = brightnessCurve;
        if (lightValue < 0 || !want.equals(lightSource)) {
            testReading.setText(dimTest ? "Waiting for a\nreading\u2026" : "Room light: \u2013");
            return;
        }
        String v = Math.round(lightValue) + (sensor ? " lux" : " / 255");
        testReading.setText((dimTest ? "Live: " : "Room: ") + v
                + (c != null ? "\nScreen: " + Math.round(c.valueAt(lightValue)) + " %" : ""));
    }

    /** What to set in the tablet's own settings so they don't clash with auto brightness here. */
    String brightnessAdvice() {
        return "This tablet (" + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + ") "
                + (autoDim.hasSensor() ? "has a light sensor."
                          : (autoDim.hasCamera() ? "has no light sensor, so use the front camera (a reading once a minute)."
                                                 : "has no light sensor and no usable camera, so auto brightness can't work here."))
                + "\n\n\u2022 While this app is on screen, its brightness overrides Android's own, including Android's "
                + "automatic brightness, so the two don't fight."
                + "\n\u2022 Recommended: Android Settings \u2192 Display \u2192 Brightness: untick \u201cAutomatic brightness\u201d and "
                + "set the slider to about 50 %. That level is used for Android's own screens (settings, app installer) "
                + "and here when \u201cAdjust the screen brightness\u201d is off."
                + "\n\u2022 Display \u2192 Sleep: any value; the app keeps the screen on (General \u2192 Keep screen on)."
                + "\n\u2022 Display \u2192 Daydream: off."
                + "\n\u2022 If the tablet has a battery or power-saving mode that limits brightness, turn it off, "
                + "otherwise the maximum here may not be reached.";
    }

    // ---- inline panels: what used to be pop-ups opens right on the settings page ----
    LinearLayout inlinePanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setVisibility(View.GONE);
        p.setPadding(dp(8), 0, 0, dp(8));
        return p;
    }

    void fillPanel(LinearLayout p, View... views) {
        p.removeAllViews();
        for (View v : views) if (v != null) p.addView(v);
        styleSettings(p);
        p.setVisibility(View.VISIBLE);
    }

    void togglePanel(LinearLayout p, Runnable fill) {
        if (p.getVisibility() == View.VISIBLE) { p.setVisibility(View.GONE); return; }
        fill.run();
    }

    TextView note(String text, int color) {
        TextView t = new TextView(this);
        t.setTag("keep");
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        t.setTypeface(Fonts.regular);
        t.setTextColor(color);
        t.setLineSpacing(dp(3), 1f);
        t.setPadding(0, dp(10), 0, dp(10));
        return t;
    }

    /** One tappable line in an inline list; the current choice is highlighted. */
    TextView choiceRow(String text, Typeface tf, boolean selected, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setTag("keep");
        t.setText((selected ? "\u2713  " : "     ") + text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(tf != null ? tf : Fonts.regular);
        t.setTextColor(selected ? C_ACCENT : C_TEXT);
        t.setMinHeight(dp(60));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), dp(6), dp(16), dp(6));
        t.setBackgroundDrawable(roundedBg(selected ? 0xFF262626 : 0xFF181818));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    /** Big HH:MM with − / + for hours and minutes (5-minute steps), instead of a time-picker pop-up. */
    View timeRow(final int[] minutes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final TextView hh = new TextView(this), mm = new TextView(this), colon = new TextView(this);
        for (TextView t : new TextView[] { hh, mm, colon }) {
            t.setTag("keep");
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
            t.setTypeface(Fonts.bold);
            t.setTextColor(C_TEXT);
            t.setGravity(Gravity.CENTER);
        }
        colon.setText(":");
        final Runnable show = new Runnable() { public void run() {
            hh.setText(String.format(Locale.US, "%02d", minutes[0] / 60));
            mm.setText(String.format(Locale.US, "%02d", minutes[0] % 60));
        } };
        show.run();
        int[] steps = { -60, 60, -5, 5 };
        android.widget.Button[] b = new android.widget.Button[4];
        for (int i = 0; i < 4; i++) {
            final int st = steps[i];
            b[i] = new android.widget.Button(this);
            b[i].setText(st < 0 ? "\u2212" : "+");
            b[i].setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                int m = minutes[0];
                if (Math.abs(st) == 5) m = (m / 5) * 5 + (m % 5 != 0 && st < 0 ? 5 : 0); // snap to 5 minutes
                minutes[0] = ((m + st) % 1440 + 1440) % 1440;
                show.run();
            } });
        }
        row.addView(b[0], new LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(hh, new LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(b[1], new LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(colon, new LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(b[2], new LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(mm, new LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(b[3], new LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** A control with a round (i) button after it; tapping (i) opens the explanation below it. */
    View withInfo(View control, final String title, final String text) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(control, cl);
        TextView i = new TextView(this);
        i.setTag("keep");
        i.setText("i");
        i.setGravity(Gravity.CENTER);
        i.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        i.setTypeface(Fonts.bold);
        i.setTextColor(C_TEXT);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setStroke(dp(2), C_GRAY);
        i.setBackgroundDrawable(g);
        final TextView body = note(text, C_GRAY);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        body.setPadding(dp(16), dp(12), dp(16), dp(14));
        body.setBackgroundDrawable(roundedBg(0xFF1E1E1E));
        body.setVisibility(View.GONE);
        i.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            body.setVisibility(body.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        } });
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(44), dp(44));
        il.leftMargin = dp(10);
        row.addView(i, il);
        wrap.addView(row);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = dp(6);
        wrap.addView(body, bl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.bottomMargin = dp(6);
        wrap.setLayoutParams(rl);
        return wrap;
    }

    /** Framed info panel for settings pages (keeps its own style). */
    View infoBox(String title, String text) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(20), dp(16), dp(20), dp(18));
        b.setBackgroundDrawable(roundedBg(0xFF1E1E1E));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTag("keep");
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setTypeface(Fonts.bold);
        t.setTextColor(C_TEXT);
        b.addView(t);
        TextView x = new TextView(this);
        x.setText(text);
        x.setTag("keep");
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        x.setTypeface(Fonts.regular);
        x.setTextColor(C_GRAY);
        x.setLineSpacing(dp(3), 1f);
        x.setPadding(0, dp(8), 0, 0);
        b.addView(x);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        b.setLayoutParams(lp);
        return b;
    }

    String curveText(BrightnessCurve c) {
        String u = c.logX ? " lux" : "";
        return "Dark room: " + Math.round(c.x1) + u + " \u2192 " + Math.round(c.y1) + " %     Full light: "
                + Math.round(c.x2) + u + " \u2192 " + Math.round(c.y2) + " %"
                + (c.now >= 0 ? "     Now: " + Math.round(c.now) + u + " \u2192 " + Math.round(c.valueAt(c.now)) + " %" : "");
    }

    /** 0 = dark room, 1 = bright room, from the reading and the two reference points. */
    float lightLevel(String source, float v) {
        boolean sensor = AutoDim.SENSOR.equals(source);
        float dark = sensor ? prefs.getInt(PREF_NIGHT_LUX, 5) : prefs.getInt(PREF_NIGHT_CAM, 40);
        float bright = sensor ? prefs.getInt(PREF_BRIGHT_LUX, 300) : prefs.getInt(PREF_BRIGHT_CAM, 150);
        return lightLevelOf(sensor, v, dark, bright);
    }

    void onLight(String source, float value) {
        lightSource = source;
        lightValue = value;
        BrightnessCurve bc = brightnessCurve;
        boolean shownSrc = bc != null && settingsOpen() && (AutoDim.SENSOR.equals(source) == "sensor".equals(testSource));
        if (shownSrc) { bc.now = value; bc.invalidate(); }
        updateTestReading();
        if (dimTest) {
            // test: no smoothing, no thresholds; the screen follows the curve as it is on screen now
            if (bc != null) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = Math.max(0.01f, bc.valueAt(value) / 100f);
                getWindow().setAttributes(lp);
                applyExtraDim(bc.levelAt(value));
            }
            return;
        }
        if (!prefs.getBoolean(PREF_AUTODIM, true)) return;
        // smooth the sensor (it reports often and jumps), the camera is read once a minute anyway
        smoothedLight = AutoDim.SENSOR.equals(source) && smoothedLight >= 0 ? smoothedLight * 0.7f + value * 0.3f : value;
        float f = lightLevel(source, smoothedLight);
        if (lastLevel >= 0 && Math.abs(f - lastLevel) < 0.03f) return; // ignore tiny changes (no flicker)
        applyAutoBrightness(f);
    }

    /** Screen backlight and text brightness between the dark-room and bright-room settings. */
    void applyAutoBrightness(float f) {
        boolean dark = f < 0.1f;
        if (lastLevel < 0 || dark != night)
            Diag.log("BRIGHTNESS", "level " + Math.round(f * 100) + " % (" + lightSource + " " + Math.round(lightValue) + ")");
        night = dark;
        lastLevel = f;
        float min = prefs.getInt(PREF_NIGHT_BRIGHT, 5), max = Math.max(min, prefs.getInt(PREF_DAY_BRIGHT, 100));
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.01f, (min + f * (max - min)) / 100f);
        getWindow().setAttributes(lp);
        applyExtraDim(f);
        if (contentRoot != null && contentRoot.getAlpha() != 1f) contentRoot.animate().alpha(1f).setDuration(1500);
    }

    // ---- extra dim (black layer) ----
    static final int MAX_EXTRA_DIM = 85;
    View dimOverlay;
    int extraDimLive = -1;  // the slider's value while settings are open, -1 = use the saved one
    float dimLevelNow = 1f; // 0 = dark room, 1 = bright, as last applied

    int extraDim() { return settingsOpen() && extraDimLive >= 0 ? extraDimLive : prefs.getInt(PREF_EXTRA_DIM, 0); }

    /** Layer strength for a light level: full in a dark room, none at the bright point. */
    void applyExtraDim(float f) {
        dimLevelNow = f;
        if (dimOverlay == null || previewing) return;
        // auto brightness off: no room light to go by, so the extra dim is simply on at its set strength
        float k = prefs.getBoolean(PREF_AUTODIM, true) || dimTest ? Math.max(0f, Math.min(1f, 1f - f)) : 1f;
        dimOverlay.setAlpha(extraDim() / 100f * k);
    }

    boolean previewing;
    final Runnable endPreview = new Runnable() { public void run() { previewing = false; applyExtraDim(dimLevelNow); } };

    /** Slider moved: show the full dark-room strength for a moment. */
    void previewExtraDim() {
        if (dimOverlay == null) return;
        previewing = true;
        dimOverlay.setAlpha(extraDim() / 100f);
        ui.removeCallbacks(endPreview);
        ui.postDelayed(endPreview, 1500);
    }

    void clearAutoBrightness() {
        applyExtraDim(1f);
        night = false;
        lastLevel = -1;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; // system brightness
        getWindow().setAttributes(lp);
        if (contentRoot != null) contentRoot.animate().alpha(1f).setDuration(1500);
    }

    // ------------------------------------------------------------------
    // Album art background
    // ------------------------------------------------------------------
    android.widget.ImageView artView;
    String artUrl = "";
    boolean artReady;

    void updateArt(final String path) {
        if (path.equals(artUrl)) return;
        artUrl = path;
        artReady = false;
        artView.setImageDrawable(null);
        if (path.length() == 0 || !prefs.getBoolean(PREF_ART_BG, true)) { render(); return; }
        final String url = path.startsWith("http") ? path : "http://" + ip() + (path.startsWith("/") ? "" : "/") + path;
        new Thread(new Runnable() { public void run() {
            final android.graphics.Bitmap b = blurredArt(url);
            ui.post(new Runnable() { public void run() {
                if (!path.equals(artUrl) || b == null) return;
                artView.setImageBitmap(b);
                artReady = true;
                render();
            } });
        } }).start();
    }

    /** Downloads the cover small and blurs it cheaply: shrink to a few pixels, scale back up smoothly. */
    static android.graphics.Bitmap blurredArt(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(8000);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            byte[] data = out.toByteArray();
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
            o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / 128);
            o.inJustDecodeBounds = false;
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (b == null) return null;
            android.graphics.Bitmap tiny = android.graphics.Bitmap.createScaledBitmap(b, 16, Math.max(1, 16 * b.getHeight() / b.getWidth()), true);
            android.graphics.Bitmap mid = android.graphics.Bitmap.createScaledBitmap(tiny, 64, Math.max(1, 64 * b.getHeight() / b.getWidth()), true);
            return android.graphics.Bitmap.createScaledBitmap(mid, 256, Math.max(1, 256 * b.getHeight() / b.getWidth()), true);
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    // ------------------------------------------------------------------
    // Wake-up radio
    // ------------------------------------------------------------------
    boolean wakeRampActive;


    /** Called with every status check: fires once at the set minute. */
    void checkWake() {
        if (!prefs.getBoolean(PREF_WAKE_ON, false) || TextUtils.isEmpty(ip())) return;
        java.util.Calendar c = java.util.Calendar.getInstance();
        int minute = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
        int target = prefs.getInt(PREF_WAKE_MIN, 7 * 60);
        // fire within 5 minutes after the set time (covers a missed check), once per day
        if (minute < target || minute > target + 5) return;
        int dow = c.get(java.util.Calendar.DAY_OF_WEEK);
        if (prefs.getBoolean(PREF_WAKE_WEEKDAYS, false) && (dow == java.util.Calendar.SATURDAY || dow == java.util.Calendar.SUNDAY)) return;
        String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(c.getTime());
        if (today.equals(prefs.getString(PREF_WAKE_LAST, ""))) return;
        prefs.edit().putString(PREF_WAKE_LAST, today).commit();
        startWake();
    }

    /** Auto-off: once a night, if the speaker is still on at the set time, put it in standby. */
    // ------------------------------------------------------------------
    // Sleep: speaker off after a while without activity
    // ------------------------------------------------------------------
    long lastActivityAt = System.currentTimeMillis();
    String lastActivityKey = "";

    /** Playing, a new song, or power/source changes count as activity. */
    void noteActivityFromStatus() {
        String key = powerOn + "|" + input + "|" + track + "|" + artist;
        if (!powerOn || playing || !key.equals(lastActivityKey)) lastActivityAt = System.currentTimeMillis();
        lastActivityKey = key;
    }

    void checkSleep() {
        if (!prefs.getBoolean(PREF_SLEEP_ON, true) || !connected || !powerOn || isLineIn(input)) return;
        long idle = System.currentTimeMillis() - lastActivityAt;
        if (idle < prefs.getInt(PREF_SLEEP_MIN, 60) * 60000L) return;
        lastActivityAt = System.currentTimeMillis();
        Diag.log("SLEEP", "speaker switched off after " + idle / 60000 + " min without music or touches");
        powerOn = false; powerTarget = false; powerChangedAt = System.currentTimeMillis();
        render();
        send("main/setPower?power=standby", true);
        // plain clock: hide tabs and footer once the screen has switched to the clock
        ui.postDelayed(new Runnable() { public void run() {
            if (clockShown && !chromeHidden && !settingsOpen()) toggleChrome();
        } }, 900);
    }

    void checkAutoOff() {
        if (!prefs.getBoolean(PREF_OFF_ON, false) || !connected || !powerOn) return;
        java.util.Calendar c = java.util.Calendar.getInstance();
        int minute = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
        int target = prefs.getInt(PREF_OFF_MIN, 60);
        if (minute < target || minute > target + 5) return;
        String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(c.getTime());
        if (today.equals(prefs.getString(PREF_OFF_LAST, ""))) return;
        prefs.edit().putString(PREF_OFF_LAST, today).commit();
        powerOn = false; powerTarget = false; powerChangedAt = System.currentTimeMillis();
        render();
        send("main/setPower?power=standby", true);
        toast("Auto-off: speaker switched to standby");
        Diag.log("AUTO-OFF", "speaker switched to standby");
    }

    void startWake() {
        final int preset = prefs.getInt(PREF_WAKE_PRESET, 0);
        final int lim = volumeLimit();
        final int targetVol = Math.max(1, Math.min(lim, prefs.getInt(PREF_WAKE_VOL, 25)));
        final int rampMin = prefs.getInt(PREF_WAKE_RAMP, 3);
        final int startVol = rampMin > 0 ? Math.min(3, targetVol) : targetVol;
        powerOn = true; powerTarget = true; powerChangedAt = System.currentTimeMillis();
        render();
        net.execute(new Runnable() { public void run() {
            request("main/setPower?power=on");
            try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
            request("main/setMute?enable=false");
            request("main/setVolume?volume=" + startVol);
            request("main/setInput?input=net_radio");
            try { Thread.sleep(1500); } catch (InterruptedException e) { return; }
            if (preset > 0) request("netusb/recallPreset?zone=main&num=" + preset);
            else request("netusb/setPlayback?playback=play");
            ui.post(new Runnable() { public void run() {
                toast("Wake-up radio");
                Diag.log("WAKE-UP", "radio started" + (preset > 0 ? " (favourite " + preset + ")" : ""));
                poll();
                if (targetVol > startVol) {
                    wakeRampActive = true;
                    rampVolume(startVol, targetVol, rampMin * 60000L / (targetVol - startVol));
                }
            } });
        } });
    }

    /** Raises the volume one step at a time; stops when the user changes the volume. */
    void rampVolume(final int v, final int target, final long stepMs) {
        if (!wakeRampActive || v > target) { wakeRampActive = false; return; }
        net.execute(new Runnable() { public void run() { request("main/setVolume?volume=" + v); } });
        volume = v;
        volumeHoldUntil = System.currentTimeMillis() + 1000;
        render();
        ui.postDelayed(new Runnable() { public void run() { rampVolume(v + 1, target, stepMs); } }, stepMs);
    }

    // ------------------------------------------------------------------
    // Settings backup
    // ------------------------------------------------------------------
    java.io.File backupFile() {
        java.io.File dir = android.os.Environment.getExternalStorageDirectory();
        if (dir == null || !dir.canWrite()) dir = getExternalFilesDir(null);
        return new java.io.File(dir, "yamaremo-settings.json");
    }

    void showStatus(TextView t, String text, int color) {
        t.setText(text);
        t.setTextColor(color);
        t.setVisibility(View.VISIBLE);
    }

    void exportSettings(TextView status) {
        java.io.File f = backupFile();
        try {
            JSONObject all = new JSONObject();
            for (java.util.Map.Entry<String, ?> en : prefs.getAll().entrySet()) {
                Object v = en.getValue();
                String t = v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Float ? "f"
                        : v instanceof Long ? "l" : "s";
                all.put(en.getKey(), new JSONObject().put("t", t).put("v", v));
            }
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            out.write(new JSONObject().put("app", "yamaremo-kiosk").put("version", versionName()).put("settings", all)
                    .toString(2).getBytes("UTF-8"));
            out.close();
            showStatus(status, "Exported " + all.length() + " settings to " + f.getAbsolutePath()
                    + "\nCopy this file to keep it, or to set up another tablet (put it in the same place there and tap Import).", C_TEXT);
        } catch (Exception e) {
            showStatus(status, "Export failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), C_RED);
        }
    }

    void importSettings(TextView status) {
        java.io.File f = backupFile();
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            JSONObject all = new JSONObject(new String(out.toByteArray(), "UTF-8")).getJSONObject("settings");
            SharedPreferences.Editor e = prefs.edit();
            java.util.Iterator<String> keys = all.keys();
            int count = 0;
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject o = all.getJSONObject(k);
                String t = o.getString("t");
                if ("b".equals(t)) e.putBoolean(k, o.getBoolean("v"));
                else if ("i".equals(t)) e.putInt(k, o.getInt("v"));
                else if ("f".equals(t)) e.putFloat(k, (float) o.getDouble("v"));
                else if ("l".equals(t)) e.putLong(k, o.getLong("v"));
                else e.putString(k, o.getString("v"));
                count++;
            }
            e.commit();
            toast("Imported " + count + " settings");
            recreate();
        } catch (java.io.FileNotFoundException e) {
            showStatus(status, "Nothing to import: no backup found at " + f.getAbsolutePath(), C_AMBER);
        } catch (Exception e) {
            showStatus(status, "Import failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), C_RED);
        }
    }


    String lightText() {
        String src = autoDim == null ? null : autoDim.source(dimSource());
        if (src == null) return "Room light: the chosen " + ("camera".equals(dimSource()) ? "camera" : "light sensor") + " isn't available";
        String unit = AutoDim.SENSOR.equals(src) ? " lux" : " (camera brightness 0\u2013255)";
        return "Room light from the " + src + ": now " + (lightValue < 0 || !src.equals(lightSource) ? "\u2013" : String.valueOf(Math.round(lightValue)))
                + unit + (lastLevel >= 0 && prefs.getBoolean(PREF_AUTODIM, true)
                        ? " \u2192 screen " + Math.round(prefs.getInt(PREF_NIGHT_BRIGHT, 5) + lastLevel
                          * (Math.max(prefs.getInt(PREF_NIGHT_BRIGHT, 5), prefs.getInt(PREF_DAY_BRIGHT, 100)) - prefs.getInt(PREF_NIGHT_BRIGHT, 5))) + " %"
                        : "");
    }

    int failLimit() { return Math.max(1, prefs.getInt(PREF_FAIL_LIMIT, 3)); }

    void noteFailure() {
        failStreak++;
        worstStreak = Math.max(worstStreak, failStreak);
        lastFailAt = System.currentTimeMillis();
        if (failStreak >= failLimit()) {
            if (connected) Diag.log("CONNECTION", "lost after " + failStreak + " failed checks (" + lastNetError + ")");
            connected = false;
            followSpeaker();
        }
    }

    String healthText() {
        int t = reqTotal.get(), f = reqFailed.get();
        long mins = (System.currentTimeMillis() - startedAt) / 60000;
        String last = lastFailAt == 0 ? "never" :
                android.text.format.DateFormat.getTimeFormat(this).format(new Date(lastFailAt));
        return "Connection: " + f + " of " + t + " requests failed in the last " + mins + " min ("
                + (t > 0 ? Math.round(100f * f / t) : 0) + "%), longest run " + worstStreak
                + " failed checks in a row, last failure " + last + "."
                + (lastNetError.length() > 0 ? "\nLast error: " + lastNetError : "")
                + (presetDiag.length() > 0 ? "\n" + presetDiag : "");
    }

    /** Read-only requests are safe to repeat: retry once after a short pause. */
    String requestRetry(String path) {
        String r = request(path);
        if (r == null) {
            try { Thread.sleep(400); } catch (InterruptedException e) { return null; }
            r = request(path);
        }
        return r;
    }

    String request(String path) {
        String r = requestOnce(path);
        reqTotal.incrementAndGet();
        if (r == null) reqFailed.incrementAndGet();
        return r;
    }

    String requestOnce(String path) {
        String ipNow = ip();
        if (TextUtils.isEmpty(ipNow)) return null;
        HttpURLConnection c = null;
        try {
            URL u = new URL("http://" + ipNow + "/YamahaExtendedControl/v1/" + path);
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(6000);
            c.setUseCaches(false);
            c.setRequestProperty("Connection", "close");
            // subscribe to push events: the speaker then sends changes to Events.PORT
            c.setRequestProperty("X-AppName", "MusicCast/1.0(yamaremo)");
            c.setRequestProperty("X-AppPort", String.valueOf(Events.PORT));
            int code = c.getResponseCode();
            if (code != 200) { lastNetError = "HTTP " + code + " from the speaker"; return null; }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } catch (Exception e) {
            lastNetError = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static int color(int c) { return Color.argb(255, Color.red(c), Color.green(c), Color.blue(c)); }
}
