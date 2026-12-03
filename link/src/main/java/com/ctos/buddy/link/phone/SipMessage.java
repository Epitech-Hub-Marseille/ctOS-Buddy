package com.ctos.buddy.link.phone;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A SIP request or response (RFC 3261): a start line, headers in order and a body. */
final class SipMessage {
    private static final String LINE_END = "\r\n";

    final String startLine;
    private final List<String[]> headers = new ArrayList<>();
    String body = "";

    SipMessage(String startLine) {
        this.startLine = startLine;
    }

    /** @throws IllegalArgumentException when the datagram is not a SIP message */
    static SipMessage parse(byte[] data, int length) {
        String text = new String(data, 0, length, StandardCharsets.UTF_8);
        int split = text.indexOf(LINE_END + LINE_END);
        if (split < 0 || !text.contains("SIP/2.0")) {
            throw new IllegalArgumentException("Not a SIP message");
        }
        String[] lines = text.substring(0, split).split(LINE_END);
        SipMessage message = new SipMessage(lines[0]);
        for (int index = 1; index < lines.length; index++) {
            int colon = lines[index].indexOf(':');
            if (colon > 0) {
                message.add(fullName(lines[index].substring(0, colon).trim()), lines[index].substring(colon + 1).trim());
            }
        }
        message.body = text.substring(split + 2 * LINE_END.length());
        return message;
    }

    /** Some servers send the one letter forms of the common headers. */
    private static String fullName(String name) {
        switch (name.toLowerCase(Locale.ROOT)) {
            case "v":
                return "Via";
            case "f":
                return "From";
            case "t":
                return "To";
            case "i":
                return "Call-ID";
            case "m":
                return "Contact";
            case "l":
                return "Content-Length";
            case "c":
                return "Content-Type";
            default:
                return name;
        }
    }

    SipMessage add(String name, String value) {
        headers.add(new String[] {name, value});
        return this;
    }

    /** The first header of that name, or null. */
    String header(String name) {
        List<String> values = headers(name);
        return values.isEmpty() ? null : values.get(0);
    }

    List<String> headers(String name) {
        List<String> values = new ArrayList<>();
        for (String[] header : headers) {
            if (header[0].equalsIgnoreCase(name)) {
                values.add(header[1]);
            }
        }
        return values;
    }

    boolean isResponse() {
        return startLine.startsWith("SIP/2.0 ");
    }

    /** 0 for a request. */
    int status() {
        return isResponse() ? Integer.parseInt(startLine.split(" ")[1]) : 0;
    }

    /** The method of a request, or of the request a response answers. */
    String method() {
        if (!isResponse()) {
            return startLine.split(" ")[0];
        }
        String sequence = header("CSeq");
        return sequence == null ? "" : sequence.substring(sequence.indexOf(' ') + 1).trim();
    }

    byte[] toBytes() {
        StringBuilder text = new StringBuilder(startLine).append(LINE_END);
        for (String[] header : headers) {
            text.append(header[0]).append(": ").append(header[1]).append(LINE_END);
        }
        int length = body.getBytes(StandardCharsets.UTF_8).length;
        text.append("Content-Length: ").append(length).append(LINE_END).append(LINE_END).append(body);
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
}
