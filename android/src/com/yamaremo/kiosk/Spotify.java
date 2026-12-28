package com.yamaremo.kiosk;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Starts Spotify on the speaker without a phone: the Spotify Web API (login once, from a phone,
 * see SpotifyLogin) asks Spotify to play Liked Songs or a playlist on the speaker's Spotify
 * Connect device. All calls are blocking: run them on a worker thread.
 */
final class Spotify {
    private Spotify() { }

    /** Registered as the app's Redirect URI on developer.spotify.com; it forwards the login to the tablet. */
    static final String REDIRECT = "https://raw.githack.com/umilan/yama-remo/main/android/spotify-callback.html";
    static final String SCOPES = "user-read-playback-state user-modify-playback-state user-library-read "
            + "playlist-read-private playlist-read-collaborative";
    static final String LIKED = "liked";

    static final String P_CLIENT = "sp_client", P_REFRESH = "sp_refresh", P_ACCESS = "sp_access",
            P_EXPIRES = "sp_expires", P_USER = "sp_user", P_DEVICE = "sp_device";

    static SharedPreferences prefs;

    static void init(Context ctx) {
        if (prefs == null) prefs = ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
    }

    static boolean connected() { return prefs != null && prefs.getString(P_REFRESH, "").length() > 0; }
    static String user() { return prefs.getString(P_USER, ""); }
    static String clientId() { return prefs.getString(P_CLIENT, ""); }
    /** The Spotify device chosen in settings, or "" for automatic (same name as the speaker). */
    static String chosenDevice() { return prefs.getString(P_DEVICE, ""); }

    static void disconnect() {
        prefs.edit().remove(P_REFRESH).remove(P_ACCESS).remove(P_EXPIRES).remove(P_USER).commit();
    }

    /** An error worth showing to the user as it is. */
    static class Problem extends Exception {
        final int code;
        Problem(int code, String msg) { super(msg); this.code = code; }
    }

    // ------------------------------------------------------------------
    // Tokens
    // ------------------------------------------------------------------
    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    static JSONObject tokenCall(String form) throws Exception {
        String[] r = Updater.request("POST", "https://accounts.spotify.com/api/token",
                new String[] { "Content-Type: application/x-www-form-urlencoded" }, form.getBytes("UTF-8"));
        int code = Integer.parseInt(r[0]);
        JSONObject j;
        try { j = new JSONObject(r[1]); } catch (Exception e) { j = new JSONObject(); }
        if (code != 200) {
            String err = j.optString("error_description", j.optString("error", "HTTP " + code));
            throw new Problem(code, "Spotify login: " + err);
        }
        return j;
    }

    static void saveTokens(JSONObject j) {
        SharedPreferences.Editor e = prefs.edit();
        e.putString(P_ACCESS, j.optString("access_token"));
        e.putLong(P_EXPIRES, System.currentTimeMillis() + (j.optLong("expires_in", 3600) - 60) * 1000L);
        String rt = j.optString("refresh_token", "");
        if (rt.length() > 0) e.putString(P_REFRESH, rt); // Spotify may hand out a new one each time
        e.commit();
    }

    /** Finishes the login: the code from the redirect plus the PKCE verifier. */
    static void exchange(String clientId, String code, String verifier) throws Exception {
        JSONObject j = tokenCall("grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(REDIRECT)
                + "&client_id=" + enc(clientId) + "&code_verifier=" + enc(verifier));
        prefs.edit().putString(P_CLIENT, clientId).commit();
        saveTokens(j);
        try {
            JSONObject me = new JSONObject(api("GET", "/v1/me", null)[1]);
            String name = me.optString("display_name", "");
            prefs.edit().putString(P_USER, name.length() > 0 ? name : me.optString("id")).commit();
        } catch (Exception ignored) { }
    }

