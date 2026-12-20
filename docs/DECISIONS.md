# Architecture and product decision log

Record durable decisions here. Add new decisions at the top. Do not
silently reverse an accepted decision; add a superseding entry with
rationale and migration impact.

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
