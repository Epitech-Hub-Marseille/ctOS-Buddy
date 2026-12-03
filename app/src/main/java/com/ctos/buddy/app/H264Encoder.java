package com.ctos.buddy.app;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Bundle;
import android.view.Surface;
import com.ctos.buddy.link.LinkConstants;
import java.io.IOException;
import java.nio.ByteBuffer;

/** The hardware H.264 encoder for the video of the link, fed through a surface. */
final class H264Encoder implements AutoCloseable {
    private static final int REALTIME_PRIORITY = 0;

    interface Sink {
        void onPicture(byte[] accessUnit, boolean isKey);
    }

    private final MediaCodec encoder;
    private final Surface input;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    /** The encoder gives the parameter sets once, they are repeated in front of every key picture. */
    private byte[] parameterSets = new byte[0];

    H264Encoder(int framesPerSecond) throws IOException {
        MediaFormat format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, LinkConstants.VIDEO_BITS_PER_SECOND);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, framesPerSecond);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, LinkConstants.VIDEO_KEY_PICTURE_SECONDS);
        format.setInteger(MediaFormat.KEY_PRIORITY, REALTIME_PRIORITY);
        encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        input = encoder.createInputSurface();
        encoder.start();
    }

    /** Where the pictures to encode are written. */
    Surface input() {
        return input;
    }

    void requestKeyPicture() {
        Bundle request = new Bundle();
        request.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
        encoder.setParameters(request);
    }

    /** Takes one output of the encoder, waiting this long for it. False when there was none. */
    boolean drain(long waitMicroseconds, Sink sink) {
        int index = encoder.dequeueOutputBuffer(info, waitMicroseconds);
        if (index >= 0) {
            forward(index, sink);
        }
        return index != MediaCodec.INFO_TRY_AGAIN_LATER;
    }

    private void forward(int index, Sink sink) {
        ByteBuffer output = encoder.getOutputBuffer(index);
        output.position(info.offset);
        boolean isConfig = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
        boolean isKey = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
        int prefix = isKey ? parameterSets.length : 0;
        byte[] picture = new byte[prefix + info.size];
        System.arraycopy(parameterSets, 0, picture, 0, prefix);
        output.get(picture, prefix, info.size);
        encoder.releaseOutputBuffer(index, false);
        if (isConfig) {
            parameterSets = picture;
        } else if (info.size > 0) {
            sink.onPicture(picture, isKey);
        }
    }

    @Override
    public void close() {
        encoder.release();
        input.release();
    }
}
