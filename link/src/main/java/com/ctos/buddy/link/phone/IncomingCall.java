package com.ctos.buddy.link.phone;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One call from the moment it rings, with what is needed to answer it or to hang up. */
final class IncomingCall {
    private static final Pattern DISPLAY_NAME = Pattern.compile("^\\s*\"([^\"]*)\"");
    /** The user part of an address: 6002 in <sip:6002@pbx.local>. */
    private static final Pattern USER = Pattern.compile("sip:([^@;>]+)@");
    private static final Pattern ADDRESS = Pattern.compile("<([^>]+)>");
    private static final int MAX_CALLER_LENGTH = 40;

    final SipMessage invite;
    final String callId;
    final String localTag;
    Sdp offer;
    RtpStream sound;
    /** The latest answer to the INVITE, repeated when the server repeats the question. */
    SipMessage answer;
    boolean isAnswered;
    boolean isAcknowledged;

    IncomingCall(SipMessage invite, Sdp offer, String localTag) {
        this.invite = invite;
        this.offer = offer;
        this.callId = invite.header("Call-ID");
        this.localTag = localTag;
    }

    /** Name and extension of the caller as the server gives them, for the banner. */
    String caller() {
        String from = invite.header("From");
        Matcher name = DISPLAY_NAME.matcher(from);
        Matcher user = USER.matcher(from);
        String number = user.find() ? user.group(1) : "unknown";
        String text = name.find() && !name.group(1).isEmpty() && !name.group(1).equals(number)
                ? name.group(1) + " (" + number + ")" : number;
        return text.length() > MAX_CALLER_LENGTH ? text.substring(0, MAX_CALLER_LENGTH) : text;
    }

    /** Where requests of this call go: the contact of the caller. */
    String remoteTarget() {
        String contact = invite.header("Contact");
        if (contact == null) {
            contact = invite.header("From");
        }
        Matcher address = ADDRESS.matcher(contact);
        return address.find() ? address.group(1) : contact.split(";")[0].trim();
    }
}
