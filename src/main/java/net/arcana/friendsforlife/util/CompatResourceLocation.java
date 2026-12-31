package net.arcana.friendsforlife.util;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;

public final class CompatResourceLocation {
    private final ResourceLocation value;

    public CompatResourceLocation(String namespaceAndPath) {
        //? if <1.21 {
        this.value = new ResourceLocation(namespaceAndPath);
         //?} else
        /*this.value = ResourceLocation.tryParse(namespaceAndPath);*/
    }
    public CompatResourceLocation(String namespace, String path) {
        //? if <1.21 {
        this.value = new ResourceLocation(namespace, path);
        //?} else
        /*this.value = ResourceLocation.fromNamespaceAndPath(namespace, path);*/
    }

    public ResourceLocation unwrap() {
        return this.value;
    }

    /** The id of a registry entry's key, e.g. a dimension's (ResourceKey.location() until 26.1, identifier() from it) */
    public static ResourceLocation ofKey(ResourceKey<?> key) {
        //? if >=26.1 {
        /*return key.identifier();
        *///?} else
        return key.location();
    }
}
