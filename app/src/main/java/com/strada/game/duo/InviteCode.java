package com.strada.game.duo;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Port of private-link.js code helpers: invitation tickets, room codes,
 * normalizeCode and the URL-fragment arrival parse.
 */
public final class InviteCode {
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Pattern TICKET = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final Pattern ROOM = Pattern.compile("^[A-HJ-NP-Z2-9]{12}$");

    private InviteCode() {}

    public static String newTicket() {
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    public static String newRoom() {
        StringBuilder sb = new StringBuilder();
        SecureRandom rng = new SecureRandom();
        for (int i = 0; i < 12; i++) sb.append(ALPHABET.charAt(rng.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    public static boolean validTicket(String s) {
        return s != null && TICKET.matcher(s).matches();
    }

    public static String roomText(String code) {
        if (code == null || code.length() == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < code.length(); i += 4) {
            sb.append(code.substring(i, Math.min(i + 4, code.length()))).append(' ');
        }
        return sb.toString().trim();
    }

    /** Splits the join parameter off a hash like "#host=...&join=..." */
    public static String normalizeCode(String s) {
        if (s == null) return "";
        String value = s.trim();
        int idx = value.lastIndexOf("#join=");
        if (idx >= 0) value = value.substring(idx + "#join=".length());
        value = value.toUpperCase().replaceAll("[\\s-]", "");
        return ROOM.matcher(value).matches() ? value : "";
    }

    /** Parses a URL fragment (without the leading '#'). */
    public static Entry arrival(String hash) {
        String host = null;
        String join = null;
        if (hash != null && hash.startsWith("#")) {
            for (String pair : hash.substring(1).split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0) {
                    String k = pair.substring(0, eq);
                    String v = pair.substring(eq + 1);
                    if (k.equals("host")) host = v;
                    else if (k.equals("join")) join = v;
                }
            }
        }
        return new Entry(validTicket(host) ? host : "", normalizeCode(join));
    }

    /** The room id the sync endpoint derives: hex(sha256('room/1/'+code)). */
    public static String roomId(String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(("room/1/" + code).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static final class Entry {
        public final String host;
        public final String code;

        Entry(String host, String code) {
            this.host = host;
            this.code = code;
        }
    }
}
