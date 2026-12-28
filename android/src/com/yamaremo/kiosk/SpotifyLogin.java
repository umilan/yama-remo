package com.yamaremo.kiosk;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collections;

/**
 * The one-time Spotify login, done on a phone: the tablet's browser can't open Spotify's login
 * page (Android 4.2 has no TLS 1.2 there). While running, a tiny web server on the tablet
 * (port 8765) shows the steps; the phone logs in at Spotify, Spotify sends it to
 * spotify-callback.html (hosted on GitHub), and that page hands the code back to this server.
 */
final class SpotifyLogin implements Runnable {
    static final int PORT = 8765;
    static final long RUN_MS = 20 * 60 * 1000L;

    interface Listener {
        /** From the server's thread. */
        void onLoginStatus(String text, boolean done);
    }

    private static SpotifyLogin running;

    volatile Listener listener;
    ServerSocket server;
    volatile boolean stopped;
    String verifier, state, pendingClient;

    private SpotifyLogin(Listener l) { listener = l; }

    /** Starts the server (or keeps the one running); returns the address to open on the phone, or null. */
    static synchronized String start(Listener l) {
        String ip = tabletIp();
        if (ip == null) return null;
        if (running != null && !running.stopped) { running.listener = l; return "http://" + ip + ":" + PORT; }
        SpotifyLogin s = new SpotifyLogin(l);
        try {
            s.server = new ServerSocket(PORT);
            s.server.setSoTimeout(1000);
        } catch (Exception e) {
            Diag.log("SPOTIFY", "login server: " + e);
            return null;
        }
        running = s;
        Thread t = new Thread(s, "spotify-login");
        t.setDaemon(true);
        t.start();
        return "http://" + ip + ":" + PORT;
    }

    static synchronized void stop() {
        if (running != null) running.close();
        running = null;
    }

    void close() {
        stopped = true;
        try { server.close(); } catch (Exception ignored) { }
    }

