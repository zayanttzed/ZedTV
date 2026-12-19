# Security Safeguards & Platform Limitations

## Implemented Security Safeguards
- **No Unauthenticated Endpoints**: File listing, uploads, downloads, deletion, storage metrics, and control WebSockets all require valid paired device tokens.
- **Rate-Limited Pairing**: `POST /api/v1/pair` enforces a maximum of 6 failed attempts per IP per 60 seconds and validates expiring 6-digit PINs using constant-time byte comparison (`MessageDigest.isEqual`).
- **Replay-Resistant Authentication**: Challenge-response authentication uses single-use 192-bit random nonces (30s TTL) with `HMAC-SHA256`.
- **Path Traversal Confinement**: All received filenames and download/delete paths are sanitized and verified via canonical path prefix checks (`FileSanitizer.resolveConfinedRelative`) so files cannot escape the receiver's private `zedtv_shared` directory.
- **Device Revocation & Blocking**: TV receiver supports immediate disconnect, block/unblock, and full revocation of paired phones.
- **No Cloud / No Ads / No Mandatory Accounts**: All data stays strictly on the user's devices and local Wi-Fi/Ethernet network. `allowBackup="false"` prevents unintended cloud backup of pairing tokens.
- **Least-Privilege Media Selection**: Uses zero-permission Android Photo Picker and Storage Access Framework (`OpenMultipleDocuments` / `CreateDocument`) instead of broad storage permissions.

## Honest Android / Google TV Platform Limitations
1. **System-wide Key Injection Across Other Apps**: Standard non-system Android applications cannot inject global `KEYCODE_*` events into third-party apps (e.g., Netflix, YouTube) without privileged system permissions, Accessibility Service grants, or paired Android TV Remote Protocol v2 TLS client certificates. ZedTV controls everything inside ZedTV Receiver directly and adjusts system media volume via public `AudioManager` APIs.
2. **TV Power / HDMI-CEC**: Putting an Android TV into hardware standby or powering it on via Wake-on-LAN / HDMI-CEC depends on device firmware and TV manufacturer settings.
3. **DRM Screen Capture**: Android blocks `MediaProjection` capture of `FLAG_SECURE` windows and DRM-protected streaming content (rendering black frames).
4. **Local Network Cleartext & Self-Signed TLS**: Because local-LAN TV devices do not have public CA certificates, local HTTP/WS runs on the private LAN with application-layer HMAC-SHA256 challenge-response authentication and per-device tokens. Keep devices on a trusted home network.
5. **Android 14+ Screen Share Consent**: `MediaProjection` always displays the OS consent prompt before every screen-sharing session and runs inside a visible `mediaProjection` foreground service notification.
6. **Hardware Emulator & Physical Testing**: Full mDNS multicast discovery, MediaProjection video encoding, and cross-device WebRTC ICE negotiation require two physical Android devices (or phone + Android TV) on the same LAN subnet.
