package net.arcana.friendsforlife.util;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
//? if >=1.21.10 {
/*import net.minecraft.world.level.saveddata.SavedDataType;
*///?}
//? if >=26.1 {
/*import net.arcana.friendsforlife.Init;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
*///?} else
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

public abstract class SavedData extends net.minecraft.world.level.saveddata.SavedData {
    protected SavedData() {
        super();
    }

    // From 26.1 there's no save method to provide: SavedData is saved through its SavedDataType's codec (see nbtType)
    //? if >=26.1 {
    //?} else if >=1.21.10 {
    /*public final CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        write(tag);
        // Encode to DataResult<Tag> using NbtOps
        DataResult<CompoundTag> result = Codec.unit(this)
                .encodeStart(NbtOps.INSTANCE, this)
                .flatMap(tagged -> DataResult.success(tag));
        return result.result().orElse(tag); // fallback to tag if encoding fails
    }
    *///?} else if >=1.21 {
    /*@Override
    public @NotNull CompoundTag save(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider provider) {
        write(tag);
        return tag;
    }
    *///?} else {
    @Override
    public @NotNull CompoundTag save(CompoundTag tag) {
        write(tag);
        return tag;
    }
    //?}

    /**
     * Version-agnostic wrapper for save method
     */
    protected abstract void write(CompoundTag tag);

    //? if >=26.1 {

    /*/^*
     * A SavedDataType whose codec wraps write()/fromNbt, so data is stored in the same layout on every
     * version and worlds upgraded from older versions keep it. From 26.1 saved data is named by an id and
     * stored server-wide in data/<namespace>/<path>.dat, so it's data/friendsforlife/<key>.dat.
     ^/
    public static <T extends SavedData> SavedDataType<T> nbtType(String key, Supplier<T> constructor,
                                                                 Function<CompoundTag, T> fromNbt) {
        Codec<T> codec = CompoundTag.CODEC.xmap(fromNbt, data -> {
            CompoundTag tag = new CompoundTag();
            data.write(tag);
            return tag;
        });
        return new SavedDataType<>(ResourceLocation.fromNamespaceAndPath(Init.MOD_ID, key), constructor, codec, null);
    }

    public static <T extends SavedData> T get(
            MinecraftServer server,
            SavedDataType<T> type
    ) {
        Objects.requireNonNull(server, "server cannot be null");

        moveLegacyFile(server, type.id());
        SavedDataStorage manager = server.getDataStorage();

        return manager.computeIfAbsent(type);
    }

    /^* The data ids whose legacy file has been looked for, per server, so it's done once and not on every get ^/
    private static final Map<MinecraftServer, Set<ResourceLocation>> CHECKED = new WeakHashMap<>();

    /^*
     * Up to 1.21.10 this data was the overworld's, in data/<key>.dat. 26.1's world upgrade moves vanilla's files
     * from there into the new layout but leaves mods' files where they are, so move ours to where 26.1 looks for
     * it (data/friendsforlife/<key>.dat) before it's first loaded. Otherwise an upgraded world loses its pets,
     * homes and ocarina bindings. The file format is unchanged.
     ^/
    private static synchronized void moveLegacyFile(MinecraftServer server, ResourceLocation id) {
        if (!CHECKED.computeIfAbsent(server, s -> new HashSet<>()).add(id)) return;

        Path dataDir = server.getWorldPath(LevelResource.DATA);
        Path legacy = dataDir.resolve(id.getPath() + ".dat");
        Path current = dataDir.resolve(id.getNamespace()).resolve(id.getPath() + ".dat");
        if (!Files.isRegularFile(legacy) || Files.exists(current)) return;
        try {
            Files.createDirectories(current.getParent());
            Files.move(legacy, current);
            Init.LOGGER.info("Moved {} from before Minecraft 26.1 to {}", dataDir.relativize(legacy), dataDir.relativize(current));
        } catch (IOException e) {
            Init.LOGGER.error("Couldn't move {} to {}; this world's Friends For Life data from before 26.1 won't load",
                    legacy, current, e);
        }
    }
    *///?} else if >=1.21.10 {

    /*/^*
     * A SavedDataType whose codec wraps write()/fromNbt, so data is stored in the same layout on every
     * version and worlds upgraded from older versions keep it.
     ^/
    public static <T extends SavedData> SavedDataType<T> nbtType(String key, Supplier<T> constructor,
                                                                 Function<CompoundTag, T> fromNbt) {
        Codec<T> codec = CompoundTag.CODEC.xmap(fromNbt, data -> {
            CompoundTag tag = new CompoundTag();
            data.write(tag);
            return tag;
        });
        return new SavedDataType<>(key, constructor, codec, null);
    }

    public static <T extends SavedData> T get(
            MinecraftServer server,
            SavedDataType<T> type
    ) {
        Objects.requireNonNull(server, "server cannot be null");

        DimensionDataStorage manager = Objects.requireNonNull(server.getLevel(Level.OVERWORLD)).getDataStorage();

        return manager.computeIfAbsent(type);
    }
    *///?} else {
    
    public static <T extends SavedData> T get(
            MinecraftServer server,
            String key,
            Function<CompoundTag, T> fromNbt,
            Supplier<T> constructor    ) {
        Objects.requireNonNull(server, "server cannot be null");

        DimensionDataStorage manager = Objects.requireNonNull(server.getLevel(Level.OVERWORLD)).getDataStorage();

        //? if >1.21 {
        /*@SuppressWarnings("DataFlowIssue") net.minecraft.world.level.saveddata.SavedData.Factory<T> factory =
                new net.minecraft.world.level.saveddata.SavedData.Factory<>(
                        constructor,
                        (tag, provider) -> fromNbt.apply(tag),
                        null
                );

        return manager.computeIfAbsent(factory, key);
        *///?} else {
    return manager.computeIfAbsent(fromNbt::apply, constructor, key);
     //?}
    }
     //?}
}