package com.ctos.buddy.link.phone;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.PortUnreachableException;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * The UDP socket to one SIP server and the messages that go through it. The socket is connected to
 * the server, so nothing from other addresses arrives.
 */
final class SipSocket implements AutoCloseable {
    private static final int MAX_DATAGRAM_BYTES = 8_192;
    private static final int KEEP_ALIVE_BYTES = 4;
    private static final String AGENT = "ctOS Buddy";

    private final DatagramSocket socket;
    private final PhoneAccount account;
    private final Random random = new Random();
    final String localAddress;

    SipSocket(PhoneAccount account) throws IOException {
        this.account = account;
        socket = new DatagramSocket();
        InetSocketAddress server = new InetSocketAddress(account.server, account.port);
        if (server.isUnresolved()) {
            socket.close();
            throw new IOException("unknown host");
        }
        socket.connect(server);
        localAddress = socket.getLocalAddress().getHostAddress();
    }

    void startReceiving(Consumer<SipMessage> receiver) {
        Thread thread = new Thread(() -> receive(receiver), "sip-receive");
        thread.setDaemon(true);
        thread.start();
    }

    private void receive(Consumer<SipMessage> receiver) {
        byte[] buffer = new byte[MAX_DATAGRAM_BYTES];
        while (!socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                if (packet.getLength() > KEEP_ALIVE_BYTES) {
                    receiver.accept(SipMessage.parse(packet.getData(), packet.getLength()));
                }
            } catch (PortUnreachableException nothingListens) {
                // Reported for an earlier datagram. Repeating the request deals with a silent server.
            } catch (IllegalArgumentException notSip) {
                // A stray datagram, a telephone ignores it.
            } catch (IOException error) {
                return; // the socket was closed, or the network went away and requests will time out
            }
        }
    }

    void send(SipMessage message) {
        byte[] data = message.toBytes();
        try {
            socket.send(new DatagramPacket(data, data.length));
        } catch (IOException error) {
            // UDP gives no promise anyway. Requests are repeated and give up with a message.
        }
    }

    /** A new request with the headers every one carries. */
    SipMessage request(String method, String uri) {
        return new SipMessage(method + ' ' + uri + " SIP/2.0")
                .add("Via", "SIP/2.0/UDP " + localAddress + ':' + socket.getLocalPort() + ";branch=z9hG4bK" + token() + ";rport")
                .add("Max-Forwards", "70")
                .add("User-Agent", AGENT);
    }

    /** @param tag added to the To header when it has none, null to leave it as it is */
    static SipMessage response(SipMessage request, int status, String reason, String tag) {
        SipMessage response = new SipMessage("SIP/2.0 " + status + ' ' + reason);
        copy(response, "Via", request.headers("Via"));
        copy(response, "Record-Route", request.headers("Record-Route"));
        String to = request.header("To");
        return response.add("From", request.header("From"))
                .add("To", tag == null || to.contains(";tag=") ? to : to + ";tag=" + tag)
                .add("Call-ID", request.header("Call-ID"))
                .add("CSeq", request.header("CSeq"))
                .add("User-Agent", AGENT);
    }

    private static void copy(SipMessage to, String name, List<String> values) {
        for (String value : values) {
            to.add(name, value);
        }
    }

    /** Where the server reaches this telephone. */
    String contact() {
        return "<sip:" + account.username + '@' + localAddress + ':' + socket.getLocalPort() + '>';
    }

    /** Random text for tags, branches and identifiers. */
    String token() {
        return Long.toHexString(random.nextLong() & Long.MAX_VALUE);
    }

    @Override
    public void close() {
        socket.close();
    }
}
