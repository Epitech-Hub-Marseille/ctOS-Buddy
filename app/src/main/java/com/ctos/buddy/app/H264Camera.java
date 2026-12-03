package com.ctos.buddy.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.view.Surface;
import com.ctos.buddy.link.CameraZoom;
import com.ctos.buddy.link.LinkConstants;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * One run of the wide angle camera into the hardware H.264 encoder. The camera writes straight into
 * the encoder, so no picture passes through app memory before it is compressed.
 *
 * The Vision service must have released the camera first. Use once: open, readUntil, close.
 */
final class H264Camera implements AutoCloseable {
    private static final String WIDE_ANGLE_CAMERA = "0";
    private static final long OPEN_TIMEOUT_MS = 5_000;
    private static final long STALL_TIMEOUT_MS = 3_000;
    private static final long OUTPUT_WAIT_US = 100_000;
    private static final int REALTIME_PRIORITY = 0;

    /** Receives the encoded pictures and decides how long to go on. */
    interface Receiver {
        boolean wantsMore();

        /** True once after somebody needs a key picture. */
        boolean takeKeyPictureRequest();

        void onPicture(byte[] accessUnit, boolean isKey);
    }

    /** Never quit: the camera still posts callbacks after it is closed. */
    private static final Handler CALLBACKS = startCallbackThread();

    private final CameraZoom zoom;
    private final int framesPerSecond;
    private MediaCodec encoder;
    private Surface encoderInput;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private Rect sensorArea;
    private double appliedZoom;
    /** The encoder gives the parameter sets once, they are repeated in front of every key picture. */
    private byte[] parameterSets = new byte[0];
    private volatile String failure;

    H264Camera(CameraZoom zoom, int framesPerSecond) {
        this.zoom = zoom;
        this.framesPerSecond = framesPerSecond;
    }

    private static Handler startCallbackThread() {
        HandlerThread thread = new HandlerThread("camera-callbacks");
        thread.start();
        return new Handler(thread.getLooper());
    }

    void open(Context context) throws IOException, CameraAccessException, InterruptedException {
        startEncoder();
        CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        sensorArea = manager.getCameraCharacteristics(WIDE_ANGLE_CAMERA)
                .get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        openDevice(manager);
        startSession();
    }

    private void startEncoder() throws IOException {
        MediaFormat format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, LinkConstants.VIDEO_BITS_PER_SECOND);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, framesPerSecond);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, LinkConstants.VIDEO_KEY_PICTURE_SECONDS);
        format.setInteger(MediaFormat.KEY_PRIORITY, REALTIME_PRIORITY);
        encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        encoderInput = encoder.createInputSurface();
        encoder.start();
    }

    @SuppressLint("MissingPermission") // a missing permission arrives as SecurityException, handled by the caller
    private void openDevice(CameraManager manager) throws CameraAccessException, InterruptedException, IOException {
        final CountDownLatch answered = new CountDownLatch(1);
        manager.openCamera(WIDE_ANGLE_CAMERA, new CameraDevice.StateCallback() {
            @Override
            public void onOpened(CameraDevice device) {
                camera = device;
                answered.countDown();
            }

            @Override
            public void onDisconnected(CameraDevice device) {
                failure = "another program took the camera";
                device.close();
                answered.countDown();
            }

            @Override
            public void onError(CameraDevice device, int error) {
                failure = "camera error " + error;
                device.close();
                answered.countDown();
            }
        }, CALLBACKS);
        if (!answered.await(OPEN_TIMEOUT_MS, TimeUnit.MILLISECONDS) || failure != null) {
            throw new IOException("Camera did not open: " + (failure != null ? failure : "no answer"));
        }
    }

    private void startSession() throws CameraAccessException, InterruptedException, IOException {
        final CountDownLatch answered = new CountDownLatch(1);
        camera.createCaptureSession(Collections.singletonList(encoderInput), new CameraCaptureSession.StateCallback() {
            @Override
            public void onConfigured(CameraCaptureSession configured) {
                session = configured;
                answered.countDown();
            }

            @Override
            public void onConfigureFailed(CameraCaptureSession failed) {
                answered.countDown();
            }
        }, CALLBACKS);
        if (!answered.await(OPEN_TIMEOUT_MS, TimeUnit.MILLISECONDS) || session == null) {
            throw new IOException("Camera session could not be configured");
        }
        applyZoom();
    }

    /** Starts or updates the capture. The zoom is a crop on the sensor, which has pixels to spare. */
    private void applyZoom() throws CameraAccessException {
        appliedZoom = zoom.level();
        int[] area = zoom.cropOf(sensorArea.width(), sensorArea.height());
        CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
        request.addTarget(encoderInput);
        request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new Range<>(framesPerSecond, framesPerSecond));
        request.set(CaptureRequest.SCALER_CROP_REGION, new Rect(area[0], area[1], area[0] + area[2], area[1] + area[3]));
        session.setRepeatingRequest(request.build(), null, CALLBACKS);
    }

    /** Hands over pictures until the receiver has enough. Throws when the camera stops delivering. */
    void readUntilDone(Receiver receiver) throws IOException, CameraAccessException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long lastOutputAt = SystemClock.elapsedRealtime();
        while (receiver.wantsMore()) {
            if (zoom.level() != appliedZoom) {
                applyZoom();
            }
            if (receiver.takeKeyPictureRequest()) {
                requestKeyPicture();
            }
            int index = encoder.dequeueOutputBuffer(info, OUTPUT_WAIT_US);
            if (index >= 0) {
                forward(index, info, receiver);
                lastOutputAt = SystemClock.elapsedRealtime();
            }
            if (failure != null) {
                throw new IOException("Camera stopped: " + failure);
            }
            if (SystemClock.elapsedRealtime() - lastOutputAt > STALL_TIMEOUT_MS) {
                throw new IOException("Camera stopped delivering pictures");
            }
        }
    }

    private void requestKeyPicture() {
        Bundle request = new Bundle();
        request.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
        encoder.setParameters(request);
    }

    private void forward(int index, MediaCodec.BufferInfo info, Receiver receiver) {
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
            receiver.onPicture(picture, isKey);
        }
    }

    @Override
    public void close() {
        if (camera != null) {
            camera.close();
        }
        if (encoder != null) {
            encoder.release();
        }
        if (encoderInput != null) {
            encoderInput.release();
        }
    }
}
