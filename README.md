# AirDoodle

Native Android implementation of AirDoodle, an offline drawing-and-telephone party game.

## Current build

This first implementation package contains the Android project foundation and a playable **single-device local demo**:

- Kotlin + Jetpack Compose + Material 3.
- Portrait-first home and local-game setup screens.
- Prompt, drawing, and caption phases across multiple story chains.
- Normalized vector-stroke drawing model, drawing preview, undo, and clear.
- End-of-game story-chain reveal.
- Pure Kotlin game/domain layer and focused unit tests.

**Bluetooth multiplayer is not implemented in this build.** Host and Join currently explain that the Bluetooth milestone is still pending. No fake connection success is shown. The next implementation milestone is Bluetooth Classic RFCOMM: permissions, discovery, framed protocol, host/client room state, and two-device testing.

## Open in Android Studio

1. Extract the ZIP.
2. In Android Studio, choose **Open** and select the extracted `AirDoodle` folder (the folder containing `settings.gradle.kts`).
3. Use JDK 17 for Gradle. Android Studio's embedded JDK 17 is suitable.
4. Allow Android Studio to sync and download the pinned Gradle plugins and dependencies.
5. Install an Android SDK platform for API 35 if prompted.
6. Select an emulator or connected Android phone and press **Run**.

The project uses Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, compile/target SDK 35, and min SDK 26. This archive does not include a Gradle wrapper JAR; Android Studio can import the Gradle project and configure the Gradle distribution during sync. If Android Studio asks, use Gradle 8.9.

## Tests

After Gradle sync, run the `test` and `assembleDebug` tasks from Android Studio’s Gradle tool window. This archive does not include `gradlew` / `gradlew.bat` or the wrapper JAR, so the shell commands below apply only after you generate a Gradle wrapper from Android Studio or add one locally:

```bash
./gradlew test
./gradlew assembleDebug
```

## Architecture notes

- `domain/` is pure Kotlin and has no Android or Bluetooth dependencies.
- UI state is currently managed in Compose for the local demo.
- Bluetooth transport and host/client session coordination are intentionally not represented as working features yet.
- Drawing coordinates are normalized to 0..1. The validator bounds stroke count, point count, width, and coordinates.

See the original product and architecture specifications in the repository's `docs/` directory for the full intended scope and protocol requirements.
