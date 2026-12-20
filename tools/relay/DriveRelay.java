package com.strada.game.duo;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Relay for the private two-driver drive: the /api/drive endpoint the
 * PrivateLink client talks to. The original server/ sources were not part
 * of the STRADA source drop, so this is a compatible reimplementation of
 * the request/response contract the web client uses (see private-link.js):
 * room claim/join, four-digit admission pin, direct-route signal exchange,
 * frame relay, and close.
 *
 * <pre>java com.strada.game.duo.DriveRelay [port]</pre>
 *
 * <p>Run it on any Java 17 machine and point the app's private-drive
 * setting at its URL. It is a JDK utility, deliberately outside app/src.
 */
public final class DriveRelay {
    /** A room disappears after fifteen minutes without activity. */
    public static final long TTL = 15 * 60 * 1000;

    private static final Map<String, Room> ROOMS = new HashMap<>();

    private static final class Seat {
        String key;
        String signal;
        String frame;
        long seen;
    }

    private static final class Room {
        String host = "";
        Object setup;
        int pin = -1;
        long start;
        long expires;
        final Seat[] seats = new Seat[2];
    }

    private static final class Failure extends RuntimeException {
        final int status;

        Failure(int status, String reason) {
            super(reason);
            this.status = status;
        }
    }

    public static HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/drive", DriveRelay::handle);
        server.start();
        return server;
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8088;
        start(port);
        System.out.println("Strada drive relay: http://127.0.0.1:" + port + "/api/drive");
    }

    private static void handle(HttpExchange exchange) throws IOException {
        Map<String, Object> request;
        try {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            request = asMap(Json.parse(body));
        } catch (RuntimeException e) {
            respond(exchange, 400, Map.of("error", "request"));
            return;
        }
        try {
            Map<String, Object> out;
            synchronized (ROOMS) {
                out = op(request, System.currentTimeMillis());
            }
            respond(exchange, 200, out);
        } catch (Failure f) {
            respond(exchange, f.status, Map.of("error", f.getMessage()));
        }
    }

    private static Map<String, Object> op(Map<String, Object> request, long now) {
        String op = str(request.get("op"));
        String roomKey = str(request.get("room"));
        String key = str(request.get("key"));
        long seatValue = num(request.get("seat"));
        if (op == null || roomKey == null || key == null || (seatValue != 0 && seatValue != 1)) {
            throw new Failure(400, "request");
        }
        int seat = (int) seatValue;
        Room room = ROOMS.get(roomKey);
        if (room != null && now > room.expires) {
            ROOMS.remove(roomKey);
            room = null;
        }
        switch (op) {
            case "create":
            case "resume": {
                if (room == null) {
                    if (op.equals("resume")) throw new Failure(410, "closed");
                    room = new Room();
                    String host = str(request.get("host"));
                    room.host = host == null ? "" : host;
                    ROOMS.put(roomKey, room);
                }
                Seat existing = room.seats[0];
                if (existing != null && !key.equals(existing.key)) {
                    String host = str(request.get("host"));
                    boolean hostOk = room.host.equals(host == null ? "" : host)
                            && Boolean.TRUE.equals(request.get("replace"));
                    if (!hostOk) throw new Failure(409, "busy");
                    room.seats[1] = null;
                    room.pin = -1;
                    room.start = 0;
                }
                if (room.seats[0] == null) room.seats[0] = new Seat();
                room.seats[0].key = key;
                room.seats[0].seen = now;
                if (request.get("setup") != null) room.setup = request.get("setup");
                room.expires = now + TTL;
                return row(room, 0, now);
            }
            case "join": {
                if (room == null) throw new Failure(410, "closed");
                Seat existing = room.seats[1];
                if (existing != null && !key.equals(existing.key)) throw new Failure(409, "busy");
                if (room.seats[1] == null) room.seats[1] = new Seat();
                room.seats[1].key = key;
                room.seats[1].seen = now;
                if (request.get("pin") instanceof Number) {
                    room.pin = ((Number) request.get("pin")).intValue();
                }
                room.expires = now + TTL;
                return row(room, 1, now);
            }
            case "admit": {
                if (room == null) throw new Failure(410, "closed");
                Seat host = room.seats[0];
                if (seat != 0 || host == null || !key.equals(host.key)) {
                    throw new Failure(403, "request");
                }
                if (room.seats[1] == null) throw new Failure(409, "away");
                if (!(request.get("pin") instanceof Number)
                        || ((Number) request.get("pin")).intValue() != room.pin) {
                    throw new Failure(403, "request");
                }
                if (room.start == 0) room.start = now;
                host.seen = now;
                room.expires = now + TTL;
                return row(room, 0, now);
            }
            case "sync": {
                if (room == null) throw new Failure(410, "closed");
                Seat me = room.seats[seat];
                if (me == null || !key.equals(me.key)) throw new Failure(409, "away");
                String signal = str(request.get("signal"));
                String frame = str(request.get("frame"));
                if (signal != null) me.signal = signal;
                if (frame != null) me.frame = frame;
                me.seen = now;
                room.expires = now + TTL;
                return row(room, seat, now);
            }
            case "close": {
                if (room != null) {
                    if (seat == 0) {
                        ROOMS.remove(roomKey);
                    } else {
                        room.seats[1] = null;
                        room.pin = -1;
                        room.start = 0;
                    }
                }
                return Map.of("ok", true);
            }
            default:
                throw new Failure(400, "request");
        }
    }

    private static Map<String, Object> row(Room room, int seat, long now) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("now", now);
        out.put("start", room.start);
        out.put("expires", room.expires);
        Seat peer = room.seats[1 - seat];
        out.put("seen", peer == null ? 0 : peer.seen);
        out.put("setup", room.setup);
        if (room.pin >= 0) out.put("pin", room.pin);
        if (peer != null) {
            if (peer.signal != null) out.put("signal", peer.signal);
            if (peer.frame != null) out.put("frame", peer.frame);
        }
        Seat me = room.seats[seat];
        if (me != null && me.frame != null) out.put("mine", me.frame);
        return out;
    }

    private static void respond(HttpExchange exchange, int status, Map<String, Object> body)
            throws IOException {
        byte[] bytes = Json.write(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) throw new IllegalArgumentException("object expected");
        return (Map<String, Object>) value;
    }

    private static String str(Object value) {
        return value instanceof String ? (String) value : null;
    }

    private static long num(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }
}
