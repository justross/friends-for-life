package net.arcana.friendsforlife.packets;

import java.util.List;
import java.util.UUID;

/** Who's online, sent to every player when someone joins or leaves (for the roster's Manage page). Same order in both lists. */
public record OnlinePlayersPacket(List<UUID> ids, List<String> names) {
}
