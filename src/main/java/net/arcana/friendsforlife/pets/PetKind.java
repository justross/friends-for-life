package net.arcana.friendsforlife.pets;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * A kind of mob that can be a pet: how the game (or another mod) says whose it is. The mobs' classes must also have a
 * mixin that makes them a TrackableEntityDecorator. Kinds are listed in {@link PetKinds}; other mods' are in the
 * compat package.
 */
public interface PetKind {
    boolean matches(Entity entity);

    /** Whether it's the player's, so their collar goes on it. Only on the server: see {@link #mayBeOwnedBy}. */
    boolean isOwnedBy(Player player, Entity entity);

    /** For the client, which isn't told every mob's owner: false only if it's certainly not the player's */
    default boolean mayBeOwnedBy(Player player, Entity entity) {
        return isOwnedBy(player, entity);
    }

    /** Gives it to the player, or makes it wild if null */
    void setOwner(Entity entity, @Nullable ServerPlayer owner);

    /** Tells a player why their collar doesn't go on, for kinds where it isn't obvious. Returns false if there's nothing to say. */
    default boolean explainRefusal(Player player, Entity entity) {
        return false;
    }

    /** Once it has been summoned to its owner, whom it should follow if it's able to */
    default void onSummoned(Entity entity) {
    }

    /** Once it has been sent home, where it should stay around */
    default void onSentHome(Entity entity) {
    }
}
