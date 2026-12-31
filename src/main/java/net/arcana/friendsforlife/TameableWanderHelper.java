package net.arcana.friendsforlife;

import net.arcana.friendsforlife.accessors.MobEntityAccessor;
import net.arcana.friendsforlife.accessors.TameableEntityDecorator;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;

import java.util.ArrayList;

/**
 * A pet sent home wanders around its home instead of following its owner (FollowOwnerGoalMixin, clamped to the home by
 * WanderAroundGoalMixin), until it's told to sit or is summoned. The flag is saved with the pet; the stroll goal isn't
 * (goals never are), so {@link #restoreWandering} adds it again when the pet loads.
 */
public class TameableWanderHelper {

    /** The stroll goal this class adds, told apart from the mob's own stroll goals (which are RandomStrollGoals too) */
    private static class HomeStrollGoal extends RandomStrollGoal {
        HomeStrollGoal(TamableAnimal entity) {
            super(entity, 1.0, 20);
        }

        // Inert once the pet stops wandering, e.g. told to sit: the goal isn't removed there, since that
        // can happen while the goals are being ticked
        @Override
        public boolean canUse() {
            return isWandering() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return isWandering() && super.canContinueToUse();
        }

        private boolean isWandering() {
            return mob instanceof TameableEntityDecorator wanderable && wanderable.friendsforlife_isForceWander();
        }
    }

    /**
     * Makes a tameable entity wander around temporarily as if untamed.
     * Does not permanently change tamed status.
     */
    public static void makeTameableWander(TamableAnimal entity) {
        if (entity == null || entity.level().isClientSide())
            return;

        entity.setOrderedToSit(false);
        entity.getNavigation().stop();
        if (entity instanceof TameableEntityDecorator wanderable) {
            wanderable.friendsforlife_setForceWander(true);
        }
        addStrollGoal(entity);
    }

    /** For a pet that loads while sent home: adds the stroll goal again */
    public static void restoreWandering(TamableAnimal entity) {
        if (entity.level() != null && !entity.level().isClientSide() // e.g. the roster's preview mobs
                && entity instanceof TameableEntityDecorator wanderable && wanderable.friendsforlife_isForceWander()) {
            addStrollGoal(entity);
        }
    }

    private static void addStrollGoal(TamableAnimal entity) {
        var goals = ((MobEntityAccessor) entity).friendsforlife_getGoalSelector();
        if (goals.getAvailableGoals().stream().noneMatch(goal -> goal.getGoal() instanceof HomeStrollGoal)) {
            goals.addGoal(5, new HomeStrollGoal(entity));
        }
    }

    public static void stopWandering(Entity entity) {
        if (entity instanceof TameableEntityDecorator wanderable) {
            wanderable.friendsforlife_setForceWander(false);

            var goals = ((MobEntityAccessor) entity).friendsforlife_getGoalSelector();
            var goalsToRemove = new ArrayList<Goal>();
            for (var prioritizedGoal : goals.getAvailableGoals()) {
                // Only ours: the mob's own stroll goal (e.g. a wolf's) stays
                if (prioritizedGoal.getGoal() instanceof HomeStrollGoal) {
                    goalsToRemove.add(prioritizedGoal.getGoal());
                    if (prioritizedGoal.isRunning()) {
                        prioritizedGoal.stop();
                    }
                }
            }
            goalsToRemove.forEach(goals::removeGoal);
        }
    }
}
