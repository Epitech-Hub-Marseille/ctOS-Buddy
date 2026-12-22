package com.ctos.buddy.link.phone;

import java.util.Arrays;
import java.util.List;

/** The audio part of a session description (RFC 4566): where to send sound and in which codec. */
final class Sdp {
    final String address;
    final int port;
    final int payloadType;
    /** Payload type of telephone-event (RFC 4733) the other side takes keys in, or NO_EVENTS. */
    final int eventPayloadType;

    static final int NO_EVENTS = -1;
    /** What the robot calls telephone-event when it offers it. */
    static final int OFFERED_EVENT_TYPE = 101;

    private Sdp(String address, int port, int payloadType, int eventPayloadType) {
        this.address = address;
        this.port = port;
        this.payloadType = payloadType;
        this.eventPayloadType = eventPayloadType;
    }

    /** @throws IllegalArgumentException when the offer has no audio in a codec the robot speaks */
    static Sdp parseOffer(String body) {
        String sessionAddress = null;
        String audioAddress = null;
        List<String> media = null;
        boolean isInAudio = false;
        int eventType = NO_EVENTS;
        for (String line : body.split("\r?\n")) {
            if (isInAudio && line.startsWith("a=rtpmap:") && line.toLowerCase().contains(" telephone-event/8000")) {
                try {
                    eventType = Integer.parseInt(line.substring("a=rtpmap:".length(), line.indexOf(' ')));
                } catch (NumberFormatException ignored) {
                    // not a payload type, so no events
                }
            }
            if (line.startsWith("m=")) {
                isInAudio = line.startsWith("m=audio ") && media == null;
                media = isInAudio ? Arrays.asList(line.substring(2).split(" ")) : media;
            } else if (line.startsWith("c=IN IP4 ")) {
                String address = line.substring("c=IN IP4 ".length()).trim();
                if (isInAudio) {
                    audioAddress = address;
                } else if (media == null) {
                    sessionAddress = address;
                }
            }
        }
        String address = audioAddress != null ? audioAddress : sessionAddress;
        if (media == null || media.size() < 4 || address == null || !media.get(2).equals("RTP/AVP")) {
            throw new IllegalArgumentException("The call offers no plain audio");
        }
        // The caller lists codecs in order of preference.
        for (String format : media.subList(3, media.size())) {
            if (format.equals("0") || format.equals("8")) {
                return new Sdp(address, Integer.parseInt(media.get(1)), Integer.parseInt(format), eventType);
            }
        }
        throw new IllegalArgumentException("The call offers neither G.711 codec");
    }

    /** What the robot offers when it places a call: both G.711 codecs, the PBX picks one. */
    static String offer(String localAddress, int localPort) {
        return "v=0\r\n"
                + "o=ctos 1 1 IN IP4 " + localAddress + "\r\n"
                + "s=ctOS Buddy\r\n"
                + "c=IN IP4 " + localAddress + "\r\n"
                + "t=0 0\r\n"
                + "m=audio " + localPort + " RTP/AVP 0 8 " + OFFERED_EVENT_TYPE + "\r\n"
                + "a=rtpmap:0 PCMU/8000\r\n"
                + "a=rtpmap:8 PCMA/8000\r\n"
                + "a=rtpmap:" + OFFERED_EVENT_TYPE + " telephone-event/8000\r\n"
                + "a=fmtp:" + OFFERED_EVENT_TYPE + " 0-15\r\n"
                + "a=ptime:20\r\n"
                + "a=sendrecv\r\n";
    }

    static String answer(String localAddress, int localPort, int payloadType, int eventPayloadType) {
        String codec = payloadType == G711.PAYLOAD_ALAW ? "PCMA" : "PCMU";
        boolean hasEvents = eventPayloadType != NO_EVENTS;
        return "v=0\r\n"
                + "o=ctos 1 1 IN IP4 " + localAddress + "\r\n"
                + "s=ctOS Buddy\r\n"
                + "c=IN IP4 " + localAddress + "\r\n"
                + "t=0 0\r\n"
                + "m=audio " + localPort + " RTP/AVP " + payloadType + (hasEvents ? " " + eventPayloadType : "") + "\r\n"
                + "a=rtpmap:" + payloadType + ' ' + codec + "/8000\r\n"
                + (hasEvents ? "a=rtpmap:" + eventPayloadType + " telephone-event/8000\r\na=fmtp:" + eventPayloadType + " 0-15\r\n" : "")
                + "a=ptime:20\r\n"
                + "a=sendrecv\r\n";
    }
}
