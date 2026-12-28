package net.arcana.friendsforlife.mixin;

import net.arcana.friendsforlife.accessors.MobEntityAccessor;
import net.arcana.friendsforlife.accessors.TrackableEntityDecorator;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

    @Inject(method = "canAttackType", at = @At("HEAD"), cancellable = true)
    private void stopCompanionPetsAttacking(EntityType<?> type, CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MinecraftServer server = self.level().getServer();
        if (server == null)
            return;

        PetData trackedPetData = PetTracker.get(server).getByEntityId(self.getUUID());
        if (trackedPetData == null)
            return;

        PetData.FollowMode mode = self instanceof TrackableEntityDecorator pet
                ? pet.friendsforlife_getMode()
                : null;
        if (mode == null)
            mode = trackedPetData.mode;
        if (mode == PetData.FollowMode.COMPANION)
            cir.setReturnValue(false);
    }

}