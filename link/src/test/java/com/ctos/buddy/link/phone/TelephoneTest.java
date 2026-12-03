package com.ctos.buddy.link.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TelephoneTest {
    private static final long WAIT_MS = 5_000;
    private static final int PIECE_BYTES = 320;

    private final AtomicLong now = new AtomicLong();
    private final List<String> done = new CopyOnWriteArrayList<>();
    private final Telephone telephone = new Telephone(new RecordingHandset(), now::get);
    private FakePbx pbx;

    @BeforeEach
    void register() throws Exception {
        pbx = new FakePbx();
        telephone.configure(new PhoneAccount("127.0.0.1", pbx.socket.getLocalPort(), "6001", "secret", 2));
        pbx.acceptRegistration();
        waitFor("status registered");
    }

    @AfterEach
    void close() {
        telephone.configure(null);
        pbx.close();
    }

    @Test
    void rings_aloud_warns_before_opening_the_line_and_closes_it_again() throws Exception {
        SipMessage invite = pbx.invite("call-1");
        waitFor("status ringing");
        pbx.confirm(invite, pbx.expect("SIP/2.0 200"));
        waitFor("status in call");

        assertEquals(List.of("tone", "tone", "line open"),
                done.stream().filter(entry -> entry.equals("tone") || entry.startsWith("line")).collect(java.util.stream.Collectors.toList()));

        telephone.hangUp();
        waitFor("line closed");
    }

    @Test
    void stops_ringing_when_declined() throws Exception {
        pbx.invite("call-2");
        waitFor("status ringing");

        telephone.hangUp();

        waitFor("silence");
    }

    @Test
    void keeps_the_caller_quiet_until_the_warning_tone_ended() {
        telephone.callStarted();

        telephone.heard(new byte[PIECE_BYTES]);
        assertEquals(0, count("voice"));

        now.addAndGet(Sounds.durationMs(Sounds.warningTone()));
        telephone.heard(new byte[PIECE_BYTES]);
        assertEquals(1, count("voice " + 2 * PIECE_BYTES));
    }

    @Test
    void doubles_the_sample_rate_by_filling_in_between() {
        byte[] wide = Sounds.toSpeakerRate(new byte[] {0, 0, 100, 0});

        assertEquals(List.of(0, 50, 100, 100),
                List.of((int) wide[0], (int) wide[2], (int) wide[4], (int) wide[6]));
    }

    private long count(String prefix) {
        return done.stream().filter(entry -> entry.startsWith(prefix)).count();
    }

    private void waitFor(String entry) throws InterruptedException {
        long deadline = System.currentTimeMillis() + WAIT_MS;
        while (!done.contains(entry)) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("Missing " + entry + " in " + done);
            }
            Thread.sleep(20);
        }
    }

    private final class RecordingHandset implements Telephone.Handset {
        @Override
        public boolean canAnswer() {
            return true;
        }

        @Override
        public void openLine() {
            done.add("line open");
        }

        @Override
        public void closeLine() {
            done.add("line closed");
        }

        @Override
        public void playTone(byte[] pcm) {
            done.add("tone");
        }

        @Override
        public void playVoice(byte[] pcm) {
            done.add("voice " + pcm.length);
        }

        @Override
        public void silence() {
            done.add("silence");
        }

        @Override
        public void onStatus(PhoneStatus status) {
            done.add("status " + status.word());
        }
    }
}
