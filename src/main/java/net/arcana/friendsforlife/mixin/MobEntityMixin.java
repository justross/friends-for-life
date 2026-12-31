package net.arcana.friendsforlife.mixin;

import net.arcana.friendsforlife.accessors.MobEntityAccessor;
import net.arcana.friendsforlife.accessors.StatefulPetDecorator;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

//? if >=1.21.10 {
/*import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?} else {
import net.minecraft.nbt.CompoundTag;
//?}

@SuppressWarnings("DataFlowIssue")
@Mixin(Mob.class)
public abstract class MobEntityMixin implements MobEntityAccessor {
    @Final
    @Shadow
    protected GoalSelector goalSelector;

    @Override
    public GoalSelector friendsforlife_getGoalSelector() {
        return this.goalSelector;
    }

    // Mob.canAttackType is gone from 26.1; there TargetingConditionsMixin does this
    //? if <26.1 {
    @Inject(method = "canAttackType", at = @At("HEAD"), cancellable = true)
    private void stopTamedPetsAttacking(EntityType<?> type, CallbackInfoReturnable<Boolean> cir) {
        MinecraftServer server = ((Mob) (Object) this).level().getServer();
        if (server == null)
            return;

        // Companions don't fight; Guardians pick targets like any tamed pet
        PetData trackedPetData = PetTracker.get(server).getByEntityId(((Mob) (Object) this).getUUID());
        if (trackedPetData != null && trackedPetData.mode != PetData.FollowMode.GUARDIAN) {
            cir.setReturnValue(false);
        }
    }
    //?}

    // Saves a StatefulPetDecorator's state, under the keys the other pets use. Here because its class may be another mod's.
    @Unique
    private static final String FRIENDSFORLIFE$PET_UUID = "FriendsForLifeEntityUUID";
    @Unique
    private static final String FRIENDSFORLIFE$CLAIMANT = "FriendsForLifeClaimant";

    //? if >=1.21.10 {
    /*@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void friendsforlife$saveStatefulPet(ValueOutput output, CallbackInfo ci) {
        if (this instanceof StatefulPetDecorator pet) {
            output.store(FRIENDSFORLIFE$PET_UUID, UUIDUtil.CODEC, pet.friendsforlife_getUuid());
            output.putInt(PetData.GENERATION_KEY, pet.friendsforlife_getGeneration());
            output.storeNullable(FRIENDSFORLIFE$CLAIMANT, UUIDUtil.CODEC, pet.friendsforlife_state().claimant);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void friendsforlife$loadStatefulPet(ValueInput input, CallbackInfo ci) {
        if (this instanceof StatefulPetDecorator pet) {
            input.read(FRIENDSFORLIFE$PET_UUID, UUIDUtil.CODEC).ifPresent(pet::friendsforlife_setUuid);
            pet.friendsforlife_setGeneration(input.getIntOr(PetData.GENERATION_KEY, 0));
            pet.friendsforlife_state().claimant = input.read(FRIENDSFORLIFE$CLAIMANT, UUIDUtil.CODEC).orElse(null);
        }
    }
    *///?} else {
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void friendsforlife$saveStatefulPet(CompoundTag tag, CallbackInfo ci) {
        if (this instanceof StatefulPetDecorator pet) {
            tag.putUUID(FRIENDSFORLIFE$PET_UUID, pet.friendsforlife_getUuid());
            tag.putInt(PetData.GENERATION_KEY, pet.friendsforlife_getGeneration());
            if (pet.friendsforlife_state().claimant != null) tag.putUUID(FRIENDSFORLIFE$CLAIMANT, pet.friendsforlife_state().claimant);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void friendsforlife$loadStatefulPet(CompoundTag tag, CallbackInfo ci) {
        if (this instanceof StatefulPetDecorator pet) {
            if (tag.hasUUID(FRIENDSFORLIFE$PET_UUID)) pet.friendsforlife_setUuid(tag.getUUID(FRIENDSFORLIFE$PET_UUID));
            pet.friendsforlife_setGeneration(tag.getInt(PetData.GENERATION_KEY)); // 0 if missing
            pet.friendsforlife_state().claimant = tag.hasUUID(FRIENDSFORLIFE$CLAIMANT) ? tag.getUUID(FRIENDSFORLIFE$CLAIMANT) : null;
        }
    }
    //?}

}