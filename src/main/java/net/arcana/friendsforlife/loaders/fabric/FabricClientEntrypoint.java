//? if fabric {
package net.arcana.friendsforlife.loaders.fabric;


import com.mojang.blaze3d.platform.InputConstants;
import net.arcana.friendsforlife.Init;
import net.arcana.friendsforlife.client.*;
import net.arcana.friendsforlife.packets.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//? if >=26.1 {
/*import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
*///?} else
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
//? if >=26.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
*///?} else if >=1.21.10 {
/*import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
 //?}
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public class FabricClientEntrypoint implements ClientModInitializer {
    private static KeyMapping openBookKey;
    private static KeyMapping collarPetKey;

    @Override
    public void onInitializeClient() {
        ClientNet.initialize();

        //? if >=26.1 {
        /*openBookKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.friendsforlife.open_book",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_P,
                Keybinds.CATEGORY
        ));
        collarPetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.friendsforlife.collar_pet",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                Keybinds.CATEGORY
        ));
        *///?} else if >=1.21.10 {
        /*openBookKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.friendsforlife.open_book",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_P,
                Keybinds.CATEGORY
        ));
        collarPetKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.friendsforlife.collar_pet",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                Keybinds.CATEGORY
        ));
        *///?} else {
                    openBookKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.friendsforlife.open_book",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_P,
                "category.friendsforlife.keys"));
        collarPetKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.friendsforlife.collar_pet",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "category.friendsforlife.keys"));
        //?}


        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openBookKey.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                mc.setScreen(new RosterScreen());
            }
            CollarPetKey.tick(collarPetKey);
        });

        // Register a listener for when the player joins a world/server
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            ClientEventHandler.handleClientJoin();
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientEventHandler.handleClientDisconnect();
        });

        // Home renderer block
        //? if >=26.1 {
        /*// The counterpart of 1.21.10's AFTER_ENTITIES: after entities' (and block entities') solid geometry is drawn
        LevelRenderEvents.AFTER_SOLID_FEATURES.register((context) -> {
            if (context.gameRenderer() != null) {
                HomeBlockRenderer.render(
                        context.poseStack(),
                        context.gameRenderer().getMainCamera()
                );
            }
        });
        *///?} else {
        WorldRenderEvents.AFTER_ENTITIES.register((context) -> {
            //? if >=1.21.10 {
            /*if (context.gameRenderer() != null) {
                HomeBlockRenderer.render(
                        context.matrices(),
                        context.gameRenderer().getMainCamera()
                );
            }
            *///?} else {
            HomeBlockRenderer.render(context.matrixStack(), context.camera());
             //?}
        });
        //?}

    }

}
//?}
