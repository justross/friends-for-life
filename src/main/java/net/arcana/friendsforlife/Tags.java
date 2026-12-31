package net.arcana.friendsforlife;

import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

public class Tags {
    public static final TagKey<EntityType<?>> PET_ALWAYS_PASSIVE = TagKey.create(Registries.ENTITY_TYPE, new CompatResourceLocation(Init.MOD_ID, "pet_always_passive").unwrap());

    /**
     * Mobs a collar can't go on, though they're tamed: summoned or temporary ones (e.g. Ars Nouveau's animated blocks
     * and summons, which vanish when the spell ends), and any a modpack or server adds with a data pack.
     */
    public static final TagKey<EntityType<?>> UNCOLLARABLE = TagKey.create(Registries.ENTITY_TYPE, new CompatResourceLocation(Init.MOD_ID, "uncollarable").unwrap());

    public static boolean isUncollarable(Entity entity) {
        //? if >=26.1 {
        /*return entity.getType().builtInRegistryHolder().is(UNCOLLARABLE);
        *///?} else
        return entity.getType().is(UNCOLLARABLE);
    }
}
