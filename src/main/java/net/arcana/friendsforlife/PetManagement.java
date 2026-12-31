package net.arcana.friendsforlife;

import net.arcana.friendsforlife.items.CollarItem;
import net.arcana.friendsforlife.petdatabase.OcarinaRegistry;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.pets.PetKind;
import net.arcana.friendsforlife.pets.PetKinds;
import net.arcana.friendsforlife.util.CompatComponent;
import net.arcana.friendsforlife.util.CompatNbt;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * The roster's Manage page: releasing a pet and giving it to another player.
 * <p>
 * Both only work on a pet that's loaded (summoned, not downed), so they change the mob itself and its saved snapshot
 * together. A pet in an unloaded chunk would leave a copy in the chunk that still belongs to its old owner.
 */
public final class PetManagement {
    private PetManagement() {
    }

    /** How long a transfer request waits for the other player to accept, in ticks */
    public static final int TRANSFER_TIMEOUT_TICKS = 60 * 20;

    private record Pending(UUID from, UUID to, long id) {
    }

    /** Transfer requests waiting for an answer, by pet. One per pet: a new request replaces the old one. */
    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static long nextRequestId;

    /** Ticks a player waits between transfer requests, so a modified client can't flood another player's chat */
    public static final int TRANSFER_COOLDOWN_TICKS = 40;
    /** When each player last asked, in server ticks */
    private static final Map<UUID, Integer> LAST_REQUEST = new HashMap<>();

    /** Drops a waiting transfer request for the pet, e.g. once it's untracked */
    public static void cancelTransfer(UUID petUuid) {
        PENDING.remove(petUuid);
    }

    /** Who a waiting transfer request for the pet is to, if there is one */
    @Nullable
    public static UUID pendingTransferTo(UUID petUuid) {
        Pending pending = PENDING.get(petUuid);
        return pending != null ? pending.to() : null;
    }

    /** Finds an online player. The self tests point this at their fake players, which aren't in the player list. */
    public static BiFunction<MinecraftServer, UUID, ServerPlayer> onlinePlayer =
            (server, uuid) -> server.getPlayerList().getPlayer(uuid);

    // --- Release ---

    /** Untames the pet, takes it off the roster and gives its collar back. */
    public static void release(ServerPlayer player, UUID petUuid) {
        MinecraftServer server = player.level().getServer();
        PetData pd = ownedPet(player, petUuid);
        if (pd == null) return;
        Entity entity = loadedEntity(server, player, pd);
        if (entity == null) return;

        ItemStack collar = CollarItem.getCollar(player, entity, pd);
        PENDING.remove(pd.uuid);
        CollarItem.removePet(entity, pd); // untracks it, unbinds its ocarinas, ends its invulnerability
        setOwner(entity, null);
        if (collar != null && !collar.isEmpty() && !player.getInventory().add(collar)) {
            player.drop(collar, false);
        }
        CompatComponent.showOverlay(player, Component.translatable("message.friendsforlife.released", entity.getName()));
    }

    // --- Admin: /friendsforlife untrack|release|remove (operators), for any player's pet, loaded or not ---

    /** What the pet is called: its name, else its type (or the raw type id of a mob from a removed mod) */
    public static String petName(PetData pd) {
        String custom = pd.getEntityData() != null ? CompatNbt.getCustomName(pd.getEntityData()) : null;
        if (custom != null) return custom;
        EntityType<?> type = CompatNbt.entityTypeOrNull(pd.getEntityTypeId());
        return type != null ? type.getDescription().getString() : pd.getEntityTypeId();
    }

    /** Takes the pet off its owner's roster and unbinds its ocarinas. Its mob stays as it is, tamed, without the collar's invulnerability. */
    public static void adminUntrack(MinecraftServer server, PetData pd) {
        PENDING.remove(pd.uuid);
        PetTracker.get(server).removePet(server, pd.uuid);
    }

    /**
     * Untracks the pet and makes its mob wild, like the owner's Release. Only for a loaded mob (returns false
     * otherwise, changing nothing): a copy left in an unloaded chunk couldn't be found again once the pet is untracked.
     */
    public static boolean adminRelease(MinecraftServer server, PetData pd) {
        Entity entity = pd.isDowned ? null : pd.getEntity(server).join().entity();
        if (entity == null || !entity.isAlive()) return false;
        adminUntrack(server, pd);
        setOwner(entity, null);
        entity.setInvulnerable(false);
        return true;
    }

    /** Untracks the pet and deletes its mob: now if it's loaded, else when its chunk next loads. For broken pets. */
    public static void adminRemove(MinecraftServer server, PetData pd) {
        Entity entity = pd.getEntity(server).join().entity();
        adminUntrack(server, pd);
        // Every copy, the current one included, is removed when it loads (see EventHandler#handleEntityLoad)
        PetTracker.get(server).retire(pd, pd.generation + 1);
        if (entity != null) {
            entity.discard();
        }
    }

    // --- Transfer ---

