package net.arcana.friendsforlife.items;

import net.arcana.friendsforlife.pets.PetKinds;
import net.arcana.friendsforlife.util.CompatComponent;
import net.arcana.friendsforlife.*;
import net.arcana.friendsforlife.client.petdatabase.ClientOcarinaRegistry;
import net.arcana.friendsforlife.client.petdatabase.ClientPetData;
import net.arcana.friendsforlife.client.petdatabase.ClientPetList;
import net.arcana.friendsforlife.components.Components;
import net.arcana.friendsforlife.homeblock.HomeBlock;
import net.arcana.friendsforlife.homeblock.HomeBlock.HomeEntry;
import net.arcana.friendsforlife.packets.PetMissingMessagePacket;
import net.arcana.friendsforlife.petdatabase.OcarinaRegistry;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.util.CompatItemStack;
import net.arcana.friendsforlife.util.Item;
//? if fabric {
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
//?}
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
//? if neoforge {
/*import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
*///?}
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public class OcarinaItem extends Item {
    public OcarinaItem(Properties settings) {
        super(settings);
    }

    @Override
            //? if neoforge
    /*@OnlyIn(Dist.CLIENT)*/
            //? if fabric
    @Environment(EnvType.CLIENT)
    public boolean isFoil(ItemStack stack) {
        //? if >=1.21 {
        /*String ocarinaUuidString = stack.get(Components.OCARINA_UUID);
        if (ocarinaUuidString == null) return false;
        UUID ocarinaUuid = UUID.fromString(ocarinaUuidString);
        return ClientOcarinaRegistry.hasPet(ocarinaUuid);

        *///?} else {
        if (CompatItemStack.getTag(stack) == null || !CompatItemStack.getTag(stack).contains("ocarinaUuid"))
            return false;
        UUID ocarinaUuid = UUID.fromString(CompatItemStack.getTag(stack).getString("ocarinaUuid"));
        return ClientOcarinaRegistry.hasPet(ocarinaUuid);
        //?}
    }

    @Override
    public @NotNull Component getName(ItemStack stack) {
        Component baseName = super.getName(stack);
        String name = getPetName(stack);
        if (!name.isEmpty()) {
            return Component.literal(baseName.getString() + " - " + name);
        }
        return baseName;
    }

    @Override
    protected boolean compatUse(@NotNull Level world, Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // --- Check cooldown ---
        if (!isOnCooldown(player, stack)) {

            if (!world.isClientSide()) {
                //? if >=1.21 {

                /*String uuidString = stack.getOrDefault(Components.OCARINA_UUID, "");
                UUID ocarinaUuid = null;
                if (!uuidString.isEmpty()) {
                    ocarinaUuid = UUID.fromString(uuidString);
                }
                *///?} else {
                CompoundTag nbt = CompatItemStack.getOrCreateTag(stack);
                UUID ocarinaUuid = nbt.contains("ocarinaUuid")
                        ? UUID.fromString(nbt.getString("ocarinaUuid"))
                        : null;
                //?}
                OcarinaRegistry registry = OcarinaRegistry.get(world.getServer());
                UUID petUuid = registry.getPetForOcarina(ocarinaUuid);
                PetTracker tracker = PetTracker.get(world.getServer());
                PetData petData = tracker.get(petUuid);

                // Summon bound pet
                if (!player.isShiftKeyDown() && petUuid != null) {
                    if (petData != null) {
                        BlockPos pos = RaycastHelper.getSafeBlock(player);
                        TaskScheduler.schedule(() -> {
                            if (petData.isDowned) {
                                Net.CHANNEL.serverHandle(player).send(new PetMissingMessagePacket(petUuid));
                            } else {
                                var tame = petData.recreateEntity(
                                        world.getServer(),
                                        world.dimension(),
                                        pos.getX(),
                                        pos.getY(),
                                        pos.getZ());
                                PetKinds.onSummoned(tame);
                            }
                        }, 30);
                    }

                }

                // Send pet home if using ocarina on assigned pet
                if (petData != null && player.isShiftKeyDown() && registry.getPetForOcarina(ocarinaUuid) != null &&
                        registry.getPetForOcarina(ocarinaUuid).equals(petData.uuid)) {

                    sendHome(world.getServer(), petData, player.getUUID(), world.dimension());
                }
                if (player.isShiftKeyDown()) {
                    world.playSound(
                            null,
                            player.blockPosition(),
                            Sounds.OCARINA_TWO,
                            SoundSource.PLAYERS,
                            0.7f, // volume
                            1.0f // pitch
                    );

                } else {
                    world.playSound(
                            null,
                            player.blockPosition(),
                            Sounds.OCARINA,
                            SoundSource.PLAYERS,
                            0.7f, // volume
                            1.0f // pitch
                    );

                }
                addCooldown(player, stack, 45);
            }
        }
        return true;

    }

    // Item cooldowns are keyed by ItemStack since 1.21.2
    private boolean isOnCooldown(Player player, ItemStack stack) {
        //? if >=1.21.10 {
        /*return player.getCooldowns().isOnCooldown(stack);
        *///?} else {
        return player.getCooldowns().isOnCooldown(this);
        //?}
    }

    private void addCooldown(Player player, ItemStack stack, int ticks) {
        //? if >=1.21.10 {
        /*player.getCooldowns().addCooldown(stack, ticks);
        *///?} else {
        player.getCooldowns().addCooldown(this, ticks);
        //?}
    }

    /**
     * Handles interactions from bound pet entity callback
     */
    public InteractionResult useOcarinaFromPet(Level world, Player player, ItemStack stack, PetData petData,
                                               Entity entity) {
        if (!isOnCooldown(player, stack)) {
            CompoundTag nbt = CompatItemStack.getOrCreateTag(stack);
            //? if >=1.21 {
            /*String ocarinaUuidString = stack.get(Components.OCARINA_UUID);
            UUID ocarinaUuid = ocarinaUuidString != null ? UUID.fromString(ocarinaUuidString) : null;
            *///?} else {
            UUID ocarinaUuid = nbt.contains("ocarinaUuid")
                    ? UUID.fromString(nbt.getString("ocarinaUuid"))
                    : null;
            //?}
            OcarinaRegistry registry = OcarinaRegistry.get(world.getServer());
            UUID petUuid = registry.getPetForOcarina(ocarinaUuid);

            if (player.isShiftKeyDown()) {

                // Bind the ocarina to pet if not already assigned to it
                if ((petUuid == null || !petUuid.equals(petData.uuid))) {

                    // Assign uuid to ocarina if it doesn't have one

                    //? if >=1.21 {
                    /*if (ocarinaUuidString == null) {
                        ocarinaUuid = UUID.randomUUID();
                        stack.set(Components.OCARINA_UUID, ocarinaUuid.toString());
                    }
                    registry.register(ocarinaUuid, petData.uuid, world.getServer());
                    player.getInventory().setChanged();

                    CompatComponent.showOverlay(player, Component.translatable("message.friendsforlife.ocarina_bound"));
                    *///?} else {
                    if (!nbt.contains("ocarinaUuid")) {
                        ocarinaUuid = UUID.randomUUID();
                        nbt.putString("ocarinaUuid", ocarinaUuid.toString());
                    }
                    registry.register(ocarinaUuid, petData.uuid, world.getServer());

                    CompatComponent.showOverlay(player, Component.translatable("message.friendsforlife.ocarina_bound"));
                    //?}

                    return InteractionResult.SUCCESS;
                } else {
                    //? if >=1.21.10 {
                    /*return use(world, player, InteractionHand.MAIN_HAND);
                    *///?} else {
                    return use(world, player, InteractionHand.MAIN_HAND).getResult();
                    //?}
                }
            }
        }

        return InteractionResult.PASS;
    }

    @Override
    public void onDestroyed(@NotNull ItemEntity entity) {

    }

    @Override
            //? if neoforge
    /*@OnlyIn(Dist.CLIENT)*/
            //? if fabric
    @Environment(EnvType.CLIENT)
    protected void compatAppendHoverText(ItemStack stack, List<Component> tooltip, TooltipFlag context) {
        String name = getPetName(stack);
        if (!name.isEmpty()) {
            tooltip.add(Component.literal(name).withStyle(ChatFormatting.AQUA));
        }

        //? if >=1.21.10 {
        /*boolean shiftDown = Minecraft.getInstance().hasShiftDown();
        *///?} else {
        boolean shiftDown = Screen.hasShiftDown();
        //?}
        if (shiftDown) {
            List<FormattedCharSequence> lines = Tooltip.splitTooltip(
                    Minecraft.getInstance(),
                    Component.translatable("tooltip.friendsforlife.ocarina.info"));
            for (FormattedCharSequence line : lines) {
                StringBuilder sb = new StringBuilder();
                line.accept((index, style, codePoint) -> {
                    sb.appendCodePoint(codePoint);
                    return true;
                });
                tooltip.add(Component.literal(sb.toString()).withStyle(ChatFormatting.GRAY));
            }
        } else {
            tooltip.add(Component.translatable("tooltip.friendsforlife.more_info").withStyle(ChatFormatting.GRAY));
        }
    }

    /**
     * Technically this runs on the server as well, but it relies on client side code
     */
    private String getPetName(ItemStack stack) {
        //? if >=1.21 {
        /*String uuidString = stack.getOrDefault(Components.OCARINA_UUID, "");
        if (!uuidString.isEmpty()) {
            var ocarinaUuid = UUID.fromString(uuidString);
            UUID petUuid = ClientOcarinaRegistry.getPet(ocarinaUuid);
            if (petUuid != null) {
                ClientPetData pd = ClientPetList.getPet(petUuid);
                if (pd != null) {
                    return pd.getName();
                }
            }
        }
        *///?} else {
        CompoundTag nbt = CompatItemStack.getTag(stack);
        if (nbt != null && nbt.contains("ocarinaUuid")) {
            UUID ocarinaUuid = UUID.fromString(nbt.getString("ocarinaUuid"));
            UUID petUuid = ClientOcarinaRegistry.getPet(ocarinaUuid);
            if (petUuid != null) {
                ClientPetData pd = ClientPetList.getPet(petUuid);
                if (pd != null) {
                    return pd.getName();
                }
            }
        }
        //?}

        return "";
    }

    /**
     * Sends the pet to its home, else its owner's home block, and has it wander there. In the home's dimension: the
     * player's ({@code fallbackDim}) only if the home's is gone.
     */
    @Nullable
    public static LivingEntity sendHome(MinecraftServer server, PetData petData, UUID ownerUuid, ResourceKey<Level> fallbackDim) {
        HomeEntry hbh = petData.getHomeBlock();
        if (hbh == null) {
            hbh = HomeBlock.get(server).getHome(server, ownerUuid);
        }
        if (hbh == null || hbh.pos() == null) {
            return null;
        }
        var homeDim = hbh.dim() != null && server.getLevel(hbh.dim()) != null ? hbh.dim() : fallbackDim;
        var livingEntity = petData.recreateEntity(server, homeDim, hbh.pos().getX(), hbh.pos().getY(), hbh.pos().getZ());
        PetKinds.onSentHome(livingEntity);
        return livingEntity;
    }
}
