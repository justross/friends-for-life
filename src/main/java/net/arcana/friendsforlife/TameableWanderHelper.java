package net.arcana.friendsforlife;

import net.arcana.friendsforlife.accessors.MobEntityAccessor;
import net.arcana.friendsforlife.accessors.TameableEntityDecorator;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;

import java.util.ArrayList;

public class TameableWanderHelper {

    /**
     * The strolling goal added while a pet is temporarily wandering around home. A marker subclass so
     * {@link #stopWandering(Entity)} only removes the goal we added and leaves vanilla/modded stroll goals alone.
     */
    private static final class HomeStrollGoal extends RandomStrollGoal {
        private HomeStrollGoal(PathfinderMob mob, double speedModifier, int interval) {
            super(mob, speedModifier, interval);
        }
    }

    /**
     * Makes a tameable entity wander around temporarily as if untamed.
     * Does not permanently change tamed status.
     */
    public static void makeTameableWander(TamableAnimal entity) {
        if (entity == null || entity.level().isClientSide())
            return;

        stopWandering(entity);
        entity.setOrderedToSit(false);
        entity.getNavigation().stop();

        try {
            MobEntityAccessor accessor = (MobEntityAccessor) entity;
            // Enable wandering
            if (accessor instanceof TameableEntityDecorator wanderable) {
                wanderable.friendsforlife_setForceWander(true);
            }
            accessor.friendsforlife_getGoalSelector().addGoal(5, new HomeStrollGoal(entity, 1.0, 20));

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void stopWandering(Entity entity) {
        if (entity instanceof TameableEntityDecorator wanderable) {
            wanderable.friendsforlife_setForceWander(false);

            try {
                MobEntityAccessor accessor = (MobEntityAccessor) entity;

                var goalsToRemove = new ArrayList<Goal>();

                for (var prioritizedGoal : accessor.friendsforlife_getGoalSelector().getAvailableGoals()) {
                    Goal goal = prioritizedGoal.getGoal();
                    if (goal instanceof HomeStrollGoal) {
                        goalsToRemove.add(goal);

                        if (prioritizedGoal.isRunning()) {
                            prioritizedGoal.stop();
                        }
                    }
                }

                for (var goal : goalsToRemove) {
                    accessor.friendsforlife_getGoalSelector().removeGoal(goal);
                }

            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

}