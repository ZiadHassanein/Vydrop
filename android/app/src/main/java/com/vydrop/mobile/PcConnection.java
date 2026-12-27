package com.vydrop.mobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.*;
import javax.net.ssl.*;
import org.json.JSONObject;

/** A short-lived, explicitly approved session. The QR code pins one PC certificate. */
final class PcConnection implements Closeable {
    record Pair(String host, int port, String pin, String token) {
        @Override public String toString() { return "Pair(" + host + ")"; }
    }
    private final Pair pair;
    private volatile Socket socket;
    private volatile boolean closed;
    private boolean ready;

    static Pair parse(String text) {
        if (text == null || text.length() > 350) throw new IllegalArgumentException();
        URI uri = URI.create(text.trim());
        if (!"vydrop".equals(uri.getScheme()) || !"pair".equals(uri.getRawAuthority())
                || !uri.getRawPath().isEmpty() || uri.getRawFragment() != null || uri.getRawQuery() == null)
            throw new IllegalArgumentException();
        HashMap<String,String> fields = new HashMap<>();
        for (String entry : uri.getRawQuery().split("&", -1)) {
            int equal = entry.indexOf('=');
            if (equal < 1 || fields.put(entry.substring(0,equal), entry.substring(equal+1)) != null)
                throw new IllegalArgumentException();
        }
        String host = fields.getOrDefault("host", "");
        String token = fields.getOrDefault("token", "");
        String pin = fields.getOrDefault("pin", "");
        String port = fields.getOrDefault("port", "");
        if (fields.size()!=4 || !port.matches("[1-9][0-9]{3,4}") || Integer.parseInt(port)>65535
                || Integer.parseInt(port)<1024 || !pin.matches("[0-9a-fA-F]{64}") || !token.matches("[0-9a-fA-F]{32}"))
            throw new IllegalArgumentException();
        String[] octets = host.split("\\.", -1);
        if (octets.length != 4) throw new IllegalArgumentException();
        for (String octet : octets)
            if (!octet.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(octet) > 255) throw new IllegalArgumentException();
        if (!(host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("172.")
                && Integer.parseInt(octets[1]) >= 16 && Integer.parseInt(octets[1]) <= 31))
            throw new IllegalArgumentException();
        return new Pair(host, Integer.parseInt(port), pin, token);
    }

    PcConnection(Pair pair) { this.pair = pair; }

    private static X509TrustManager trust(String hex) {
        byte[] pin = new byte[32];
        for (int i=0; i<pin.length; i++) pin[i]=(byte)Integer.parseInt(hex.substring(2*i,2*i+2),16);
        return new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] chain,String auth) throws CertificateException {
                throw new CertificateException();
            }
            public void checkServerTrusted(X509Certificate[] chain,String auth) throws CertificateException {
                if (chain == null || chain.length==0) throw new CertificateException();
                try {
                    chain[0].checkValidity();
                    byte[] actual = MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
                    if (!MessageDigest.isEqual(pin,actual)) throw new CertificateException();
                } catch (NoSuchAlgorithmException e) { throw new CertificateException(e); }
            }
        };
    }

    String connect() throws Exception {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[]{trust(pair.pin)}, new SecureRandom());
        SSLSocket s = (SSLSocket) context.getSocketFactory().createSocket();
        socket = s;
        try {
            if (closed) throw new IOException();
            s.setEnabledProtocols(new String[]{"TLSv1.2"});
            s.setSoTimeout(10000);
            s.connect(new InetSocketAddress(pair.host,pair.port), 7000);
            s.startHandshake();
            JSONObject hello = exchange(new JSONObject().put("token",pair.token));
            String name = hello.getString("pc");
            if (name.trim().isEmpty() || name.length()>128 || name.matches("(?s).*[\\p{Cc}\\p{Cf}].*")) throw new IOException();
            ready = true;
            return name;
        } catch (Exception error) {
            close();
            throw error;
        }
    }

    boolean send(String url, String option) throws Exception {
        if (!ready || closed || url == null || !url.equals(ShareLink.parse(url))
                || !Arrays.asList("QUICK","BEST","HD","FULL_HD","SD","MP3","M4A").contains(option))
            throw new IOException();
        ready = false;
        socket.setSoTimeout(105000);
        try {
            return Boolean.TRUE.equals(exchange(new JSONObject().put("url",url).put("option",option)).opt("queued"));
        } finally { close(); }
    }

    private JSONObject exchange(JSONObject data) throws Exception {
        byte[] payload = (data.toString()+"\n").getBytes(StandardCharsets.UTF_8);
        if (payload.length > 8192) throw new IOException();
        OutputStream writer = socket.getOutputStream();
        writer.write(payload);
        writer.flush();
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        InputStream in = socket.getInputStream();
        long start = System.nanoTime();
        while (line.size()<8192 && (System.nanoTime()-start)/1000000 < socket.getSoTimeout()) {
            int c = in.read();
            if (c < 0) break;
            if (c == '\n') return new JSONObject(new String(line.toByteArray(),StandardCharsets.UTF_8));
            line.write(c);
        }
        throw new IOException();
    }

    public void close() {
        closed = true;
        Socket active = socket;
        if (active != null) try { active.close(); } catch (IOException ignored) {}
    }
}
