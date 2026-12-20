package com.airdoodle.transport.protocol

import com.airdoodle.session.RoomMembership
import com.airdoodle.session.RoomPlayer
import org.junit.Assert.*
import org.junit.Test

class RoomMessagesTest {
    @Test fun playerRemovalCarriesAnExplicitReason() {
        val message = RoomMessages.playerRemoved("session-a", "host", "Removed by the host.")

        assertEquals("PLAYER_REMOVED", message.type)
        assertEquals("host", message.senderId)
        assertEquals("Removed by the host.", message.payload["reason"]?.toString()?.trim('"'))
    }

    @Test fun snapshotRoundTripsPlayerListAndRevision() {
        val membership = RoomMembership(
            "session-a", "Doodle Room", 4, RoomPlayer("host", "Host", true)
        )
        membership.add(RoomPlayer("p2", "River"))
        val parsed = RoomMessages.parseSnapshot(RoomMessages.snapshot(membership.snapshot()))

        assertEquals("session-a", parsed.sessionId)
        assertEquals("Doodle Room", parsed.roomName)
        assertEquals(1L, parsed.revision)
        assertEquals(2, parsed.players.size)
        assertTrue(parsed.players.first().isHost)
        assertEquals("River", parsed.players.last().displayName)
    }

    @Test fun malformedCapacityIsRejectedBySnapshotModel() {
        val membership = RoomMembership(
            "session-a", "Doodle Room", 2, RoomPlayer("host", "Host", true)
        )
        val valid = RoomMessages.snapshot(membership.snapshot())
        val invalid = valid.copy(payload = valid.payload.toMutableMap().let { fields ->
            fields["playerLimit"] = kotlinx.serialization.json.JsonPrimitive(1)
            kotlinx.serialization.json.JsonObject(fields)
        })
        assertThrows(IllegalArgumentException::class.java) {
            RoomMessages.parseSnapshot(invalid)
        }
    }
}
