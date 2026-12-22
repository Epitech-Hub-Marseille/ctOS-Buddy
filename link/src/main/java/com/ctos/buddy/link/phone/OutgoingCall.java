package com.ctos.buddy.link.phone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A call the robot places, from the first INVITE to the BYE, with what is needed to answer the server. */
final class OutgoingCall {
    private static final Pattern ADDRESS = Pattern.compile("<([^>]+)>");

    final String number;
    final String callId;
    final String localTag;
    /** sip:number@server. The # of a keypad has to be written %23 in an address. */
    final String uri;
    final RtpStream sound;
    /** The INVITE as last sent. CSeq goes up when it is sent again with credentials. */
    SipMessage invite;
    int sequence = 1;
    boolean hasSentCredentials;
    boolean isRinging;
    boolean isAnswered;
    boolean isCancelled;
    /** To header of the answer, with the tag of the other side. */
    String remoteTo;
    String remoteTarget;
    List<String> routes = new ArrayList<>();
    ScheduledFuture<?> resend;
    ScheduledFuture<?> ringTimer;

    OutgoingCall(String number, String server, String callId, String localTag, RtpStream sound) {
        this.number = number;
        this.callId = callId;
        this.localTag = localTag;
        this.sound = sound;
        this.uri = "sip:" + number.replace("#", "%23") + '@' + server;
    }

    /** From the answer: where requests of this call go, and through which proxies. */
    void learnRoute(SipMessage answer) {
        remoteTo = answer.header("To");
        String contact = answer.header("Contact");
        Matcher address = contact == null ? null : ADDRESS.matcher(contact);
        remoteTarget = address != null && address.find() ? address.group(1)
                : contact != null ? contact.split(";")[0].trim() : uri;
        // The proxies are listed in the order they were met on the way back, requests take it the other way.
        routes = new ArrayList<>(answer.headers("Record-Route"));
        Collections.reverse(routes);
    }
}
