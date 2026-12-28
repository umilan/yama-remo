package com.yamaremo.kiosk;

import java.util.Locale;

/**
 * Pure text logic (no Android classes), so it can be unit-tested on any computer:
 * see android/tests/TextLogicTest.java and android/run-tests.sh.
 */
final class TextLogic {
    private TextLogic() { }

    static final String[][] OTHER_SOURCES = {
            { "usb", "USB" }, { "spotify", "Spotify" }, { "server", "Server" }, { "tidal", "TIDAL" },
            { "deezer", "Deezer" }, { "qobuz", "Qobuz" }, { "amazon_music", "Amazon Music" },
            { "napster", "Napster" }, { "pandora", "Pandora" }, { "siriusxm", "SiriusXM" },
            { "juke", "JUKE" }, { "radiko", "radiko" }, { "alexa", "Alexa" }, { "mc_link", "MusicCast Link" },
            { "tuner", "Tuner" }, { "line_in", "Line In" }, { "line1", "Line 1" }, { "line2", "Line 2" },
            { "line3", "Line 3" }, { "coaxial", "Coaxial" }, { "hdmi", "HDMI" }, { "tv", "TV" },
            { "phono", "Phono" }, { "cd", "CD" }, { "bluetooth", "Bluetooth" },
    };

    /** Splits radio metadata "Artist - Song" into {artist, song}; no separator → {"", whole text}. */
    static String[] splitArtistSong(String t) {
        if (t == null) return new String[] { "", "" };
        t = t.trim();
        for (String sep : new String[] { " - ", " \u2013 ", " \u2014 ", " ~ ", " | " }) {
            int i = t.indexOf(sep);
            if (i > 0 && i + sep.length() < t.length())
                return new String[] { t.substring(0, i).trim(), t.substring(i + sep.length()).trim() };
        }
        // some stations send "Artist-Song" without spaces: split only if there is exactly one dash
        int d = t.indexOf('-');
        if (d >= 2 && d == t.lastIndexOf('-') && t.length() - d - 1 >= 2)
            return new String[] { t.substring(0, d).trim(), t.substring(d + 1).trim() };
        return new String[] { "", t };
    }

    /** "Rádio_FM (Bratislava/Slovak)" → "Rádio_FM": drops a trailing part in brackets. */
    static String stripLocation(String station) {
        if (station == null) return "";
        String s = station.replaceAll("\\s*[(\\[][^()\\[\\]]*[)\\]]\\s*$", "").trim();
        return s.length() > 0 ? s : station.trim();
    }

    /** Lower-case station name without location, underscores and punctuation, for matching. */
    static String norm(String st) {
        return stripLocation(st == null ? "" : st).toLowerCase().replace('_', ' ').replaceAll("[^\\p{L}\\p{N} ]", "").trim();
    }

    /** True if the text has at least one letter or digit ("-" or "..." doesn't count). */
    static boolean hasText(String t) {
        if (t == null) return false;
        for (int i = 0; i < t.length(); i++) if (Character.isLetterOrDigit(t.charAt(i))) return true;
        return false;
    }

    /** Four numbers 0-255 separated by dots (a host name with a letter is accepted too). */
    static boolean validIp(String s) {
        if (s == null || s.length() == 0) return false;
        if (s.matches(".*[a-zA-Z].*")) return s.matches("[a-zA-Z0-9.-]+");
        String[] p = s.split("\\.", -1);
        if (p.length != 4) return false;
        for (String x : p) {
            if (!x.matches("\\d{1,3}") || Integer.parseInt(x) > 255) return false;
        }
        return true;
    }

