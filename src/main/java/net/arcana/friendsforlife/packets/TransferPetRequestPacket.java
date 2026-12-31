package net.arcana.friendsforlife.packets;

import java.util.UUID;

/** The roster's Transfer button (after holding it): ask this player to take this pet */
public record TransferPetRequestPacket(UUID pet, UUID recipient) {
}
