package net.arcana.friendsforlife.mixin;

import net.arcana.friendsforlife.pets.PetKinds;
import net.arcana.friendsforlife.util.CompatComponent;
import net.arcana.friendsforlife.accessors.TameableEntityDecorator;
import net.arcana.friendsforlife.accessors.TrackableEntityDecorator;
import net.arcana.friendsforlife.homeblock.HomeBlock;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
//? if >=26.1 {
/*import net.minecraft.world.entity.animal.equine.AbstractHorse;
*///?} else {
import net.minecraft.world.entity.animal.horse.AbstractHorse;
//?}
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;

//? if >=1.21.10 {
/*import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
*///?}

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Unique
    protected int downedTicks = 0;

    @Shadow
    protected abstract SoundEvent getDeathSound();

    @Shadow
    protected abstract float getSoundVolume();

    @Unique
    private void setDowned() {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!(self instanceof TrackableEntityDecorator pet)) {
            return;
        }
        OwnableEntity oldTame = (OwnableEntity) self;

        self.setHealth(self.getMaxHealth());
        self.removeAllEffects();
        pet.friendsforlife_setDowned(true);

        // The owner is null while they're offline (e.g. their pet is attacked while they're away)
        if (oldTame.getOwner() instanceof Player owner) {
            CompatComponent.showOverlay(owner, Component.translatable("message.friendsforlife.pet_retreated", self.getName()));
        }

        // Teleport pet home if downed
        MinecraftServer server = Objects.requireNonNull(self.level().getServer());
        server.execute(() -> {
            PetData pd = PetTracker.get(server).get(pet.friendsforlife_getUuid());
            if (pd == null || self.isRemoved()) {
                return; // uncollared or removed in the meantime
            }

            // The pet's own home, else its owner's home block, else (owner offline without one) the world spawn
            var homePos = pd.homePosition;
            var homeDim = pd.homeDimension;
            if (homePos == null || homeDim == null || server.getLevel(homeDim) == null) {
                var home = HomeBlock.get(server).getHome(server, pd.ownerUuid);
                if (home != null && home.pos() != null && home.dim() != null && server.getLevel(home.dim()) != null) {
                    homePos = home.pos();
                    homeDim = home.dim();
                } else {
                    //? if >=1.21.10 {
                    /*var spawn = server.overworld().getRespawnData();
                    homePos = spawn.pos();
                    homeDim = spawn.dimension();
                    *///?} else {
                    homePos = server.overworld().getSharedSpawnPos();
                    homeDim = server.overworld().dimension();
                    //?}
                }
            }

            pet.friendsforlife_setDowned(true);
            pd.setDowned(server);


            var livingEntity = pd.recreateEntity(server, homeDim, homePos.getX(), homePos.getY(), homePos.getZ(), self);
            PetKinds.onSentHome(livingEntity);
            SoundEvent deathSound = getDeathSound();
            if (deathSound != null) {
                self.playSound(deathSound, getSoundVolume(), self.getVoicePitch());
            }
            ((PathfinderMob) self).getNavigation().stop();
            if (self.isSleeping()) {
                self.stopSleeping();
            }
            self.setDeltaMovement(0, 0, 0);
        });
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void friendsforlife$downedTick(CallbackInfo ci) {

        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof OwnableEntity) {
            TrackableEntityDecorator pet = (self instanceof TrackableEntityDecorator ted) ? ted : null;
            if (pet != null
                    && pet.friendsforlife_getMode() == PetData.FollowMode.GUARDIAN
                    && pet.friendsforlife_getDowned()
            ) {
                ci.cancel(); // skip normal tick, so AI doesn't run
            }
        }
    }

    //? if >=1.21.10 {
    /*@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void friendsforlife$preventDeath(ServerLevel level, DamageSource source, float f, CallbackInfoReturnable<Boolean> cir) {
        if (friendsforlife$tryPreventDeath(source, f)) {
            cir.setReturnValue(false);
        }
    }

    // Saddles are an equipment slot since 1.21.5 (AbstractHorse#equipSaddle is gone), so snapshot here. Horses, and
    // from 26.1 the nautilus.
    // tickCount > 0 skips equipment set while the entity is still loading.
    @Inject(method = "setItemSlot", at = @At("TAIL"))
    private void friendsforlife$onSaddleChanged(EquipmentSlot slot, ItemStack stack, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        //? if >=26.1 {
        /^boolean mount = self instanceof AbstractHorse || self instanceof net.minecraft.world.entity.animal.nautilus.AbstractNautilus;
        ^///?} else
        boolean mount = self instanceof AbstractHorse;
        if (slot != EquipmentSlot.SADDLE || !mount || self.tickCount == 0) {
            return;
        }
        MinecraftServer server = self.level().getServer();
        if (server == null) {
            return;
        }
        PetData pd = PetTracker.get(server).getByEntityId(self.getUUID());
        if (pd != null) {
            pd.updateEntityData(server, self);
        }
    }
    *///?} else {
    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void friendsforlife$preventDeath(DamageSource source, float f, CallbackInfoReturnable<Boolean> cir) {
        if (friendsforlife$tryPreventDeath(source, f)) {
            cir.setReturnValue(false);
        }
    }
    //?}

    /**
     * Downs a guardian pet instead of letting it die. Returns true if the damage should be cancelled.
     */
    @Unique
    private boolean friendsforlife$tryPreventDeath(DamageSource source, float f) {
        // Only apply to tameable pets
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof TrackableEntityDecorator trackable && trackable.friendsforlife_getMode() == PetData.FollowMode.GUARDIAN
                && !source.isCreativePlayer() && self.getHealth() - f <= 0) {
            if (trackable.friendsforlife_getDowned()) {
                return true; // already downed and on its way home: a second hit mustn't queue a second trip
            }
            // Only a tracked pet is downed: a released Guardian dies like any other mob
            MinecraftServer server = self.level().getServer();
            if (server == null || trackable.friendsforlife_getUuid() == null
                    || PetTracker.get(server).get(trackable.friendsforlife_getUuid()) == null) {
                return false;
            }
        }
        if (self instanceof TamableAnimal) {
            TameableEntityDecorator pet = (self instanceof TameableEntityDecorator ted) ? ted : null;

            if (pet != null && Objects.equals(pet.friendsforlife_getMode(), PetData.FollowMode.GUARDIAN) && !source.isCreativePlayer() && self.getHealth() - f <= 0) {
                setDowned();
                return true;
            }
        } else if (self instanceof AbstractHorse) {
            TrackableEntityDecorator pet = (self instanceof TrackableEntityDecorator ted) ? ted : null;

            if (pet != null && Objects.equals(pet.friendsforlife_getMode(), PetData.FollowMode.GUARDIAN) && !source.isCreativePlayer() && self.getHealth() - f <= 0) {
                setDowned();
                return true;
            }
        }
        return false;
    }
}
