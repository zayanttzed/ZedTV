# ZedTV Remote — Architecture

ZedTV Remote is a fully local, zero-cloud, multi-module Android ecosystem consisting of two independent native applications sharing protocol, networking, persistence, and design modules.

## Module Graph

```
:shared:common        Pure Kotlin utilities (FileSanitizer, MimeTypes, Formatters, NetworkValidators)
:shared:protocol      Pure Kotlin wire protocol (ControlMessage, QR pairing, HMAC-SHA256 auth)
:core:design          Material 3 dark charcoal & lime-green theme, bundled fonts, reusable components
:core:database        Room SQLite persistence (saved TVs, trusted phones, transfers, logs, playlists) + DataStore
:core:network         Ktor 3 CIO HTTP/WS server, Ktor OkHttp client, NSD/mDNS, ZXing QR, WebRTC engine
:phone:feature        Shared Phone UI, ViewModel, CameraX QR scanner, MediaProjection foreground service
:phone:app            Standalone ZedTV Remote phone APK (`com.zedbyte.zedtv.remote`)
:app                  Root host phone APK preserving project signing configuration (`com.aistudio.zedtvremote.zdtvrx`)
:tv:app               Standalone ZedTV Receiver Android TV / Google TV APK (`com.zedbyte.zedtv.receiver`)
```

## Communication Architecture

1. **Discovery**: TV receiver advertises `_zedtv._tcp.` via Android `NsdManager`. Phone browses with API 34+ `ServiceInfoCallback` and legacy `ResolveListener` fallback.
2. **Pairing**: TV generates a 6-digit expiring PIN (3 min TTL) and renders a scannable `zedtv://pair?...` QR code via ZXing. Phone exchanges PIN at `POST /api/v1/pair` (rate-limited per IP, constant-time PIN check) for a 256-bit cryptographic auth token stored locally.
3. **Challenge-Response Auth**: Before WebSocket connection, phone calls `POST /api/v1/auth/challenge` (single-use nonce, 30s TTL) and proves possession via `HMAC-SHA256(authToken, "$nonce:$deviceId")` at `POST /api/v1/auth/verify`.
4. **Control Plane**: Persistent WebSocket (`/ws/v1/control`) carrying polymorphic `@Serializable` `ControlMessage` envelopes for D-pad, touchpad, keyboard, keypad, media control, playlists, session management, heartbeat ping/pong RTT, and WebRTC signaling.
5. **Media & File Plane**: Authenticated HTTP endpoints (`/api/v1/files`, `/api/v1/files/upload`, `/api/v1/files/download`, `/api/v1/files/delete`, `/api/v1/storage`). Downloads support HTTP `Range` (`206 Partial Content`) for smooth Media3 video/audio streaming and seeking.
6. **Screen Sharing**: Local-LAN peer-to-peer WebRTC (`io.getstream:stream-webrtc-android`) using Android `MediaProjection` + `ScreenCapturerAndroid` behind a compliant `mediaProjection` foreground service, signaling SDP/ICE over the authenticated WebSocket with zero external cloud servers.
