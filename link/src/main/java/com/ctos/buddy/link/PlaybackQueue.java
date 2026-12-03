package com.ctos.buddy.link;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/**
 * Sound waiting for the speaker, as short pieces so that stopping takes effect at once. Live speech
 * that piled up behind a network stall is dropped, oldest first: arriving late is worse than a gap.
 */
public final class PlaybackQueue {
    /** Half a second of speech may wait. */
    static final int MAX_SPEECH_BACKLOG_BYTES = LinkConstants.AUDIO_BYTES_PER_SECOND / 2;

    private final Deque<byte[]> pieces = new ArrayDeque<>();
    private int queuedBytes;
    private boolean isHoldingClip;

    /** Speech interrupts a clip: the operator is saying something now. */
    public synchronized void addSpeech(byte[] pcm) {
        if (isHoldingClip) {
            clear();
        }
        append(pcm);
        while (queuedBytes > MAX_SPEECH_BACKLOG_BYTES && pieces.size() > 1) {
            queuedBytes -= pieces.removeFirst().length;
        }
        notifyAll();
    }

    /** Replaces whatever was waiting. */
    public synchronized void playClip(byte[] pcm) {
        clear();
        for (int start = 0; start < pcm.length; start += LinkConstants.AUDIO_PIECE_BYTES) {
            append(Arrays.copyOfRange(pcm, start, Math.min(pcm.length, start + LinkConstants.AUDIO_PIECE_BYTES)));
        }
        isHoldingClip = true;
        notifyAll();
    }

    public synchronized void clear() {
        pieces.clear();
        queuedBytes = 0;
        isHoldingClip = false;
    }

    /** The next piece, waiting for one up to the given time. Null when none came. */
    public synchronized byte[] take(long waitMs) throws InterruptedException {
        if (pieces.isEmpty()) {
            wait(waitMs);
        }
        byte[] piece = pieces.pollFirst();
        if (piece != null) {
            queuedBytes -= piece.length;
        }
        return piece;
    }

    private void append(byte[] piece) {
        pieces.addLast(piece);
        queuedBytes += piece.length;
    }
}
