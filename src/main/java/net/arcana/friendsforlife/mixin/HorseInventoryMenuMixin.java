package net.arcana.friendsforlife.mixin;

import net.arcana.friendsforlife.accessors.TrackableEntityDecorator;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.minecraft.server.MinecraftServer;
//? if >=26.1 {
/*import net.minecraft.world.entity.animal.equine.AbstractHorse;
*///?} else {
import net.minecraft.world.entity.animal.horse.AbstractHorse;
//?}
import net.minecraft.world.entity.player.Player;
//? if >=26.1 {
/*import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
*///?} else
import net.minecraft.world.inventory.HorseInventoryMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// From 26.1 the horse menu's mount and removed() are on AbstractMountInventoryMenu, shared with the nautilus's menu
//? if >=26.1 {
/*@Mixin(AbstractMountInventoryMenu.class)
public class HorseInventoryMenuMixin {
    @Final
    @Shadow protected LivingEntity mount;
*///?} else {
@Mixin(HorseInventoryMenu.class)
public class HorseInventoryMenuMixin {
    @Final
    @Shadow private AbstractHorse horse;
//?}

    @Unique
    private void updateEntityData(MinecraftServer server) {
        //? if >=26.1 {
        /*// Horses and the nautilus: the mounts with an inventory screen that the mod tracks
        if (!(this.mount instanceof AbstractHorse || this.mount instanceof net.minecraft.world.entity.animal.nautilus.AbstractNautilus)) return;
        LivingEntity horse = this.mount;
        *///?}
        if (server != null) {
            PetData trackedPetData = PetTracker.get(server).get(((TrackableEntityDecorator) horse).friendsforlife_getUuid());
            if (trackedPetData != null) {
                trackedPetData.updateEntityData(server, horse);
            }
        }
    }
    @Inject(method = "removed", at = @At("TAIL"))
    private void friendsforlife$syncHorseData(Player player, CallbackInfo ci) {
        //? if >=26.1 {
        /*updateEntityData(mount.level().getServer());
        *///?} else
        updateEntityData(horse.level().getServer());
    }
}