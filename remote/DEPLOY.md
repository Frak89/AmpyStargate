# Cloud deployment / Android Remote

Render dashboard: New > Blueprint. Connect Frak89/AmpyStargate and choose feature/ampyorb-android-bridge (render.yaml). Review the free plan and create the service. No secrets belong in GitHub or chat. Render generates two distinct secrets: AMPY_DEVICE_TOKEN (Android only), AMPY_OPERATOR_TOKEN (authorized agent only). Use your service's actual HTTPS URL; visit /health before starting a session (free services can sleep). Keep one instance/worker; relay state is in RAM and lost on restart.

On Android install the v0.2.1 debug APK, enable AmpyStargate Remote accessibility manually, start a session, enter the actual HTTPS base URL and device token, choose a non-sensitive app package. Confirm each operation on Android; STOP revokes locally. No inbound port on phone.

MCP endpoint: actual HTTPS URL + /mcp. Streamable HTTP, Bearer operator token. Supports clients with configurable Authorization header, including the OpenAI Responses API remote MCP tool using its authorization field (API billing separate). Use require_approval: always, a model that supports remote MCP, and explicit mcp_approval_response items if asked. Never put tokens in prompts or URLs. A bearer-token prototype is not an OAuth app or a registered ChatGPT plugin. The current ChatGPT mobile session cannot be attached directly; custom full MCP support is limited to eligible workspace plans on web. For compatible web workspace integration, OAuth and administrator setup may still be necessary.

MCP tool list: android_status, android_screen, android_tap, android_swipe, android_back. The API client must treat screen content as untrusted. Do not select sensitive apps. Local confirmation, bounded session and Android protections remain in effect. Screen data is transferred only after approval and may be processed by the selected cloud provider and agent. No permanent relay storage; no claim of end-to-end encryption beyond HTTPS.

Free Render service can sleep/restart; not production-ready or multi-device. A hosted instance and physical Android test are still required. 
