package com.airdoodle.session

import kotlinx.serialization.Serializable

@Serializable
data class RoomPlayer(
    val id: String,
    val displayName: String,
    val isHost: Boolean = false
)

@Serializable
data class RoomSnapshot(
    val sessionId: String,
    val roomName: String,
    val revision: Long,
    val playerLimit: Int,
    val players: List<RoomPlayer>
) {
    init {
        require(sessionId.isNotBlank())
        require(roomName.isNotBlank())
        require(revision >= 0)
        require(playerLimit in 2..6)
        require(players.size in 1..playerLimit)
        require(players.map { it.id }.toSet().size == players.size)
    }
}

/** Small pure state holder. Host membership changes are applied in one serialized session path. */
class RoomMembership(
    val sessionId: String,
    val roomName: String,
    val playerLimit: Int,
    host: RoomPlayer
) {
    private val members = linkedMapOf(host.id to host)
    var revision: Long = 0
        private set

    init {
        require(sessionId.isNotBlank())
        require(roomName.isNotBlank())
        require(playerLimit in 2..6)
        require(host.id.isNotBlank() && host.displayName.isNotBlank() && host.isHost)
    }

    val count: Int get() = members.size
    fun contains(playerId: String): Boolean = playerId in members
    fun snapshot(): RoomSnapshot =
        RoomSnapshot(sessionId, roomName, revision, playerLimit, members.values.toList())

    fun add(player: RoomPlayer): RoomSnapshot {
        require(player.id.isNotBlank() && player.displayName.isNotBlank())
        require(!player.isHost) { "A joining player cannot claim the host role." }
        require(player.id !in members) { "Player is already in the room." }
        require(members.size < playerLimit) { "The room is full." }
        members[player.id] = player
        revision += 1
        return snapshot()
    }

    fun remove(playerId: String): RoomSnapshot? {
        if (members[playerId]?.isHost == true) return null
        if (members.remove(playerId) == null) return null
        revision += 1
        return snapshot()
    }
}
