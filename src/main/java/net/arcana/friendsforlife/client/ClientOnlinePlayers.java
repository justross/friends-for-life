package net.arcana.friendsforlife.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The players online, as the server last sent them (OnlinePlayersPacket) */
public final class ClientOnlinePlayers {
    private ClientOnlinePlayers() {
    }

    public record Player(UUID id, String name) {
    }

    private static List<Player> players = List.of();
    private static final Set<Runnable> listeners = new LinkedHashSet<>();

    public static List<Player> get() {
        return players;
    }

    public static void set(List<Player> online) {
        players = List.copyOf(online);
        new ArrayList<>(listeners).forEach(Runnable::run);
    }

    /** Called on the client thread whenever the list changes. Adding the same listener twice keeps one. */
    public static void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public static void reset() {
        players = List.of();
    }
}
