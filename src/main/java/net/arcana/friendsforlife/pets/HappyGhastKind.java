package net.arcana.friendsforlife.pets;

import net.arcana.friendsforlife.TaskScheduler;
import net.arcana.friendsforlife.accessors.HappyGhastDecorator;
import net.arcana.friendsforlife.accessors.PetState;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.util.CompatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Happy ghasts, which can't be tamed: the game doesn't say whose they are. So that nobody can take another player's
 * with a collar, the first player to put a harness on one claims it, and only they can collar it. Once it's collared,
 * the pet's record says who owns it.
 * <p>
 * Only the claimant taking the harness off ends the claim. Anyone can shear a harness off in vanilla, so another player
 * doing that and putting on their own changes nothing.
 */
public final class HappyGhastKind implements PetKind {
    @Override
    public boolean matches(Entity entity) {
        return entity instanceof HappyGhastDecorator;
    }

    @Override
    public boolean isOwnedBy(Player player, Entity entity) {
        PetState state = state(entity);
        MinecraftServer server = entity.level().getServer();
        PetData pd = server != null ? PetTracker.get(server).get(state.uuid) : null;
        return player.getUUID().equals(pd != null ? pd.ownerUuid : state.claimant);
    }

    @Override
    public boolean mayBeOwnedBy(Player player, Entity entity) {
        return true;
    }

    @Override
    public void setOwner(Entity entity, @Nullable ServerPlayer owner) {
        state(entity).claimant = owner != null ? owner.getUUID() : null;
    }

    @Override
    public boolean explainRefusal(Player player, Entity entity) {
        boolean unclaimed = state(entity).claimant == null;
        CompatComponent.showOverlay(player, Component.translatable(unclaimed
                ? "message.friendsforlife.ghast_unclaimed" : "message.friendsforlife.ghast_not_yours", entity.getName()));
        return true;
    }

    /**
     * Called for every click on an entity, before anything else handles it: Vanilla Backport puts harnesses on in the
     * same event on Fabric, and then no other listener is called. Whether the click put a harness on or took it off is
     * read from the ghast a tick later, so clicks that another mod blocks (e.g. land claims) don't count.
     */
    public static void watchClick(Player player, Entity entity, ItemStack stack) {
        MinecraftServer server = entity.level().getServer();
        if (server == null || stack.isEmpty() || !(entity instanceof HappyGhastDecorator)
                || !(entity instanceof LivingEntity ghast)) return;
        PetState state = state(entity);
        if (PetTracker.get(server).get(state.uuid) != null) return;
        Item used = stack.getItem();
        boolean wasHarnessed = !harness(ghast).isEmpty();
        TaskScheduler.schedule(() -> {
            if (ghast.isRemoved()) return;
            ItemStack harness = harness(ghast);
            if (!wasHarnessed && harness.is(used) && state.claimant == null) {
                state.claimant = player.getUUID();
            } else if (wasHarnessed && harness.isEmpty() && player.getUUID().equals(state.claimant)) {
                state.claimant = null;
            }
        }, 1);
    }

    private static PetState state(Entity ghast) {
        return ((HappyGhastDecorator) ghast).friendsforlife_state();
    }

    /** What it wears. The slot differs: body in vanilla, chest in Vanilla Backport */
    private static ItemStack harness(LivingEntity ghast) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) continue;
            ItemStack stack = ghast.getItemBySlot(slot);
            if (!stack.isEmpty()) return stack;
        }
        return ItemStack.EMPTY;
    }
}
