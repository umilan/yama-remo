package com.yamaremo.kiosk;

import org.spongycastle.crypto.tls.AlertDescription;
import org.spongycastle.crypto.tls.CertificateRequest;
import org.spongycastle.crypto.tls.CipherSuite;
import org.spongycastle.crypto.tls.DefaultTlsClient;
import org.spongycastle.crypto.tls.NameType;
import org.spongycastle.crypto.tls.ServerName;
import org.spongycastle.crypto.tls.ServerNameList;
import org.spongycastle.crypto.tls.TlsAuthentication;
import org.spongycastle.crypto.tls.TlsClientProtocol;
import org.spongycastle.crypto.tls.TlsCredentials;
import org.spongycastle.crypto.tls.TlsExtensionsUtils;
import org.spongycastle.crypto.tls.TlsFatalAlert;
import org.spongycastle.crypto.tls.TlsNoCloseNotifyException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.security.SecureRandom;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.Hashtable;
import java.util.List;
import java.util.Vector;

import javax.net.ssl.X509TrustManager;

/**
 * TLS 1.2 with today's ciphers (ECDHE + AES-GCM / ChaCha20), in plain Java (Spongy Castle),
 * for servers that refuse Android 4.2's own TLS (only CBC ciphers): Spotify's. The certificate
 * chain is checked with the given trust manager and the host name against the certificate.
 */
final class ModernTls {
    private ModernTls() { }

    static Socket wrap(final Socket plain, final String host, final X509TrustManager trust) throws IOException {
        final TlsClientProtocol proto = new TlsClientProtocol(plain.getInputStream(), plain.getOutputStream(), new SecureRandom());
        DefaultTlsClient client = new DefaultTlsClient() {
            @Override
            public int[] getCipherSuites() {
                return new int[] {
                        CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
                        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
                        CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
                        CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
                        CipherSuite.DRAFT_TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
                        CipherSuite.DRAFT_TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256,
                        CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA256,
                        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256,
                        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA,
                        CipherSuite.TLS_RSA_WITH_AES_128_GCM_SHA256,
                        CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA,
                };
            }

            @Override
            @SuppressWarnings({ "rawtypes", "unchecked" })
            public Hashtable getClientExtensions() throws IOException {
                Hashtable ext = TlsExtensionsUtils.ensureExtensionsInitialised(super.getClientExtensions());
                Vector names = new Vector();
                names.addElement(new ServerName(NameType.host_name, host)); // SNI: one IP serves many sites
                TlsExtensionsUtils.addServerNameExtension(ext, new ServerNameList(names));
                return ext;
            }

            public TlsAuthentication getAuthentication() {
                return new TlsAuthentication() {
                    public void notifyServerCertificate(org.spongycastle.crypto.tls.Certificate sc) throws IOException {
                        verify(sc, host, trust);
                    }
                    public TlsCredentials getClientCredentials(CertificateRequest r) { return null; }
                };
            }
        };
        proto.connect(client);
        // Spotify's API servers just close the connection, without TLS's close_notify; Spongy Castle
        // reports that as an error. The end of the data is the end of the reply (HTTP/1.0,
        // Connection: close): request() checks it against Content-Length.
        final InputStream raw = proto.getInputStream();
        final InputStream in = new InputStream() {
            @Override public int read() throws IOException {
                byte[] b = new byte[1];
                int n = read(b, 0, 1);
                return n <= 0 ? -1 : b[0] & 0xFF;
            }
            @Override public int read(byte[] b, int off, int len) throws IOException {
                try { return raw.read(b, off, len); }
                catch (TlsNoCloseNotifyException e) { return -1; }
            }
        };
        return new Socket() {
            @Override public InputStream getInputStream() { return in; }
            @Override public OutputStream getOutputStream() { return proto.getOutputStream(); }
            @Override public synchronized void close() throws IOException {
                try { proto.close(); } catch (IOException ignored) { }
                plain.close();
            }
        };
    }

    static void verify(org.spongycastle.crypto.tls.Certificate sc, String host, X509TrustManager trust) throws IOException {
        try {
            if (sc == null || sc.isEmpty()) throw new IOException("no certificate");
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            X509Certificate[] chain = new X509Certificate[sc.getLength()];
            for (int i = 0; i < chain.length; i++)
                chain[i] = (X509Certificate) cf.generateCertificate(new java.io.ByteArrayInputStream(sc.getCertificateAt(i).getEncoded()));
            String alg = chain[0].getPublicKey().getAlgorithm();
            trust.checkServerTrusted(chain, "EC".equals(alg) ? "ECDHE_ECDSA" : "ECDHE_RSA");
            if (!hostMatches(chain[0], host)) throw new IOException("certificate does not match " + host);
        } catch (IOException e) {
            throw new TlsFatalAlert(AlertDescription.bad_certificate, e);
        } catch (Exception e) {
            throw new TlsFatalAlert(AlertDescription.bad_certificate, e);
        }
    }

    static boolean hostMatches(X509Certificate c, String host) throws Exception {
        Collection<List<?>> sans = c.getSubjectAlternativeNames();
        if (sans != null) for (List<?> san : sans)
            if (san.size() > 1 && Integer.valueOf(2).equals(san.get(0)) && TextLogic.hostMatches(String.valueOf(san.get(1)), host)) return true;
        return false;
    }
}
