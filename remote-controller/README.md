# Remote Controller (bootstrap)

Standalone Android companion app, separate from Slayer Auto Fishing.

## Current status
- Android project scaffold is present.
- Accessibility service can perform a local tap after the user explicitly enables the Android accessibility setting.
- No network listener, relay server, AI connector, screen streaming, or remote-control endpoint exists yet.
- Therefore this build is **not remotely controllable** and must not be described as complete.

## Security requirements before remote access
1. Use an authenticated TLS relay (HTTPS/WSS); never expose an unauthenticated ADB port.
2. Pair using a short-lived one-time code and approve pairing on the phone.
3. Require an explicit local "Allow remote control" session toggle, visible persistent notification, timeout, and immediate stop control.
4. Restrict commands to allowlisted actions and validate screen coordinates against current display bounds.
5. Do not collect passwords, OTPs, payment screens, or accessibility window contents.
6. Keep screenshot capture separate and obtain Android MediaProjection consent each session.

## Build
Open this directory as an Android Studio project and build the `app` module with JDK 17 / Android SDK 35.
