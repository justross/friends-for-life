package net.arcana.friendsforlife.accessors;

import net.arcana.friendsforlife.petdatabase.PetData;

import java.util.UUID;

/**
 * A pet that's neither a TamableAnimal nor a horse. Its mixin only has to hold a {@link PetState}: nothing needs
 * injecting into its class, which may be another mod's.
 */
public interface StatefulPetDecorator extends TrackableEntityDecorator {
    PetState friendsforlife_state();

    @Override
    default PetData.FollowMode friendsforlife_getMode() {
        return friendsforlife_state().mode;
    }

    @Override
    default void friendsforlife_setMode(PetData.FollowMode mode) {
        friendsforlife_state().mode = mode;
    }

    @Override
    default boolean friendsforlife_getDowned() {
        return friendsforlife_state().downed;
    }

    @Override
    default void friendsforlife_setDowned(boolean value) {
        friendsforlife_state().downed = value;
    }

    @Override
    default UUID friendsforlife_getUuid() {
        return friendsforlife_state().uuid;
    }

    @Override
    default void friendsforlife_setUuid(UUID uuid) {
        friendsforlife_state().uuid = uuid;
    }

    @Override
    default int friendsforlife_getGeneration() {
        return friendsforlife_state().generation;
    }

    @Override
    default void friendsforlife_setGeneration(int generation) {
        friendsforlife_state().generation = generation;
    }
}
