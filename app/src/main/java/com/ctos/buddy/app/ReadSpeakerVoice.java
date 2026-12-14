package com.ctos.buddy.app;

import com.bfr.buddy.speech.shared.ITTSCallback;
import com.bfr.buddy.ui.shared.LabialExpression;
import com.bfr.buddysdk.BuddySDK;
import com.ctos.buddy.link.sound.SpeechQueue;

/** The built-in voice of the Buddy. Only speak through a {@link SpeechQueue}. */
final class ReadSpeakerVoice implements SpeechQueue.Voice {
    @Override
    public void start(String text, final SpeechQueue.Listener listener) {
        BuddySDK.Speech.startSpeaking(text, LabialExpression.SPEAK_NEUTRAL, new ITTSCallback.Stub() {
            @Override
            public void onSuccess(String message) {
                listener.finished(null);
            }

            @Override
            public void onPause() {
            }

            @Override
            public void onResume() {
            }

            @Override
            public void onError(String error) {
                listener.finished("Speech failed: " + error);
            }
        });
    }

    @Override
    public void stop() {
        BuddySDK.Speech.stopSpeaking();
    }
}
