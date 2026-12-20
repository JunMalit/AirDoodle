# Implementation status

## Included

- Android Gradle project configuration and Compose application entry point.
- Home and local-game setup screens with a configurable display name.
- Local prompt/draw/caption progression with reveal view.
- 100% and 200% local round settings (one or two starting chains per player).
- Vector drawing with color palettes, a custom HSV picker, color sampling, pen width and opacity, square and circle tools, exact-color connected-region fills, undo, and clear.
- Per-chain animated GIF export through Android's folder picker.
- Vector drawing data types and bounded drawing validation, including 32-bit ARGB color validation (see D-007).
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
  - Host-selected phase timer (Off, 30, 60, 90, or 120 seconds); valid active drafts are submitted on timeout, and unfinished tasks are marked skipped before play continues.
  - Prompt, drawing, caption, reveal, and per-chain animated GIF export flows.
- Host removal of players from the pre-game lobby with client notification and membership updates.

## Fixed in patch 01

- Local game crashed as soon as the first drawing screen rendered. The default drawing background (`-1L`, ARGB white) was being rebuilt with `Color(ULong)`, which treats the value as Compose's packed color and throws while resolving its color space. All drawing colors are now 32-bit ARGB ints carried in a Long, converted with `Color(Int)`.
- Hosting always reported "Bluetooth visibility was declined." `ACTION_REQUEST_DISCOVERABLE` returns the granted duration (e.g. 300) as its result code, not `RESULT_OK`; only `RESULT_CANCELED` means the user declined.

## Not yet implemented

- End-to-end physical-device validation of concurrent RFCOMM clients and complete multiplayer games.
- Reconnection/resume and application-level authenticated key establishment.

Bluetooth host/join and multiplayer game flows are integrated, but have not been verified on physical devices in this development environment. A drawing is capped at 400 strokes and 4,000 total points to keep submissions bounded. Any transport, scheduling, or device-specific failures must be resolved during real-device validation before considering the multiplayer milestone complete.

## Validation status

`.\gradlew.bat test assembleDebug lintDebug` passed, and the final unit-test rerun passed. `git diff --check` reported no whitespace errors. Protocol version 2 adds timer/timeout, player-removal, drawing-fill, and skipped-reveal data; version 1 peers are intentionally rejected. Physical-device testing of multiplayer and the new timer behavior was not performed here and remains a release blocker.
