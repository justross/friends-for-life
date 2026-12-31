//? if <1.21.10 {
package net.arcana.friendsforlife.compat.mixin;

import net.arcana.friendsforlife.accessors.HappyGhastDecorator;
import net.arcana.friendsforlife.accessors.PetState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/** Vanilla Backport's happy ghast: from 1.2, and in earlier versions. The game's own is in mixin.happyghast. */
@Pseudo
@Mixin(targets = {
        "com.blackgear.vanillabackport.common.level.entities.mob.animal.happy_ghast.HappyGhast",
        "com.blackgear.vanillabackport.common.level.entities.happyghast.HappyGhast"
}, remap = false)
public abstract class VanillaBackportGhastMixin implements HappyGhastDecorator {
    @Unique
    private final PetState friendsforlife_state = new PetState();

    @Override
    public PetState friendsforlife_state() {
        return friendsforlife_state;
    }
}
//?}
