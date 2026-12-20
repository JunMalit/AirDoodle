# Implementation status

## Included

- Android Gradle project configuration and Compose application entry point.
- Home and local-demo setup screens.
- Local prompt/draw/caption progression with reveal view.
- Vector drawing data types and bounded drawing validation.
- Pure Kotlin game engine and unit tests.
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

## Not yet implemented

- Runtime permission request flow and Bluetooth-enabled user experience.
- Host/join Compose UI and lobby connection-status UI.
- End-to-end physical-device validation of concurrent RFCOMM clients.
- Integrated multiplayer game messages, private task delivery, submissions, and reveal.
- Reconnection/resume and application-level authenticated key establishment.

The local demo remains the only playable game flow. The room lifecycle classes are backend foundations and are not evidence that the app's host/join UI or full multiplayer gameplay is integrated.

## Validation status

Source and tests were reviewed for consistency, but no Android SDK/Gradle build or unit-test execution was available in this environment. Validate with `./gradlew test`, `./gradlew assembleDebug`, and `./gradlew lint` after applying the patch in Android Studio. Physical-device testing remains required at the Sprint 2 milestone gate.
