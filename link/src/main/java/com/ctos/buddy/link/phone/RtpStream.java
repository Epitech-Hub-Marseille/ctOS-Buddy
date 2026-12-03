package com.ctos.buddy.link.phone;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.util.Random;

/**
 * Sound of one call (RTP, RFC 3550) in G.711. The robot side is 16 bit little endian PCM at 8 kHz.
 */
final class RtpStream implements AutoCloseable {
    interface Receiver {
        void onSound(byte[] pcm);
    }

    /** 20 ms at 8 kHz, one packet. */
    static final int SAMPLES_PER_PACKET = 160;
    private static final int HEADER_BYTES = 12;
    private static final int VERSION_2 = 0x80;
    private static final int PAYLOAD_TYPE_MASK = 0x7F;
    private static final int RECEIVE_BUFFER_BYTES = 2_048;

    private final DatagramSocket socket;
    private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
    private final int sourceId = new Random().nextInt();
    private volatile InetSocketAddress remote;
    private volatile int payloadType;
    private int sequence = new Random().nextInt(0x8000);
    private int timestamp;
    private volatile long packetsReceived;

    RtpStream() throws IOException {
        socket = new DatagramSocket();
    }

    int localPort() {
        return socket.getLocalPort();
    }

    long packetsReceived() {
        return packetsReceived;
    }

    void connectTo(Sdp offer) {
        remote = new InetSocketAddress(offer.address, offer.port);
        payloadType = offer.payloadType;
    }

    void startReceiving(Receiver receiver) {
        Thread thread = new Thread(() -> receive(receiver), "rtp-receive");
        thread.setDaemon(true);
        thread.start();
    }

    /** Takes PCM in any amount and sends it in packets of 20 ms. */
    synchronized void send(byte[] pcm) throws IOException {
        pending.write(pcm, 0, pcm.length);
        byte[] waiting = pending.toByteArray();
        int packetBytes = SAMPLES_PER_PACKET * 2;
        int offset = 0;
        for (; offset + packetBytes <= waiting.length; offset += packetBytes) {
            sendPacket(waiting, offset);
        }
        pending.reset();
        pending.write(waiting, offset, waiting.length - offset);
    }

    private void sendPacket(byte[] pcm, int offset) throws IOException {
        byte[] packet = new byte[HEADER_BYTES + SAMPLES_PER_PACKET];
        packet[0] = (byte) VERSION_2;
        packet[1] = (byte) payloadType;
        packet[2] = (byte) (sequence >> 8);
        packet[3] = (byte) sequence;
        writeInt(packet, 4, timestamp);
        writeInt(packet, 8, sourceId);
        for (int index = 0; index < SAMPLES_PER_PACKET; index++) {
            int at = offset + index * 2;
            short sample = (short) ((pcm[at] & 0xFF) | (pcm[at + 1] << 8));
            packet[HEADER_BYTES + index] = G711.encode(sample, payloadType);
        }
        sequence++;
        timestamp += SAMPLES_PER_PACKET;
        socket.send(new DatagramPacket(packet, packet.length, remote));
    }

    private static void writeInt(byte[] packet, int offset, int value) {
        for (int index = 0; index < 4; index++) {
            packet[offset + index] = (byte) (value >> (24 - 8 * index));
        }
    }

    private void receive(Receiver receiver) {
        byte[] buffer = new byte[RECEIVE_BUFFER_BYTES];
        while (!socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                // Sound from anywhere but the address the server named is not part of this call.
                boolean isFromCall = packet.getAddress().equals(remote.getAddress());
                if (isFromCall && packet.getLength() > HEADER_BYTES && (buffer[1] & PAYLOAD_TYPE_MASK) == payloadType) {
                    packetsReceived++;
                    receiver.onSound(decode(buffer, packet.getLength()));
                }
            } catch (IOException error) {
                if (!socket.isClosed()) {
                    return; // the network went away, the call watchdog ends the call
                }
            }
        }
    }

    private byte[] decode(byte[] packet, int length) {
        // Four bytes per contributing source may sit between the fixed header and the sound.
        int start = HEADER_BYTES + 4 * (packet[0] & 0x0F);
        byte[] pcm = new byte[Math.max(0, length - start) * 2];
        for (int index = 0; index < pcm.length / 2; index++) {
            short sample = G711.decode(packet[start + index], payloadType);
            pcm[index * 2] = (byte) sample;
            pcm[index * 2 + 1] = (byte) (sample >> 8);
        }
        return pcm;
    }

    @Override
    public void close() {
        socket.close();
    }
}
