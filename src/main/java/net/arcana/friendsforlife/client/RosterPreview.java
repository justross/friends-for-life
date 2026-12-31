package net.arcana.friendsforlife.client;

import net.arcana.friendsforlife.accessors.HappyGhastDecorator;
import net.arcana.friendsforlife.mixin.AbstractHorseInvoker;
import net.arcana.friendsforlife.util.CompatNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import io.wispforest.owo.ui.component.EntityComponent;
//? if >=26.1 {
/*import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
*///?} else {
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
//?}
//? if <1.21 {
import net.minecraft.world.entity.animal.horse.Llama;
import net.arcana.friendsforlife.mixin.LlamaInvoker;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.WoolCarpetBlock;
//?}

/**
 * Fixes up the roster's preview entity, which is loaded from the pet's saved data on the client. Before 1.21.5 a
 * horse's saddle (and before 1.20.5 a llama's carpet) is only applied to how it looks on the server, so a preview
 * loaded on the client showed neither.
 */
public final class RosterPreview {
    private RosterPreview() {
    }

    /**
     * How far to lower horses in the preview, in blocks: their head sticks out above their hitbox, which owo centers.
     * Set by eye; 1.21.10's owo frames the entity differently and needs more.
     */
    //? if >=1.21.10 {
    /*private static final float HORSE_DROP = 0.42f;
    *///?} else {
    private static final float HORSE_DROP = 0.25f;
    //?}

    /**
     * Lowers horses, including skeleton and zombie horses, so their head isn't cut off. Not donkeys, mules or llamas
     * (chested horses) or camels, which fit as they are. Happy ghasts are shrunk and raised instead: their tentacles
     * hang below their hitbox by about half its height.
     */
    public static void fitInBox(EntityComponent<?> box) {
        Entity entity = box.entity();
        if (entity instanceof HappyGhastDecorator) {
            // Fits what's from half a height below the hitbox to its top into the space of the hitbox
            float raise = entity.getBbHeight() / 3f;
            //? if >=1.21.10 {
            /*box.transform(matrix -> matrix.translate(0, raise, 0).scale(2 / 3f));
            *///?} else {
            box.transform(poseStack -> {
                poseStack.translate(0, raise, 0);
                poseStack.scale(2 / 3f, 2 / 3f, 2 / 3f);
            });
            //?}
            return;
        }
        if (!(entity instanceof AbstractHorse) || entity instanceof AbstractChestedHorse
                || entity instanceof net.minecraft.world.entity.animal.camel.Camel) return;
        // Applied after owo scales and centers the entity, in the entity's units (negative y is down on all versions)
        //? if >=1.21.10 {
        /*box.transform(matrix -> matrix.translate(0, -HORSE_DROP, 0));
        *///?} else {
        box.transform(poseStack -> poseStack.translate(0, -HORSE_DROP, 0));
        //?}
    }

    public static void showEquipment(Entity entity, CompoundTag data) {
        //? if <1.21.5 {
        if (entity instanceof AbstractHorse horse && data.contains("SaddleItem")) {
            ((AbstractHorseInvoker) horse).friendsforlife$setFlag(4, true);
        }
        //?}
        //? if <1.21 {
        if (entity instanceof Llama llama && data.contains("DecorItem")
                && ItemStack.of(CompatNbt.getCompound(data, "DecorItem")).getItem() instanceof BlockItem item
                && item.getBlock() instanceof WoolCarpetBlock carpet) {
            ((LlamaInvoker) llama).friendsforlife$setSwag(carpet.getColor());
        }
        //?}
    }
}
