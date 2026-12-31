//? if <1.21 {
package net.arcana.friendsforlife.compat;

import net.arcana.friendsforlife.util.CompatNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.InventoryCarrier;

import java.util.List;

/** Keeps the items a hamster (Spawn mod) carries from being duplicated when it's summoned. */
public final class HamsterCompat {
    private static final String HAMSTER = "spawn:hamster";

    private HamsterCompat() {
    }

    /**
     * Closes the screens of players looking in the pet's inventory. The hamster's stays open after the hamster is gone,
     * so items could be taken from the old copy as well as the summoned one.
     */
    public static void closeInventory(MinecraftServer server, Entity entity) {
        if (!(entity instanceof InventoryCarrier carrier)) return;
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (player.containerMenu.slots.stream().anyMatch(slot -> slot.container == carrier.getInventory())) {
                player.closeContainer();
            }
        }
    }

    /**
     * The data to load the pet from. A hamster saves its items twice, as "Inventory" (all of them, in order, without
     * their slots) and as "Items" (those in slots from 2 on, with their slots), and loads both: what's in "Items" ends
     * up in the first free slots too. So this leaves only the others in "Inventory".
     *
     * @return the tag itself if there's nothing to change, else a changed copy
     */
    public static CompoundTag withoutDuplicateItems(String typeId, CompoundTag tag) {
        if (!HAMSTER.equals(typeId)) return tag;
        ListTag all = CompatNbt.getCompoundList(tag, "Inventory");
        int withSlots = CompatNbt.getCompoundList(tag, "Items").size();
        if (withSlots == 0 || withSlots > all.size()) return tag;
        CompoundTag copy = tag.copy();
        ListTag others = new ListTag();
        for (Tag item : all.subList(0, all.size() - withSlots)) {
            others.add(item.copy());
        }
        copy.put("Inventory", others);
        return copy;
    }
}
//?}
