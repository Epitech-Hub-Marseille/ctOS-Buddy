package com.ctos.buddy.link.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SipPhoneTest {
    private static final int ANSWER_AFTER_SECONDS = 1;

    private final Recorder events = new Recorder();
    private FakePbx pbx;
    private SipPhone phone;

    @BeforeEach
    void register() throws Exception {
        pbx = new FakePbx();
        phone = new SipPhone(new PhoneAccount("127.0.0.1", pbx.socket.getLocalPort(), "6001", "secret", ANSWER_AFTER_SECONDS), events);
        phone.start();
        pbx.acceptRegistration();
        events.expect("REGISTERED ");
    }

    @AfterEach
    void close() {
        phone.stop();
        pbx.close();
    }

    @Test
    void rings_answers_by_itself_carries_sound_and_hangs_up() throws Exception {
        SipMessage invite = pbx.invite("call-1");
        pbx.expect("SIP/2.0 180");
        events.expect("RINGING Reception (6002)");
        SipMessage accepted = pbx.expect("SIP/2.0 200");
        assertTrue(accepted.body.contains("RTP/AVP 0"), accepted.body);
        pbx.confirm(invite, accepted);
        events.expect("started");

        phone.sendSound(new byte[2 * RtpStream.SAMPLES_PER_PACKET]);
        assertEquals(12 + RtpStream.SAMPLES_PER_PACKET, pbx.receiveSoundPacket());

        phone.hangUp();
        SipMessage bye = pbx.expect("BYE sip:6002@127.0.0.1");
        assertEquals("call-1", bye.header("Call-ID"));
        assertEquals(accepted.header("To"), bye.header("From"));
        events.expect("ended");
    }

    @Test
    void ends_the_call_when_the_caller_hangs_up() throws Exception {
        SipMessage invite = pbx.invite("call-2");
        pbx.confirm(invite, pbx.expect("SIP/2.0 200"));
        events.expect("started");
        pbx.send(new SipMessage("BYE sip:6001@127.0.0.1 SIP/2.0")
                .add("From", invite.header("From")).add("To", invite.header("To"))
                .add("Call-ID", "call-2").add("CSeq", "2 BYE"));
        pbx.expect("SIP/2.0 200");
        events.expect("ended");
    }

    @Test
    void can_be_declined_while_ringing_so_nobody_listens_in() throws Exception {
        pbx.invite("call-3");
        pbx.expect("SIP/2.0 180");
        phone.hangUp();
        pbx.expect("SIP/2.0 603");
        Thread.sleep(1_000 * ANSWER_AFTER_SECONDS + 200);
        assertTrue(events.seen.indexOf("started") < 0, "answered after being declined");
    }

    @Test
    void turns_calls_away_while_the_robot_must_not_listen() throws Exception {
        events.isWilling = false;
        pbx.invite("call-4");
        pbx.expect("SIP/2.0 480");
    }

    @Test
    void is_busy_for_a_second_caller() throws Exception {
        pbx.invite("call-5");
        pbx.expect("SIP/2.0 180");
        pbx.invite("call-6");
        pbx.expect("SIP/2.0 486");
    }

    @Test
    void places_a_call_signs_in_when_asked_carries_sound_and_hangs_up() throws Exception {
        phone.dial("6002");
        events.expect("DIALING 6002");
        SipMessage first = pbx.expect("INVITE sip:6002@127.0.0.1");
        assertTrue(first.body.contains("RTP/AVP 0 8"), first.body);
        pbx.send(SipSocket.response(first, 401, "Unauthorized", "pbx").add("WWW-Authenticate", "Digest realm=\"pbx\", nonce=\"n2\""));
        pbx.expect("ACK sip:6002@127.0.0.1");

        SipMessage second = pbx.expect("INVITE sip:6002@127.0.0.1");
        assertTrue(second.header("Authorization") != null, "no credentials after the challenge");
        assertEquals("2 INVITE", second.header("CSeq"));
        pbx.send(SipSocket.response(second, 180, "Ringing", "callee"));
        SipMessage ok = pbx.accept(second);
        SipMessage ack = pbx.expect("ACK sip:6002@127.0.0.1");
        assertEquals("2 ACK", ack.header("CSeq"));
        assertEquals(java.util.List.of("<sip:proxy-a;lr>", "<sip:proxy-b;lr>"), ack.headers("Route"));
        events.expect("started");
        events.expect("IN_CALL 6002");

        phone.sendSound(new byte[2 * RtpStream.SAMPLES_PER_PACKET]);
        assertEquals(12 + RtpStream.SAMPLES_PER_PACKET, pbx.receiveSoundPacket());

        phone.hangUp();
        SipMessage bye = pbx.expect("BYE sip:6002@127.0.0.1");
        assertEquals(ok.header("To"), bye.header("To"));
        events.expect("ended");
    }

    @Test
    void cancels_a_call_that_is_still_ringing() throws Exception {
        phone.dial("6003");
        SipMessage invite = pbx.expect("INVITE sip:6003@127.0.0.1");
        pbx.send(SipSocket.response(invite, 180, "Ringing", "callee"));
        phone.hangUp();
        SipMessage cancel = pbx.expect("CANCEL sip:6003@127.0.0.1");
        assertEquals(invite.header("Via"), cancel.header("Via"));
        assertEquals("1 CANCEL", cancel.header("CSeq"));
        pbx.send(SipSocket.response(invite, 487, "Request Terminated", "callee"));
        pbx.expect("ACK sip:6003@127.0.0.1");
        events.expect("REGISTERED ");
    }

    @Test
    void says_why_a_call_did_not_happen() throws Exception {
        phone.dial("6004");
        pbx.send(SipSocket.response(pbx.expect("INVITE sip:6004@127.0.0.1"), 486, "Busy Here", "callee"));
        pbx.expect("ACK sip:6004@127.0.0.1");
        events.expect("FAILED Busy");
    }

    @Test
    void writes_the_hash_key_so_that_the_address_stays_valid() throws Exception {
        phone.dial("*21#");
        pbx.expect("INVITE sip:*21%23@127.0.0.1");
    }

    @Test
    void refuses_what_a_keypad_cannot_write_and_a_second_call() throws Exception {
        phone.dial("6002;rm");
        events.expect("FAILED Not a number the telephone can dial");

        phone.dial("6005");
        pbx.expect("INVITE sip:6005@127.0.0.1");
        phone.dial("6006");
        events.expect("FAILED Already on a call");
    }

    @Test
    void turns_an_incoming_call_away_while_dialling() throws Exception {
        phone.dial("6007");
        pbx.expect("INVITE sip:6007@127.0.0.1");
        pbx.invite("call-7");
        pbx.expect("SIP/2.0 486");
    }

    @Test
    void ends_a_placed_call_when_the_other_side_hangs_up() throws Exception {
        phone.dial("6008");
        SipMessage invite = pbx.expect("INVITE sip:6008@127.0.0.1");
        SipMessage ok = pbx.accept(invite);
        pbx.expect("ACK");
        events.expect("started");
        pbx.send(new SipMessage("BYE sip:6001@127.0.0.1 SIP/2.0")
                .add("From", ok.header("To")).add("To", invite.header("From"))
                .add("Call-ID", invite.header("Call-ID")).add("CSeq", "1 BYE"));
        pbx.expect("SIP/2.0 200");
        events.expect("ended");
    }

    private static final class Recorder implements SipPhone.Listener {
        private final LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<>();
        final StringBuilder seen = new StringBuilder();
        volatile boolean isWilling = true;

        void expect(String event) throws InterruptedException {
            String next;
            do {
                next = queue.poll(5, TimeUnit.SECONDS);
                if (next == null) {
                    throw new AssertionError("Missing event " + event + ", saw " + seen);
                }
            } while (!next.equals(event));
        }

        private synchronized void add(String event) {
            seen.append(event).append(';');
            queue.add(event);
        }

        @Override
        public void onState(SipPhone.State state, String detail) {
            add(state + " " + detail);
        }

        @Override
        public boolean canAnswer() {
            return isWilling;
        }

        @Override
        public void onCallStarted(String caller) {
            add("started");
        }

        @Override
        public void onCallEnded() {
            add("ended");
        }

        @Override
        public void onSound(byte[] pcm) {
        }
    }
}
