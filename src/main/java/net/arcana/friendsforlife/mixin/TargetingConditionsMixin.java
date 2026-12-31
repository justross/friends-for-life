package net.arcana.friendsforlife.mixin;

//? if >=26.1 {
/*import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
*///?}
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Tracked Companion pets don't pick combat targets (Guardians do). Up to 1.21.10 this is MobEntityMixin's hook on Mob.canAttackType, which
 * only TargetingConditions.test asked (for combat targeting). 26.1 removed canAttackType, folding it into
 * Mob.canAttack, but TamableAnimal overrides canAttack without calling it, so the check is made here instead, where
 * canAttackType used to be asked. Empty before 26.1.
 */
@Mixin(TargetingConditions.class)
public abstract class TargetingConditionsMixin {
    //? if >=26.1 {
    /*@Shadow
    @Final
    private boolean isCombat;

    @Inject(method = "test", at = @At("HEAD"), cancellable = true)
    private void friendsforlife$trackedPetsDontTarget(ServerLevel level, @Nullable LivingEntity attacker,
                                                      LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (this.isCombat && attacker instanceof Mob) {
            // Companions don't fight; Guardians pick targets like any tamed pet
            PetData pd = PetTracker.get(level.getServer()).getByEntityId(attacker.getUUID());
            if (pd != null && pd.mode != PetData.FollowMode.GUARDIAN) {
                cir.setReturnValue(false);
            }
        }
    }
    *///?}
}
