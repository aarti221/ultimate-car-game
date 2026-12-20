package com.strada.game.duo;

/** Validates the private-link.js protocol code helpers. */
public final class InviteCodeTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        String t = InviteCode.newTicket();
        check("ticket 43 chars", t.length() == 43);
        check("ticket charset", t.matches("[A-Za-z0-9_-]{43}"));
        check("ticket valid", InviteCode.validTicket(t));
        check("ticket rejects bad", !InviteCode.validTicket("short"));
        String r = InviteCode.newRoom();
        check("room 12 chars", r.length() == 12);
        check("room charset", r.matches("[A-HJ-NP-Z2-9]{12}"));
        check("roomText", InviteCode.roomText(r).equals(String.join(" ", java.util.Arrays.asList(r.substring(0, 4), r.substring(4, 8), r.substring(8, 12)))));
        check("normalizeCode", InviteCode.normalizeCode("#join=abcdef").isEmpty());
        check("normalizeCode bad", InviteCode.normalizeCode("zz").isEmpty());
        String code = "ABCDEFGH2345";
        check("normalizeCode good", InviteCode.normalizeCode("#join=" + code.toLowerCase()).equals(code));
        InviteCode.Entry e = InviteCode.arrival("#host=" + t + "&join=" + code.toLowerCase());
        check("arrival host", e.host.equals(t));
        check("arrival code", e.code.equals(code));
        check("roomId", InviteCode.roomId(code).matches("[0-9a-f]{64}"));
        check("roomId stable", InviteCode.roomId(code).equals(InviteCode.roomId(code)));

        // Signal cipher round trip.
        SignalCipher sc = SignalCipher.forCode(code);
        String msg = "{\"id\":\"ROOM1\",\"sdp\":\"v\"}";
        String packet = sc.seal(msg);
        check("seal roundtrip", msg.equals(sc.read(packet)));
        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("InviteCode PASS");
    }
}
