# Sprint 4 increment notes

## Drawing
- Drawing colors are now real signed ARGB values (white = -1), as specified in `BLUETOOTH_PROTOCOL.md`.
  Previously the UI stored Compose's packed color value, which made the default white background an
  invalid color and caused the flash after using Fill. **Drawings saved by earlier builds are not
  compatible** (no persisted drawings exist, so no migration is needed).
- `DrawingPad` lives in its own file; gesture handlers are created once and read the latest state, so
  edits no longer restart an in-progress gesture. The canvas is square everywhere (pad, preview, GIF).
- Undo and Clear are built into the pad. Undo removes strokes first, then a background fill.

## Multiplayer UX
- Host lobby shows the phone's Bluetooth name for players to pick, and the host can remove players.
- Join screen: name first, one instruction, hosts sorted by name; failures state what to try.
- Leaving an active game asks for confirmation; ended games show a plain "Exit" action.
- Server error codes are no longer shown to players.

## Still pending
- Physical-device validation (Gates B and C), reconnect/resume, application-level encryption.
