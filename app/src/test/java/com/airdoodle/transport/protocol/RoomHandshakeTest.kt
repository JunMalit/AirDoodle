package com.airdoodle.transport.protocol

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class RoomHandshakeTest {
    @Test fun helloCarriesNameAndSupportedVersion() {
        val hello = RoomHandshake.hello("Jun")
        assertEquals("HELLO", hello.type)
        assertEquals("Jun", hello.payload["displayName"]?.toString()?.trim('"'))
        assertEquals(PROTOCOL_VERSION.toString(), hello.payload["minProtocolVersion"]?.toString())
    }

    @Test fun acceptsCompatibleHello() {
        val result = RoomHandshake.acceptHello(
            RoomHandshake.hello("Player").copy(
                payload = buildJsonObject {
                    put("displayName", "Player")
                    put("minProtocolVersion", PROTOCOL_VERSION)
                    put("maxProtocolVersion", PROTOCOL_VERSION)
                }
            ),
            sessionId = "session",
            playerId = "player",
            roomName = "Room",
            currentPlayerCount = 2,
            playerLimit = 6
        )
        assertTrue(result.isSuccess)
        assertEquals("Player", result.getOrThrow().displayName)
    }

    @Test fun rejectsFullRoom() {
        val result = RoomHandshake.acceptHello(
            RoomHandshake.hello("Player"), "s", "p", "Room", 6, 6
        )
        assertTrue(result.isFailure)
        assertEquals("ROOM_FULL", (result.exceptionOrNull() as HandshakeException).code)
    }

    @Test fun rejectsInvalidRoomCapacityBeforeAdmission() {
        val result = RoomHandshake.acceptHello(
            RoomHandshake.hello("Player"), "s", "p", "Room", 0, 6
        )
        assertTrue(result.isFailure)
        assertEquals("INVALID_MESSAGE", (result.exceptionOrNull() as HandshakeException).code)
    }

    @Test fun rejectsInvertedProtocolRange() {
        val hello = RoomHandshake.hello("Player").copy(
            payload = buildJsonObject {
                put("displayName", "Player")
                put("minProtocolVersion", 2)
                put("maxProtocolVersion", 1)
            }
        )
        assertTrue(RoomHandshake.acceptHello(hello, "s", "p", "Room", 1, 6).isFailure)
    }

    @Test fun rejectsVersionOnePeersAfterProtocolUpgrade() {
        val hello = RoomHandshake.hello("Player").copy(
            payload = buildJsonObject {
                put("displayName", "Player")
                put("minProtocolVersion", 1)
                put("maxProtocolVersion", 1)
            }
        )

        val failure = RoomHandshake.acceptHello(hello, "s", "p", "Room", 1, 6).exceptionOrNull()
        assertEquals("UNSUPPORTED_PROTOCOL", (failure as HandshakeException).code)
    }

    @Test fun welcomeRoundTrips() {
        val welcome = RoomHandshake.welcome("session", "player", "Kitchen", 3, 6)
        val joined = RoomHandshake.parseWelcome(welcome)
        assertEquals("session", joined.sessionId)
        assertEquals("player", joined.playerId)
        assertEquals("Kitchen", joined.roomName)
        assertEquals(3, joined.playerCount)
    }
}
