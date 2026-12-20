# Architecture

## 1. Architectural approach

Use a single Android application with clear boundaries between UI, game
domain, transport, and persistence. The initial topology is
**host-authoritative**: one phone coordinates the game and connected
clients submit actions to it.

Bluetooth is a transport detail. Game rules must be testable without
Bluetooth and must not depend on Android socket APIs.

## 2. Recommended stack

-   Kotlin.
-   Android Gradle Plugin and a stable, mutually compatible Kotlin
    toolchain selected at project creation.
-   Jetpack Compose and Material 3.
-   Coroutines and `StateFlow`.
-   Kotlin Serialization for structured payloads.
-   Bluetooth Classic RFCOMM for the initial transport.
-   Room only if durable local history or recovery is included; it is
    not required for the first playable build.
-   Gradle version catalog for dependency versions.

Pin compatible tool versions in the repository. Do not use dynamic
dependency versions.

## 3. Suggested package layout

``` text
app/
  src/main/
    AndroidManifest.xml
    java/.../airdoodle/
      app/
        AirDoodleApplication.kt
        MainActivity.kt
        navigation/
      ui/
        home/
        lobby/
        drawing/
        caption/
        reveal/
        components/
        theme/
      domain/
        model/
        game/
        assignment/
        validation/
      data/
        repository/
        local/
      transport/
        bluetooth/
        protocol/
        security/
      session/
        HostSession.kt
        ClientSession.kt
      di/
    res/
  src/test/
  src/androidTest/
docs/
```

The exact package name should be chosen once and used consistently.

## 4. Layer responsibilities

### UI

Compose screens render immutable UI state and emit user intents. UI must
not directly open sockets or mutate game state.

### Domain

Contains platform-independent game models, phase progression, assignment
rules, submission validation, and reveal-chain assembly. Keep this code
as pure Kotlin where practical.

### Session

Coordinates domain logic with transport. Host session validates client
messages and publishes authoritative state. Client session sends intents
and applies host events.

### Transport

Owns Bluetooth discovery, connection lifecycle, socket I/O, stream
framing, and protocol serialization. It must not contain game rules.

### Data

Optional local persistence and recovery. Do not make local storage a
prerequisite for joining or playing a room.

## 5. Host-authoritative state

The host is the single source of truth for: - Room membership and player
IDs. - Game ID and phase. - Task assignments. - Accepted submissions. -
Phase completion. - Reveal ordering.

Clients render host-provided state. A client may maintain local draft
state, but it must not declare a phase complete or assign tasks.

The host should maintain a monotonically increasing state revision.
State snapshots and events carry the revision so clients can detect
stale or missing updates.

## 6. Transport topology and limitations

The host phone accepts RFCOMM connections; clients connect to it. This
avoids requiring a full peer mesh.

Android Bluetooth Classic can support multiple connected clients, but
practical concurrent connection limits and stability vary by hardware
and OS. The application must use a configurable player cap and validate
the target device set. Do not promise a specific maximum until tested.

Discovery and connection setup may be disruptive and should be limited
to the lobby. Once connected, use established sockets for game traffic.
Do not continuously scan during active play.

Bluetooth use is subject to device policy and airline instructions. The
app must not attempt to override system airplane-mode or radio
restrictions.

## 7. Concurrency model

-   Use structured concurrency.
-   One reader coroutine per connected socket.
-   Serialize writes per socket through a channel or mutex.
-   Do not allow multiple coroutines to interleave frame bytes on the
    same output stream.
-   Keep host game-state mutation serialized, for example through an
    actor/channel or a single session dispatcher.
-   Cancel and clean up jobs when a peer disconnects or a session ends.
-   Bound queues and payload sizes to prevent unbounded memory growth.

## 8. Failure handling

Handle: - Permission denied or revoked. - Bluetooth disabled or
unavailable. - Discovery timeout. - User cancellation. - Connection
rejected or lost. - Malformed, oversized, or unsupported message. -
Duplicate or out-of-order message. - Host process termination. - Client
process termination. - Host leaving during a game.

The initial release may end a game if the host disconnects. Clearly
communicate this rather than pretending host migration exists. Client
reconnection to the same host session can be considered if the host
still retains state.

## 9. Observability

Use structured, privacy-conscious logs with: - Session ID (random,
non-identifying). - Peer ID (in-room random ID). - Event category. -
Protocol version. - Error category.

Never log Bluetooth hardware addresses, message contents, prompts, or
drawings by default.
