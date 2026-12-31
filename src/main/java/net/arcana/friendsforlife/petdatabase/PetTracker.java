package net.arcana.friendsforlife.petdatabase;

import io.netty.buffer.Unpooled;
import net.arcana.friendsforlife.Init;
import net.arcana.friendsforlife.PetManagement;
import net.arcana.friendsforlife.Net;
import net.arcana.friendsforlife.packets.PetListPacket;
import net.arcana.friendsforlife.util.CompatComponent;
import net.arcana.friendsforlife.util.CompatItemStack;
import net.arcana.friendsforlife.util.CompatNbt;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.arcana.friendsforlife.util.SavedData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.*;

//? if >=1.21.10 {
/*import net.minecraft.world.level.saveddata.SavedDataType;
 *///?}

public class PetTracker extends SavedData {
    private final Map<UUID, PetData> tracked = new HashMap<>();
    private final Set<UUID> recreated = new HashSet<>(); // Entities that have been recreated and must be removed
    /**
     * Untracked pets' summon counts, by tracking UUID: a copy of the pet with a lower count (saved before its last
     * summon) is still removed when it loads. Without the pet's record nothing else would tell it from the pet.
     */
    private final Map<UUID, Integer> retired = new HashMap<>();
    private boolean brokenPetsPurged = false;

    @Nullable
    public PetData addPet(Entity entity, ServerPlayer player, ItemStack item, long tameTimestamp) {
        Init.LOGGER.info("adding new entity to be tracked: " + entity.getName());
        if (tracked.values().stream().noneMatch(pet -> Objects.equals(pet.entityUuid, entity.getUUID()))) {
            ItemStack one = item.copyWithCount(1); // mods can make collars stack, and only one is used
            CompoundTag collar = new CompoundTag();
            //? if >=1.21 {
            /*collar = CompatItemStack.save(one, collar, player.level());
             *///?} else {
            CompatItemStack.save(one, collar, player.level());
            //?}
            PetData pd = new PetData(entity, player, collar, tameTimestamp);
            tracked.put(pd.uuid, pd);
            // Collared again: its record's summon count takes over (copies keep their count when collared)
            if (retired.remove(pd.uuid) != null) setDirty();
            Net.CHANNEL.serverHandle(player).send(PetTracker.toEntries(player.level().getServer(), player.getUUID()));
            return pd;
        }
        return null;
    }

    public void removePet(MinecraftServer server, UUID uuid) {
        PetData petData = tracked.get(uuid);
        if (petData == null) {
            return;
        }
        var player = server.getPlayerList().getPlayer(petData.ownerUuid);
        petData.onRemoved(server);
        tracked.remove(uuid);
        retire(petData, petData.generation);
        PetManagement.cancelTransfer(uuid);
        setDirty();
        if (player == null) {
            Init.LOGGER.error("Could not find player to update pet list for removed pet: " + uuid);
            return;
        }
        Net.CHANNEL.serverHandle(player).send(PetTracker.toEntries(player.level().getServer(), player.getUUID()));
    }

    public Map<UUID, PetData> getTrackedMap() {
        return tracked;
    }

    /**
     * Map of entities marked for deletion.
     * UUID is entity uuid.
     */
    public Set<UUID> getRecreatedEntityMap() {
        return recreated;
    }

    private static final String KEY = "friends_for_life_tracked_pets";

    //? if >=1.21.10 {
    /*private static final SavedDataType<PetTracker> TYPE = SavedData.nbtType(KEY, PetTracker::new, PetTracker::fromNBT);
     *///?}

    public static PetTracker get(MinecraftServer server) {
        //? if >=1.21.10 {
        /*PetTracker tracker = SavedData.get(server, TYPE);
         *///?} else {
        PetTracker tracker = SavedData.get(server, KEY, PetTracker::fromNBT, PetTracker::new);
        //?}
        if (!tracker.brokenPetsPurged) {
            tracker.brokenPetsPurged = true;
            tracker.purgeBrokenPets(server);
        }
        return tracker;
    }

    /**
     * Untracks pets whose saved data can't recreate them (see {@link PetData#getBrokenReason()}).
     * Their leftover entity, if any, is marked to be removed when it next loads.
     */
    private void purgeBrokenPets(MinecraftServer server) {
        for (PetData pd : List.copyOf(tracked.values())) {
            String reason = pd.getBrokenReason();
            if (reason == null) {
                continue;
            }
            Init.LOGGER.warn("Untracking pet {} owned by {} because {}", pd.uuid, pd.OwnerName, reason);
            untrack(server, pd);
            if (pd.entityUuid != null) {
                recreated.add(pd.entityUuid);
            }
        }
    }

    /**
     * Removes a pet from tracking without touching its entity.
     */
    public void untrack(MinecraftServer server, PetData pd) {
        tracked.remove(pd.uuid);
        retire(pd, pd.generation);
        PetManagement.cancelTransfer(pd.uuid);
        OcarinaRegistry.get(server).unregisterAllForPet(pd.uuid, server);
        setDirty();
    }

    /**
     * Copies of an untracked pet with a summon count below {@code generation} are removed when they load. The pet's
     * current copy has the pet's count, so it stays; pass one more than that to remove it too.
     */
    public void retire(PetData pd, int generation) {
        retired.merge(pd.uuid, generation, Math::max);
        setDirty();
    }

