import express from "express";
import helmet from "helmet";
import crypto from "node:crypto";

const app = express();
app.disable("x-powered-by");
app.use(helmet());
app.use(express.json({ limit: "16kb" }));

const PORT = Number(process.env.PORT || 3000);
const sessions = new Map();
const deviceTokens = new Map();
const controllerTokens = new Map();
const rate = new Map();
const CODE_TTL_MS = 5 * 60 * 1000;
const SESSION_TTL_MS = 12 * 60 * 60 * 1000;
const ALLOWED = new Set(["tap", "swipe", "back", "home", "open_app", "stop"]);

const randomToken = () => crypto.randomBytes(32).toString("base64url");
const hash = value => crypto.createHash("sha256").update(value).digest("hex");
const code = () => String(crypto.randomInt(0, 1000000)).padStart(6, "0");
const safeEqual = (a, b) => {
  const aa = Buffer.from(String(a || ""));
  const bb = Buffer.from(String(b || ""));
  return aa.length === bb.length && crypto.timingSafeEqual(aa, bb);
};
function limit(req, res, next) {
  const key = req.ip || "unknown";
  const now = Date.now();
  const old = rate.get(key);
  if (!old || now - old.start > 60_000) rate.set(key, { start: now, count: 1 });
  else if (++old.count > 60) return res.status(429).json({ error: "rate_limited" });
  next();
}
app.use(limit);

function bearer(req) {
  const value = req.headers.authorization || "";
  return value.startsWith("Bearer ") ? value.slice(7) : "";
}
function cleanup() {
  const now = Date.now();
  for (const [id, s] of sessions) {
    if (s.expiresAt < now) {
      sessions.delete(id);
      deviceTokens.delete(s.deviceTokenHash);
      if (s.controllerTokenHash) controllerTokens.delete(s.controllerTokenHash);
    }
  }
}
setInterval(cleanup, 30_000).unref();

app.get("/health", (_req, res) => res.json({ ok: true, service: "remote-controller-relay", version: "0.1.0" }));

// Called by the phone. The one-time code is displayed locally and must be approved on-device.
app.post("/v1/device/pair", (req, res) => {
  const deviceId = String(req.body?.deviceId || "");
  if (!/^[a-zA-Z0-9_-]{8,80}$/.test(deviceId)) return res.status(400).json({ error: "invalid_device_id" });
  const pairingCode = code();
  const deviceToken = randomToken();
  const id = crypto.randomUUID();
  const session = {
    id, deviceId, codeHash: hash(pairingCode), deviceTokenHash: hash(deviceToken),
    controllerTokenHash: null, approved: false, pendingClaim: false,
    commands: [], createdAt: Date.now(), expiresAt: Date.now() + SESSION_TTL_MS
  };
  sessions.set(id, session);
  deviceTokens.set(session.deviceTokenHash, id);
  res.status(201).json({ sessionId: id, pairingCode, deviceToken, expiresInSeconds: 300 });
});

// A trusted controller submits the code shown by the phone. It cannot control the phone until local approval.
app.post("/v1/controller/claim", (req, res) => {
  const pairingCode = String(req.body?.pairingCode || "");
  if (!/^\d{6}$/.test(pairingCode)) return res.status(400).json({ error: "invalid_pairing_code" });
  const now = Date.now();
  const session = [...sessions.values()].find(s => s.codeHash === hash(pairingCode) && !s.approved && !s.pendingClaim && now - s.createdAt <= CODE_TTL_MS);
  if (!session) return res.status(404).json({ error: "pairing_code_expired_or_invalid" });
  const controllerToken = randomToken();
  session.controllerTokenHash = hash(controllerToken);
  session.pendingClaim = true;
  controllerTokens.set(session.controllerTokenHash, session.id);
  res.status(202).json({ sessionId: session.id, controllerToken, status: "awaiting_on_device_approval" });
});

app.post("/v1/device/approve", (req, res) => {
  const token = bearer(req);
  const id = deviceTokens.get(hash(token));
  const session = sessions.get(id);
  if (!session || !session.pendingClaim || session.expiresAt < Date.now()) return res.status(403).json({ error: "no_pending_pairing" });
  session.approved = true;
  res.json({ ok: true, paired: true });
});

app.get("/v1/device/pending", (req, res) => {
  const id = deviceTokens.get(hash(bearer(req)));
  const session = sessions.get(id);
  if (!session) return res.status(401).json({ error: "unauthorized" });
  res.json({ pairingRequest: session.pendingClaim && !session.approved });
});

app.post("/v1/command", (req, res) => {
  const id = controllerTokens.get(hash(bearer(req)));
  const session = sessions.get(id);
  if (!session || !session.approved || session.expiresAt < Date.now()) return res.status(403).json({ error: "not_paired" });
  const command = req.body?.command;
  const args = req.body?.args || {};
  if (!ALLOWED.has(command)) return res.status(400).json({ error: "command_not_allowed" });
  if (command === "tap" && (!Number.isFinite(args.x) || !Number.isFinite(args.y) || args.x < 0 || args.y < 0 || args.x > 10000 || args.y > 10000)) {
    return res.status(400).json({ error: "invalid_coordinates" });
  }
  if (command === "swipe" && !["x1","y1","x2","y2","durationMs"].every(k => Number.isFinite(args[k]))) {
    return res.status(400).json({ error: "invalid_swipe" });
  }
  if (JSON.stringify(args).length > 2000) return res.status(400).json({ error: "args_too_large" });
  const item = { id: crypto.randomUUID(), command, args, createdAt: Date.now() };
  session.commands.push(item);
  if (session.commands.length > 20) session.commands.shift();
  res.status(202).json({ accepted: true, commandId: item.id });
});

app.get("/v1/device/commands", (req, res) => {
  const id = deviceTokens.get(hash(bearer(req)));
  const session = sessions.get(id);
  if (!session || !session.approved || session.expiresAt < Date.now()) return res.status(403).json({ error: "not_paired" });
  const commands = session.commands.splice(0, 5);
  res.json({ commands });
});

app.post("/v1/device/revoke", (req, res) => {
  const id = deviceTokens.get(hash(bearer(req)));
  const session = sessions.get(id);
  if (!session) return res.status(401).json({ error: "unauthorized" });
  sessions.delete(id);
  deviceTokens.delete(session.deviceTokenHash);
  if (session.controllerTokenHash) controllerTokens.delete(session.controllerTokenHash);
  res.json({ ok: true, revoked: true });
});

app.use((err, _req, res, _next) => {
  console.error("request_error", err?.message || "unknown");
  res.status(400).json({ error: "bad_request" });
});
app.listen(PORT, "0.0.0.0", () => console.log(`relay listening on ${PORT}`));