    static String hhmm(int minute) { return String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60); }

    /** Inputs with no tracks, so no transport row (same list as the web remote). */
    static boolean isLineIn(String id) {
        return "aux".equals(id) || "optical".equals(id) || "usb".equals(id) || "line_in".equals(id);
    }

    /** Fixed short names for the usual tabs; others come from OTHER_SOURCES. */
    static String tabLabel(String id) {
        if ("airplay".equals(id)) return "AirPlay";
        if ("aux".equals(id)) return "AUX";
        if ("optical".equals(id)) return "Optical";
        if ("bluetooth".equals(id)) return "Bluetooth";
        if ("net_radio".equals(id)) return "Radio";
        for (String[] o : OTHER_SOURCES) if (o[0].equals(id)) return o[1];
        String t = id.replace('_', ' ');
        return t.length() > 0 ? Character.toUpperCase(t.charAt(0)) + t.substring(1) : id;
    }

    /** Short tab name for when the full one doesn't fit ("Bluetooth" -> "BT"). */
    static String tabShortLabel(String id) {
        String[][] SHORT = {
                { "airplay", "Air" }, { "optical", "Opt" }, { "bluetooth", "BT" }, { "spotify", "Spot" },
                { "coaxial", "Coax" }, { "amazon_music", "Amazon" }, { "mc_link", "Link" }, { "line_in", "Line" },
                { "line1", "L1" }, { "line2", "L2" }, { "line3", "L3" }, { "server", "Srv" }, { "deezer", "Dzr" },
                { "napster", "Nap" }, { "pandora", "Pand" }, { "siriusxm", "SXM" }, { "tuner", "FM" }, { "phono", "Phon" },
        };
        for (String[] s : SHORT) if (s[0].equals(id)) return s[1];
        return tabLabel(id);
    }

    static String tabsSummary(String csv) {
        StringBuilder sb = new StringBuilder();
        for (String id : csv.split(",")) if (id.length() > 0) sb.append(sb.length() > 0 ? ", " : "").append(tabLabel(id));
        return sb.toString();
    }

    /**
     * Room light as 0 (dark room) .. 1 (bright room) between two reference readings.
     * Light-sensor lux on a log scale (as the eye perceives it), camera readings linearly.
     */
    static float lightLevelOf(boolean sensor, float v, float dark, float bright) {
        if (bright <= dark) bright = dark + 1;
        float f = sensor
                ? (float) ((Math.log1p(v) - Math.log1p(dark)) / (Math.log1p(bright) - Math.log1p(dark)))
                : (v - dark) / (bright - dark);
        return Math.max(0f, Math.min(1f, f));
    }
    // ---- Spotify helpers ----

    /** Decodes an HTTP "Transfer-Encoding: chunked" body. */
    static byte[] unchunk(byte[] in) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int p = 0;
        while (p < in.length) {
            int e = p;
            while (e + 1 < in.length && !(in[e] == '\r' && in[e + 1] == '\n')) e++;
            if (e + 1 >= in.length) break;
            String hex = new String(in, p, e - p).trim();
            int semi = hex.indexOf(';');
            if (semi >= 0) hex = hex.substring(0, semi);
            int n;
            try { n = Integer.parseInt(hex, 16); } catch (NumberFormatException x) { break; }
            if (n == 0) break;
            p = e + 2;
            if (p + n > in.length) n = in.length - p;
            out.write(in, p, n);
            p += n + 2;
        }
        return out.toByteArray();
    }

    /** Base64url without padding (RFC 4648 section 5), as PKCE wants it. */
    static String base64Url(byte[] b) {
        final String A = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 0xFF) << 16 | (i + 1 < b.length ? (b[i + 1] & 0xFF) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 0xFF : 0);
            sb.append(A.charAt(n >> 18 & 63)).append(A.charAt(n >> 12 & 63));
            if (i + 1 < b.length) sb.append(A.charAt(n >> 6 & 63));
            if (i + 2 < b.length) sb.append(A.charAt(n & 63));
        }
        return sb.toString();
    }

    /** One parameter of a URL query ("a=1&b=x%20y"), decoded; "" when missing. */
    static String queryParam(String query, String name) {
        if (query == null) return "";
        int q = query.indexOf('?');
        if (q >= 0) query = query.substring(q + 1);
        for (String kv : query.split("&")) {
            int eq = kv.indexOf('=');
            String k = eq < 0 ? kv : kv.substring(0, eq);
            if (k.equals(name)) {
                try { return java.net.URLDecoder.decode(eq < 0 ? "" : kv.substring(eq + 1), "UTF-8"); }
                catch (Exception e) { return ""; }
            }
        }
        return "";
    }

    /** A Spotify Client ID: 32 hex characters. */
    static boolean validClientId(String s) {
        return s != null && s.matches("[0-9a-fA-F]{32}");
    }

    /** Whether a Spotify Connect device is this speaker: same name, ignoring case, spaces and punctuation. */
    static boolean sameDevice(String speakerName, String deviceName) {
        String a = norm(speakerName).replace(" ", ""), b = norm(deviceName).replace(" ", "");
        return a.length() > 0 && a.equals(b);
    }

    /** A certificate name ("api.spotify.com" or "*.spotify.com") against a host; "*" covers one label only. */
    static boolean hostMatches(String pattern, String host) {
        if (pattern == null || host == null) return false;
        String p = pattern.toLowerCase(Locale.US), h = host.toLowerCase(Locale.US);
        if (p.endsWith(".")) p = p.substring(0, p.length() - 1);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (!p.startsWith("*.")) return p.equals(h);
        int dot = h.indexOf('.');
        return dot > 0 && h.substring(dot).equals(p.substring(1)) && p.indexOf('.', 2) > 0;
    }
}
