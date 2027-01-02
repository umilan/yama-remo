package com.yamaremo.kiosk;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.Locale;

import javax.net.ssl.X509TrustManager;

/**
 * HTTPS requests over one kept-open connection per host (HTTP/1.1 keep-alive). On the tablet a
 * new TLS connection with the bundled Spongy Castle costs seconds (pure-Java key exchange), and
 * starting Spotify needs about ten requests: reusing the connection makes that a few seconds.
 * A connection idle for more than IDLE_MS, or one the server has closed, is replaced.
 */
final class HttpKeepAlive {
    private HttpKeepAlive() { }

    static final long IDLE_MS = 45000;

    /** Socket factory; tests can replace it (e.g. to go through a proxy). */
    interface Connector { Socket connect(String host, int port) throws Exception; }

    static X509TrustManager trust;
    static Connector connector = new Connector() {
        public Socket connect(String host, int port) throws Exception {
            Socket plain = new Socket();
            plain.connect(new InetSocketAddress(host, port), 8000);
            plain.setSoTimeout(15000);
            try { return ModernTls.wrap(plain, host, trust); }
            catch (Exception e) { try { plain.close(); } catch (IOException ignored) { } throw e; }
        }
    };

    static final class Conn {
        final String key;
        final Socket s;
        final InputStream in;
        final OutputStream out;
        long lastUsed;
        Conn(String key, Socket s) throws IOException {
            this.key = key;
            this.s = s;
            in = new BufferedInputStream(s.getInputStream(), 16384);
            out = s.getOutputStream();
        }
        void close() { try { s.close(); } catch (IOException ignored) { } }
    }

    private static Conn idle; // one kept connection is enough: almost everything goes to api.spotify.com
    /** Connections opened so far (for the log: shows whether reuse works). */
    static volatile int opened;

    private static synchronized Conn take(String key) {
        Conn c = idle;
        idle = null;
        if (c != null && (!c.key.equals(key) || System.currentTimeMillis() - c.lastUsed > IDLE_MS)) { c.close(); c = null; }
        return c;
    }

    private static synchronized void keep(Conn c) {
        if (idle != null) idle.close();
        c.lastUsed = System.currentTimeMillis();
        idle = c;
    }

    static synchronized void closeAll() {
        if (idle != null) idle.close();
        idle = null;
    }

    /** {status code, body}. headers are "Name: value" lines. */
    static String[] request(String method, String url, String[] headers, byte[] body) throws Exception {
        URL u = new URL(url);
        String host = u.getHost();
        int port = u.getPort() > 0 ? u.getPort() : 443;
        String key = host + ":" + port;
        for (int attempt = 0; ; attempt++) {
            Conn c = take(key);
            boolean reused = c != null;
            if (c == null) {
                c = new Conn(key, connector.connect(host, port));
                opened++;
            }
            try {
                StringBuilder req = new StringBuilder();
                req.append(method).append(' ').append(u.getFile().length() > 0 ? u.getFile() : "/").append(" HTTP/1.1\r\n")
                        .append("Host: ").append(host).append("\r\nUser-Agent: yamaremo-kiosk\r\nAccept: */*\r\nConnection: keep-alive\r\n");
                if (headers != null) for (String h : headers) req.append(h).append("\r\n");
                if (body != null || !"GET".equals(method)) req.append("Content-Length: ").append(body != null ? body.length : 0).append("\r\n");
                req.append("\r\n");
                c.out.write(req.toString().getBytes("UTF-8"));
                if (body != null) c.out.write(body);
                c.out.flush();
                Response r = read(c.in, "HEAD".equals(method));
                if (r.keepAlive) keep(c); else c.close();
                return new String[] { String.valueOf(r.code), new String(r.body, "UTF-8") };
            } catch (IOException e) {
                c.close();
                // a kept connection the server had already closed: try once more on a new one
                if (reused && attempt == 0) continue;
                throw e;
            }
        }
    }

    static final class Response {
        int code;
        byte[] body;
        boolean keepAlive;
    }

    /** Reads one HTTP/1.x response: body by Content-Length, chunked, or up to the end of the connection. */
    static Response read(InputStream in, boolean head) throws IOException {
        Response r = new Response();
        String status = line(in, true);
        String[] st = status.split(" ");
        if (st.length < 2 || !st[0].startsWith("HTTP/")) throw new IOException("bad HTTP response: " + status);
        r.code = Integer.parseInt(st[1]);
        boolean http11 = st[0].equals("HTTP/1.1");
        boolean chunked = false, close = false;
        long length = -1;
        String l;
        while ((l = line(in, false)).length() > 0) {
            String low = l.toLowerCase(Locale.US);
            if (low.startsWith("content-length:")) length = Long.parseLong(l.substring(15).trim());
            else if (low.startsWith("transfer-encoding:") && low.contains("chunked")) chunked = true;
            else if (low.startsWith("connection:")) close = low.contains("close");
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        boolean noBody = head || r.code == 204 || r.code == 304 || (r.code >= 100 && r.code < 200);
        boolean delimited = true;
        if (noBody) {
            // nothing to read
        } else if (chunked) {
            while (true) {
                String size = line(in, false);
                int semi = size.indexOf(';');
                long n = Long.parseLong((semi >= 0 ? size.substring(0, semi) : size).trim(), 16);
                if (n == 0) { while (line(in, false).length() > 0) { } break; } // trailers
                copy(in, body, n);
                line(in, false); // CRLF after the chunk
            }
        } else if (length >= 0) {
            copy(in, body, length);
        } else {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) body.write(buf, 0, n);
            delimited = false;
        }
        r.body = body.toByteArray();
        r.keepAlive = http11 && !close && delimited;
        return r;
    }

    static void copy(InputStream in, ByteArrayOutputStream out, long n) throws IOException {
        byte[] buf = new byte[16384];
        while (n > 0) {
            int k = in.read(buf, 0, (int) Math.min(buf.length, n));
            if (k < 0) throw new EOFException("reply cut short");
            out.write(buf, 0, k);
            n -= k;
        }
    }

    /** One header line without CRLF. first: an EOF before anything is a closed kept connection. */
    static String line(InputStream in, boolean first) throws IOException {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) >= 0) {
            if (b == '\n') {
                int len = sb.length();
                if (len > 0 && sb.charAt(len - 1) == '\r') sb.setLength(len - 1);
                return sb.toString();
            }
            sb.append((char) b);
            if (sb.length() > 65536) throw new IOException("header line too long");
        }
        throw new EOFException(first && sb.length() == 0 ? "connection closed" : "reply cut short");
    }
}
