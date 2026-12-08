package com.ctos.buddy.link.people;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * Recognition by the server: sends it a camera picture and waits briefly for the faces in it. Every
 * way of not getting an answer yields null, and the robot then recognises by itself. After a few
 * pictures in a row without an answer the server is left alone for a while, so that a broken
 * connection does not slow every look down. One look at a time, from one thread.
 */
public final class CentralFaces {
    /** A usual answer takes a tenth of this. */
    static final long ANSWER_TIMEOUT_MS = 800;
    static final int MISSES_BEFORE_PAUSE = 3;
    static final long PAUSE_MS = 10_000;

    /** The link to the server. */
    public interface Sender {
        /**
         * @param personId set for a picture of someone being enrolled, null for a look
         * @param isFromVideo true for a picture of the video the console shows, which can then mark the faces
         */
        boolean sendFacePicture(int ref, String personId, byte[] jpeg, boolean isFromVideo);
    }

    private final Sender sender;
    private final LongSupplier clock;
    private boolean isOffered;
    private int ref;
    private List<FaceObservation> answer;
    private boolean isAnswered;
    private int misses;
    private long pausedUntil;

    public CentralFaces(Sender sender, LongSupplier clock) {
        this.sender = sender;
        this.clock = clock;
    }

    /** Whether the server we are connected to recognises faces at all. */
    public synchronized void setOffered(boolean offered) {
        isOffered = offered;
        misses = 0;
        pausedUntil = 0;
        notifyAll();
    }

    public synchronized boolean isOffered() {
        return isOffered;
    }

    /** Whether a look is worth trying now. */
    public synchronized boolean isAvailable() {
        return isOffered && clock.getAsLong() >= pausedUntil;
    }

    /** @return the faces the server found, empty for none, or null when it gave no answer */
    public List<FaceObservation> look(byte[] jpeg) throws FaceException {
        return look(jpeg, false);
    }

    /** The same for a picture taken from the video as it is sent to the console. */
    public List<FaceObservation> lookAtVideo(byte[] jpeg) throws FaceException {
        return look(jpeg, true);
    }

    private List<FaceObservation> look(byte[] jpeg, boolean isFromVideo) throws FaceException {
        int asked = begin();
        if (!sender.sendFacePicture(asked, null, jpeg, isFromVideo)) {
            return missed();
        }
        return await();
    }

    /** A picture of someone who accepted to be enrolled. The server does not answer it. */
    public void offerSample(String personId, byte[] jpeg) {
        if (isOffered()) {
            sender.sendFacePicture(begin(), personId, jpeg, false);
        }
    }

    public synchronized void answer(int answeredRef, boolean isFailed, List<FaceObservation> faces) {
        if (answeredRef != ref) {
            return; // too late, a newer picture is on its way
        }
        answer = isFailed ? null : faces;
        isAnswered = true;
        notifyAll();
    }

    private synchronized int begin() {
        answer = null;
        isAnswered = false;
        return ++ref;
    }

    private synchronized List<FaceObservation> await() throws FaceException {
        long deadline = System.nanoTime() + ANSWER_TIMEOUT_MS * 1_000_000;
        try {
            while (!isAnswered && isOffered) {
                long left = (deadline - System.nanoTime()) / 1_000_000;
                if (left <= 0) {
                    break;
                }
                wait(left);
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
            throw new FaceException("Interrupted");
        }
        if (answer == null) {
            return missed();
        }
        misses = 0;
        return answer;
    }

    private synchronized List<FaceObservation> missed() {
        if (++misses >= MISSES_BEFORE_PAUSE) {
            misses = 0;
            pausedUntil = clock.getAsLong() + PAUSE_MS;
        }
        return null;
    }
}
