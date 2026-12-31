package net.arcana.friendsforlife.accessors;

import net.arcana.friendsforlife.petdatabase.PetData;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** What the mod keeps on a mob that implements {@link StatefulPetDecorator}. MobEntityMixin saves and loads it. */
public final class PetState {
    public UUID uuid = UUID.randomUUID();
    public int generation = 0;
    public boolean downed = false;
    @Nullable
    public PetData.FollowMode mode;
    /** Happy ghasts only: who may collar it (see HappyGhastKind) */
    @Nullable
    public UUID claimant;
}
