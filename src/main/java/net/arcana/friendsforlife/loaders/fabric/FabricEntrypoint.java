//? if fabric {
package net.arcana.friendsforlife.loaders.fabric;

import net.arcana.friendsforlife.pets.HappyGhastKind;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.fabricmc.fabric.api.event.Event;
import net.arcana.friendsforlife.SelfTestHook;

import net.arcana.friendsforlife.*;
import net.arcana.friendsforlife.FriendsForLifeConfig;
import net.arcana.friendsforlife.components.Components;
import net.arcana.friendsforlife.items.Items;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.petdatabase.PetWatcher;
import net.arcana.friendsforlife.util.CompatConfig;
import net.arcana.friendsforlife.util.ServerContext;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FabricEntrypoint implements ModInitializer {
    public static final String MOD_ID = "friendsforlife";
     public static final FriendsForLifeConfig CONFIG = FriendsForLifeConfig.createAndLoad();

    // This logger is used to write text to the console and the log file.
    // It is considered best practice to use your mod id as the logger's customName.
    // That way, it's clear which mod wrote info, warnings, and errors.
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        // This code runs as soon as Minecraft is in a mod-load-ready state.
        // However, some things (like resources) may still be uninitialized.
        // Proceed with mild caution.

        // Register sounds/items
        Items.registerAll((id, item) -> Registry.register(BuiltInRegistries.ITEM, id, item));
        CreativeItemRegistrationFabric.register();
        Sounds.registerAll((id, soundEvent) ->
                Registry.register(BuiltInRegistries.SOUND_EVENT, id, soundEvent)
        );

        PetWatcher.register();

        Net.register();
        TaskScheduler.register();
        //? if >=1.21 {
        /*Components.registerAll((id, dataComponentType) -> Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id, dataComponentType));
         *///?}

        final class FabricConfigBacking implements CompatConfig.Impl {

            @Override
            public int petRespawnTimer() {
                return CONFIG.petRespawnTimer();
            }
        }

        CompatConfig.setBacking(new FabricConfigBacking());

        // In a phase of its own before the default one, so another mod's listener can't handle the click first
        var beforeOthers = new CompatResourceLocation(MOD_ID, "before_others").unwrap();
        UseEntityCallback.EVENT.addPhaseOrdering(beforeOthers, Event.DEFAULT_PHASE);
        UseEntityCallback.EVENT.register(beforeOthers, (playerEntity, world, hand, entity, entityHitResult) -> {
            HappyGhastKind.watchClick(playerEntity, entity, playerEntity.getItemInHand(hand));
            return InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register(((playerEntity, world, hand, entity, entityHitResult) -> {
            if (entityHitResult != null) {
                return InteractionResult.PASS;
            }
            return EventHandler.handleEntityUse(playerEntity, world, hand, entity);
        }));

        // Helper to provide server context for classes
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ServerContext.setServer(server);
            SelfTestHook.onServerStarted(server);
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> EventHandler.handleEntityLoad(entity, level, false));

        // Snapshot entity to PetData NBT when unloaded
        ServerEntityEvents.ENTITY_UNLOAD.register(EventHandler::handleEntityUnload);

        // Server tick stuff
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            TaskScheduler.tick();
            PetWatcher.onServerTick(server);
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> Commands.register(dispatcher));

        // Who's online, for the roster's Manage page
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Net.sendOnlinePlayers(server, handler.getPlayer(), null));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Net.sendOnlinePlayers(server, null, handler.getPlayer()));
    }
}
//?}
