// Minimal device server built on ctos-api-contract, used by scripts/interop.sh to check the Java
// client end to end: handshake, capability report, order commands, direct commands, controller and
// video messages. Exits 0 when every expectation is met, 1 otherwise.
// Usage: node tools/interop-server.mjs <port> <server-key-out-file> [path/to/ctos-api-contract]
import { readFileSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const [port, keyOutFile, contractArg] = process.argv.slice(2);
const contractDir = resolve(contractArg ?? "../ctos-api-contract");
const link = await import(pathToFileURL(resolve(contractDir, "dist/link/index.js")).href);
const { WebSocketServer } = createRequire(resolve(contractDir, "package.json"))("ws");

const fixture = JSON.parse(readFileSync("link/src/test/resources/link-fixture.json", "utf8"));
const server = link.generateIdentity();
writeFileSync(keyOutFile, server.publicKey);

const seen = { capabilities: false, telemetry: false, ordersDone: false, video: false, videoStopped: false };
const FRAMES_BEFORE_STOP = 3;
const STOP_GRACE_MS = 300;
const QUIET_CHECK_MS = 800;
let frameCount = 0;
let stopSentAt = 0;
const succeeded = new Set();
let sendSeq = 0;

const wss = new WebSocketServer({ port: Number(port), path: "/api/ws/device" });
wss.on("listening", () => console.log("interop server ready"));
wss.on("connection", (socket) => {
  const handshake = new link.ServerHandshake(server.privateKey);
  let channel = null;
  const send = (type, payload) => {
    const frame = { v: link.LINK_VERSION, id: `s${sendSeq}`, type, ts: Date.now(), seq: ++sendSeq, payload };
    socket.send(channel.encrypt(JSON.stringify(frame)));
  };

  const onFrame = (jpeg) => {
    seen.video = jpeg[0] === 0xff && jpeg[1] === 0xd8;
    if (stopSentAt && Date.now() - stopSentAt > STOP_GRACE_MS) throw new Error("frame after video.stop");
    if (++frameCount !== FRAMES_BEFORE_STOP) return;
    stopSentAt = Date.now();
    send("video.stop", {});
    setTimeout(() => {
      seen.videoStopped = true;
      finish();
    }, QUIET_CHECK_MS);
  };

  socket.on("message", (data, isBinary) => {
    try {
      if (!channel) {
        if (!handshake.deviceId) {
          const hello = link.parseHello(data.toString());
          if (!hello.ok) throw new Error(hello.error);
          socket.send(JSON.stringify(handshake.onHello(hello.message)));
          return;
        }
        const auth = link.parseAuth(data.toString());
        if (!auth.ok) throw new Error(auth.error);
        channel = handshake.onAuth(auth.message, fixture.devicePublicKey);
        send("session.ready", { serverTime: Date.now() });
        return;
      }
      if (!isBinary) throw new Error("text frame after handshake");
      const parsed = link.parseDeviceMessage(channel.decrypt(data).toString());
      if (!parsed.ok) throw new Error(parsed.error);
      const message = parsed.message;
      if (message.type === "video.frame") {
        onFrame(Buffer.from(message.payload.data, "base64"));
      } else if (message.type === "capabilities.report") {
        seen.capabilities = message.payload.protocol === "buddy.v1" && message.payload.actions.length === 4
          && message.payload.video?.codec === "jpeg";
        send("command", { commandId: "c1", action: "speak", params: { text: "hi" }, direct: false });
        send("command", { commandId: "c2", action: "set_mood", params: { mood: "happy" }, direct: false });
        send("command", { commandId: "c3", action: "move_to", params: { forwardM: 1, turnDeg: 90 }, direct: false });
        send("session.controller", { active: true, userName: "Test Operator", role: "operator" });
        send("video.start", { fps: 5 });
        // A short drive stream, then silence: the robot must stop by itself.
        let ticks = 0;
        const stream = setInterval(() => {
          send("command", { commandId: `d${ticks}`, action: "drive", params: { linear: 0.1, angular: 0 }, direct: true });
          if (++ticks === 5) clearInterval(stream);
        }, 100);
      } else if (message.type === "command.result") {
        if (message.payload.status === "succeeded") succeeded.add(message.payload.ref);
        seen.ordersDone = ["c1", "c2", "c3"].every((id) => succeeded.has(id));
      } else if (message.type === "telemetry") {
        seen.telemetry = message.payload.batteryPercent === 77;
      }
      finish();
    } catch (error) {
      console.error("interop failure:", error.message);
      process.exit(1);
    }
  });
});

function finish() {
  if (Object.values(seen).every(Boolean)) {
    console.log("interop ok", JSON.stringify(seen));
    process.exit(0);
  }
}
setTimeout(() => {
  console.error("interop timeout", JSON.stringify(seen));
  process.exit(1);
}, 15000);