    /** The lowest summon count a copy of this untracked pet may have, or -1 if all may stay */
    public int retiredGeneration(UUID petUuid) {
        return retired.getOrDefault(petUuid, -1);
    }

    public PetData get(UUID uuid) {
        return tracked.get(uuid);
    }

    @Nullable
    public PetData getByEntityId(UUID entityUuid) {
        return tracked.values().stream()
                .filter(pet -> pet.entityUuid != null && pet.entityUuid.equals(entityUuid))
                .findFirst()
                .orElse(null);
    }

    public static List<PetData> getAllForPlayer(Player player) {
        return PetTracker.get(player.level().getServer()).tracked.values().stream()
                .filter(pet -> pet.ownerUuid.equals(player.getUUID()))
                .toList();
    }

    public static FriendlyByteBuf serializePetData(PetData pet, MinecraftServer server) {
        FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
        serializePetData(out, pet, server);
        return out;
    }

    private static void serializePetData(FriendlyByteBuf out, PetData pet, MinecraftServer server) {
        out.writeUUID(pet.uuid);

        var data = pet.getEntity(server).join();
        if (data != null && data.entity() != null) {
            writeEntityData(out, data.entity(), null);
        } else if (data != null && data.shoulderNbt() != null) {
            writeEntityData(out, null, data.shoulderNbt());
        } else {
            writeEntityData(out, null, pet.getEntityData());
        }

        out.writeUtf(pet.position.toShortString());
        out.writeLong(pet.homePosition != null ? pet.homePosition.asLong() : 0L);
        out.writeUtf(pet.homeDimension != null ? CompatResourceLocation.ofKey(pet.homeDimension).toString() : "");
    }

    /**
     * The player's own pets, for their client. Never anyone else's: a modified client could show where they are.
     */
    public static PetListPacket toEntries(MinecraftServer server, UUID ownerUuid) {
        return new PetListPacket(PetTracker.get(server).tracked.values().stream()
                .filter(pet -> pet.ownerUuid.equals(ownerUuid))
                .sorted(Comparator.comparingLong(pet -> pet.tameTimestamp))
                .map(PetData::toEntry).toList());
    }

    @Override
    protected void write(CompoundTag nbt) {
        ListTag petList = new ListTag();
        for (PetData data : tracked.values()) {
            petList.add(data.toNbt());
        }
        nbt.put("pets", petList);

        ListTag recreatedList = new ListTag();
        for (UUID uuid : recreated) {
            if (uuid == null) {
                Init.LOGGER.warn("Null uuid found in PetTracker#write");
                continue;
            }
            CompoundTag tag = new CompoundTag();
            CompatNbt.putUUID(tag, "uuid", uuid);
            recreatedList.add(tag);
        }
        nbt.put("recreatedPets", recreatedList);

        ListTag retiredList = new ListTag();
        retired.forEach((uuid, generation) -> {
            CompoundTag tag = new CompoundTag();
            CompatNbt.putUUID(tag, "uuid", uuid);
            tag.putInt("Generation", generation);
            retiredList.add(tag);
        });
        nbt.put("retiredPets", retiredList);
    }

    public static PetTracker fromNBT(CompoundTag nbt) {
        PetTracker tracker = new PetTracker();

        // load pets
        ListTag petList = CompatNbt.getCompoundList(nbt, "pets");
        for (Tag e : petList) {
            PetData data = PetData.fromNbt((CompoundTag) e);
            if (data != null) {
                tracker.tracked.put(data.uuid, data);
            }
        }

        // load recreated UUIDs
        ListTag recreatedList = CompatNbt.getCompoundList(nbt, "recreatedPets");
        for (Tag e : recreatedList) {
            CompoundTag tag = (CompoundTag) e;
            UUID recreatedUuid = CompatNbt.getUUID(tag, "uuid");
            if (recreatedUuid != null) {
                tracker.recreated.add(recreatedUuid);
            }
        }

        for (Tag e : CompatNbt.getCompoundList(nbt, "retiredPets")) {
            CompoundTag tag = (CompoundTag) e;
            UUID petUuid = CompatNbt.getUUID(tag, "uuid");
            if (petUuid != null) {
                tracker.retired.put(petUuid, CompatNbt.getInt(tag, "Generation"));
            }
        }

        return tracker;
    }

    /**
     * Serializer helper method
     *
     * @param out
     * @param entity
     * @param nbt
     */
    private static void writeEntityData(FriendlyByteBuf out, Entity entity, @Nullable CompoundTag nbt) {
        if (entity != null) {
            out.writeUtf(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            out.writeNbt(CompatNbt.saveEntity(entity));

            String name = entity.hasCustomName()
                    ? Objects.requireNonNull(entity.getCustomName()).getString()
                    : entity.getType().getDescription().getString();
            out.writeUtf(name);
        } else if (nbt != null) {
            out.writeUtf(CompatNbt.getString(nbt, "id"));
            out.writeNbt(nbt);

            String customName = CompatNbt.getCustomName(nbt);
            String name = customName != null
                    ? customName
                    : CompatNbt.entityType(CompatNbt.getString(nbt, "id")).getDescription().getString();
            out.writeUtf(name);
        }
    }

}
