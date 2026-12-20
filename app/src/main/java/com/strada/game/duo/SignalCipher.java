package com.strada.game.duo;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Port of signalCipher in private-link.js: the key is the SHA-256 of
 * "signal/1/" + room code; packets are iv(12) || AES-GCM ciphertext,
 * base64url encoded.
 */
public final class SignalCipher {
    private final byte[] key;

    private SignalCipher(byte[] key) {
        this.key = key;
    }

    public static SignalCipher forCode(String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(("signal/1/" + code).getBytes(StandardCharsets.UTF_8));
            return new SignalCipher(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** seal(msg): msg is the JSON text (JSON.stringify output). */
    public String seal(String msg) {
        try {
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            byte[] enc = c.doFinal(msg.getBytes(StandardCharsets.UTF_8));
            byte[] packet = new byte[iv.length + enc.length];
            System.arraycopy(iv, 0, packet, 0, iv.length);
            System.arraycopy(enc, 0, packet, iv.length, enc.length);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(packet);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** read(s): returns the JSON text that was sealed. */
    public String read(String s) {
        try {
            byte[] packet = Base64.getUrlDecoder().decode(s);
            byte[] iv = java.util.Arrays.copyOfRange(packet, 0, 12);
            byte[] ct = java.util.Arrays.copyOfRange(packet, 12, packet.length);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
