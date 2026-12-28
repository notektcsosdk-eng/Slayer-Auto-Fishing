import http from "node:http";
import crypto from "node:crypto";

const PORT = Number(process.env.PORT || 3000);
const API_KEY = process.env.CONTROLLER_API_KEY || "";
const MAX_BODY = 2 * 1024 * 1024;
const pairings = new Map();
const devices = new Map();
const commands = new Map();

function send(res, status, value) {
  const body = JSON.stringify(value);
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "content-length": Buffer.byteLength(body) });
  res.end(body);
}
function readBody(req) {
  return new Promise((resolve, reject) => {
    let data = "";
    req.on("data", chunk => {
      data += chunk;
      if (Buffer.byteLength(data) > MAX_BODY) { reject(new Error("BODY_TOO_LARGE")); req.destroy(); }
    });
    req.on("end", () => {
      try { resolve(data ? JSON.parse(data) : {}); } catch { reject(new Error("INVALID_JSON")); }
    });
    req.on("error", reject);
  });
}
function bearer(req) {
  const value = req.headers.authorization || "";
  return value.startsWith("Bearer ") ? value.slice(7) : "";
}
function safeEqual(a, b) {
  const aa = Buffer.from(a), bb = Buffer.from(b);
  return aa.length === bb.length && crypto.timingSafeEqual(aa, bb);
}
function requireController(req, res) {
  if (!API_KEY || !safeEqual(bearer(req), API_KEY)) { send(res, 401, { error: "unauthorized" }); return false; }
  return true;
}
function activeDevice() {
  const now = Date.now();
  for (const [id, d] of devices) if (now - d.lastSeen > 45000) devices.delete(id);
  return [...devices.values()].sort((a,b) => b.lastSeen-a.lastSeen)[0] || null;
}
function jsonRpc(res, id, result) {
  send(res, 200, { jsonrpc: "2.0", id: id ?? null, result });
}
async function handleMcp(req, res) {
  if (!requireController(req, res)) return;
  const body = await readBody(req);
  if (body.method === "initialize") return jsonRpc(res, body.id, {
    protocolVersion: "2025-03-26", capabilities: { tools: {} },
    serverInfo: { name: "remote-controller", version: "0.1.0" }
  });
  if (body.method === "notifications/initialized") { res.writeHead(202); return res.end(); }
  if (body.method === "ping") return jsonRpc(res, body.id, {});
  if (body.method === "tools/list") return jsonRpc(res, body.id, { tools: [
    { name: "device_status", description: "Check whether the paired Android device is online.", inputSchema: { type: "object", properties: {}, additionalProperties: false } },
    { name: "tap_screen", description: "Request one tap on the paired Android screen. The phone must have an active, user-approved remote-control session.", inputSchema: { type: "object", properties: { x: {type:"number",minimum:0,maximum:1}, y: {type:"number",minimum:0,maximum:1} }, required:["x","y"], additionalProperties:false } },
    { name: "get_screenshot", description: "Get the latest screenshot explicitly shared by the paired Android device during an approved screen-sharing session.", inputSchema: { type: "object", properties: {}, additionalProperties:false } }
  ]});
  if (body.method === "tools/call") {
    const name = body.params?.name, args = body.params?.arguments || {};
    const device = activeDevice();
    if (name === "device_status") return jsonRpc(res, body.id, { content:[{type:"text",text:JSON.stringify({online:!!device,deviceId:device?.id||null,lastSeen:device?new Date(device.lastSeen).toISOString():null,controlEnabled:!!device?.controlEnabled,screenSharing:!!device?.screenSharing})}] });
    if (!device) return jsonRpc(res, body.id, { isError:true, content:[{type:"text",text:"No Android device is paired and online."}] });
    if (name === "tap_screen") {
      if (!device.controlEnabled) return jsonRpc(res, body.id, {isError:true,content:[{type:"text",text:"Remote control is disabled on the phone. Enable the session locally first."}]});
      const x=Number(args.x), y=Number(args.y);
      if (!Number.isFinite(x)||!Number.isFinite(y)||x<0||x>1||y<0||y>1) return jsonRpc(res, body.id, {isError:true,content:[{type:"text",text:"x and y must be normalized values between 0 and 1."}]});
      const commandId=crypto.randomUUID();
      commands.set(commandId,{id:commandId,type:"tap",x,y,createdAt:Date.now(),deviceId:device.id});
      return jsonRpc(res, body.id, {content:[{type:"text",text:JSON.stringify({queued:true,commandId,x,y,warning:"Queued only; wait for device acknowledgement before assuming the tap occurred."})}]});
    }
    if (name === "get_screenshot") {
      if (!device.screenSharing || !device.screenshot) return jsonRpc(res, body.id, {isError:true,content:[{type:"text",text:"Screen sharing is not active or no screenshot has been received."}]});
      return jsonRpc(res, body.id, {content:[{type:"text",text:"Latest screenshot is available as base64 image data.",mimeType:"image/jpeg",data:device.screenshot}]});
    }
    return jsonRpc(res, body.id, {isError:true,content:[{type:"text",text:"Unknown tool."}]});
  }
  send(res, 400, {error:"unsupported_mcp_method"});
}

