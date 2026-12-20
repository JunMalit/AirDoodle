# Sprint 2 transport and room notes

## Transport

- `BluetoothClassicTransport` creates RFCOMM host listeners and connects to selected devices.
- `BluetoothDiscovery.discover()` emits nearby Classic Bluetooth devices. Collect only while the user is in the join flow; cancel collection when leaving.
- `BluetoothPeerConnection` provides one framed reader and serialized writes.
- `FrameCodec` uses a 4-byte big-endian payload length and rejects frames outside 1..256 KiB.

Discovery is a lobby-only operation. This increment does not add Wi-Fi, internet, location permission, or continuous scanning during gameplay.

## Join handshake

1. Client sends `HELLO` with display name and supported protocol version range.
2. Host validates message type, name, version compatibility, room identity, and capacity.
3. Host returns `WELCOME` with assigned player ID, session ID, room name, and capacity; or `REJECT` with a stable reason code.
4. The host adds the peer to authoritative membership only after the handshake succeeds.

## Host room lifecycle

- `HostRoomSession` owns the host listener, membership, accepted peer connections, and per-peer reader jobs.
- The host is always player one. The configured room cap includes the host and is constrained to 2–6.
- Join admission is serialized. A successful join increments the room revision and broadcasts a full `ROOM_SNAPSHOT`.
- A peer has one post-handshake reader. `LEAVE_ROOM`, EOF, socket errors, and invalid session identity all enter the same cleanup path.
- Removing a client increments the revision and broadcasts a new snapshot.
- `PING` receives `PONG`; `STATE_RESYNC_REQUEST` returns the latest authoritative snapshot.
- The host sends `HOST_SHUTDOWN` on best-effort room closure. Host migration and resume are not implemented.

## Client room lifecycle

- `ClientRoomSession.join()` completes the handshake before starting its single reader.
- Clients apply only snapshots for their joined session and ignore older snapshot revisions.
- Unexpected lobby messages or host disconnects become explicit disconnected states.
- Clients can request a snapshot, send a liveness ping, or leave gracefully.

## Runtime permissions

On Android 12+, discovery requires `BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT`; advertising a host service requires `BLUETOOTH_ADVERTISE` and socket operations require `BLUETOOTH_CONNECT`. UI permission prompts and denial handling remain to be integrated.

## Validation still required

- Compile and run unit tests in Android Studio.
- On two physical devices: discover host, connect, see the same room snapshot, leave, and verify membership updates.
- With a third device: verify multiple joins and room-full rejection.
- Verify permission-denied and Bluetooth-disabled paths.
- Do not call Sprint 2 complete until the full milestone gate in `TESTING_STRATEGY.md` passes.
