package net.arcana.friendsforlife.petdatabase;

import net.arcana.friendsforlife.Net;
import net.arcana.friendsforlife.packets.PetTrackerUpdatePacket;
import net.arcana.friendsforlife.util.CompatComponent;
import net.arcana.friendsforlife.util.CompatNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.*;
import java.util.stream.Collectors;

public class PetWatcher {
    private static int tickCounter = 0;
    List<PetTrackerUpdatePacket.Entry> changedPets = new ArrayList<>();

    public static void register() {

    }

    public static void onServerTick(MinecraftServer server) {
        if (++tickCounter % 100 != 0)
            return;

        PetTracker tracker = PetTracker.get(server);

        // By owner: players are only told about their own pets
        Map<UUID, List<PetTrackerUpdatePacket.Entry>> updatedPets = tracker.getTrackedMap().values().stream()
                .filter((petData) -> {
                    UUID petUuid = petData.uuid;

                    boolean petChanged = false;

                    Entity entity = petData.getEntity(server).join().entity();


                    if (entity == null)
                        return false; // If there is no entity then there is no chance this could be updated.

                    // --- Position check ---
                    BlockPos newPos = entity.blockPosition();
                    if (!newPos.equals(petData.position)) {
                        petData.position = newPos;
                        petChanged = true;
                    }

                    // --- Name check ---
                    // compare the CustomName stored in pet data NBT with the entity's current custom customName
                    CompoundTag nbtSnapshot = petData.getEntityData();
                    String oldName = Objects.requireNonNullElse(CompatNbt.getCustomName(nbtSnapshot), "");
                    String newName = entity.getCustomName() != null ? entity.getCustomName().getString() : "";

                    if (!newName.equals(oldName)) {
                        petData.updateEntityData(server, entity); // overwrite snapshot with current NBT
                        petChanged = true;
                    }

                    return petChanged;
                })
                .collect(Collectors.groupingBy(pd -> pd.ownerUuid, Collectors.mapping(pd -> {
                    Component customName = Objects.requireNonNull(pd.getEntity(server).join().entity()).getCustomName();
                    String name = customName != null ? CompatComponent.toJson(customName) : "";

                    return new PetTrackerUpdatePacket.Entry(pd.uuid, name, pd.position);
                }, Collectors.toList())));

        updatedPets.forEach((ownerUuid, pets) -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            if (owner != null) {
                Net.CHANNEL.serverHandle(owner).send(new PetTrackerUpdatePacket(pets));
            }
        });
        tracker.setDirty();
    }
}
