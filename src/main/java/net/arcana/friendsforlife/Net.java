package net.arcana.friendsforlife;

import io.wispforest.owo.network.OwoNetChannel;
import net.arcana.friendsforlife.pets.PetKinds;
import net.arcana.friendsforlife.homeblock.HomeBlock;
import net.arcana.friendsforlife.homeblock.HomeBlock.HomeEntry;
import net.arcana.friendsforlife.packets.*;
import net.arcana.friendsforlife.petdatabase.OcarinaRegistry;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Net {
    public static final OwoNetChannel CHANNEL = OwoNetChannel.create(
            new CompatResourceLocation("friendsforlife", "main").unwrap());

    private static final Map<UUID, Object> teleportLocks = new ConcurrentHashMap<>();

    public static void register() {

        Net.CHANNEL.registerServerbound(HomeRequestPacket.class, (packet, handler) -> {
            ServerPlayer player = handler.player();

            // Get the persistent HomeBlock instance for this world
            HomeBlock homes = HomeBlock.get(Objects.requireNonNull(player.level().getServer()));
            HomeEntry hbh = homes.getHome(player.level().getServer(), player.getUUID());

            if (hbh != null) {
                // Send it back to the client
                Net.CHANNEL.serverHandle(player).send(
                        new HomeUpdatePacket(hbh.pos(), CompatResourceLocation.ofKey(hbh.dim())));
            }
        });

        // Send client pet list (and who's online, so a roster that was just opened has both)
        Net.CHANNEL.registerServerbound(PetListRequestPacket.class, (message, access) -> {
            ServerPlayer player = access.player();
            Net.CHANNEL.serverHandle(player).send(PetTracker.toEntries(player.level().getServer(), player.getUUID()));
            Net.CHANNEL.serverHandle(player).send(onlinePlayers(player.level().getServer(), null, null));
        });

        // Send client ocarina registry
        Net.CHANNEL.registerServerbound(OcarinaListRequestPacket.class, ((message, access) -> {
            var player = access.player();
            var ocarinaRegistry = OcarinaRegistry.get(access.runtime());

            List<OcarinaListPacket.Entry> entries = ocarinaRegistry.getMap().entrySet()
                    .stream()
                    .map(e -> new OcarinaListPacket.Entry(e.getKey(), e.getValue()))
                    .toList();

            Net.CHANNEL.serverHandle(player).send(new OcarinaListPacket(entries));
        }));

        // Handle pet summon requests from clients
        Net.CHANNEL.registerServerbound(PetTeleportRequestPacket.class, (packet, handler) -> {
            try {
                UUID petUuid = packet.uuid();
                int x = packet.petTeleportRequestPos().getX();
                int y = packet.petTeleportRequestPos().getY();
                int z = packet.petTeleportRequestPos().getZ();
                ResourceLocation dim = packet.dim();
                Boolean shouldWander = packet.shouldWander();

                var server = handler.runtime();

                server.execute(() -> {
                    Object lock = teleportLocks.computeIfAbsent(petUuid, k -> new Object());
                    synchronized (lock) {

                        PetTracker tracker = PetTracker.get(server);
                        PetData petData = ownedPet(handler.player(), petUuid);
                        LivingEntity entity = null;
                        ResourceKey<Level> targetWorldKey = ResourceKey.create(Registries.DIMENSION, dim);

                        if (petData != null && petData.refuseSummon(server, targetWorldKey, new BlockPos(x, y, z))) {
                            teleportLocks.remove(petUuid);
                            return;
                        }

                        if (petData != null) {
                            entity = petData.recreateEntity(server, targetWorldKey, x, y, z);

                            if (entity == null) {
                                Init.LOGGER.error("Failed to recreate entity for pet UUID: " + petUuid);
                                return;
                            }

                            if (shouldWander) {
                                PetKinds.onSentHome(entity);
                            } else {
                                PetKinds.onSummoned(entity);
                            }

                        } else {
                            Init.LOGGER.warn("{} asked to summon pet {}, which isn't theirs or isn't tracked", handler.player().getName().getString(), petUuid);
                        }

                        teleportLocks.remove(petUuid);
                    }
                });
            } catch (Exception e) {
                Init.LOGGER.error("Bad summon packet from " + handler.player().getName().getString() + ": " + e);
            }
        });

        // Update PetData mode
        Net.CHANNEL.registerServerbound(SetPetModePacket.class, (packet, handler) -> {
            PetData pd = ownedPet(handler.player(), packet.uuid());
            if (pd != null) {
                var mode = PetData.FollowMode.fromId(packet.mode());
                mode = pd.trySetMode(mode, handler.player().level().getServer());
                Net.CHANNEL.serverHandle(handler.player().level().getServer()).send(new PetModeUpdatePacket(packet.uuid(), mode.id));
            }
        });

        // Set individual pet home block
        Net.CHANNEL.registerServerbound(HomeSetRequestPacket.class, (packet, handler) -> {
            PetData pd = ownedPet(handler.player(), packet.uuid());
            if (pd != null) {
                pd.homePosition = packet.homeSetRequestPos();
                pd.homeDimension = ResourceKey.create(Registries.DIMENSION, packet.dimId());
            }
        });

        // Set default home block
        Net.CHANNEL.registerServerbound(DefaultSetHomeRequestPacket.class, (packet, handler) -> {
            HomeBlock.get(Objects.requireNonNull(handler.player().level().getServer())).setHome(handler.player(), packet.defaultSetHomeRequestPos(),
                    ResourceKey.create(Registries.DIMENSION, packet.dimId()));
        });

        /* Update client with new home position if respawn point changes and home is not set */
        Net.CHANNEL.registerServerbound(RespawnUpdatePacket.class, (packet, handler) -> {
            if (!HomeBlock.get(Objects.requireNonNull(handler.player().level().getServer())).hasHome(handler.player().getUUID())) {

                Net.CHANNEL.serverHandle(handler.player()).send(new HomeUpdatePacket(packet.respawnUpdatePos(), packet.dimId()));
            }
        });

        // Roster Manage page
        Net.CHANNEL.registerServerbound(ReleasePetRequestPacket.class, (packet, handler) ->
                handler.runtime().execute(() -> PetManagement.release(handler.player(), packet.pet())));
        Net.CHANNEL.registerServerbound(TransferPetRequestPacket.class, (packet, handler) ->
                handler.runtime().execute(() -> PetManagement.requestTransfer(handler.player(), packet.pet(), packet.recipient())));

        // Collar Pet key: put a collar on the pet the player is looking at, or take it off
        Net.CHANNEL.registerServerbound(CollarPetRequestPacket.class, (packet, handler) ->
                handler.runtime().execute(() -> EventHandler.collarPetByKey(handler.player(), packet.entityId())));

        Net.CHANNEL.registerClientboundDeferred(PetListPacket.class);
        Net.CHANNEL.registerClientboundDeferred(PetDataUpdatePacket.class);
        Net.CHANNEL.registerClientboundDeferred(PetTrackerUpdatePacket.class);
        Net.CHANNEL.registerClientboundDeferred(PetModeUpdatePacket.class);
        Net.CHANNEL.registerClientboundDeferred(PetDownedUpdatePacket.class);
        Net.CHANNEL.registerClientboundDeferred(HomeUpdatePacket.class);
        Net.CHANNEL.registerClientboundDeferred(OcarinaListPacket.class);
        Net.CHANNEL.registerClientboundDeferred(OcarinaUpdatePacket.class);
        Net.CHANNEL.registerClientboundDeferred(PetMissingMessagePacket.class);
        Net.CHANNEL.registerClientboundDeferred(OnlinePlayersPacket.class);
    }

    /**
     * Tells every player who's online, from the loaders' join and leave events. Depending on the loader, a joining
     * player may not be in the server's list yet and a leaving one still is, so they're passed in.
     */
    public static void sendOnlinePlayers(MinecraftServer server, @Nullable ServerPlayer joining, @Nullable ServerPlayer leaving) {
        OnlinePlayersPacket packet = onlinePlayers(server, joining, leaving);
        List<ServerPlayer> recipients = new ArrayList<>(server.getPlayerList().getPlayers());
        if (joining != null && !recipients.contains(joining)) recipients.add(joining);
        for (ServerPlayer player : recipients) {
            if (player != leaving) Net.CHANNEL.serverHandle(player).send(packet);
        }
    }

    private static OnlinePlayersPacket onlinePlayers(MinecraftServer server, @Nullable ServerPlayer joining, @Nullable ServerPlayer leaving) {
        List<ServerPlayer> online = new ArrayList<>(server.getPlayerList().getPlayers());
        if (joining != null && !online.contains(joining)) online.add(joining);
        online.remove(leaving);
        return new OnlinePlayersPacket(online.stream().map(ServerPlayer::getUUID).toList(),
                online.stream().map(ServerPlayer::getScoreboardName).toList());
    }

    /**
     * The pet, if the player owns it. Packets name pets by UUID, so a modified client could otherwise
     * summon or change another player's pet.
     */
    @Nullable
    public static PetData ownedPet(ServerPlayer player, UUID petUuid) {
        PetData pd = PetTracker.get(Objects.requireNonNull(player.level().getServer())).get(petUuid);
        return pd != null && pd.ownerUuid.equals(player.getUUID()) ? pd : null;
    }
}
