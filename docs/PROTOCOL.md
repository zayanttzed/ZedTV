# ZedTV Protocol v1 Specification

## Transport & Endpoints
- Default port: `8765` (configurable in DataStore preferences)
- mDNS service type: `_zedtv._tcp.`
- Health check: `GET /api/v1/health` (unauthenticated, minimal status)
- Capabilities info: `GET /api/v1/info`
- Pairing: `POST /api/v1/pair` (6-digit PIN + rate limit)
- Challenge: `POST /api/v1/auth/challenge`
- Verify: `POST /api/v1/auth/verify`
- Storage summary: `GET /api/v1/storage` (authenticated)
- File list: `GET /api/v1/files[?category=IMAGE|VIDEO|AUDIO|SUBTITLE|DOCUMENT|ARCHIVE|OTHER]` (authenticated)
- Streaming upload: `POST /api/v1/files/upload` with `X-ZedTV-Token`, `X-ZedTV-File-Name`, `X-ZedTV-Mime-Type`
- Range download/stream: `GET /api/v1/files/download?path=<relPath>` (supports `Range: bytes=start-end`)
- Delete file: `POST /api/v1/files/delete`
- Control WebSocket: `WS /ws/v1/control`

## Authentication Header
All protected HTTP routes and WebSocket upgrades require `X-ZedTV-Token: <token>` (or `?token=<token>` query parameter for Media3/Image streaming URLs).

## QR Pairing URI Format
```
zedtv://pair?h=<host>&p=<port>&pin=<6digits>&id=<tvId>&n=<urlEncodedName>&v=1
```

## ControlMessage Types
All WebSocket frames are UTF-8 JSON with discriminator `"type"`:
`hello`, `ping`, `pong`, `remote_key`, `touchpad_move`, `touchpad_click`, `touchpad_scroll`, `text_input`, `text_special`, `clipboard_sync`, `keypad_digit`, `volume_set`, `open_mode`, `photo_show`, `photo_control`, `video_play`, `media_seek`, `video_subtitle`, `music_play`, `music_queue_add`, `playback_state`, `files_updated`, `rtc_start_request`, `rtc_offer`, `rtc_answer`, `rtc_ice`, `rtc_stop`, `rtc_stats`, `sessions_update`, `disconnect_client`, `ack`, `error`.