const server = http.createServer(async (req,res) => {
  const url = new URL(req.url, "http://localhost");
  try {
    if (req.method==="GET" && url.pathname==="/health") return send(res,200,{ok:true,service:"remote-controller-relay"});
    if (req.method==="POST" && url.pathname==="/api/pairing/start") {
      const code=String(crypto.randomInt(100000,1000000));
      pairings.set(code,{expiresAt:Date.now()+5*60*1000});
      return send(res,200,{code,expiresInSeconds:300,notice:"Enter this code only on the Android phone you physically control."});
    }
    if (req.method==="POST" && url.pathname==="/api/device/pair") {
      const b=await readBody(req), code=String(b.code||""), p=pairings.get(code);
      if (!p || p.expiresAt<Date.now()) { pairings.delete(code); return send(res,400,{error:"invalid_or_expired_pairing_code"}); }
      pairings.delete(code);
      const token=crypto.randomBytes(32).toString("base64url"), id=crypto.randomUUID();
      devices.set(id,{id,token,lastSeen:Date.now(),controlEnabled:false,screenSharing:false,screenshot:null});
      return send(res,200,{deviceId:id,deviceToken:token});
    }
    if (url.pathname.startsWith("/api/device/")) {
      const token=bearer(req), device=[...devices.values()].find(d=>safeEqual(d.token,token));
      if (!device) return send(res,401,{error:"unauthorized"});
      device.lastSeen=Date.now();
      if (req.method==="POST" && url.pathname==="/api/device/state") {
        const b=await readBody(req);
        device.controlEnabled=b.controlEnabled===true;
        device.screenSharing=b.screenSharing===true;
        if (typeof b.screenshot==="string" && b.screenshot.length<=1500000) device.screenshot=b.screenshot;
        return send(res,200,{ok:true});
      }
      if (req.method==="GET" && url.pathname==="/api/device/next") {
        const item=[...commands.values()].find(c=>c.deviceId===device.id && !c.deliveredAt);
        if (item) { item.deliveredAt=Date.now(); return send(res,200,{command:item}); }
        return send(res,200,{command:null});
      }
      if (req.method==="POST" && url.pathname==="/api/device/ack") {
        const b=await readBody(req), item=commands.get(String(b.commandId||""));
        if (!item || item.deviceId!==device.id) return send(res,404,{error:"command_not_found"});
        commands.delete(item.id);
        return send(res,200,{ok:true,executed:b.executed===true});
      }
    }
    if (url.pathname==="/mcp" && req.method==="POST") return await handleMcp(req,res);
    send(res,404,{error:"not_found"});
  } catch (e) {
    if (!res.headersSent) send(res,400,{error:e.message==="BODY_TOO_LARGE"?"body_too_large":"bad_request"});
  }
});
server.listen(PORT,"0.0.0.0",()=>console.log("Remote Controller relay listening on",PORT));
