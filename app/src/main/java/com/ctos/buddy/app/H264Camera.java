package com.ctos.buddy.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.view.Surface;
import com.ctos.buddy.link.LinkConstants;
import com.ctos.buddy.link.CameraZoom;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * One run of the wide angle camera into the hardware H.264 encoder. The camera writes straight into
 * the encoder, so no picture of the video passes through app memory before it is compressed. The
 * recognition view also gets the pictures on the screen, and single ones to look at (CameraFeed).
 *
 * The Vision service must have released the camera first. Use once: open, readUntil, close.
 */
final class H264Camera implements AutoCloseable {
    private static final String WIDE_ANGLE_CAMERA = "0";
    private static final long OPEN_TIMEOUT_MS = 5_000;
    private static final long STALL_TIMEOUT_MS = 3_000;
    private static final long OUTPUT_WAIT_US = 100_000;
    private static final int STILL_BUFFERS = 2;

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
    private H264Encoder encoder;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private Rect sensorArea;
    private double appliedZoom;
    private Surface preview;
    private ImageReader stills;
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
        encoder = new H264Encoder(framesPerSecond);
        CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        sensorArea = manager.getCameraCharacteristics(WIDE_ANGLE_CAMERA)
                .get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        openDevice(manager);
        stills = ImageReader.newInstance(LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT,
                ImageFormat.YUV_420_888, STILL_BUFFERS);
        stills.setOnImageAvailableListener(H264Camera::deliverStill, CALLBACKS);
        startSession();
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

    private static void deliverStill(ImageReader reader) {
        try (Image image = reader.acquireLatestImage()) {
            if (image != null) {
                CameraFeed.get().deliver(StillPictures.copy(image));
            }
        }
    }

    /** Also used again when the screen starts or stops showing the camera, which replaces the session. */
    private void startSession() throws CameraAccessException, InterruptedException, IOException {
        final CountDownLatch answered = new CountDownLatch(1);
        session = null;
        preview = CameraFeed.get().preview();
        List<Surface> outputs = new ArrayList<>(Arrays.asList(encoder.input(), stills.getSurface()));
        if (preview != null) {
            outputs.add(preview);
        }
        camera.createCaptureSession(outputs, new CameraCaptureSession.StateCallback() {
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

    /** Starts or updates the capture. */
    private void applyZoom() throws CameraAccessException {
        appliedZoom = zoom.level();
        session.setRepeatingRequest(request().build(), null, CALLBACKS);
    }

    /** One picture for the encoder and the screen. The zoom is a crop on the sensor, which has pixels to spare. */
    private CaptureRequest.Builder request() throws CameraAccessException {
        int[] area = zoom.cropOf(sensorArea.width(), sensorArea.height());
        CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
        request.addTarget(encoder.input());
        if (preview != null) {
            request.addTarget(preview);
        }
        request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new Range<>(framesPerSecond, framesPerSecond));
        request.set(CaptureRequest.SCALER_CROP_REGION, new Rect(area[0], area[1], area[0] + area[2], area[1] + area[3]));
        return request;
    }

    /** A single capture beside the repeating one: it goes to the video like any other. */
    private void captureStill() throws CameraAccessException {
        CaptureRequest.Builder request = request();
        request.addTarget(stills.getSurface());
        session.capture(request.build(), null, CALLBACKS);
    }

    /** Hands over pictures until the receiver has enough. Throws when the camera stops delivering. */
    void readUntilDone(Receiver receiver) throws IOException, CameraAccessException, InterruptedException {
        long lastOutputAt = SystemClock.elapsedRealtime();
        while (receiver.wantsMore()) {
            if (CameraFeed.get().preview() != preview) {
                startSession();
            }
            if (zoom.level() != appliedZoom) {
                applyZoom();
            }
            if (CameraFeed.get().claimStillRequest()) {
                captureStill();
            }
            if (receiver.takeKeyPictureRequest()) {
                encoder.requestKeyPicture();
            }
            if (encoder.drain(OUTPUT_WAIT_US, receiver::onPicture)) {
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

    @Override
    public void close() {
        if (camera != null) {
            camera.close();
        }
        if (encoder != null) {
            encoder.close();
        }
        if (stills != null) {
            stills.close();
        }
    }
}
