package net.arcana.friendsforlife.packets;

/** Sent by the Collar Pet key: put a collar on this entity (by its network id), one of the player's pets, or take it off */
public record CollarPetRequestPacket(int entityId) {
}
