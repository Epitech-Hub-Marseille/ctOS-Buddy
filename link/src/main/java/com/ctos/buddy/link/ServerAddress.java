package com.ctos.buddy.link;

import java.net.URI;
import java.net.URISyntaxException;

/** Turns what a person types in the Host field into the root URL of a ctOS server. */
public final class ServerAddress {
    private ServerAddress() {
    }

    /**
     * "ctos.example.org/" gives "https://ctos.example.org". Plain http has to be typed on purpose.
     *
     * @throws IllegalArgumentException with a message that can be shown on the screen
     */
    public static String normalize(String input) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Type the address of the ctOS server");
        }
        String withScheme = text.contains("://") ? text : "https://" + text;
        URI uri;
        try {
            uri = new URI(withScheme.replaceAll("/+$", ""));
        } catch (URISyntaxException error) {
            throw new IllegalArgumentException("\"" + text + "\" is not a server address");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
        boolean isWeb = scheme.equals("https") || scheme.equals("http");
        boolean hasExtras = uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null;
        if (!isWeb || uri.getHost() == null || hasExtras) {
            throw new IllegalArgumentException("\"" + text + "\" is not a server address");
        }
        return scheme + "://" + uri.getRawAuthority() + uri.getRawPath();
    }
}
