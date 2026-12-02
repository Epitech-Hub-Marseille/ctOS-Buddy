package com.ctos.buddy.link;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * A simulated Buddy for the JVM. It uses the real client, command handler and drive watchdog with a fake robot and a synthetic camera, and checks the whole scenario that
 * tools/interop-server.mjs plays. Started by scripts/interop.sh.
 * Arguments: url, fixture json, file holding the server public key.
 */
public final class InteropMain {
    private static final long WAIT_MS = 10_000;
    private static final int[] QUALITY_STEPS = {55, 40, 28, 18};

    public static void main(String[] args) throws Exception {
        JsonObject fixture = JsonParser.parseString(new String(Files.readAllBytes(Paths.get(args[1])))).getAsJsonObject();
        PrivateKey identity = KeyFactory.getInstance("EC").generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(fixture.get("devicePrivateKey").getAsString())));
        PublicKey serverKey = LinkKeys.decodePublicKey(new String(Files.readAllBytes(Paths.get(args[2]))));

        FakeRobot robot = new FakeRobot();
        DriveSafety safety = new DriveSafety();
        AtomicBoolean ready = new AtomicBoolean(false);
        AtomicBoolean controllerSeen = new AtomicBoolean(false);
        AtomicBoolean cameraRunning = new AtomicBoolean(false);
        DeviceLinkClient[] holder = new DeviceLinkClient[1];

        LinkListener listener = new LinkListener() {
            @Override
            public void onStateChange(State state, String detail) {
                System.out.println("state " + state + (detail != null ? " " + detail : ""));
                if (state == State.READY) {
                    ready.set(true);
                }
            }

            @Override
            public void onController(ControllerInfo controller) {
                if (controller.active && "Test Operator".equals(controller.userName)) {
                    controllerSeen.set(true);
                }
            }

            @Override
            public void onCommandReceived(String action, boolean isLiveControl) {
            }

            @Override
            public void onCommandSucceeded(String action) {
            }

            @Override
            public void onCommandError(String action, String message) {
                System.out.println("command error " + action + ": " + message);
            }

            @Override
            public void onVideoStart(int framesPerSecond) {
                cameraRunning.set(true);
            }

            @Override
            public void onVideoStop() {
                cameraRunning.set(false);
            }
        };
        holder[0] = new DeviceLinkClient(args[0], fixture.get("deviceId").getAsString(), identity, serverKey,
                new RobotCommandHandler(safety, () -> robot), listener);
        DriveWatchdog watchdog = new DriveWatchdog(safety, () -> robot, line -> System.out.println(line));
        watchdog.start();
        holder[0].start();

        waitFor(ready, "link ready");
        waitFor(controllerSeen, "controller announcement");
        long frame = 0;
        long deadline = System.currentTimeMillis() + 3_000;
        JsonObject metrics = new JsonObject();
        metrics.addProperty("camera", "on");
        holder[0].sendTelemetry(robot.batteryPercent(), metrics);
        while (System.currentTimeMillis() < deadline) {
            if (cameraRunning.get()) {
                byte[] jpeg = syntheticJpegWithinBudget(frame);
                holder[0].sendVideoFrame(Base64.getEncoder().encodeToString(jpeg));
                frame++;
            }
            Thread.sleep(200);
        }
        holder[0].stop();
        watchdog.stop();

        System.out.println("robot calls: " + robot.calls);
        boolean ok = robot.saw("speak:hi") && robot.saw("mood:happy") && robot.saw("move:1.0,90.0")
                && robot.saw("drive:0.1,0.0") && robot.saw("stop") && frame > 0 && !cameraRunning.get();
        System.out.println(ok ? "simulator ok" : "simulator FAILED");
        System.exit(ok ? 0 : 1);
    }

    private static void waitFor(AtomicBoolean flag, String what) throws InterruptedException {
        long deadline = System.currentTimeMillis() + WAIT_MS;
        while (!flag.get() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        if (!flag.get()) {
            System.out.println("timeout waiting for " + what);
            System.exit(1);
        }
    }

    /** Noisy picture, the worst case for JPEG, shrunk with the same quality steps as the app. */
    private static byte[] syntheticJpegWithinBudget(long seed) throws Exception {
        BufferedImage image = new BufferedImage(LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(seed);
        Graphics2D graphics = image.createGraphics();
        for (int index = 0; index < 4000; index++) {
            graphics.setColor(new Color(random.nextInt(0xFFFFFF)));
            graphics.fillRect(random.nextInt(480), random.nextInt(360), 6, 6);
        }
        graphics.dispose();
        for (int quality : QUALITY_STEPS) {
            byte[] jpeg = encode(image, quality / 100f);
            if (jpeg.length <= LinkConstants.VIDEO_MAX_JPEG_BYTES) {
                return jpeg;
            }
        }
        throw new IllegalStateException("even the lowest quality exceeds the video budget");
    }

    private static byte[] encode(BufferedImage image, float quality) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes);
        writer.setOutput(output);
        writer.write(null, new IIOImage(image, null, null), param);
        output.close();
        writer.dispose();
        return bytes.toByteArray();
    }
}