    /** The tablet's Wi-Fi address (first private IPv4). */
    static String tabletIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof java.net.Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
            }
        } catch (Exception ignored) { }
        return null;
    }

    public void run() {
        long until = System.currentTimeMillis() + RUN_MS;
        Diag.log("SPOTIFY", "login server on port " + PORT);
        while (!stopped && System.currentTimeMillis() < until) {
            Socket c;
            try { c = server.accept(); } catch (java.net.SocketTimeoutException e) { continue; } catch (Exception e) { break; }
            try { handle(c); } catch (Exception e) { Diag.log("SPOTIFY", "login page: " + e); }
            finally { try { c.close(); } catch (Exception ignored) { } }
        }
        close();
        synchronized (SpotifyLogin.class) { if (running == this) running = null; }
        Diag.log("SPOTIFY", "login server stopped");
    }

    void handle(Socket c) throws Exception {
        c.setSoTimeout(10000);
        InputStream in = c.getInputStream();
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int b, last4 = 0;
        while ((b = in.read()) >= 0 && head.size() < 16384) {
            head.write(b);
            last4 = (last4 << 8) | b;
            if (last4 == 0x0D0A0D0A) break;
        }
        String[] lines = head.toString("ISO-8859-1").split("\r\n");
        String[] first = lines[0].split(" ");
        String target = first.length > 1 ? first[1] : "/";
        String host = "";
        for (String l : lines) if (l.regionMatches(true, 0, "Host:", 0, 5)) host = l.substring(5).trim();
        String path = target.indexOf('?') >= 0 ? target.substring(0, target.indexOf('?')) : target;
        OutputStream out = c.getOutputStream();

        if (path.equals("/login")) {
            String id = TextLogic.queryParam(target, "client_id").trim();
            if (!TextLogic.validClientId(id)) { page(out, startPage("That isn't a Client ID: it is 32 letters and digits.")); return; }
            if (!host.matches("[0-9.]+:[0-9]+")) host = tabletIp() + ":" + PORT;
            byte[] r = new byte[32];
            new SecureRandom().nextBytes(r);
            verifier = TextLogic.base64Url(r);
            byte[] n = new byte[9];
            new SecureRandom().nextBytes(n);
            // the callback page reads the tablet's address from state, before "~"
            state = host + "~" + TextLogic.base64Url(n);
            pendingClient = id;
            String challenge = TextLogic.base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII")));
            String url = "https://accounts.spotify.com/authorize?response_type=code&client_id=" + Spotify.enc(id)
                    + "&scope=" + Spotify.enc(Spotify.SCOPES) + "&redirect_uri=" + Spotify.enc(Spotify.REDIRECT)
                    + "&code_challenge_method=S256&code_challenge=" + challenge + "&state=" + Spotify.enc(state);
            listener.onLoginStatus("Logging in on the phone\u2026", false);
            out.write(("HTTP/1.0 302 Found\r\nLocation: " + url + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
            out.flush();
            return;
        }
        if (path.equals("/cb")) {
            String err = TextLogic.queryParam(target, "error");
            String code = TextLogic.queryParam(target, "code");
            String st = TextLogic.queryParam(target, "state");
            if (err.length() > 0) { page(out, startPage("Spotify said: " + err + ". Try again.")); return; }
            if (state == null || !state.equals(st) || code.length() == 0) {
                page(out, startPage("This login link is old. Start again here."));
                return;
            }
            state = null;
            try {
                Spotify.exchange(pendingClient, code, verifier);
                String who = Spotify.user();
                page(out, html("<h1>Done \u2714</h1><p>The tablet is connected to Spotify" + (who.length() > 0 ? " as <b>" + esc(who) + "</b>" : "")
                        + ".</p><p>You can close this page. On the tablet, tap the Spotify tab to start Liked Songs or a playlist.</p>"));
                Diag.log("SPOTIFY", "connected as " + who);
                listener.onLoginStatus("Connected" + (who.length() > 0 ? " as " + who : ""), true);
                stopped = true;
            } catch (Exception e) {
                Diag.log("SPOTIFY", "token: " + e.getMessage());
                page(out, startPage("Login failed: " + e.getMessage()));
                listener.onLoginStatus("Login failed: " + e.getMessage(), false);
            }
            return;
        }
        if (path.equals("/")) {
            listener.onLoginStatus("The phone opened the page\u2026", false);
            page(out, startPage(null));
            return;
        }
        out.write("HTTP/1.0 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("US-ASCII"));
    }

    String startPage(String error) {
        String id = Spotify.clientId();
        return html((error != null ? "<p class=err>" + esc(error) + "</p>" : "")
                + "<h1>Connect the tablet to Spotify</h1>"
                + "<p>Spotify lets only your own registered app start music, so this needs a free \u201capp\u201d "
                + "on Spotify's developer site (the account needs Spotify Premium). Once only.</p>"
                + "<ol>"
                + "<li>Open <a href=\"https://developer.spotify.com/dashboard\" target=_blank>developer.spotify.com/dashboard</a>, "
                + "log in and tap <b>Create app</b>.</li>"
                + "<li>Name and description: anything (e.g. \u201cKitchen tablet\u201d).</li>"
                + "<li><b>Redirect URI</b>: add exactly<br><input readonly onclick=\"this.select()\" value=\"" + esc(Spotify.REDIRECT) + "\"></li>"
                + "<li>Under \u201cWhich API/SDKs\u201d tick <b>Web API</b>, accept the terms, <b>Save</b>.</li>"
                + "<li>Open the app's <b>Settings</b>, copy the <b>Client ID</b> and paste it here:</li>"
                + "</ol>"
                + "<form action=/login method=get><input name=client_id placeholder=\"Client ID\" value=\"" + esc(id) + "\" "
                + "autocomplete=off autocapitalize=off spellcheck=false><button>Log in with Spotify</button></form>");
    }

    static String html(String body) {
        return "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">"
                + "<title>Tablet \u2013 Spotify</title><style>"
                + "body{font:17px/1.5 system-ui,sans-serif;background:#111;color:#eee;margin:0;padding:20px;max-width:640px}"
                + "h1{font-size:24px}a{color:#1ed760}li{margin:10px 0}.err{background:#5a1d1d;padding:10px;border-radius:8px}"
                + "input{width:100%;box-sizing:border-box;font:16px monospace;padding:10px;border-radius:8px;border:1px solid #444;background:#222;color:#fff}"
                + "button{margin-top:12px;width:100%;font:bold 18px system-ui;padding:14px;border:0;border-radius:24px;background:#1ed760;color:#000}"
                + "</style></head><body>" + body + "</body></html>";
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static void page(OutputStream out, String html) throws Exception {
        byte[] b = html.getBytes("UTF-8");
        out.write(("HTTP/1.0 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nContent-Length: "
                + b.length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
        out.write(b);
        out.flush();
    }
}
