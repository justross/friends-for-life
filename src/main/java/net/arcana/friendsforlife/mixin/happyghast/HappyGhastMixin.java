//? if >=1.21.10 {
/*package net.arcana.friendsforlife.mixin.happyghast;

import net.arcana.friendsforlife.accessors.HappyGhastDecorator;
import net.arcana.friendsforlife.accessors.PetState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

// Its own mixin config, for the versions that have happy ghasts. Vanilla Backport's is in compat.mixin.
//? if >=26.1 {
/^@Mixin(net.minecraft.world.entity.animal.happyghast.HappyGhast.class)
^///?} else
@Mixin(net.minecraft.world.entity.animal.HappyGhast.class)
public abstract class HappyGhastMixin implements HappyGhastDecorator {
    @Unique
    private final PetState friendsforlife_state = new PetState();

    @Override
    public PetState friendsforlife_state() {
        return friendsforlife_state;
    }
}
*///?}
