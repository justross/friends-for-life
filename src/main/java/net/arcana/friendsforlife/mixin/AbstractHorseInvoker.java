package net.arcana.friendsforlife.mixin;

//? if >=26.1 {
/*import net.minecraft.world.entity.animal.equine.AbstractHorse;
*///?} else {
import net.minecraft.world.entity.animal.horse.AbstractHorse;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** For the roster's preview entity, which lives on the client (see RosterPreview) */
@Mixin(AbstractHorse.class)
public interface AbstractHorseInvoker {
    /** Flag 4 is "saddled"; before 1.21.5 a horse only sets it on the server */
    @Invoker("setFlag")
    void friendsforlife$setFlag(int flag, boolean value);
}