    static synchronized String token(boolean forceRefresh) throws Exception {
        if (!connected()) throw new Problem(0, "Spotify isn't connected: Settings \u2192 Spotify");
        if (!forceRefresh && System.currentTimeMillis() < prefs.getLong(P_EXPIRES, 0)) return prefs.getString(P_ACCESS, "");
        try {
            saveTokens(tokenCall("grant_type=refresh_token&refresh_token=" + enc(prefs.getString(P_REFRESH, ""))
                    + "&client_id=" + enc(clientId())));
        } catch (Problem p) {
            if (p.code == 400) { // revoked or expired: a new login is needed
                disconnect();
                throw new Problem(400, "Spotify login expired: connect again in Settings \u2192 Spotify");
            }
            throw p;
        }
        return prefs.getString(P_ACCESS, "");
    }

    /** {code, body} of a Web API call; a stale token is refreshed once. */
    static String[] api(String method, String path, String json) throws Exception {
        for (int attempt = 0; ; attempt++) {
            String t = token(attempt > 0);
            List<String> h = new ArrayList<String>();
            h.add("Authorization: Bearer " + t);
            if (json != null) h.add("Content-Type: application/json");
            String[] r = Updater.request(method, "https://api.spotify.com" + path, h.toArray(new String[0]),
                    json != null ? json.getBytes("UTF-8") : null);
            if ("401".equals(r[0]) && attempt == 0) continue;
            return r;
        }
    }

    static JSONObject getJson(String path) throws Exception {
        String[] r = api("GET", path, null);
        if (!"200".equals(r[0])) throw new Problem(Integer.parseInt(r[0]), "Spotify: " + message(r));
        return new JSONObject(r[1]);
    }

    static String message(String[] r) {
        try {
            JSONObject e = new JSONObject(r[1]).getJSONObject("error");
            return e.optString("message", "HTTP " + r[0]);
        } catch (Exception x) { return "HTTP " + r[0]; }
    }

    // ------------------------------------------------------------------
    // What to play
    // ------------------------------------------------------------------
    /** {name, uri} of Liked Songs (uri "liked") and the user's playlists. */
    static List<String[]> library() throws Exception {
        List<String[]> out = new ArrayList<String[]>();
        out.add(new String[] { "\u2665  Liked Songs", LIKED });
        for (int offset = 0; offset < 200; offset += 50) {
            JSONObject j = getJson("/v1/me/playlists?limit=50&offset=" + offset);
            JSONArray items = j.optJSONArray("items");
            if (items == null) break;
            for (int i = 0; i < items.length(); i++) {
                JSONObject p = items.optJSONObject(i);
                if (p == null || p.optString("uri").length() == 0) continue;
                out.add(new String[] { p.optString("name"), p.optString("uri") });
            }
            if (j.isNull("next") || items.length() < 50) break;
        }
        return out;
    }

