# AirDoodle

Native Android implementation of AirDoodle, an offline drawing-and-telephone party game.

## Current build

The app currently provides a playable **single-device local game**:

- Kotlin + Jetpack Compose + Material 3.
- Local-game setup with a player name, 2–6 pass-the-phone participants, and 100%/200% chain counts.
- Prompt, drawing, and caption phases across multiple story chains.
- Normalized vector drawing with color palettes, a custom HSV color picker, eyedropper, pen size/opacity, square/circle tools, exact-color connected-region fill, undo, and clear.
- End-of-game story-chain reveal and export of each chain as its own animated GIF into a user-selected folder.
- Pure Kotlin game/domain layer and focused unit tests.

Bluetooth Classic host/join rooms are integrated with runtime permissions, discoverability, nearby-device scanning, and live lobby membership. Hosts can remove lobby players and choose a shared phase timer (Off, 30, 60, 90, or 120 seconds); timed-out phases submit valid active drafts, skip unfinished tasks, and continue to reveal. Multiplayer games use host-authoritative task assignment, submissions, phase progression, reveal, and the same individual-chain GIF export. The complete multiplayer path still needs validation on two or more physical Android devices; reconnect/resume and application-level authenticated encryption are not implemented.

## Open in Android Studio

1. Extract the ZIP.
2. In Android Studio, choose **Open** and select the extracted `AirDoodle` folder (the folder containing `settings.gradle.kts`).
3. Use JDK 17 for Gradle. Android Studio's embedded JDK 17 is suitable.
4. Allow Android Studio to sync and download the pinned Gradle plugins and dependencies.
5. Install an Android SDK platform for API 35 if prompted.
6. Select an emulator or connected Android phone and press **Run**.

The project uses Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, compile/target SDK 35, and min SDK 26.

## Tests

Run the unit tests and build a debug APK with the checked-in wrapper:

```bash
./gradlew test
./gradlew assembleDebug
```

On Windows, use `.\gradlew.bat test` and `.\gradlew.bat assembleDebug`.

## Architecture notes

- `domain/` is pure Kotlin and has no Android or Bluetooth dependencies.
- Local game UI state is managed in Compose; multiplayer game coordination is handled by host/client game sessions.
- Drawing coordinates are normalized to 0..1. Client input and host validation limit each drawing to 400 strokes and 4,000 total points, and bound width and coordinates.
- Drawings include a background color, normalized vector strokes, and ordered flood-fill operations; multiplayer submissions preserve them.

See the original product and architecture specifications in the repository's `docs/` directory for the full intended scope and protocol requirements.
