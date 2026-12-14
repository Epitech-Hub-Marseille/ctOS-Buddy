package com.ctos.buddy.link.sound;

import com.ctos.buddy.link.CommandHandler;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Has the built-in voice say one sentence at a time, and only while no other sound of the app plays
 * (decision 0016). The turn is held until the voice reports that it finished.
 */
public final class SpeechQueue {
    /** The built-in voice of the robot. */
    public interface Voice {
        /** Starts to speak and returns at once. */
        void start(String text, Listener listener);

        void stop();
    }

    public interface Listener {
        /** @param error null when the sentence was said */
        void finished(String error);
    }

    static final int MAX_WAITING = 8;

    private final BlockingQueue<Utterance> waiting = new ArrayBlockingQueue<>(MAX_WAITING);
    private final Voice voice;
    private final Semaphore turn;
    private final long answerTimeoutMs;
    private final long settleMs;
    private volatile Utterance current;

    /**
     * @param answerTimeoutMs how long to wait for the voice, so that a lost answer cannot mute the robot
     * @param settleMs        silence kept after a sentence, for its audio stream to close
     */
    public SpeechQueue(Voice voice, Semaphore turn, long answerTimeoutMs, long settleMs) {
        this.voice = voice;
        this.turn = turn;
        this.answerTimeoutMs = answerTimeoutMs;
        this.settleMs = settleMs;
        Thread worker = new Thread(this::sayInTurn, "speech-queue");
        worker.setDaemon(true);
        worker.start();
    }

    public void speak(String text, CommandHandler.Completion completion) {
        if (!waiting.offer(new Utterance(text, completion))) {
            completion.fail("Too much is waiting to be said");
        }
    }

    /** Cuts off the sentence being said and forgets those waiting. */
    public void stop() {
        List<Utterance> dropped = new ArrayList<>();
        waiting.drainTo(dropped);
        Utterance speaking = current;
        if (speaking != null) {
            dropped.add(speaking);
        }
        for (Utterance utterance : dropped) {
            utterance.finished("Speech was stopped");
        }
        voice.stop();
    }

    private void sayInTurn() {
        try {
            while (true) {
                current = waiting.take();
                turn.acquire();
                try {
                    say(current);
                } finally {
                    turn.release();
                    current = null;
                }
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
        }
    }

    private void say(Utterance utterance) throws InterruptedException {
        if (utterance.isOver()) {
            return; // stopped while it waited for its turn
        }
        try {
            voice.start(utterance.text, utterance);
            if (!utterance.over.await(answerTimeoutMs, TimeUnit.MILLISECONDS)) {
                voice.stop();
                utterance.finished("Speech gave no answer in time");
            }
        } catch (RuntimeException error) {
            utterance.finished("Speech failed: " + error.getMessage());
        }
        Thread.sleep(settleMs);
    }

    /** One sentence, answered to its command exactly once. */
    private static final class Utterance implements Listener {
        final String text;
        final CountDownLatch over = new CountDownLatch(1);
        private final CommandHandler.Completion completion;

        Utterance(String text, CommandHandler.Completion completion) {
            this.text = text;
            this.completion = completion;
        }

        synchronized boolean isOver() {
            return over.getCount() == 0;
        }

        @Override
        public synchronized void finished(String error) {
            if (isOver()) {
                return;
            }
            over.countDown();
            if (error == null) {
                completion.succeed();
            } else {
                completion.fail(error);
            }
        }
    }
}
