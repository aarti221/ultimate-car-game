package com.strada.game.duo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP transport for the private drive: POSTs the /api/drive request
 * (the same JSON shape private-link.js sends) and maps the response to a
 * {@link PrivateLink.Row}. Works on Android and on the JVM, so the same
 * class is used by the app and by the relay integration test.
 */
public final class RelayTransport {
    private final String endpoint;
    private final Map<String, Object> extras = new LinkedHashMap<>();
    private PrivateLink link;

    public RelayTransport(String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.endpoint = base + "/api/drive";
    }

    /** Must be called before the first request (the link supplies identity). */
    public void attach(PrivateLink link) {
        this.link = link;
    }

    /** Extra request fields for the next calls (host, replace, setup). */
    public Map<String, Object> extras() {
        return extras;
    }

    public String endpoint() {
        return endpoint;
    }

    @SuppressWarnings("unchecked")
    public PrivateLink.Row call(String op, Integer pin, String signal, String frame)
            throws PrivateLink.LinkError {
        if (link == null) throw new IllegalStateException("attach(link) first");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("op", op);
        body.put("room", link.room());
        body.put("key", link.key);
        body.put("seat", link.seat);
        body.put("motion", 2);
        if (pin != null) body.put("pin", pin);
        if (signal != null) body.put("signal", signal);
        if (frame != null) body.put("frame", frame);
        body.putAll(extras);
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(5500);
            c.setReadTimeout(5500);
            c.setDoOutput(true);
            c.setUseCaches(false);
            c.setRequestProperty("Content-Type", "application/json");
            byte[] payload = Json.write(body).getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = c.getOutputStream()) {
                out.write(payload);
            }
            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = readAll(in);
            c.disconnect();
            Object parsed = Json.parse(text);
            if (!(parsed instanceof Map)) throw new PrivateLink.LinkError("network");
            Map<String, Object> map = (Map<String, Object>) parsed;
            String error = map.get("error") instanceof String ? (String) map.get("error") : null;
            if (status >= 400 || error != null) {
                String reason = status >= 500 && !"offline".equals(error)
                        ? "network" : error != null ? error : "network";
                throw new PrivateLink.LinkError(reason);
            }
            if (op.equals("close")) return null;
            PrivateLink.Row row = new PrivateLink.Row();
            row.now = number(map.get("now"));
            row.start = number(map.get("start"));
            row.expires = number(map.get("expires"));
            row.seen = number(map.get("seen"));
            row.setup = map.get("setup");
            row.pin = map.get("pin") instanceof Number ? ((Number) map.get("pin")).intValue() : -1;
            row.signal = map.get("signal") instanceof String ? (String) map.get("signal") : null;
            row.frame = map.get("frame") instanceof String ? (String) map.get("frame") : null;
            row.mine = map.get("mine") instanceof String ? (String) map.get("mine") : null;
            // private-link.js rejects a row without a usable clock or setup.
            if (row.now == 0 && !map.containsKey("now") || row.setup == null) {
                throw new PrivateLink.LinkError("network");
            }
            return row;
        } catch (IOException e) {
            throw new PrivateLink.LinkError("network");
        } catch (RuntimeException e) {
            throw new PrivateLink.LinkError("network");
        }
    }

    private static long number(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        return out.toString(StandardCharsets.UTF_8);
    }
}
