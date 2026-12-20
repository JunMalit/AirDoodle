# Development workflow for humans and AI coding agents

## 1. Mandatory first read

Before changing code, read: - `docs/README.md` -
`docs/PRODUCT_SPEC.md` - `docs/ARCHITECTURE.md` -
`docs/BLUETOOTH_PROTOCOL.md` - `docs/IMPLEMENTATION_PLAN.md` -
`docs/TESTING_STRATEGY.md` - `docs/DECISIONS.md` - Root `README.md`,
`AGENTS.md`, and any repository-specific instructions that exist.

Treat repository code as the current implementation truth and these
documents as the intended specification. Report conflicts rather than
silently choosing one.

## 2. Operating mode

The project uses large sprints and low-frequency user coordination. The
agent should work independently through the agreed sprint scope and
avoid asking for approval for routine implementation choices.

Do not: - Stop after creating empty screens or interfaces when the
sprint requires a working feature. - Replace real functionality with
fake success states. - silently omit edge cases in the documented
acceptance criteria. - Introduce a server or internet dependency. - make
transport code responsible for game rules. - claim that a feature is
tested when it was only compiled. - make undocumented protocol changes.

Do: - inspect before editing. - implement coherent end-to-end paths. -
use stable, maintained libraries and pin versions. - preserve a
buildable repository. - keep code idiomatic and reasonably modular. -
add automated tests for domain and protocol logic. - update docs when
behavior or architecture changes. - summarize assumptions and
limitations.

## 3. Prompt efficiency

At sprint start, the user should be able to provide a short instruction
such as:

> Implement Sprint 2 completely according to `/docs`. Inspect the
> repository first, make reasonable reversible decisions, do not ask
> routine questions, and report the completed work and validation
> results.

The agent should then: 1. Read the specifications. 2. Inspect the
current branch and project state. 3. Create a short task checklist. 4.
Implement the sprint. 5. Run appropriate automated checks. 6. Update
docs and examples. 7. Provide a concise completion report.

If context or execution limits prevent completing the sprint, leave the
repository in a coherent state and report exactly what remains. Do not
describe an incomplete sprint as complete.

## 4. Code quality requirements

-   Prefer immutable data classes for domain state.
-   Use sealed types for message and UI state variants where
    appropriate.
-   Keep Android framework dependencies out of pure domain logic.
-   Use structured concurrency and cancellation.
-   Handle socket I/O off the main thread.
-   Serialize writes per connection.
-   Validate all remote input.
-   Bound all network buffers, queues, and payloads.
-   Use stable IDs rather than list positions for players and
    submissions.
-   Avoid global mutable state and service locators unless justified.
-   Avoid giant composables and giant manager classes.
-   Do not swallow exceptions; convert them into meaningful errors and
    log safe diagnostic context.
-   Do not put secrets or private content in source control.

## 5. Dependency and platform choices

-   Choose stable versions compatible with the installed Android
    Studio/Gradle environment.
-   Pin all dependency versions.
-   Prefer official Android APIs.
-   Explain any third-party library that is necessary.
-   Check current Android permission requirements for the chosen target
    SDK.
-   Do not assume background Bluetooth behavior is unrestricted.
-   Do not add permissions that are not needed.

## 6. Definition of done

A sprint is done only when: - All in-scope acceptance criteria are
implemented. - The app builds. - Relevant automated checks pass, or
failures are explicitly documented. - No known critical issue is hidden
behind placeholder behavior. - Docs are synchronized. - The completion
report lists actual commands and results. - Physical testing is marked
pending unless it was actually performed.

## 7. Completion report format

``` text
Sprint:
Implemented:
Architecture/protocol changes:
Files or modules changed:
Build and automated checks:
Physical-device testing:
Known limitations:
Assumptions/decisions:
Recommended next sprint:
```
