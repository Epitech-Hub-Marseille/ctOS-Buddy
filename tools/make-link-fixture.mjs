// Records one handshake between the TypeScript device and server of ctos-api-contract, with the
// device ephemeral secrets, so the Java tests can replay it and check byte-level compatibility.
// Usage: node tools/make-link-fixture.mjs [path/to/ctos-api-contract]  (default ../ctos-api-contract)
import { writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const contractDir = resolve(process.argv[2] ?? "../ctos-api-contract");
const link = await import(pathToFileURL(resolve(contractDir, "dist/link/index.js")).href);

const server = link.generateIdentity();
const device = link.generateIdentity();
const deviceId = "buddy-fixture-01";

const deviceSide = new link.DeviceHandshake({
  deviceId,
  devicePrivateKey: device.privateKey,
  serverPublicKey: server.publicKey,
});
const serverSide = new link.ServerHandshake(server.privateKey);

const hello = deviceSide.hello();
const challenge = serverSide.onHello(hello);
const { auth, channel: deviceChannel } = deviceSide.onChallenge(challenge);
const serverChannel = serverSide.onAuth(auth, device.publicKey);

const frame = (type, seq, payload) =>
  JSON.stringify({ v: link.LINK_VERSION, id: "fixture", type, ts: 1700000000000, seq, payload });

const serverFrame = serverChannel.encrypt(frame("session.ready", 1, { serverTime: 1700000000000 }));
const deviceFrame = deviceChannel.encrypt(frame("telemetry", 1, { batteryPercent: 80, metrics: {} }));

writeFileSync(
  resolve("link/src/test/resources/link-fixture.json"),
  JSON.stringify(
    {
      deviceId,
      serverPublicKey: server.publicKey,
      devicePrivateKey: device.privateKey,
      devicePublicKey: device.publicKey,
      fingerprint: link.fingerprint(device.publicKey),
      // Secrets of the recorded device handshake, only meant for tests.
      ephemeralPrivate: deviceSide.ecdh.getPrivateKey().toString("base64"),
      nonceA: deviceSide.nonceA.toString("base64"),
      hello,
      challenge,
      auth,
      serverFrame: serverFrame.toString("base64"),
      deviceFrame: deviceFrame.toString("base64"),
    },
    null,
    2,
  ),
);
console.log("wrote link/src/test/resources/link-fixture.json");
