package net.arcana.friendsforlife.util;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
//? if >=1.21 {
/*import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ComponentSerialization;
*///?}
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class CompatComponent {
    /** Shows a message above the player's hotbar (displayClientMessage(message, true) until 26.1) */
    public static void showOverlay(Player player, Component message) {
        //? if >=26.1 {
        /*player.sendOverlayMessage(message);
        *///?} else
        player.displayClientMessage(message, true);
    }

    //? if >=1.21 {
    /*private static HolderLookup.Provider builtIn;

    /^* Registries known without a server (a client on a dedicated server): enough for plain and translatable text ^/
    private static HolderLookup.Provider builtInRegistries() {
        if (builtIn == null) builtIn = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        return builtIn;
    }
    *///?}

    /**
     * Version-neutral Component deserialization from JSON string
     */
    @Nullable
    public static MutableComponent fromJson(String string, @Nullable HolderLookup.Provider provider) {
        //? if >=1.21.10 {
        /*return string == null ? null : ComponentSerialization.CODEC.decode(JsonOps.INSTANCE, new Gson().fromJson(string, JsonElement.class)).getOrThrow().getFirst().copy();
        *///?} else if >=1.21 {
        /*if (provider == null) {
            MinecraftServer server = ServerContext.getServer();
            provider = server != null ? server.registryAccess() : builtInRegistries();
        }
        return string == null ? null : Component.Serializer.fromJson(string, provider);
        *///?} else {
        return string == null ? null : Component.Serializer.fromJson(string);
         //?}
    }

    /**
     * Version-neutral serialization to JSON string
     */
    public static String toJson(Component component, @Nullable HolderLookup.Provider provider) {
        //? if >=1.21.10 {
        /*return ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, component).getOrThrow().toString();
        *///?} else if >=1.21 {
        /*if (provider == null) {
            MinecraftServer server = ServerContext.getServer();
            provider = server != null ? server.registryAccess() : builtInRegistries();
        }
        return Component.Serializer.toJson(component, provider);
        *///?} else {
        return Component.Serializer.toJson(component);
         //?}
    }

    /**
     * Convenience overloads without provider (for older versions)
     */
    @Nullable
    public static MutableComponent fromJson(String string) {
        return fromJson(string, null);
    }

    public static String toJson(Component component) {
        return toJson(component, null);
    }
}
