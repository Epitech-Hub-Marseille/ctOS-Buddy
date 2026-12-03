package com.ctos.buddy.link.phone;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Digest authentication (RFC 2617), MD5, which is what SIP servers ask for. */
final class SipDigest {
    /** One parameter of a challenge, quoted or not. Matches nonce="abc" and qop=auth. */
    private static final Pattern PARAMETER = Pattern.compile("(\\w+)=(?:\"([^\"]*)\"|([^,\\s]+))");
    private static final String NONCE_COUNT = "00000001";

    private SipDigest() {
    }

    /**
     * The value of the Authorization header answering a challenge.
     *
     * @throws IllegalArgumentException for a challenge that is not MD5 digest
     */
    static String authorization(String challenge, String method, String uri, String username, String password, String clientNonce) {
        Map<String, String> values = parse(challenge);
        String realm = values.get("realm");
        String nonce = values.get("nonce");
        String algorithm = values.containsKey("algorithm") ? values.get("algorithm") : "MD5";
        if (!challenge.startsWith("Digest") || realm == null || nonce == null || !algorithm.equalsIgnoreCase("MD5")) {
            throw new IllegalArgumentException("The server asks for a sign-in method other than MD5 digest");
        }
        boolean usesQuality = values.containsKey("qop") && values.get("qop").contains("auth");
        String secret = md5(username + ':' + realm + ':' + password);
        String request = md5(method + ':' + uri);
        String middle = usesQuality ? nonce + ':' + NONCE_COUNT + ':' + clientNonce + ":auth" : nonce;
        String response = md5(secret + ':' + middle + ':' + request);

        StringBuilder header = new StringBuilder("Digest username=\"").append(username).append("\", realm=\"").append(realm)
                .append("\", nonce=\"").append(nonce).append("\", uri=\"").append(uri)
                .append("\", response=\"").append(response).append("\", algorithm=MD5");
        if (usesQuality) {
            header.append(", qop=auth, nc=").append(NONCE_COUNT).append(", cnonce=\"").append(clientNonce).append('"');
        }
        if (values.containsKey("opaque")) {
            header.append(", opaque=\"").append(values.get("opaque")).append('"');
        }
        return header.toString();
    }

    private static Map<String, String> parse(String challenge) {
        Map<String, String> values = new HashMap<>();
        Matcher matcher = PARAMETER.matcher(challenge);
        while (matcher.find()) {
            values.put(matcher.group(1).toLowerCase(Locale.ROOT), matcher.group(2) != null ? matcher.group(2) : matcher.group(3));
        }
        return values;
    }

    private static String md5(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : hash) {
                hex.append(String.format(Locale.ROOT, "%02x", value & 0xFF));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("MD5 is part of every Java platform", impossible);
        }
    }
}
