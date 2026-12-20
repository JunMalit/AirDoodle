# Implementation plan

## Delivery philosophy

Work in large, coherent sprints with few coordination prompts. Each
sprint should deliver an integrated, buildable application increment
rather than a collection of disconnected stubs.

Do not run device-level testing after every small change. Use the
milestone gates in `TESTING_STRATEGY.md`. However, developers and coding
agents must still run inexpensive checks such as compilation,
formatting, static analysis, and focused unit tests when practical.
Deferring all feedback until the end of a huge sprint makes failures
expensive.

## Sprint 0 --- Repository and engineering foundation

Deliver: - Android project scaffold and Gradle configuration. - Kotlin,
Compose, Material 3, coroutines, and serialization dependencies. -
Version catalog and pinned toolchain. - App theme, navigation shell, and
package structure. - Documentation linked from repository README. -
Build/run instructions. - Basic CI workflow for build and unit tests, if
CI is in scope.

Exit criteria: - Clean checkout can build using documented commands. -
App launches to a functional home screen. - No placeholder dependencies
or dynamic versions.

## Sprint 1 --- Complete local game experience

Deliver a playable single-device game simulation using mock/local
participants: - Home screen and host/join entry points. - Lobby UI with
sample players. - Full game phase state machine. - Prompt entry. -
Drawing canvas with color, width, undo, clear, and submit. - Caption
entry. - Assignment and chain progression. - Complete reveal screen. -
View models and UI state. - Domain unit tests for assignment and
progression.

Exit criteria: - A complete game can be played locally with
deterministic simulated players. - Domain logic is independent of
Bluetooth. - Drawing serialization and validation work locally.

## Sprint 2 --- Bluetooth transport and two-device room

Deliver: - Bluetooth capability and permission handling. - Host RFCOMM
server lifecycle. - Client discovery and connection flow. - Explicit
framed message reader/writer. - Protocol serialization and validation. -
Handshake, room snapshot, join/leave, ping/pong. - Connection status UI
and useful errors. - Two-device diagnostics screen or debug panel.

Exit criteria: - Two physical Android devices can host and join a room
without internet. - Both display consistent room membership. -
Disconnect and cancellation states are handled. - Framing and protocol
unit tests pass.

## Sprint 3 --- Integrated multiplayer game

Deliver: - Host-authoritative session coordinator. - Client session
coordinator. - Private task assignments. - Text and drawing
submissions. - Submission acknowledgements and idempotency. - Phase
progress and host-driven transitions. - Complete multiplayer reveal. -
Configurable room size with conservative default. - Serialization limits
and backpressure.

Exit criteria: - Multiple connected devices can complete a full game. -
Each player receives the correct task. - Submitted text and drawings
appear in the correct chain. - Duplicate or delayed submissions do not
corrupt state.

## Sprint 4 --- Resilience, privacy, and release polish

Deliver: - Robust connection cleanup and cancellation. - Clear
host-disconnect behavior. - Optional reconnect/resume if feasible within
scope. - Permission denial and Bluetooth-disabled flows. - Input and
payload hardening. - Privacy-conscious logging. - Accessibility and UI
polish. - App icon, versioning, and release build configuration. - Final
documentation and troubleshooting guide.

Exit criteria: - All release acceptance criteria in `PRODUCT_SPEC.md`
are met on the agreed device matrix. - No known critical data corruption
or session-state bugs. - Release build installs and completes a full
game.

## Sprint execution contract

At the start of a sprint, the coding agent should: 1. Read all files in
`/docs` and the repository's root instructions. 2. Inspect existing code
before editing. 3. Identify conflicts, missing prerequisites, and
assumptions. 4. State a concise implementation plan and files likely to
change. 5. Implement the entire sprint scope, not just a skeleton. 6.
Keep documentation and implementation synchronized. 7. Run the
milestone-appropriate validation. 8. Report completed work, commands
run, results, known limitations, and exact manual test steps.

Do not ask the user to make decisions already specified in these
documents. If a genuinely blocking ambiguity appears, make the safest
reversible assumption, document it, and continue. Ask only when
proceeding would cause substantial rework or a security/product decision
that cannot reasonably be defaulted.

## Scope control

Do not add unrelated features during a sprint. Defer ideas to a clearly
labelled backlog section or issue. Preserve a working build at each
sprint boundary.

## Backlog candidates

-   More game modes.
-   QR code or manual room-code discovery fallback.
-   Export/share reveal as an image.
-   Host migration.
-   Cross-platform iOS support.
-   Alternative Wi-Fi Direct transport.
-   Optional local game history.
