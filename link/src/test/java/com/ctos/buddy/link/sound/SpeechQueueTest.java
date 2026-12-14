package com.ctos.buddy.link.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.ctos.buddy.link.CommandHandler;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class SpeechQueueTest {
    private static final long LONG_MS = 5_000;
    private static final long SHORT_MS = 100;

    private final FakeVoice voice = new FakeVoice();
    private final Semaphore turn = new Semaphore(1);
    private final BlockingQueue<String> answers = new LinkedBlockingQueue<>();

    @Test
    void says_the_next_sentence_only_after_the_first_finished() throws InterruptedException {
        SpeechQueue queue = new SpeechQueue(voice, turn, LONG_MS, 0);

        queue.speak("one", answer("one"));
        queue.speak("two", answer("two"));

        assertEquals("one", next(voice.started));
        assertNull(voice.started.poll(SHORT_MS, TimeUnit.MILLISECONDS));
        voice.listener.finished(null);
        assertEquals("one said", next(answers));
        assertEquals("two", next(voice.started));
    }

    @Test
    void waits_while_another_sound_has_the_turn() throws InterruptedException {
        turn.acquire();
        SpeechQueue queue = new SpeechQueue(voice, turn, LONG_MS, 0);

        queue.speak("one", answer("one"));

        assertNull(voice.started.poll(SHORT_MS, TimeUnit.MILLISECONDS));
        turn.release();
        assertEquals("one", next(voice.started));
    }

    @Test
    void frees_the_turn_when_the_voice_never_answers() throws InterruptedException {
        SpeechQueue queue = new SpeechQueue(voice, turn, SHORT_MS, 0);

        queue.speak("one", answer("one"));

        assertEquals("one Speech gave no answer in time", next(answers));
        turn.tryAcquire(LONG_MS, TimeUnit.MILLISECONDS);
    }

    @Test
    void stop_drops_what_is_said_and_what_waits() throws InterruptedException {
        SpeechQueue queue = new SpeechQueue(voice, turn, LONG_MS, 0);
        queue.speak("one", answer("one"));
        queue.speak("two", answer("two"));
        next(voice.started);

        queue.stop();

        assertEquals("two Speech was stopped", next(answers));
        assertEquals("one Speech was stopped", next(answers));
        assertNull(voice.started.poll(SHORT_MS, TimeUnit.MILLISECONDS));
    }

    private static String next(BlockingQueue<String> queue) throws InterruptedException {
        return queue.poll(LONG_MS, TimeUnit.MILLISECONDS);
    }

    private CommandHandler.Completion answer(String sentence) {
        return new CommandHandler.Completion() {
            @Override
            public void succeed() {
                answers.add(sentence + " said");
            }

            @Override
            public void fail(String reason) {
                answers.add(sentence + " " + reason);
            }
        };
    }

    private static final class FakeVoice implements SpeechQueue.Voice {
        final BlockingQueue<String> started = new LinkedBlockingQueue<>();
        volatile SpeechQueue.Listener listener;

        @Override
        public void start(String text, SpeechQueue.Listener newListener) {
            listener = newListener;
            started.add(text);
        }

        @Override
        public void stop() {
        }
    }
}
