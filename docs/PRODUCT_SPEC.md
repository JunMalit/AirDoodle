# Product specification

## 1. Product summary

**AirDoodle** is an Android-first, offline multiplayer party game
inspired by the telephone-game format: players alternate between writing
prompts, drawing interpretations, and describing drawings. The sequence
is revealed at the end.

The application must allow a group of nearby Android phones to play
without cellular data, internet access, a cloud backend, or airplane
Wi-Fi. Local communication uses Bluetooth, subject to device and airline
rules.

AirDoodle is an original implementation. Do not copy Gartic Phone
branding, artwork, UI assets, proprietary text, or other protected
material.

## 2. Product goals

-   Let nearby Android users create and join a local game.
-   Support a host-coordinated room with multiple connected clients.
-   Provide a smooth drawing experience on a phone screen.
-   Pass prompts and drawings through a sequence of players.
-   Keep game state consistent across participants.
-   Recover gracefully from ordinary connection interruptions where
    feasible.
-   Require no account, sign-in, server, or internet connection.

## 3. Non-goals for the first release

-   iOS support.
-   Internet or cloud multiplayer.
-   Public matchmaking.
-   Voice or video chat.
-   Cross-flight or long-range communication.
-   Bluetooth mesh routing.
-   AI-generated prompts or image interpretation.
-   Real-time collaborative drawing.
-   Guaranteed operation on every Android model or Bluetooth
    configuration.

## 4. Primary user journey

1.  A player opens AirDoodle and chooses **Host game**.
2.  The host configures a room name, player limit, round options, and
    optional phase timer (Off, 30, 60, 90, or 120 seconds).
3.  Other players open AirDoodle and choose **Join game**.
4.  Players discover and select the host, then accept the connection.
5.  The host sees the lobby and starts when the group is ready.
6.  Each player receives a private task for the current phase.
7.  Players submit their text or drawing.
8.  The host validates submissions and advances the game when all
    required submissions arrive or a host-selected timeout expires. A
    timed-out phase submits valid active drafts, marks unfinished tasks
    skipped, and continues the game.
9.  At the end, the host distributes the completed story chains.
10. Players view the results and may start another round.

## 5. Game rules

### 5.1 Classic telephone sequence

For a room of N players, create N independent chains. Each chain begins
with a text prompt written by one player. The prompt is passed to
another player, who draws it. The drawing is passed to another player,
who writes a description. Continue alternating text and drawing until
the configured chain length is reached.

A player must not receive their own chain item immediately after
submitting it, except where the room size or chain length makes this
unavoidable. The assignment algorithm should avoid giving a player their
own chain whenever a valid alternative exists.

The host owns the authoritative assignment and progression state.
Clients must not decide their own assignments.

### 5.2 Phases

The first release supports: - `PROMPT`: write a short text prompt. -
`DRAW`: draw the received prompt or description. - `CAPTION`: describe
the received drawing. - `REVEAL`: view completed chains.

A configurable game may use a shorter sequence, but phase ordering must
be deterministic and represented in game state.

The local pass-the-phone setup supports 100% and 200% chain counts. At
100%, there is one starting chain per player; at 200%, there are two,
with starting players distributed evenly across the additional chains.
This option changes the number of independent chains, not the number of
entries inside each chain.

### 5.3 Submission behavior

-   A submission is associated with a game ID, round/chain ID, phase,
    and player ID.
-   The client may edit its submission until it submits or the phase
    closes.
-   A submission is immutable after accepted, unless the host explicitly
    reopens that phase.
-   Duplicate submissions must be idempotently handled.
-   The host acknowledges accepted submissions.
-   The client clearly shows pending, accepted, and failed states.

## 6. Drawing requirements

-   Canvas supports touch and stylus input through standard Android
    pointer input.
-   Support pen color palettes and custom colors, adjustable stroke
    width and opacity, color sampling, square and circle tools,
    exact-color connected-region fill, undo, clear, and submit.
-   Represent a drawing as normalized vector strokes, not only a bitmap.
-   Each stroke includes color, width, and ordered points.
-   Normalize coordinates to a 0..1 canvas coordinate space.
-   Apply sensible payload limits and point-count limits.
-   Render received drawings consistently regardless of screen
    dimensions.
-   Raster preview generation may be added for display or export, but
    vector stroke data is the canonical submission.
-   Allow the completed local reveal to be exported as one animated GIF
    per story chain, preserving text and drawing entries in chain order.

## 7. Lobby and room requirements

-   Show connected players and connection status.
-   Host can remove a player and start or cancel a game.
-   The host may select one shared timer per simultaneous phase or turn
    it off; supported durations are 30, 60, 90, and 120 seconds.
-   Joining requires an explicit user action and host acceptance or room
    policy approval.
-   Room capacity is configurable, with a conservative default of 6
    players.
-   Display a clear Bluetooth/radio permission explanation.
-   Never imply that the app bypasses airplane-mode rules or airline
    restrictions.

## 8. UX and accessibility

-   Portrait-first layout.
-   Large, readable controls and clear phase labels.
-   Distinguish host and client roles.
-   Show connection state and meaningful error messages.
-   Avoid relying on color alone for status.
-   Keep a local draft when possible if a connection drops during a
    task.
-   Confirm destructive actions such as leaving an active game or
    clearing a drawing.

## 9. Security and privacy

-   No account or personal profile required.
-   Use generated in-room player names by default.
-   Do not expose Bluetooth hardware addresses in the UI or logs.
-   Request only permissions needed for the supported Android versions
    and workflows.
-   Pairing/connection must be user-initiated and understandable.
-   Use authenticated encryption for application messages where the
    chosen connection setup supports secure key establishment.
-   Do not claim end-to-end security until the key exchange, identity
    binding, and threat model are implemented and reviewed.
-   Do not log message contents, prompts, or drawings by default.

## 10. Initial release acceptance criteria

The first release is considered complete when: - At least two supported
Android phones can create and join a room over Bluetooth with no
internet. - A host can run a complete game with the agreed initial
player limit on the tested device set. - Text and vector drawings arrive
intact and are associated with the correct player and phase. - Clients
cannot advance authoritative game state independently. - Disconnects and
duplicate messages do not silently corrupt the game. - The complete
story-chain reveal works on every connected client. - Permission denial,
host cancellation, and connection failure produce understandable UI
states. - The app builds reproducibly from the repository instructions.
