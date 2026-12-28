package com.yamaremo.kiosk;

import static com.yamaremo.kiosk.TextLogic.*;

/** Plain-Java tests for TextLogic (no JUnit needed). Run: android/run-tests.sh */
public class TextLogicTest {
    static int run, failed;

    static void eq(String what, Object expected, Object actual) {
        run++;
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) { failed++; System.out.println("FAIL " + what + ": expected [" + expected + "] got [" + actual + "]"); }
    }

    static void split(String in, String artist, String song) {
        String[] r = splitArtistSong(in);
        eq("split artist of " + in, artist, r[0]);
        eq("split song of " + in, song, r[1]);
    }

    public static void main(String[] a) {
        // radio "Artist - Song"
        split("Björk - Human Behaviour", "Björk", "Human Behaviour");
        split("Elán – Voda, čo ma drží nad vodou", "Elán", "Voda, čo ma drží nad vodou");
        split("AC/DC - Back In Black - Live", "AC/DC", "Back In Black - Live");
        split("Jay-Z - Empire State of Mind", "Jay-Z", "Empire State of Mind");
        split("Gabriels-Blood On My Hands", "Gabriels", "Blood On My Hands");
        split("Jay-Z", "", "Jay-Z");
        split("Twenty-One Pilots-Heathens", "", "Twenty-One Pilots-Heathens");
        split("Radio Expres", "", "Radio Expres");
        split("Song only -", "", "Song only -");
        split(null, "", "");

        // station names
        eq("strip location", "Rádio_FM", stripLocation("Rádio_FM (Bratislava/Slovak)"));
        eq("strip brackets", "Europa 2", stripLocation("Europa 2 [Slovakia]"));
        eq("keep inner brackets", "Jazz (Live) FM", stripLocation("Jazz (Live) FM"));
        eq("keep if only brackets", "(Only brackets)", stripLocation("(Only brackets)"));
        eq("norm", "rádio fm", norm("Rádio_FM (Bratislava/Slovak)"));
        eq("norm punctuation", "fun radio", norm("* Fun Radio! *"));

        // placeholder titles
        eq("hasText dash", false, hasText("-"));
        eq("hasText dots", false, hasText("..."));
        eq("hasText null", false, hasText(null));
        eq("hasText word", true, hasText("Whispers"));

        // IP validation
        eq("ip ok", true, validIp("192.168.1.13"));
        eq("ip 3 parts", false, validIp("192.168.13"));
        eq("ip > 255", false, validIp("192.168.1.300"));
        eq("ip empty part", false, validIp("192.168..13"));
        eq("ip empty", false, validIp(""));
        eq("host name", true, validIp("nx-n500.local"));

        // misc
        eq("hhmm", "07:05", hhmm(7 * 60 + 5));
        eq("hhmm midnight", "00:00", hhmm(0));
        eq("line-in aux", true, isLineIn("aux"));
        eq("line-in radio", false, isLineIn("net_radio"));
        eq("tab label radio", "Radio", tabLabel("net_radio"));
        eq("tab label spotify", "Spotify", tabLabel("spotify"));
        eq("tab label unknown", "Some input", tabLabel("some_input"));
        eq("tabs summary", "AirPlay, Radio", tabsSummary("airplay,net_radio"));

        // auto brightness level
        eq("light camera dark", 0f, lightLevelOf(false, 20, 40, 150));
        eq("light camera bright", 1f, lightLevelOf(false, 200, 40, 150));
        eq("light camera middle", 0.5f, lightLevelOf(false, 95, 40, 150));
        eq("light lux at dark point", 0f, lightLevelOf(true, 5, 5, 300));
        eq("light lux at bright point", 1f, lightLevelOf(true, 300, 5, 300));
        eq("light lux log middle", true, Math.abs(lightLevelOf(true, 40, 5, 300) - 0.5f) < 0.05f);
        eq("light bad points", 1f, lightLevelOf(false, 50, 40, 40));

        // spotify helpers
        eq("unchunk", "Wikipedia", new String(unchunk("4\r\nWiki\r\n5;x=1\r\npedia\r\n0\r\n\r\n".getBytes())));
        eq("unchunk empty", "", new String(unchunk("0\r\n\r\n".getBytes())));
        eq("b64url 1", "Zg", base64Url("f".getBytes()));
        eq("b64url 2", "Zm8", base64Url("fo".getBytes()));
        eq("b64url 3", "Zm9v", base64Url("foo".getBytes()));
        eq("b64url url-safe", "-_8", base64Url(new byte[] { (byte) 0xfb, (byte) 0xff }));
        try {
            // RFC 7636 appendix B example
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk".getBytes("US-ASCII"));
            eq("pkce challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", base64Url(h));
        } catch (Exception e) { eq("sha256", "ok", e.toString()); }
        eq("query param", "x y", queryParam("/cb?a=1&code=x%20y&state=z", "code"));
        eq("query missing", "", queryParam("/cb?a=1", "code"));
        eq("query no value", "", queryParam("a&b=2", "a"));
        eq("client id ok", true, validClientId("0123456789abcdef0123456789ABCDEF"));
        eq("client id short", false, validClientId("0123"));
        eq("same device", true, sameDevice("Living Room", "living-room"));
        eq("other device", false, sameDevice("Living Room", "Kitchen"));
        eq("empty device", false, sameDevice("", ""));

        eq("host exact", true, hostMatches("api.spotify.com", "API.spotify.com"));
        eq("host wildcard", true, hostMatches("*.spotify.com", "accounts.spotify.com"));
        eq("host wildcard one label", false, hostMatches("*.spotify.com", "a.b.spotify.com"));
        eq("host wildcard not apex", false, hostMatches("*.spotify.com", "spotify.com"));
        eq("host other", false, hostMatches("spotify.com.evil.net", "spotify.com"));
        eq("host bare wildcard", false, hostMatches("*.com", "spotify.com"));

        eq("short bluetooth", "BT", tabShortLabel("bluetooth"));
        eq("short optical", "Opt", tabShortLabel("optical"));
        eq("short radio stays", "Radio", tabShortLabel("net_radio"));
        eq("short unknown", "Some input", tabShortLabel("some_input"));

        System.out.println(run + " checks, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }
}
