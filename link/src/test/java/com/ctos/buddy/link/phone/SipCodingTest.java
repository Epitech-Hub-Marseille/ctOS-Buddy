package com.ctos.buddy.link.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class SipCodingTest {
    @Test
    void answers_a_challenge_like_the_example_of_rfc_2617() {
        String challenge = "Digest realm=\"testrealm@host.com\", qop=\"auth,auth-int\", "
                + "nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\", opaque=\"5ccc069c403ebaf9f0171e9517f40e41\"";
        String answer = SipDigest.authorization(challenge, "GET", "/dir/index.html", "Mufasa", "Circle Of Life", "0a4f113b");
        assertTrue(answer.contains("response=\"6629fae49393a05397450978507c4ef1\""), answer);
        assertTrue(answer.contains("opaque=\"5ccc069c403ebaf9f0171e9517f40e41\""), answer);
    }

    @Test
    void refuses_a_sign_in_method_it_does_not_know() {
        assertThrows(IllegalArgumentException.class,
                () -> SipDigest.authorization("Basic realm=\"pbx\"", "REGISTER", "sip:pbx", "6001", "x", "y"));
    }

    @Test
    void reads_a_message_with_short_header_names() {
        byte[] data = "SIP/2.0 200 OK\r\nv: SIP/2.0/UDP a\r\ni: abc\r\nCSeq: 2 REGISTER\r\nl: 0\r\n\r\n".getBytes(StandardCharsets.UTF_8);
        SipMessage message = SipMessage.parse(data, data.length);
        assertEquals(200, message.status());
        assertEquals("REGISTER", message.method());
        assertEquals("abc", message.header("call-id"));
        assertEquals("SIP/2.0/UDP a", message.header("Via"));
    }

    @Test
    void takes_the_first_telephone_codec_of_an_offer() {
        Sdp offer = Sdp.parseOffer("v=0\r\nc=IN IP4 10.0.0.1\r\nm=audio 4000 RTP/AVP 9 8 0 101\r\nm=video 5000 RTP/AVP 96\r\n"
                + "c=IN IP4 10.0.0.9\r\n");
        assertEquals("10.0.0.1", offer.address);
        assertEquals(4000, offer.port);
        assertEquals(8, offer.payloadType);
    }

    @Test
    void refuses_an_offer_without_g711_or_with_encrypted_sound() {
        assertThrows(IllegalArgumentException.class, () -> Sdp.parseOffer("c=IN IP4 10.0.0.1\r\nm=audio 4000 RTP/AVP 9 111\r\n"));
        assertThrows(IllegalArgumentException.class, () -> Sdp.parseOffer("c=IN IP4 10.0.0.1\r\nm=audio 4000 RTP/SAVP 0\r\n"));
    }

    @Test
    void both_codecs_give_back_nearly_the_same_sample() {
        for (int payload : new int[] {G711.PAYLOAD_ULAW, G711.PAYLOAD_ALAW}) {
            for (int sample = -32_768; sample <= 32_767; sample += 97) {
                int decoded = G711.decode(G711.encode((short) sample, payload), payload);
                // G.711 is coarser for loud sounds: allow a sixteenth of the value, plus a small floor.
                int allowed = Math.max(64, Math.abs(sample) / 16);
                assertTrue(Math.abs(decoded - sample) <= allowed, payload + ": " + sample + " became " + decoded);
            }
        }
    }
}
