# AmpyStargate — Android Remote 0.3.0

Prototype for a user-authorized Android remote control session. Old launcher preserved in Git history. Standalone application ID: io.ampy.stargate.bridge.

## Local command mode
Paste or share JSON into the app; review and confirm. Supported: status, list_apps, open_settings, open_app (package).

## Remote mode
Requires a reachable trusted HTTPS relay, no Android root and no inbound phone port. Run `python3 remote/relay.py` on a server with Python 3 behind an HTTPS reverse proxy (loopback port 8765). Generate two separate random tokens (e.g. `python3 -c "import secrets; print(secrets.token_urlsafe(32))"` twice). Set AMPY_DEVICE_TOKEN and AMPY_OPERATOR_TOKEN through your host's secret manager. Never commit tokens. Do not expose the HTTP listener directly or log Authorization headers or request bodies. Configure proxy body limit >= 2MB, request timeout >= 10 seconds.

Enable the AmpyStargate Remote accessibility service manually, start a session, enter your HTTPS relay address, device token and an app's package. The app launches the selected app. The panel remains visible with STOP, and every remote action requires confirmation on Android. Session ends after ten minutes, lock, network failure or revocation; no autostart.

Operator: set AMPY_RELAY_URL and AMPY_OPERATOR_TOKEN, then `python3 remote/client.py` for status or `python3 remote/client.py '{"action":"screen"}'`. Actions: screen (single selected-window JPEG; Android 14+), tap (x,y normalized), swipe (x,y,x2,y2), back, status. Keep the token secret; the returned screenshot is private, not logged or persisted by the relay. The relay holds at most one command and one result in memory; no permanent storage. Sensitive/locked windows and system permission surfaces are excluded on a best-effort basis; never approve commands in banking, login, medical or other private screens. No password collection, shell, file access, screen streaming or unattended gestures. Window capture/coordinates need device testing.

Optional MCP STDIO adapter: install the Python MCP SDK in a virtual environment (`pip install mcp`), run `python3 remote/mcp_adapter.py` with the operator environment. A compatible MCP client can invoke the tools. This is not a published ChatGPT plugin, no hosted relay or ChatGPT connection is provided; custom mobile ChatGPT write tools are not configured. A cloud server can replace a powered-on PC.

## Build
JDK 17, SDK 35, Gradle 8.9. CI runs relay unit tests, Gradle assembleDebug and lintDebug, uploads APK debug. Device runtime and hosted relay setup remain unverified.

## Cloud deployment
See [deployment guide](remote/DEPLOY.md) and root `render.yaml`. The cloud service exposes authenticated REST and Streamable HTTP MCP at `/mcp`, with public `/health`. No live server is included; deploy in your hosting account. CI tests both the relay and MCP handshake/authentication.

## Background standby
Tap ONLINE IN BACKGROUND, grant notifications, enter relay URL and device token. A user-started foreground service posts presence every 15 seconds, with backoff and an ongoing STOP notification. No screenshots, taps or new control sessions are authorized by standby; credentials live in memory only. Use AVVIA SESSIONE REMOTA and select an app to authorize control separately; blank URL/token reuse the running standby connection. The control session expires after ten minutes, while presence can continue. STOP disconnects both. Android may suspend or terminate the process; no boot restart or silent persistence. Server expires presence after 75 seconds. No guaranteed 24/7 uptime. Existing single-device cloud relay must be updated to 0.3.0.
