# Implementation status

## Included in this archive

- Android Gradle project configuration and Compose application entry point.
- Home and local-demo setup screens.
- Local prompt/draw/caption progression with a reveal view.
- Vector drawing data types and bounded drawing validation.
- Pure Kotlin game engine and unit tests.

## Not yet implemented

- Bluetooth permissions, adapter state handling, discovery, and RFCOMM host/client sockets.
- Framed JSON protocol, message validation, handshake, room snapshots, and disconnect handling.
- Host-authoritative multiplayer sessions and private task delivery.
- Real multi-device gameplay, reconnection, and security/key establishment.

The local demo is deliberately labelled as local. It must not be treated as evidence that Bluetooth multiplayer works.

## Validation status

The source was generated as an Android Studio Gradle project. This environment does not have the Android SDK or Gradle installed, and network access to fetch build dependencies is unavailable, so `assembleDebug`, `test`, and device installation have not been run here. Validate after opening and syncing in Android Studio.
