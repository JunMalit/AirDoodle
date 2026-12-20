# Testing strategy

## 1. Testing philosophy

The project intentionally groups hands-on testing into large milestone
gates to reduce repeated setup across physical devices. This does
**not** mean skipping cheap automated feedback during implementation.

Use three levels:

1.  **Continuous low-cost checks:** compile, static analysis,
    formatting, and focused unit tests.
2.  **Sprint validation:** broader automated tests at the end of each
    major sprint.
3.  **Physical-device milestone testing:** manual multi-device tests at
    the end of Sprints 2, 3, and 4.

Do not require a full physical-device session for every UI or domain
change.

## 2. Automated checks

Run as appropriate: - `./gradlew assembleDebug` - `./gradlew test` -
`./gradlew lint` - Formatting/check task if a formatter is configured.

The exact task set may vary with the selected Gradle plugins. Document
the canonical commands in the root README after project setup.

## 3. Unit test coverage

### Domain

-   Phase progression.
-   Assignment avoids self-assignment when alternatives exist.
-   Small-room edge cases.
-   Submission validation.
-   Duplicate submission handling.
-   Reveal chain ordering.
-   Host state revision increments.

### Protocol

-   Frame header encoding/decoding.
-   Partial header reads.
-   Partial payload reads.
-   Multiple frames in a single stream read.
-   Zero-length and oversized frame rejection.
-   Malformed JSON.
-   Unknown message type.
-   Unsupported protocol version.
-   Invalid and excessive drawing point data.
-   Exact-color fill replaces only the four-direction-connected target region.
-   Duplicate message IDs.
-   Timer/timeout messages and fill-operation serialization.

### Session

-   Host accepts valid submissions.
-   Host rejects unauthorized submissions.
-   Client handles acknowledgement and rejection.
-   Client requests resync on revision gap.
-   Disconnect cleanup cancels socket jobs.

## 4. Physical-device test matrix

At minimum, use two real Android phones from different manufacturers or
Android versions if available. Expand to the target maximum player count
before claiming that capacity.

Record: - Device model. - Android version. - App build/version. -
Bluetooth state and permission state. - Host/client role. - Number of
connected clients. - Test result and logs with private content removed.

Do not claim broad device compatibility based on a single phone pair.

## 5. Milestone gates

### Gate A --- End of Sprint 1: local game

-   Complete a full game on one device with simulated players.
-   Verify prompt, drawing, caption, and reveal phases.
-   Verify undo, clear, and submit.
-   Verify normalized drawings render at different canvas sizes.
-   Verify domain tests pass.

### Gate B --- End of Sprint 2: Bluetooth room

-   Host phone creates a room.
-   Second phone discovers and joins.
-   Both show consistent player membership.
-   Test a denied permission path.
-   Test Bluetooth disabled.
-   On Android 6–11, test location-permission denial and later grant for discovery; verify AirDoodle does not access location.
-   Test user cancellation during discovery/connection.
-   Test client leaving.
-   Test host closing the room.
-   Confirm no internet connection is required.

### Gate C --- End of Sprint 3: multiplayer game

-   Complete a full game with at least two physical phones.
-   If available, repeat with 3--6 phones.
-   Verify private assignments.
-   Verify text submission.
-   Verify drawing submission and rendering.
-   Verify duplicate submission retry.
-   Verify a client disconnect during a phase.
-   Verify host disconnect behavior.
-   Verify final reveal order on every connected device.
-   Verify host removes a lobby player and the client receives an explicit reason.
-   Verify a short configured phase timer displays "Time's up!", submits a valid active draft, skips unfinished tasks, and reaches a complete reveal.

### Gate D --- End of Sprint 4: release readiness

-   Repeat the full game on the agreed device matrix.
-   Test permission denial and later permission grant.
-   Test repeated host/join/leave cycles.
-   Test malformed or oversized payload handling using controlled debug
    tests.
-   Test app background/foreground transitions.
-   Confirm no sensitive content or hardware identifiers appear in logs.
-   Confirm release build installs and runs.
-   Review known limitations and release notes.

## 6. Manual test reporting template

``` text
Milestone:
Build:
Host device / Android:
Client devices / Android:
Network state: Internet unavailable
Bluetooth policy/use permitted: Yes / No / Not tested

Steps:
1.
2.
3.

Expected:
Actual:
Result: PASS / FAIL / BLOCKED
Logs or screenshots:
Known limitations:
```

## 7. Test discipline

-   Do not use real passenger environments as the first test
    environment.
-   Test only where Bluetooth use is permitted.
-   Do not attempt to bypass airplane-mode or airline radio
    restrictions.
-   Prefer controlled testing with consenting participants.
-   A successful emulator test does not establish Bluetooth hardware
    compatibility.
-   Do not mark a milestone complete when only the happy path has been
    tested.
