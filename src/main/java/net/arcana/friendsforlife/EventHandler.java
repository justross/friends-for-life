package net.arcana.friendsforlife;

import net.arcana.friendsforlife.accessors.TameableEntityDecorator;
import net.arcana.friendsforlife.accessors.TrackableEntityDecorator;
import net.arcana.friendsforlife.items.CollarItem;
import net.arcana.friendsforlife.items.OcarinaItem;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.pets.PetKind;
import net.arcana.friendsforlife.pets.PetKinds;
import net.arcana.friendsforlife.util.CompatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class EventHandler {


    // cause dogs are annoying and return from a interaction early, we have to
    // overwrite nbt methods
    public static InteractionResult handleEntityUse(Player player, Level world, InteractionHand hand, Entity entity) {
        if (world.isClientSide()) return InteractionResult.PASS;

        PetKind kind = PetKinds.of(entity);
        if (kind == null) return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        if (!kind.isOwnedBy(player, entity)) {
            return stack.getItem() instanceof CollarItem && !Tags.isUncollarable(entity) && kind.explainRefusal(player, entity)
                    ? InteractionResult.FAIL : InteractionResult.PASS;
        }

        PetTracker tracker = PetTracker.get(player.level().getServer());
        PetData pd = tracker.get(((TrackableEntityDecorator) entity).friendsforlife_getUuid());
        // Play heart particle when set to sit. if the player is removing the collar, don't 😭
        if (pd != null && !(stack.isEmpty() && player.isShiftKeyDown())) {
            ((ServerLevel) entity.level()).sendParticles(
                    ParticleTypes.HEART,
                    entity.getX(),
                    entity.getY(1),
                    entity.getZ(),
                    1,
                    0.3, 0.3, 0.3,
                    0.02);
        }
        if (stack.getItem() instanceof CollarItem collarItem && pd == null) {
            return collarItem.applyCollar(stack, (ServerPlayer) player, entity);
        } else if (stack.isEmpty() && player.isShiftKeyDown()) {
            return takeOffCollar(player, entity, pd) ? InteractionResult.CONSUME : InteractionResult.PASS;
        }

        if (stack.getItem() instanceof OcarinaItem ocarina && pd != null) {
            return ocarina.useOcarinaFromPet(world, player, stack, pd, entity);
        }
        return InteractionResult.PASS;
    }

    /** Untracks the pet and gives its collar to the player, or drops it if their inventory is full. False if it has none. */
    private static boolean takeOffCollar(Player player, Entity entity, @Nullable PetData pd) {
        ItemStack collar = CollarItem.getCollar(player, entity, pd);
        if (collar == null) return false;
        CollarItem.removePet(entity, pd);
        if (!collar.isEmpty() && !player.getInventory().add(collar)) player.drop(collar, false);
        return true;
    }

    /** True if a collar of the player's can go on the entity: it's of a kind that can be a pet, and theirs */
    public static boolean isCollarablePetOf(Player player, Entity entity) {
        PetKind kind = PetKinds.of(entity);
        return kind != null && !Tags.isUncollarable(entity) && kind.isOwnedBy(player, entity);
    }

    /** How far away the Collar Pet key reaches. The server allows a little more, for lag and big mobs like horses. */
    public static final double COLLAR_KEY_RANGE = 5.0;

    /**
     * The Collar Pet key: puts a collar on the pet the client picked (the first of the player's own pets along their
     * line of sight, skipping any other mob), or takes it off if it has one. The collar comes from either hand, else
     * from the inventory.
     */
    public static void collarPetByKey(ServerPlayer player, int entityId) {
        Entity entity = player.level().getEntity(entityId);
        if (entity == null || !entity.isAlive() ) return;
        double maxDistance = COLLAR_KEY_RANGE + 3.0;
        if (player.distanceToSqr(entity) > maxDistance * maxDistance) return;
        if (!isCollarablePetOf(player, entity)) {
            // The client can't always tell whose a mob is, so say why nothing happened
            PetKind kind = PetKinds.of(entity);
            if (kind != null && !Tags.isUncollarable(entity)) kind.explainRefusal(player, entity);
            return;
        }

        PetTracker tracker = PetTracker.get(player.level().getServer());
        PetData pd = tracker.get(((TrackableEntityDecorator) entity).friendsforlife_getUuid());
        if (pd != null) {
            if (takeOffCollar(player, entity, pd)) {
                CompatComponent.showOverlay(player,
                        Component.translatable("message.friendsforlife.collar_removed", entity.getName()));
            }
            return;
        }

        ItemStack collar = findCollar(player);
        if (collar == null) {
            CompatComponent.showOverlay(player, Component.translatable("message.friendsforlife.no_collar"));
            return;
        }
        ((CollarItem) collar.getItem()).applyCollar(collar, player, entity);
    }

    @Nullable
    private static ItemStack findCollar(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof CollarItem) return stack;
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.getItem() instanceof CollarItem) return stack;
        }
        return null;
    }

    /** Snapshots the pet into its record as it unloads (also when it's discarded) */
    public static void handleEntityUnload(Entity entity, Level world) {
        if (entity instanceof TrackableEntityDecorator trackable && trackable.friendsforlife_getUuid() != null && !world.isClientSide()) {
            PetTracker tracker = PetTracker.get(world.getServer());
            PetData pd = tracker.get(trackable.friendsforlife_getUuid());
            // Only the pet itself: not an old copy or a duplicate on its way out
            if (pd != null && trackable.friendsforlife_getGeneration() >= pd.generation
                    && entity.getUUID().equals(pd.entityUuid)) {
                pd.updateEntityData(world.getServer(), entity);
            }
        }
    }

    /**
     * @param canCancel whether the caller can stop the entity from being added (NeoForge's EntityJoinLevelEvent). If not
     *                  (Fabric, which reports entities once they are already tracked), unwanted entities are discarded
     *                  next tick instead.
     * @return true if the caller should cancel adding the entity
     */
    public static boolean handleEntityLoad(Entity entity, ServerLevel world, boolean canCancel) {
        MinecraftServer server = world.getServer();
        PetTracker tracker = PetTracker.get(server);

        // Remove entities that have been recreated elsewhere, or left over from an untracked pet
        if (tracker.getRecreatedEntityMap().remove(entity.getUUID())) {
            tracker.setDirty();
            return removeLoadedEntity(server, entity, canCancel);
        }

        if (entity instanceof TrackableEntityDecorator trackable) {
            UUID uuid = trackable.friendsforlife_getUuid();
            PetData pd = uuid != null ? tracker.get(uuid) : null;
            if (pd != null) {
                int generation = trackable.friendsforlife_getGeneration();
                if (generation < pd.generation) {
                    // Saved before the pet was last summoned: a leftover copy, whatever its entity UUID
                    Init.LOGGER.info("Removing an old copy of pet {} owned by {} (summon {} of {})", pd.uuid,
                            pd.OwnerName, generation, pd.generation);
                    return removeLoadedEntity(server, entity, canCancel);
                }
                if (generation > pd.generation) {
                    // The pet data is older than the entity (e.g. the pet data wasn't saved before a crash)
                    pd.generation = generation;
                    tracker.setDirty();
                }
                if (!entity.getUUID().equals(pd.entityUuid)) {
                    Entity known = pd.entityUuid != null ? findLoadedEntity(server, pd.entityUuid) : null;
                    if (known == null) {
                        // The pet under a new entity UUID (another mod rebuilt or copied it), or the entity UUID
                        // wasn't known yet (saves from before 1.4.0)
                        pd.entityUuid = entity.getUUID();
                        tracker.setDirty();
                    } else {
                        // Another loaded copy is the pet as far as we know. Mods that rebuild entities (e.g. Via
                        // Romana) add the new copy before discarding the old one, so decide once that has happened.
                        TaskScheduler.schedule(() -> resolveSameSummonCopies(server, pd, known, entity), 2);
                    }
                }
                pd.trySetMode(pd.mode, entity);
                trackable.friendsforlife_setDowned(pd.isDowned);
            } else if (uuid != null) {
                if (trackable.friendsforlife_getGeneration() < tracker.retiredGeneration(uuid)) {
                    // A copy of a pet that has been untracked since (released, uncollared or removed by an operator)
                    Init.LOGGER.info("Removing an old copy of untracked pet {}", uuid);
                    return removeLoadedEntity(server, entity, canCancel);
                }
                // A pet untracked while it wasn't loaded keeps what the collar gave it until it loads
                endCollarStates(entity);
            }
        } else {
            // A tracked pet's entity that isn't a pet anymore e.g. a pig that 1.3.x recreated a pet as
            PetData pd = tracker.getByEntityId(entity.getUUID());
            if (pd != null) {
                Init.LOGGER.warn("Untracking pet {} owned by {} and removing its leftover {}", pd.uuid, pd.OwnerName,
                        BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
                tracker.untrack(server, pd);
                return removeLoadedEntity(server, entity, canCancel);
            }
        }
        return false;
    }

    /**
     * Two copies of a pet from the same summon are loaded: {@code known} (the pet's recorded entity) and
     * {@code newcomer}. If the known copy has gone by now, the newcomer replaced it and becomes the pet; otherwise the
     * newcomer is a duplicate.
     */
    private static void resolveSameSummonCopies(MinecraftServer server, PetData pd, Entity known, Entity newcomer) {
        PetTracker tracker = PetTracker.get(server);
        if (tracker.get(pd.uuid) != pd || newcomer.isRemoved()) {
            return; // untracked or resummoned meanwhile, or the newcomer is gone anyway
        }
        if (known.isRemoved()) {
            pd.entityUuid = newcomer.getUUID();
            tracker.setDirty();
        } else if (!newcomer.getUUID().equals(pd.entityUuid)) {
            Init.LOGGER.warn("Removing a duplicate of pet {} owned by {} ({} at {})", pd.uuid, pd.OwnerName,
                    newcomer.getUUID(), newcomer.blockPosition().toShortString());
            newcomer.discard();
        }
    }

    /**
     * Called for every entity about to be added to a server level, before its UUID is registered. Summoning keeps the
     * pet's entity UUID, so a copy from before a summon (left in a chunk that wasn't loaded) has the same UUID as the
     * pet. It's given another one here: otherwise the game would drop whichever of the two loads second, which could
     * be the pet. {@link #handleEntityLoad} then removes the copy for its lower summon count.
     */
    public static void separateOldCopy(Entity entity, MinecraftServer server) {
        if (!(entity instanceof TrackableEntityDecorator trackable) || trackable.friendsforlife_getUuid() == null) {
            return;
        }
        PetTracker tracker = PetTracker.get(server);
        PetData pd = tracker.get(trackable.friendsforlife_getUuid());
        boolean old = pd != null
                ? trackable.friendsforlife_getGeneration() < pd.generation && entity.getUUID().equals(pd.entityUuid)
                : trackable.friendsforlife_getGeneration() < tracker.retiredGeneration(trackable.friendsforlife_getUuid());
        if (old) {
            entity.setUUID(UUID.randomUUID());
        }
    }

    /** Ends what being collared did to a mob whose pet isn't tracked anymore: wandering around a home, Guardian mode */
    public static void endCollarStates(Entity entity) {
        if (entity instanceof TameableEntityDecorator wanderable && wanderable.friendsforlife_isForceWander()) {
            TameableWanderHelper.stopWandering(entity);
        }
        if (entity instanceof TrackableEntityDecorator trackable) {
            trackable.friendsforlife_setDowned(false);
            trackable.friendsforlife_setMode(PetData.FollowMode.COMPANION);
        }
    }

    @Nullable
    private static Entity findLoadedEntity(MinecraftServer server, UUID entityUuid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(entityUuid);
            if (entity != null && !entity.isRemoved()) {
                return entity;
            }
        }
        return null;
    }

    private static boolean removeLoadedEntity(MinecraftServer server, Entity entity, boolean canCancel) {
        if (canCancel) {
            // Not added at all. Discarding it instead would leave a ghost on clients: the entity isn't tracked yet
            // at this point, so when tracking starts the client is sent an already-removed entity and never told
            // it's gone.
            return true;
        }
        server.execute(entity::discard); // next tick, after it has been sent to clients, so they get the removal
        return false;
    }
}
