# Bluetooth protocol specification

## 1. Status and compatibility

This document defines application protocol version 2 over Bluetooth
Classic RFCOMM. Version 2 is not wire-compatible with version 1; the
handshake rejects peers that do not support version 2. Protocol messages are independent of the transport
implementation.

Use a versioned envelope. Any incompatible wire change requires a
protocol version increment and an update to this document.

## 2. Connection model

-   Host opens an RFCOMM server socket using an application-specific
    service UUID.
-   Client discovers/selects the host and opens an RFCOMM client socket.
-   Each accepted socket is one peer connection.
-   Host assigns a random in-room player ID after a successful
    handshake.
-   Client must not assume that a Bluetooth device name is a stable
    identity.
-   The host is authoritative for room and game state.

Use an application-owned UUID, generated once for the project and kept
stable. Do not copy a UUID from sample code.

## 3. Framing

RFCOMM provides a byte stream, not message boundaries. Implement
explicit framing.

Recommended initial frame:

``` text
+----------------------+-------------------------+
| 4-byte unsigned size | N bytes UTF-8 JSON      |
+----------------------+-------------------------+
```

-   Size is network byte order (big-endian).
-   Size counts payload bytes only.
-   Enforce a maximum frame size before allocating or decoding.
-   Read exactly the header, validate the length, then read exactly that
    many bytes.
-   One read call is not guaranteed to return a complete header or
    payload.
-   One read may contain parts of multiple frames.
-   A malformed frame closes the connection.
-   Initial maximum frame size: 256 KiB. Revisit only with documented
    need.

JSON is the initial serialization format for implementation simplicity.
Drawing data must be compact and bounded. If binary encoding is
introduced later, version and document it.

## 4. Envelope

Every message uses this logical envelope:

``` json
{
  "protocolVersion": 2,
  "messageId": "random-unique-id",
  "type": "PING",
  "sessionId": "room-session-id",
  "senderId": "in-room-player-id",
  "sequence": 12,
  "payload": {}
}
```

Fields: - `protocolVersion`: integer protocol version. - `messageId`:
unique message identifier for deduplication. - `type`: message type. -
`sessionId`: current room session identifier. - `senderId`: assigned
in-room sender ID; handshake messages may omit it. - `sequence`:
monotonically increasing per connection where applicable. - `payload`:
type-specific object.

Validate all required fields and payload limits. Reject unsupported
protocol versions with a clear error response.

## 5. Message types

### Handshake and room

-   `HELLO`: client announces supported protocol version and client
    capabilities.
-   `WELCOME`: host assigns player ID and returns room/session details.
-   `REJECT`: host rejects connection with a reason code.
-   `ROOM_SNAPSHOT`: authoritative list of players and room settings.
-   `PLAYER_REMOVED`: host tells a removed client why its connection is
    closing.
-   `PLAYER_JOINED`: host announces a new player.
-   `PLAYER_LEFT`: host announces a departed player.
-   `PING`: liveness probe.
-   `PONG`: liveness response.
-   `LEAVE_ROOM`: client requests graceful departure.
-   `HOST_SHUTDOWN`: host announces room closure.

### Game control

-   `GAME_START`: host starts a game.
-   `GAME_STATE`: host sends authoritative game state snapshot.
-   `TASK_ASSIGNMENT`: host sends a private task to one client.
-   `PHASE_STARTED`: host announces phase and timer duration (0 means
    untimed).
-   `PHASE_TIME_UP`: host announces expiration before advancing the
    phase.
-   `SUBMISSION`: client submits text or drawing data.
-   `SUBMISSION_ACK`: host confirms acceptance or rejection.
-   `PHASE_PROGRESS`: host announces submission progress without
    exposing private task content.
-   `PHASE_COMPLETED`: host announces completion and next phase.
-   `GAME_COMPLETED`: host announces reveal is ready.
-   `REVEAL_DATA`: host sends story chains for reveal.
-   `GAME_CANCELLED`: host cancels the game.

### Recovery

-   `RESUME_REQUEST`: client requests to resume a previous in-room
    identity.
-   `RESUME_RESULT`: host accepts or rejects resume.
-   `STATE_RESYNC_REQUEST`: client asks for a full authoritative
    snapshot.
-   `ERROR`: structured protocol or application error.

Resume behavior is optional in the first implementation. Do not accept a
resume request based only on a claimed player ID; use a session-scoped
random resume token and validate it.

