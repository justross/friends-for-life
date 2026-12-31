package net.arcana.friendsforlife.mixin;

import net.arcana.friendsforlife.EventHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sees every entity before it joins a server level and before its UUID is registered, which the loaders' entity load
 * events don't (Fabric's fires afterwards). See {@link EventHandler#separateOldCopy}.
 */
@Mixin(PersistentEntitySectionManager.class)
public abstract class PersistentEntitySectionManagerMixin {
    @Inject(method = "addEntity(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z", at = @At("HEAD"))
    private void friendsforlife$separateOldCopy(EntityAccess entityAccess, boolean worldGenSpawned, CallbackInfoReturnable<Boolean> cir) {
        if (entityAccess instanceof Entity entity && entity.level() instanceof ServerLevel level) {
            EventHandler.separateOldCopy(entity, level.getServer());
        }
    }
}
