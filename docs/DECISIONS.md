# Architecture and product decision log

Record durable decisions here. Add new decisions at the top. Do not
silently reverse an accepted decision; add a superseding entry with
rationale and migration impact.

## D-010 --- Protocol version 2 for timed rounds and fill data

**Status:** Accepted

**Decision:** Increment the Bluetooth protocol version to 2 when adding
phase timer messages, player-removal notification, fill operations, and
skipped reveal entries. Version 1 peers are rejected during handshake.

**Rationale:** Older clients do not understand the new control messages
or drawing/reveal semantics. Silently accepting them would lead to
inconsistent game state or missing drawing content.

**Consequences:** All phones in a room must run a protocol-v2 build.

## D-009 --- Host-selected multiplayer phase timer

**Status:** Accepted

**Decision:** The host may disable the shared per-phase timer or choose
30, 60, 90, or 120 seconds. On expiry, clients submit valid active
drafts; the host waits three seconds for in-flight submissions, marks
remaining tasks skipped, and advances.

**Rationale:** Keep timeout behavior consistent across connected
players while allowing incomplete chains to reach reveal.

**Consequences:** Skipped tasks remain explicit in reveal data and do
not count as submissions. The timer must be validated on physical
devices for synchronization and user experience.

## D-008 --- Replayable exact-color fill operations

**Status:** Accepted

**Decision:** Store fills as ordered operations tied to the number of
strokes already present. Rendering replays each operation as a
four-direction flood fill over pixels with the exact tapped color.

**Rationale:** This preserves vector strokes and makes repeated fills
replace prior fills instead of exposing underlying vectors.

**Consequences:** Drawings support at most 128 fill operations; protocol
version 2 is required to transmit them.

## D-007 --- Drawing colors are 32-bit ARGB ints carried in a Long

**Status:** Accepted

**Decision:** `Stroke.colorArgb` and `Drawing.backgroundArgb` hold a
32-bit ARGB value (the `android.graphics.Color` int layout) in a Long.
Opaque white is `-1` and opaque black is `-16777216`, matching
`BLUETOOTH_PROTOCOL.md`. Both the signed form and the unsigned form
(`0xFFFFFFFF`) are valid. Convert with `Color(value.toInt())` and
`Color.toArgb().toLong()`.

**Rationale:** The UI previously stored Compose's packed `Color.value`
(a ULong embedding a color-space id) for strokes, while the default
background was an ARGB `-1L`. Rebuilding a `Color` from `-1L.toULong()`
produces an invalid color-space id and throws, crashing the local game
when the first drawing screen rendered. A single, platform-neutral
representation also keeps the wire format independent of Compose.

**Consequences:** `DrawingValidator` rejects any color outside the
32-bit range, so a remote peer cannot send a value that crashes the
renderer. Packed Compose values must never be stored in a `Drawing`.

## D-001 --- Android-first native application

**Status:** Accepted

**Decision:** Build the initial product as a native Android application
using Kotlin and Jetpack Compose.

**Rationale:** Bluetooth platform integration and device testing are
central to the product. Native Android reduces cross-platform
abstraction risk in the first release.

**Consequences:** iOS is out of scope for the initial release.

## D-002 --- Host-authoritative room

**Status:** Accepted

**Decision:** One phone hosts and coordinates each game. Clients connect
to the host.

**Rationale:** A central authority simplifies assignment, progression,
validation, and synchronization.

**Consequences:** Host loss may end the game in the first release. Host
migration is not required initially.

## D-003 --- Bluetooth Classic RFCOMM as initial transport

**Status:** Accepted, subject to milestone validation

**Decision:** Use Bluetooth Classic RFCOMM for the first implementation.

**Rationale:** A persistent stream is a straightforward fit for
exchanging framed game messages and drawing submissions.

**Consequences:** Device compatibility, concurrent connection capacity,
permissions, and airline-policy constraints must be validated on
physical devices. Keep transport behind an interface so alternatives can
be added later.

## D-004 --- Vector drawing submissions

**Status:** Accepted

**Decision:** Store and transmit normalized vector strokes as the
canonical drawing representation.

**Rationale:** Stroke data is compact for typical doodles and supports
resolution-independent rendering.

**Consequences:** Apply strict point and payload limits. Bitmap preview
may be generated separately.

## D-005 --- Milestone-based physical testing

**Status:** Accepted

**Decision:** Group physical-device testing at major sprint gates rather
than testing on every small change.

**Rationale:** Reduces repeated device setup and keeps development
focused.

**Consequences:** Compilation, static analysis, and focused automated
tests should still run during implementation. Physical testing is
mandatory at the defined milestone gates.

## D-006 --- No internet/backend dependency

**Status:** Accepted

**Decision:** A local game must work without internet or a remote
backend.

**Rationale:** Offline play is the core product requirement.

**Consequences:** Room discovery, game state, and message exchange are
local. Do not introduce a cloud dependency into the critical gameplay
path.

## Open questions

These questions should be resolved through implementation evidence or at
the relevant milestone, not repeatedly raised during routine coding:

-   Which exact Android minimum SDK and target SDK best fit the
    supported device set?
-   What RFCOMM concurrent-client count is stable across target phones?
-   Is a dedicated authenticated application-level encryption handshake
    needed for the first public release, and what vetted implementation
    should be used?
-   What should the final default player cap be after physical-device
    validation?
-   Should the first release support reconnect/resume, or clearly
    terminate a game when a player disconnects?