    /** Asks the recipient to take the pet. They accept or decline from the chat message. */
    public static void requestTransfer(ServerPlayer from, UUID petUuid, UUID recipientUuid) {
        MinecraftServer server = from.level().getServer();
        PetData pd = ownedPet(from, petUuid);
        if (pd == null) return;
        ServerPlayer to = onlinePlayer.apply(server, recipientUuid);
        if (to == null || to == from) {
            CompatComponent.showOverlay(from, Component.translatable("message.friendsforlife.transfer_not_online"));
            return;
        }
        Entity entity = loadedEntity(server, from, pd);
        if (entity == null) return;

        Pending waiting = PENDING.get(pd.uuid);
        Integer last = LAST_REQUEST.get(from.getUUID());
        if ((waiting != null && waiting.from().equals(from.getUUID()) && waiting.to().equals(to.getUUID()))
                || (last != null && server.getTickCount() - last < TRANSFER_COOLDOWN_TICKS)) {
            return; // already asked, or asking too often
        }
        LAST_REQUEST.put(from.getUUID(), server.getTickCount());

        long id = ++nextRequestId;
        PENDING.put(pd.uuid, new Pending(from.getUUID(), to.getUUID(), id));
        TaskScheduler.schedule(() -> {
            Pending pending = PENDING.get(pd.uuid);
            if (pending != null && pending.id() == id) {
                PENDING.remove(pd.uuid);
                ServerPlayer sender = onlinePlayer.apply(server, pending.from());
                if (sender != null) {
                    sender.sendSystemMessage(Component.translatable("message.friendsforlife.transfer_expired_sender",
                            to.getDisplayName(), entity.getName()));
                }
            }
        }, TRANSFER_TIMEOUT_TICKS);

        String command = "/friendsforlife transfer %s " + pd.uuid;
        MutableComponent accept = Component.translatable("message.friendsforlife.transfer_accept")
                .withStyle(style -> style.withColor(ChatFormatting.GREEN)
                        .withClickEvent(runCommand(command.formatted("accept"))));
        MutableComponent decline = Component.translatable("message.friendsforlife.transfer_decline")
                .withStyle(style -> style.withColor(ChatFormatting.RED)
                        .withClickEvent(runCommand(command.formatted("decline"))));
        to.sendSystemMessage(Component.translatable("message.friendsforlife.transfer_request",
                from.getDisplayName(), entity.getName(), entity.getType().getDescription())
                .append(" ").append(accept).append(" ").append(decline));
        CompatComponent.showOverlay(from, Component.translatable("message.friendsforlife.transfer_sent",
                to.getDisplayName(), entity.getName()));
    }

    /** The recipient's answer, from the Accept or Decline link in chat */
    public static void answerTransfer(ServerPlayer to, UUID petUuid, boolean accepted) {
        MinecraftServer server = to.level().getServer();
        Pending pending = PENDING.get(petUuid);
        if (pending == null || !pending.to().equals(to.getUUID())) {
            to.sendSystemMessage(Component.translatable("message.friendsforlife.transfer_expired"));
            return;
        }
        PENDING.remove(petUuid);

        PetTracker tracker = PetTracker.get(server);
        PetData pd = tracker.get(petUuid);
        ServerPlayer from = onlinePlayer.apply(server, pending.from());
        // Logging out cancels a request, and so does the pet changing hands or leaving the roster meanwhile
        if (from == null || pd == null || !pd.ownerUuid.equals(pending.from())) {
            to.sendSystemMessage(Component.translatable("message.friendsforlife.transfer_expired"));
            return;
        }

        Entity entity = loadedEntity(server, null, pd);
        if (!accepted) {
            Component petName = entity != null ? entity.getName() : Component.literal("?");
            from.sendSystemMessage(Component.translatable("message.friendsforlife.transfer_declined",
                    to.getDisplayName(), petName));
            return;
        }
        if (entity == null) {
            Component message = Component.translatable("message.friendsforlife.transfer_pet_gone");
            to.sendSystemMessage(message);
            from.sendSystemMessage(message);
            return;
        }

        setOwner(entity, to);
        pd.ownerUuid = to.getUUID();
        pd.OwnerName = to.getScoreboardName();
        // The old owner's ocarinas and the home they picked don't come with the pet
        OcarinaRegistry.get(server).unregisterAllForPet(pd.uuid, server);
        pd.homePosition = null;
        pd.homeDimension = null;
        pd.updateEntityData(server, entity); // the roster reads the owner from the saved snapshot
        tracker.setDirty();

        Net.CHANNEL.serverHandle(from).send(PetTracker.toEntries(server, from.getUUID()));
        Net.CHANNEL.serverHandle(to).send(PetTracker.toEntries(server, to.getUUID()));
        to.sendSystemMessage(Component.translatable("message.friendsforlife.transfer_done_to", entity.getName()));
        from.sendSystemMessage(Component.translatable("message.friendsforlife.transfer_done_from",
                entity.getName(), to.getDisplayName()));
    }

    // --- Helpers ---

    @Nullable
    private static PetData ownedPet(ServerPlayer player, UUID petUuid) {
        PetData pd = PetTracker.get(player.level().getServer()).get(petUuid);
        if (pd == null || !Objects.equals(pd.ownerUuid, player.getUUID())) return null;
        return pd;
    }

    /** The pet's loaded mob, or null (telling the player to summon it first, if given) */
    @Nullable
    private static Entity loadedEntity(MinecraftServer server, @Nullable ServerPlayer player, PetData pd) {
        Entity entity = pd.isDowned ? null : pd.getEntity(server).join().entity();
        if (entity == null || !entity.isAlive()) {
            if (player != null) {
                CompatComponent.showOverlay(player, Component.translatable("message.friendsforlife.summon_first"));
            }
            return null;
        }
        return entity;
    }

    /** Gives the mob to the player, or makes it wild if null */
    private static void setOwner(Entity entity, @Nullable ServerPlayer owner) {
        PetKind kind = PetKinds.of(entity);
        if (kind != null) kind.setOwner(entity, owner);
    }

    private static ClickEvent runCommand(String command) {
        //? if >=1.21.5 {
        /*return new ClickEvent.RunCommand(command);
        *///?} else
        return new ClickEvent(ClickEvent.Action.RUN_COMMAND, command);
    }
}
