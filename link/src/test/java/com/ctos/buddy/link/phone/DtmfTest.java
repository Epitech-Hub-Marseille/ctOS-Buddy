package com.ctos.buddy.link.phone;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import org.junit.jupiter.api.Test;

class DtmfTest {
    private static final String OFFER_WITH_EVENTS = "v=0\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\n"
            + "m=audio 4000 RTP/AVP 0 101\r\na=rtpmap:0 PCMU/8000\r\na=rtpmap:101 telephone-event/8000\r\n";

    @Test
    void reads_the_payload_type_of_telephone_events_from_an_offer() {
        assertEquals(101, Sdp.parseOffer(OFFER_WITH_EVENTS).eventPayloadType);
        assertEquals(Sdp.NO_EVENTS, Sdp.parseOffer("v=0\r\nc=IN IP4 127.0.0.1\r\nm=audio 4000 RTP/AVP 0\r\na=rtpmap:0 PCMU/8000\r\n").eventPayloadType);
    }

    @Test
    void offers_and_answers_telephone_events() {
        assertTrue(Sdp.offer("127.0.0.1", 5000).contains("telephone-event/8000"));
        assertTrue(Sdp.answer("127.0.0.1", 5000, 0, 101).contains("m=audio 5000 RTP/AVP 0 101"));
        assertTrue(!Sdp.answer("127.0.0.1", 5000, 0, Sdp.NO_EVENTS).contains("telephone-event"));
    }

    @Test
    void a_key_sounds_as_two_tones_and_a_pause() {
        byte[] pcm = Dtmf.tone('5');
        assertEquals((Dtmf.SAMPLE_RATE * (Dtmf.TONE_MS + Dtmf.PAUSE_MS) / 1_000) * 2, pcm.length);
        assertEquals(0, pcm[pcm.length - 1]);
        assertEquals(-1, Dtmf.indexOf('x'));
    }

    @Test
    void sends_a_key_as_telephone_events_ending_three_times() throws Exception {
        try (DatagramSocket listener = new DatagramSocket(0, java.net.InetAddress.getByName("127.0.0.1"));
             RtpStream stream = new RtpStream()) {
            listener.setSoTimeout(1_000);
            String offer = OFFER_WITH_EVENTS.replace("4000", String.valueOf(listener.getLocalPort()));
            stream.connectTo(Sdp.parseOffer(offer));
            stream.sendDigit('#');
            int events = 0;
            int ends = 0;
            boolean isFirstMarked = false;
            try {
                while (true) {
                    byte[] buffer = new byte[64];
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    listener.receive(packet);
                    if (events == 0) {
                        isFirstMarked = (buffer[1] & 0x80) != 0;
                    }
                    assertEquals(101, buffer[1] & 0x7F);
                    assertEquals(11, buffer[12]); // # is event 11
                    events++;
                    ends += (buffer[13] & 0x80) != 0 ? 1 : 0;
                }
            } catch (java.net.SocketTimeoutException done) {
                // everything arrived
            }
            assertEquals(Dtmf.TONE_MS / 20 + 3, events);
            assertEquals(3, ends);
            assertTrue(isFirstMarked);
        }
    }

    @Test
    void sends_a_key_as_sound_when_the_other_side_takes_no_events() throws Exception {
        try (DatagramSocket listener = new DatagramSocket(0, java.net.InetAddress.getByName("127.0.0.1"));
             RtpStream stream = new RtpStream()) {
            listener.setSoTimeout(1_000);
            stream.connectTo(Sdp.parseOffer("v=0\r\nc=IN IP4 127.0.0.1\r\nm=audio " + listener.getLocalPort()
                    + " RTP/AVP 0\r\na=rtpmap:0 PCMU/8000\r\n"));
            stream.sendDigit('1');
            byte[] buffer = new byte[400];
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            listener.receive(packet);
            assertEquals(0, buffer[1] & 0x7F);
            assertEquals(172, packet.getLength());
        }
    }
}
