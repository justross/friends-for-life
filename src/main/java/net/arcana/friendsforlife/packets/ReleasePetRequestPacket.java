package net.arcana.friendsforlife.packets;

import java.util.UUID;

/** The roster's Release button (after holding it): release this pet */
public record ReleasePetRequestPacket(UUID pet) {
}
