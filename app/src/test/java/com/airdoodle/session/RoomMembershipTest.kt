package com.airdoodle.session

import org.junit.Assert.*
import org.junit.Test

class RoomMembershipTest {
    private fun membership(limit: Int = 3) = RoomMembership(
        sessionId = "session-1",
        roomName = "Friday Doodles",
        playerLimit = limit,
        host = RoomPlayer("host", "Host", isHost = true)
    )

    @Test fun hostStartsAsFirstMember() {
        val room = membership().snapshot()
        assertEquals(1, room.players.size)
        assertTrue(room.players.single().isHost)
        assertEquals(0L, room.revision)
    }

    @Test fun joinAndLeaveIncrementRevision() {
        val room = membership()
        room.add(RoomPlayer("p2", "Moss"))
        assertEquals(2, room.snapshot().players.size)
        assertEquals(1L, room.revision)

        room.remove("p2")
        assertEquals(1, room.snapshot().players.size)
        assertEquals(2L, room.revision)
    }

    @Test fun cannotExceedCapacityOrDuplicateIdentity() {
        val room = membership(2)
        room.add(RoomPlayer("p2", "Moss"))
        assertThrows(IllegalArgumentException::class.java) {
            room.add(RoomPlayer("p3", "Fern"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            room.add(RoomPlayer("p2", "Different name"))
        }
    }

    @Test fun hostCannotBeRemoved() {
        val room = membership()
        assertNull(room.remove("host"))
        assertEquals(1, room.count)
    }

    @Test fun unknownLeaveDoesNotChangeRevision() {
        val room = membership()
        assertNull(room.remove("missing"))
        assertEquals(0L, room.revision)
    }
}
