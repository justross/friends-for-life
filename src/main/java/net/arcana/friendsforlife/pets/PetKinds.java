package net.arcana.friendsforlife.pets;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Every kind of mob a collar can go on */
public final class PetKinds {
    private static final List<PetKind> KINDS = new ArrayList<>(List.of(
            new TamableKind(), new HorseKind(), new HappyGhastKind()));

    static {
        //? if <1.21.10
        KINDS.addAll(net.arcana.friendsforlife.compat.AddonPetKind.all());
    }

    private PetKinds() {
    }

    /** The entity's kind, or null if it can't be a pet */
    @Nullable
    public static PetKind of(@Nullable Entity entity) {
        if (entity == null) return null;
        for (PetKind kind : KINDS) {
            if (kind.matches(entity)) return kind;
        }
        return null;
    }

    public static void onSummoned(@Nullable Entity entity) {
        PetKind kind = of(entity);
        if (kind != null) kind.onSummoned(entity);
    }

    public static void onSentHome(@Nullable Entity entity) {
        PetKind kind = of(entity);
        if (kind != null) kind.onSentHome(entity);
    }
}