    /**
     * Search: {label, uri, kind} for artists ("artist") then songs ("song"). A song's uri is
     * "albumUri trackUri", so its album plays on from that song.
     */
    static List<String[]> search(String q) throws Exception {
        JSONObject j = getJson("/v1/search?type=artist,track&limit=10&q=" + enc(q));
        List<String[]> out = new ArrayList<String[]>();
        JSONObject ar = j.optJSONObject("artists");
        JSONArray a = ar != null ? ar.optJSONArray("items") : null;
        if (a != null) for (int i = 0; i < a.length() && i < 4; i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null && x.optString("uri").length() > 0) out.add(new String[] { x.optString("name"), x.optString("uri"), "artist" });
        }
        JSONObject tr = j.optJSONObject("tracks");
        JSONArray t = tr != null ? tr.optJSONArray("items") : null;
        if (t != null) for (int i = 0; i < t.length(); i++) {
            JSONObject x = t.optJSONObject(i);
            if (x == null || x.optString("uri").length() == 0) continue;
            StringBuilder who = new StringBuilder();
            JSONArray as = x.optJSONArray("artists");
            if (as != null) for (int k = 0; k < as.length() && k < 2; k++)
                who.append(k > 0 ? ", " : "").append(as.optJSONObject(k) != null ? as.optJSONObject(k).optString("name") : "");
            JSONObject al = x.optJSONObject("album");
            String albumUri = al != null ? al.optString("uri", "") : "";
            out.add(new String[] { x.optString("name") + "\n" + who, albumUri.length() > 0 ? albumUri + " " + x.optString("uri") : x.optString("uri"), "song" });
        }
        return out;
    }

    /** Up to 100 liked songs, from random places in the whole list, shuffled. */
    static List<String> likedUris() throws Exception {
        List<String> uris = new ArrayList<String>();
        JSONObject first = getJson("/v1/me/tracks?limit=50");
        int total = first.optInt("total", 0);
        addTracks(first, uris);
        Random rnd = new Random();
        if (total > 50) {
            for (int k = 0; k < 2; k++) {
                int off = 50 + rnd.nextInt(Math.max(1, total - 50));
                try { addTracks(getJson("/v1/me/tracks?limit=50&offset=" + off), uris); } catch (Exception ignored) { }
            }
        }
        if (uris.isEmpty()) throw new Problem(0, "No liked songs in Spotify yet");
        Collections.shuffle(uris, rnd);
        // no duplicates; Spotify takes at most about 100 in one play request
        List<String> unique = new ArrayList<String>();
        for (String u : uris) if (!unique.contains(u) && unique.size() < 100) unique.add(u);
        return unique;
    }

    static void addTracks(JSONObject page, List<String> uris) {
        JSONArray items = page.optJSONArray("items");
        if (items == null) return;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            JSONObject t = it != null ? it.optJSONObject("track") : null;
            if (t != null && t.optString("uri").startsWith("spotify:track:")) uris.add(t.optString("uri"));
        }
    }

    // ------------------------------------------------------------------
    // Where to play
    // ------------------------------------------------------------------
    /** {id, name, type} of the Spotify Connect devices Spotify sees now. */
    static List<String[]> devices() throws Exception {
        JSONArray a = getJson("/v1/me/player/devices").optJSONArray("devices");
        List<String[]> out = new ArrayList<String[]>();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject d = a.optJSONObject(i);
            if (d != null && !d.isNull("id")) out.add(new String[] { d.optString("id"), d.optString("name"), d.optString("type") });
        }
        return out;
    }

    /** The speaker among the devices: the one chosen in settings, else the one with the speaker's name. */
    static String[] findSpeaker(List<String[]> devs, String speakerName) {
        String want = chosenDevice();
        for (String[] d : devs) if (want.length() > 0 ? want.equals(d[1]) : TextLogic.sameDevice(speakerName, d[1])) return d;
        return null;
    }

    /** Plays Liked Songs (uri LIKED), a playlist, an artist or a song ("albumUri trackUri") on the device. */
    static void play(String uri, String deviceId) throws Exception {
        String body;
        if (LIKED.equals(uri)) {
            JSONArray a = new JSONArray();
            for (String u : likedUris()) a.put(u);
            body = new JSONObject().put("uris", a).toString();
        } else if (uri.indexOf(' ') > 0) {
            // a song from the search: its album, starting at that song
            String[] at = uri.split(" ");
            body = new JSONObject().put("context_uri", at[0]).put("offset", new JSONObject().put("uri", at[1])).toString();
        } else if (uri.startsWith("spotify:track:")) {
            body = new JSONObject().put("uris", new JSONArray().put(uri)).toString();
        } else {
            body = new JSONObject().put("context_uri", uri).toString();
        }
        String path = "/v1/me/player/play?device_id=" + enc(deviceId);
        String[] r = api("PUT", path, body);
        if ("404".equals(r[0])) {
            // the device is known but not active yet: hand playback to it, then try again
            api("PUT", "/v1/me/player", new JSONObject().put("device_ids", new JSONArray().put(deviceId)).put("play", false).toString());
            try { Thread.sleep(1200); } catch (InterruptedException ignored) { }
            r = api("PUT", path, body);
        }
        if (!r[0].startsWith("2")) {
            String m = message(r);
            if ("403".equals(r[0])) m = "Spotify refused (" + m + "). Playing from the tablet needs Spotify Premium.";
            throw new Problem(Integer.parseInt(r[0]), m);
        }
        if (!LIKED.equals(uri)) {
            // playlists and artists shuffled; a chosen song plays on in album order
            boolean shuffle = !uri.startsWith("spotify:album:") && !uri.startsWith("spotify:track:");
            try { api("PUT", "/v1/me/player/shuffle?state=" + shuffle + "&device_id=" + enc(deviceId), null); } catch (Exception ignored) { }
        }
    }
}
