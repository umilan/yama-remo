package com.yamaremo.kiosk;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSensor;
import org.robolectric.shadows.ShadowSensorManager;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
public class ShotTest {
    static final String FAKE = System.getProperty("fake.dir");
    static int n = 0;

    static void state(String json) throws Exception {
        FileOutputStream o = new FileOutputStream(new File(FAKE, "state.json"));
        o.write(json.getBytes("UTF-8")); o.close();
    }

    /** Let polls (real threads, real network to the fake speaker) and animations run. */
    static void settle(double seconds) throws Exception {
        long end = System.currentTimeMillis() + (long) (seconds * 1000);
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper(250, TimeUnit.MILLISECONDS);
            Thread.sleep(60);
        }
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
    }

    static MainActivity a;

    @Test public void screens() throws Exception {
        android.content.Context ctx = RuntimeEnvironment.getApplication();
        android.provider.Settings.System.putString(ctx.getContentResolver(), android.provider.Settings.System.TIME_12_24, "24");
        ShadowSensorManager ssm = Shadow.extract(ctx.getSystemService(SensorManager.class));
        ssm.addSensor(ShadowSensor.newInstance(Sensor.TYPE_LIGHT));
        ctx.getSharedPreferences(MainActivity.PREFS, 0).edit().putString(MainActivity.PREF_IP, "127.0.0.1").commit();
        // Spotify connected (fake tokens: nothing calls Spotify here), with the Spotify tab
        ctx.getSharedPreferences(MainActivity.PREFS, 0).edit()
                .putString(MainActivity.PREF_TABS, "airplay,aux,optical,bluetooth,net_radio,spotify")
                .putString(Spotify.P_REFRESH, "fake").putString(Spotify.P_USER, "Milan")
                .putBoolean("sp_tab_added", true).commit();

        String song = "{\"power\":\"on\",\"input\":\"airplay\",\"playback\":\"play\",\"volume\":34,"
                + "\"artist\":\"Björk\",\"album\":\"Debut\",\"track\":\"Human Behaviour\"";
        state(song + "}");
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Diag.clear();
        settle(5);
        shotAwake("playing-airplay");

        // Spotify page: library, then search results
        java.util.List<String[]> lib = new java.util.ArrayList<String[]>();
        lib.add(new String[] { "\u2665  Liked Songs", Spotify.LIKED });
        for (String n : new String[] { "xmas csfr", "talklike", "G", "TE UX Summer Party", "Pohoda 2026",
                "Pohoda 2026 Official Playlist", "liked likes", "Classics", "SHARPE festival",
                "Radio_FM_2020-2024", "Radio_FM_2010-2019", "Sunday morning" })
            lib.add(new String[] { n, "spotify:playlist:x" });
        a.spotifyGrid(lib);
        settle(1);
        shot("spotify-library");
        java.util.List<String[]> res = new java.util.ArrayList<String[]>();
        res.add(new String[] { "Björk", "spotify:artist:1", "artist" });
        res.add(new String[] { "Björk Guðmundsdóttir & Tríó Guðmundar Ingólfssonar", "spotify:artist:2", "artist" });
        for (String[] t : new String[][] { { "Human Behaviour", "Björk" }, { "Army of Me", "Björk" }, { "Hyperballad", "Björk" },
                { "Jóga", "Björk" }, { "It's Oh So Quiet", "Björk" }, { "Bachelorette", "Björk" }, { "Venus as a Boy", "Björk" } })
            res.add(new String[] { t[0] + "\n" + t[1], "spotify:album:a spotify:track:t", "song" });
        a.spotifyGrid(res);
        a.spotifyQuery.setText("björk");
        settle(1);
        shot("spotify-search-results");
        a.closeSpotify();
        settle(1);

        state(song + ",\"art\":\"/art.png\"}");
        settle(5);
        shotAwake("playing-album-art-background");

        state(song + ",\"playback\":\"pause\"}");
        settle(4);
        shotAwake("paused");

        state(song + "}");
        settle(3);
        a.flashHint = "(swiping up)"; a.changeVolume(+1); a.flashHint = null;
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        shot("volume-swipe-message");
        settle(3);

        state(song + ",\"mute\":true}");
        settle(4);
        shotAwake("muted");

        state(song + "}");
        settle(14); // playback controls fade out after 10 s
        shot("controls-hidden");

        a.prefs.edit().putBoolean(MainActivity.PREF_PLAYING_CLOCK, true).commit();
        a.render(); settle(2);
        shot("playing-clock-view");
        a.prefs.edit().putBoolean(MainActivity.PREF_PLAYING_CLOCK, false).commit();
        a.render(); settle(1);

        state("{\"power\":\"on\",\"input\":\"net_radio\",\"playback\":\"play\",\"volume\":28,"
                + "\"artist\":\"Radio FM\",\"album\":\"Radio FM (Bratislava)\",\"track\":\"Daft Punk - Get Lucky\"}");
        settle(5);
        shotAwake("radio");

        state("{\"power\":\"on\",\"input\":\"aux\",\"playback\":\"stop\",\"volume\":40}");
        settle(5);
        shotAwake("aux-line-in");

        state("{\"power\":\"on\",\"input\":\"bluetooth\",\"playback\":\"stop\",\"volume\":30}");
        settle(5);
        shotAwake("bluetooth-nothing-playing");

        // extra dim: edge gesture on the right edge
        a.prefs.edit().putInt(MainActivity.PREF_EXTRA_DIM, 20).commit();
        a.gx0 = 1000; a.edgeDimStart = 20;
        a.edgeDim(60, false);
        shot("extra-dim-edge-gesture");
        a.edgeDim(-1000, true);
        settle(3);

        state("{\"power\":\"standby\",\"input\":\"airplay\",\"volume\":30}");
        settle(5);
        shot("off-clock");

        a.toggleChrome(); settle(1.5);
        shot("off-clock-plain");
        a.toggleChrome(); settle(1.5);

        state("{\"down\":true}");
        settle(16);
        shot("not-connected");

        state(song + "}");
        settle(6);

        // settings, every page
        a.onLight(AutoDim.SENSOR, 35);
        a.showSettings(true);
        settle(1.5);
        List<TextView> items = sidebarItems();
        for (int i = 0; i < items.size(); i++) {
            String name = items.get(i).getText().toString();
            items.get(i).performClick();
            settle(1);
            shotFull("settings-" + slug(name));
            if (name.equals("General")) {
                click("Tabs:"); settle(2); shotFull("settings-general-tabs-list");
                click("Tabs:");
                click(fontButtonText()); settle(1); shotFull("settings-general-font-list");
                click(fontButtonText());
            }
            if (name.equals("Brightness")) {
                clickTag("i-0"); settle(0.5); shotFull("settings-brightness-info-open");
                clickTag("i-0");
            }
            if (name.equals("Wake-up radio")) {
                click("Station:"); settle(2); shotFull("settings-wake-up-station-list");
                click("Station:");
            }
            items = sidebarItems();
        }
        a.closeSettings();
        settle(1);

        a.prefs.edit().putString(MainActivity.PREF_PIN, "1234").commit();
        a.showSettings(true);
        settle(1);
        shot("settings-pin");
        a.closeSettings();
    }

    // ---------- helpers ----------
    static String fontButtonText() { return Fonts.LIST[Fonts.index(a.prefs.getString(MainActivity.PREF_FONT, "default"))][1]; }

    static String slug(String s) { return s.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", ""); }

    static List<TextView> sidebarItems() {
        ViewGroup body = (ViewGroup) a.settingsScreen.getChildAt(0);
        ViewGroup side = (ViewGroup) ((ViewGroup) body.getChildAt(0)).getChildAt(0);
        List<TextView> r = new ArrayList<TextView>();
        for (int i = 0; i < side.getChildCount(); i++) {
            View v = side.getChildAt(i);
            if (!(v instanceof TextView)) break; // the spacer before Cancel / Leave kiosk
            r.add((TextView) v);
        }
        return r;
    }

    static ScrollView content() {
        ViewGroup body = (ViewGroup) a.settingsScreen.getChildAt(0);
        return (ScrollView) body.getChildAt(1);
    }

    static View find(View v, String prefix) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().startsWith(prefix) && v.hasOnClickListeners()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), prefix);
            if (f != null) return f;
        }
        return null;
    }

    static void click(String prefix) {
        View v = find(content(), prefix);
        if (v != null) v.performClick(); else System.out.println("not found: " + prefix);
    }

    /** The k-th round (i) button on the page. */
    static void clickTag(String tag) {
        int k = Integer.parseInt(tag.substring(2));
        List<View> is = new ArrayList<View>();
        collectInfo(content(), is);
        if (k < is.size()) is.get(k).performClick();
    }

    static void collectInfo(View v, List<View> out) {
        if (v instanceof TextView && "i".equals(((TextView) v).getText().toString()) && v.hasOnClickListeners()) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collectInfo(((ViewGroup) v).getChildAt(i), out);
    }

    static void shot(String name) throws Exception { render(name, 600); }

    /** Playing screen with its playback controls showing (they fade out after 10 s without a touch). */
    static void shotAwake(String name) throws Exception {
        a.wakeTransport();
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        render(name, 600);
    }

    /** Settings page at its full length (taller than the screen when the page scrolls). */
    static void shotFull(String name) throws Exception {
        View root = a.getWindow().getDecorView();
        layout(root, 600);
        ScrollView sv = content();
        int extra = Math.max(0, sv.getChildAt(0).getHeight() - sv.getHeight());
        render(name, 600 + extra);
        layout(root, 600);
    }

    static void layout(View v, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(1024, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1024, h);
    }

    static void render(String name, int h) throws Exception {
        View v = a.getWindow().getDecorView();
        layout(v, h);
        layout(v, h); // second pass: views that size their text to the space they got
        Bitmap b = Bitmap.createBitmap(1024, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        File d = new File(System.getProperty("shots.dir")); d.mkdirs();
        FileOutputStream o = new FileOutputStream(new File(d, String.format("%02d-%s.png", ++n, name)));
        b.compress(Bitmap.CompressFormat.PNG, 100, o); o.close();
        System.out.println("shot " + name + " " + h);
    }
}
