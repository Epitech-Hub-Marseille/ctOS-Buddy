package com.ctos.buddy.link.phone;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketAddress;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** The server side of the conversation, driven message by message by a test. */
final class FakePbx implements AutoCloseable {
    private static final long WAIT_MS = 5_000;

    final DatagramSocket socket;
    private final DatagramSocket media;
    private final LinkedBlockingQueue<SipMessage> received = new LinkedBlockingQueue<>();
    private volatile SocketAddress phone;

    FakePbx() throws IOException {
        InetAddress local = InetAddress.getByName("127.0.0.1");
        socket = new DatagramSocket(0, local);
        media = new DatagramSocket(0, local);
        media.setSoTimeout((int) WAIT_MS);
        Thread reader = new Thread(this::read);
        reader.setDaemon(true);
        reader.start();
    }

    private void read() {
        byte[] buffer = new byte[8_192];
        while (!socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                phone = packet.getSocketAddress();
                received.add(SipMessage.parse(packet.getData(), packet.getLength()));
            } catch (IOException closed) {
                return;
            }
        }
    }

    /** The next message whose start line begins with the text, repeats of others are skipped. */
    SipMessage expect(String start) throws InterruptedException {
        long deadline = System.currentTimeMillis() + WAIT_MS;
        while (System.currentTimeMillis() < deadline) {
            SipMessage message = received.poll(deadline - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
            if (message != null && message.startLine.startsWith(start)) {
                return message;
            }
        }
        throw new AssertionError("The phone did not send " + start);
    }

    void send(SipMessage message) throws IOException {
        byte[] data = message.toBytes();
        socket.send(new DatagramPacket(data, data.length, phone));
    }

    void acceptRegistration() throws Exception {
        SipMessage first = expect("REGISTER");
        send(SipSocket.response(first, 401, "Unauthorized", "pbx").add("WWW-Authenticate", "Digest realm=\"pbx\", nonce=\"n1\""));
        SipMessage second = expect("REGISTER");
        if (second.header("Authorization") == null) {
            throw new AssertionError("No credentials after the challenge");
        }
        send(SipSocket.response(second, 200, "OK", "pbx"));
    }

    SipMessage invite(String callId) throws IOException {
        SipMessage invite = new SipMessage("INVITE sip:6001@127.0.0.1 SIP/2.0")
                .add("Via", "SIP/2.0/UDP 127.0.0.1;branch=z9hG4bK1")
                .add("From", "\"Reception\" <sip:6002@127.0.0.1>;tag=caller")
                .add("To", "<sip:6001@127.0.0.1>")
                .add("Call-ID", callId)
                .add("CSeq", "1 INVITE")
                .add("Contact", "<sip:6002@127.0.0.1:" + socket.getLocalPort() + ">");
        invite.body = "v=0\r\nc=IN IP4 127.0.0.1\r\nm=audio " + media.getLocalPort() + " RTP/AVP 0\r\n";
        send(invite);
        return invite;
    }

    void confirm(SipMessage invite, SipMessage accepted) throws IOException {
        send(new SipMessage("ACK sip:6001@127.0.0.1 SIP/2.0")
                .add("From", invite.header("From"))
                .add("To", accepted.header("To"))
                .add("Call-ID", invite.header("Call-ID"))
                .add("CSeq", "1 ACK"));
    }

    int mediaPort() {
        return media.getLocalPort();
    }

    /** The server's answer to a call the phone placed: 200 with a sound address, a tag and a contact. */
    SipMessage accept(SipMessage invite) throws IOException {
        SipMessage ok = SipSocket.response(invite, 200, "OK", "callee")
                .add("Contact", "<sip:6002@127.0.0.1:" + socket.getLocalPort() + ">")
                .add("Record-Route", "<sip:proxy-b;lr>")
                .add("Record-Route", "<sip:proxy-a;lr>");
        ok.body = "v=0\r\nc=IN IP4 127.0.0.1\r\nm=audio " + media.getLocalPort() + " RTP/AVP 8\r\n";
        send(ok);
        return ok;
    }

    /** Size of the next sound packet from the phone. */
    int receiveSoundPacket() throws IOException {
        DatagramPacket packet = new DatagramPacket(new byte[2_048], 2_048);
        media.receive(packet);
        return packet.getLength();
    }

    @Override
    public void close() {
        socket.close();
        media.close();
    }
}
