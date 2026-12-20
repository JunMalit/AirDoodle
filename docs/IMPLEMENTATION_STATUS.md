# Implementation status

## Included

- Android Gradle project configuration and Compose application entry point.
- Home and local-game setup screens with a configurable display name.
- Local prompt/draw/caption progression with reveal view.
- 100% and 200% local round settings (one or two starting chains per player).
- Vector drawing with color palettes, color sampling, pen width and opacity, square and circle tools, background fill, undo, and clear.
- Per-chain animated GIF export through Android's folder picker.
- Vector drawing data types and bounded drawing validation.
- Pure Kotlin game engine and unit tests.
- Bluetooth runtime permission flow, including legacy location permission for Android 6–11 discovery, Bluetooth enablement, and host discoverability prompts.
- Host/join Compose flows, nearby device discovery, room handshake, and lobby membership/status display.
- Bluetooth Classic RFCOMM transport primitives:
  - Stable AirDoodle service UUID.
  - Bonded-device listing and lobby-scoped device discovery.
  - RFCOMM server listener and client connection.
  - Serialized writes and bounded 4-byte big-endian frame codec.
  - Versioned JSON protocol envelope validation.
- Room protocol and lifecycle foundations:
  - HELLO/WELCOME/REJECT handshake with capacity and identity validation.
  - Host-authoritative membership model with monotonic room revisions.
  - Multi-client host accept loop and per-peer lifecycle cleanup.
  - ROOM_SNAPSHOT broadcasts after joins and departures.
  - Client lobby session with snapshot revision handling.
  - LEAVE_ROOM, PING/PONG, STATE_RESYNC_REQUEST, and HOST_SHUTDOWN handling.
  - Unit tests for membership transitions and room snapshot serialization.
- Multiplayer gameplay:
  - Host-authoritative game creation, private per-player task assignments, phase barriers, and task/phase ownership validation.
  - Client submissions with acknowledgements, progress updates, bounded entry-by-entry reveal delivery, and disconnect cancellation.
  - 100% and 200% round modes, with 200% creating two independent story chains per player.
  - Prompt, drawing, caption, reveal, and per-chain animated GIF export flows.

## Not yet implemented

- End-to-end physical-device validation of concurrent RFCOMM clients and complete multiplayer games.
- Reconnection/resume and application-level authenticated key establishment.

Bluetooth host/join and multiplayer game flows are integrated, but have not been verified on physical devices in this development environment. A drawing is capped at 400 strokes and 4,000 total points to keep submissions bounded. Any transport, scheduling, or device-specific failures must be resolved during real-device validation before considering the multiplayer milestone complete.

## Validation status

The project has passed automated Gradle tests/build/lint in earlier increments; rerun the complete suite after the latest multiplayer changes. Physical-device testing of multiplayer was not performed here and remains a release blocker.
