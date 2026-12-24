package localmultiplayer.core;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Shows that a friend knows the session ID without sending the ID itself through the relay. */
public final class Proof {
    private Proof() {}

    public static byte[] answer(String key, byte[] nonce, String playerName) {
        return hmac(key, "join", nonce, playerName);
    }

    /** Both sides derive this from the used ID, so an accepted friend can reconnect after a drop. */
    public static String rejoinKey(String secret, String playerName) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(hmac(secret, "rejoin", new byte[0], playerName));
    }

    static boolean matches(String key, byte[] nonce, String playerName, byte[] answer) {
        return MessageDigest.isEqual(answer(key, nonce, playerName), answer);
    }

    private static byte[] hmac(String key, String purpose, byte[] nonce, String playerName) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(purpose.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            mac.update((byte) nonce.length);
            mac.update(nonce);
            return mac.doFinal(playerName.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
