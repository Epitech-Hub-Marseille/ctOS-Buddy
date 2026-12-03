package com.ctos.buddy.link.phone;

import java.util.Arrays;
import java.util.List;

/** The audio part of a session description (RFC 4566): where to send sound and in which codec. */
final class Sdp {
    final String address;
    final int port;
    final int payloadType;

    private Sdp(String address, int port, int payloadType) {
        this.address = address;
        this.port = port;
        this.payloadType = payloadType;
    }

    /** @throws IllegalArgumentException when the offer has no audio in a codec the robot speaks */
    static Sdp parseOffer(String body) {
        String sessionAddress = null;
        String audioAddress = null;
        List<String> media = null;
        boolean isInAudio = false;
        for (String line : body.split("\r?\n")) {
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
                return new Sdp(address, Integer.parseInt(media.get(1)), Integer.parseInt(format));
            }
        }
        throw new IllegalArgumentException("The call offers neither G.711 codec");
    }

    static String answer(String localAddress, int localPort, int payloadType) {
        String codec = payloadType == G711.PAYLOAD_ALAW ? "PCMA" : "PCMU";
        return "v=0\r\n"
                + "o=ctos 1 1 IN IP4 " + localAddress + "\r\n"
                + "s=ctOS Buddy\r\n"
                + "c=IN IP4 " + localAddress + "\r\n"
                + "t=0 0\r\n"
                + "m=audio " + localPort + " RTP/AVP " + payloadType + "\r\n"
                + "a=rtpmap:" + payloadType + ' ' + codec + "/8000\r\n"
                + "a=ptime:20\r\n"
                + "a=sendrecv\r\n";
    }
}
