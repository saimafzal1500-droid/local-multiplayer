package localmultiplayer.core;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The text a host gives to one friend: where the world is, plus a secret that works once. */
public record SessionId(String address, String secret) {
    private static final String PREFIX = "LM-";
    private static final String RELAY_SUFFIX = ".e4mc.link";
    private static final Pattern FORMAT = Pattern.compile(
            "LM-([A-Za-z0-9_-]{16})@([A-Za-z0-9.-]{1,253}~|[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+(?::\\d{1,5})?)");
    private static final SecureRandom RANDOM = new SecureRandom();

    public static String newSecret() {
        byte[] bytes = new byte[12];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String encode() {
        String shortAddress = address.endsWith(RELAY_SUFFIX)
                ? address.substring(0, address.length() - RELAY_SUFFIX.length()) + "~"
                : address;
        return PREFIX + secret + "@" + shortAddress;
    }

    /** Finds the ID anywhere in the text, so a friend can paste the whole invite message. */
    public static Optional<SessionId> decode(String text) {
        Matcher m = FORMAT.matcher(text);
        if (!m.find()) {
            return Optional.empty();
        }
        return Optional.of(new SessionId(m.group(2).replace("~", RELAY_SUFFIX), m.group(1)));
    }
}