## 6. Submission payloads

Text submission:

``` json
{
  "type": "SUBMISSION",
  "sessionId": "room-session-id",
  "senderId": "assigned-player-id",
  "payload": {
    "gameId": "game-id",
    "taskId": "host-assigned-task-id",
    "phase": "PROMPT",
    "text": "A penguin driving a tiny bus"
  }
}
```

Drawing submission:

``` json
{
  "type": "SUBMISSION",
  "sessionId": "room-session-id",
  "senderId": "assigned-player-id",
  "payload": {
    "gameId": "game-id",
    "taskId": "host-assigned-task-id",
    "phase": "DRAW",
    "drawing": {
      "backgroundArgb": -1,
      "strokes": [
        {
          "colorArgb": -16777216,
          "width": 0.012,
          "points": [[0.1, 0.2], [0.15, 0.25]]
        }
      ],
      "fills": [
        {
          "afterStrokeCount": 1,
          "point": {"x": 0.5, "y": 0.5},
          "colorArgb": -256
        }
      ]
    }
  }
}
```

Submissions contain exactly one of `text` or `drawing`; the sender ID is
the identity assigned by the room handshake. The task ID is privately
assigned by the host and is used to validate both chain ownership and
phase. Task assignments are sent individually to each player. Reveal
entries are sent one at a time so each frame stays bounded.

Drawing constraints: coordinates are normalized to 0..1 and stroke
width is normalized relative to the canvas short side. The current
client and host limit drawings to 400 strokes and 4,000 total points;
the validator also rejects NaN, infinity, out-of-range coordinates,
invalid widths, and serialized payloads over the frame limit. Drawing
payloads preserve `backgroundArgb`. Do not trust client-provided player
IDs or phase ownership; validate against host state.

Fill operations are replayed in order after the specified number of
strokes. Each replaces the four-direction-connected cells matching the
exact tapped pixel color. A drawing is limited to 128 fill operations.
Skipped timed-out tasks appear in reveal entries with `skipped: true`
and no text or drawing.

`PHASE_STARTED` carries `gameId`, `phase`, and `timerDurationSeconds`.
The shared timer is configured by the host; 0 disables it. On expiry,
the host announces `PHASE_TIME_UP`, accepts in-flight valid submissions
for up to three seconds, marks remaining tasks skipped, then advances.

## 7. Reliability and ordering

-   Every application message has a unique `messageId`.
-   Submissions have a unique `submissionId`.
-   Host stores recently processed IDs per session to make retries
    idempotent.
-   Host acknowledges accepted or rejected submissions.
-   Client retains a pending submission until acknowledgement or session
    failure.
-   Host state revisions are monotonically increasing.
-   If a client detects a revision gap or inconsistent state, it
    requests a full snapshot.
-   Do not blindly replay non-idempotent commands.
-   A single writer per socket preserves frame ordering.

## 8. Security

RFCOMM pairing security alone is not a complete application security
design. Before claiming message confidentiality or authenticity,
implement and review an application-level authenticated
key-establishment design, key storage/lifetime rules, and peer identity
binding.

At minimum: - Validate all inputs and message sizes. - Reject unknown or
unauthorized message types. - Do not trust client-supplied role, player
ID, assignment, or game phase. - Use unpredictable session and player
identifiers. - Avoid sensitive data in logs. - Do not expose room
contents to devices that have not joined.

## 9. Error codes

Use stable machine-readable codes, with human-readable text treated as
display-only:

-   `UNSUPPORTED_PROTOCOL`
-   `ROOM_FULL`
-   `ROOM_CLOSED`
-   `INVALID_MESSAGE`
-   `MESSAGE_TOO_LARGE`
-   `NOT_AUTHORIZED`
-   `INVALID_PHASE`
-   `DUPLICATE_SUBMISSION`
-   `SUBMISSION_REJECTED`
-   `SESSION_EXPIRED`
-   `HOST_BUSY`
-   `INTERNAL_ERROR`

## 10. Compatibility rules

-   Version 2 adds timer/timeout messages, player-removal notification,
    fill operations, and skipped reveal entries. Version 1 peers are
    rejected during handshake.
-   Ignore unknown optional fields.
-   Reject unknown required semantics.
-   Never silently reinterpret a field.
-   Increment protocol version for incompatible changes.
-   Add protocol-level tests for framing, partial reads, multiple frames
    in one read, oversized frames, malformed JSON, and version mismatch.
