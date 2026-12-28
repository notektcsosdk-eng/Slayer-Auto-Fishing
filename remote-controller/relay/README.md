# Remote Controller Relay

Node 20+ HTTP relay for the Android companion app.

## Endpoints
- `GET /health`
- `POST /api/pairing/start` creates a five-minute one-time pairing code.
- `POST /api/device/pair` exchanges that code for a device token.
- Device token endpoints: `POST /api/device/state`, `GET /api/device/next`, `POST /api/device/ack`.
- `POST /mcp` exposes MCP tools: `device_status`, `tap_screen`, and `get_screenshot`.

## Required Railway variable
Set `CONTROLLER_API_KEY` to a long random secret before exposing the MCP endpoint. MCP requests require `Authorization: Bearer <CONTROLLER_API_KEY>`. Never commit the key.

## Safety
The relay does not enable Android Accessibility or screen capture. The phone must implement local pairing approval, a visible active-control toggle, MediaProjection consent for screen sharing, and a stop control. A queued tap is not proof that it was executed. Do not expose ADB or accept arbitrary shell commands.
