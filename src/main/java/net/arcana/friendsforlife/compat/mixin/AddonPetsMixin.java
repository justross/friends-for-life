//? if <1.21.10 {
package net.arcana.friendsforlife.compat.mixin;

import net.arcana.friendsforlife.accessors.StatefulPetDecorator;
import net.arcana.friendsforlife.accessors.PetState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/** The mobs in AddonPetKind, which decides whether they can be pets */
@Pseudo
@Mixin(targets = {
        "net.emilsg.clutter.entity.custom.MossbloomEntity",
        "net.satisfy.wildernature.entity.MiniSheepEntity",
        "com.yungnickyoung.minecraft.ribbits.entity.RibbitEntity"
}, remap = false)
public abstract class AddonPetsMixin implements StatefulPetDecorator {
    @Unique
    private final PetState friendsforlife_state = new PetState();

    @Override
    public PetState friendsforlife_state() {
        return friendsforlife_state;
    }
}
//?}
