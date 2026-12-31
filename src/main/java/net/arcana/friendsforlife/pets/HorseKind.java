package net.arcana.friendsforlife.pets;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
//? if >=26.1 {
/*import net.minecraft.world.entity.animal.equine.AbstractHorse;
*///?} else {
import net.minecraft.world.entity.animal.horse.AbstractHorse;
//?}
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Horses, donkeys, mules, llamas and camels */
final class HorseKind implements PetKind {
    @Override
    public boolean matches(Entity entity) {
        return entity instanceof AbstractHorse;
    }

    @Override
    public boolean isOwnedBy(Player player, Entity entity) {
        return player.getUUID().equals(owner((AbstractHorse) entity));
    }

    /** The client never learns a horse's owner */
    @Override
    public boolean mayBeOwnedBy(Player player, Entity entity) {
        return ((AbstractHorse) entity).isTamed();
    }

    @Override
    public void setOwner(Entity entity, @Nullable ServerPlayer owner) {
        AbstractHorse horse = (AbstractHorse) entity;
        //? if >=1.21.10 {
        /*horse.setOwner(owner);
        *///?} else
        horse.setOwnerUUID(owner != null ? owner.getUUID() : null);
        if (owner == null) horse.setTamed(false);
    }

    @Nullable
    private static UUID owner(AbstractHorse horse) {
        //? if >=1.21.10 {
        /*return horse.getOwnerReference() != null ? horse.getOwnerReference().getUUID() : null;
        *///?} else {
        return horse.getOwnerUUID();
        //?}
    }
}
