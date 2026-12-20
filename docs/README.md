# AirDoodle documentation

This directory contains the product, architecture, protocol,
implementation, and validation specifications for AirDoodle: an
Android-first, offline multiplayer drawing-and-telephone party game.

## Read in this order

1.  [Product specification](PRODUCT_SPEC.md) --- goals, gameplay, scope,
    and acceptance criteria.
2.  [Architecture](ARCHITECTURE.md) --- application structure and
    technical decisions.
3.  [Bluetooth protocol](BLUETOOTH_PROTOCOL.md) --- framing, message
    types, reliability, and host/client behavior.
4.  [Implementation plan](IMPLEMENTATION_PLAN.md) --- large, end-to-end
    delivery sprints.
5.  [Testing strategy](TESTING_STRATEGY.md) --- intentionally
    milestone-based validation.
6.  [Development workflow](DEVELOPMENT_WORKFLOW.md) --- instructions for
    human and AI contributors.
7.  [Decision log](DECISIONS.md) --- durable decisions and open
    questions.

## Source-of-truth rule

When implementation details conflict, use this precedence:

1.  Explicit decisions recorded in `DECISIONS.md`.
2.  `PRODUCT_SPEC.md` for intended user-visible behavior.
3.  `BLUETOOTH_PROTOCOL.md` for wire compatibility.
4.  `ARCHITECTURE.md` for module boundaries and technical structure.
5.  `IMPLEMENTATION_PLAN.md` for sequencing.

If a change invalidates another document, update all affected documents
in the same change. Do not silently invent a new protocol or product
behavior.

## Project principles

-   Android-first, native Kotlin application.
-   Offline-first; no backend or internet dependency for a local game.
-   One authoritative host coordinates a room in the initial release.
-   Bluetooth Classic RFCOMM is the initial transport.
-   Use explicit framing and versioned messages; never assume one socket
    read equals one message.
-   Keep game rules independent of Bluetooth transport.
-   Prefer a complete, coherent implementation over many tiny vertical
    fragments.
-   Validate at the large milestone gates defined in
    `TESTING_STRATEGY.md`.
