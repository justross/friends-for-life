package net.arcana.friendsforlife.mixin;

//? if >=26.1 {
/*import net.minecraft.world.entity.animal.equine.Llama;
*///?} else {
import net.minecraft.world.entity.animal.horse.Llama;
//?}
import org.spongepowered.asm.mixin.Mixin;
//? if <1.21 {
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.gen.Invoker;
//?}

/** For the roster's preview entity, which lives on the client (see RosterPreview) */
@Mixin(Llama.class)
public interface LlamaInvoker {
    //? if <1.21 {
    /** Before 1.20.5 a llama's carpet is only applied on the server; later it's body armor, saved like other equipment */
    @Invoker("setSwag")
    void friendsforlife$setSwag(@Nullable DyeColor color);
    //?}
}
