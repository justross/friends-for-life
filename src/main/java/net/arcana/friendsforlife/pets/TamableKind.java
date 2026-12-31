package net.arcana.friendsforlife.pets;

import net.arcana.friendsforlife.TameableWanderHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** Wolves, cats, parrots, nautiluses and most mods' pets */
final class TamableKind implements PetKind {
    @Override
    public boolean matches(Entity entity) {
        return entity instanceof TamableAnimal;
    }

    @Override
    public boolean isOwnedBy(Player player, Entity entity) {
        return ((TamableAnimal) entity).isOwnedBy(player);
    }

    @Override
    public void setOwner(Entity entity, @Nullable ServerPlayer owner) {
        TamableAnimal tame = (TamableAnimal) entity;
        tame.setOrderedToSit(false);
        if (owner != null) {
            //? if >=1.21.10 {
            /*tame.setOwner(owner);
            *///?} else
            tame.setOwnerUUID(owner.getUUID());
            TameableWanderHelper.stopWandering(tame); // it was wandering around the old owner's home
            return;
        }
        tame.setInSittingPose(false);
        //? if >=1.21.10 {
        /*tame.setOwnerReference(null);
        *///?} else
        tame.setOwnerUUID(null);
        //? if >=1.21 {
        /*tame.setTame(false, true);
        *///?} else
        tame.setTame(false);
    }

    @Override
    public void onSummoned(Entity entity) {
        ((TamableAnimal) entity).setOrderedToSit(false);
        TameableWanderHelper.stopWandering(entity);
    }

    @Override
    public void onSentHome(Entity entity) {
        TameableWanderHelper.makeTameableWander((TamableAnimal) entity);
    }
}
