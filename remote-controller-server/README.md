# Remote Controller Relay

Minimal authenticated relay for the Android companion app.

## Endpoints
- `GET /health`: health check.
- `POST /v1/device/pair`: phone creates a one-time six-digit pairing code and device token.
- `POST /v1/controller/claim`: controller claims the code; it receives a controller token but cannot act yet.
- `GET /v1/device/pending`: phone checks whether a pairing request is waiting.
- `POST /v1/device/approve`: phone explicitly approves pairing.
- `POST /v1/command`: paired controller queues an allowlisted command.
- `GET /v1/device/commands`: phone polls for commands.
- `POST /v1/device/revoke`: phone immediately revokes the session.

## Security and limitations
- Deploy behind Railway HTTPS; clients must use HTTPS.
- Pairing requires local approval on the phone.
- Tokens are random, returned once, and stored server-side only as SHA-256 hashes.
- Pairing codes expire after five minutes; sessions expire after twelve hours.
- Rate-limited API; command names are allowlisted and coordinates are range-checked.
- This first relay prototype uses in-memory sessions: a restart clears pairings and queued commands.
- It does not capture screenshots, implement an MCP/ChatGPT tool endpoint, or make the Android app remotely controllable yet.
- Never expose ADB or accept passwords, OTPs, or payment credentials.
