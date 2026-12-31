package net.arcana.friendsforlife;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.util.CompatComponent;
import net.arcana.friendsforlife.util.CompatNbt;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

public class Commands {

    /** The mod's commands; each loader calls this when commands are registered */
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                // /listpets → lists your own pets
                net.minecraft.commands.Commands.literal("listpets").executes(Commands::listPetsSelf)
                        // Operators: /listpets <player> → lists another player's pets
                        .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                                .requires(Commands::isOperator).executes(Commands::listPetsOther)));

        // /friendsforlife transfer accept|decline <pet> → the links in a transfer request's chat message
        dispatcher.register(net.minecraft.commands.Commands.literal("friendsforlife")
                .then(net.minecraft.commands.Commands.literal("transfer")
                        .then(net.minecraft.commands.Commands.literal("accept")
                                .then(net.minecraft.commands.Commands.argument("pet", UuidArgument.uuid())
                                        .executes(context -> answerTransfer(context, true))))
                        .then(net.minecraft.commands.Commands.literal("decline")
                                .then(net.minecraft.commands.Commands.argument("pet", UuidArgument.uuid())
                                        .executes(context -> answerTransfer(context, false)))))
                // Operators: /friendsforlife pets [owner] lists every tracked pet (or one player's, online or not) with
                // its id and links; untrack|release|remove <pet> deal with one, e.g. a broken pet or one whose owner left
                .then(net.minecraft.commands.Commands.literal("pets").requires(Commands::isOperator)
                        .executes(context -> listAllPets(context, null))
                        .then(net.minecraft.commands.Commands.argument("owner", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        PetTracker.get(context.getSource().getServer()).getTrackedMap().values().stream()
                                                .map(pd -> pd.OwnerName).distinct(), builder))
                                .executes(context -> listAllPets(context, StringArgumentType.getString(context, "owner")))))
                .then(adminCommand("untrack", AdminAction.UNTRACK))
                .then(adminCommand("release", AdminAction.RELEASE))
                .then(adminCommand("remove", AdminAction.REMOVE)));
    }

    private static boolean isOperator(CommandSourceStack source) {
        //? if >=26.1 {
        /*return net.minecraft.commands.Commands.LEVEL_GAMEMASTERS.check(source.permissions());
        *///?} else
        return source.hasPermission(2);
    }

    private enum AdminAction { UNTRACK, RELEASE, REMOVE }

    private static LiteralArgumentBuilder<CommandSourceStack> adminCommand(String name, AdminAction action) {
        return net.minecraft.commands.Commands.literal(name).requires(Commands::isOperator)
                .then(net.minecraft.commands.Commands.argument("pet", UuidArgument.uuid())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                PetTracker.get(context.getSource().getServer()).getTrackedMap().keySet().stream()
                                        .map(UUID::toString), builder))
                        .executes(context -> runAdminAction(context, action)));
    }

    private static int runAdminAction(CommandContext<CommandSourceStack> context, AdminAction action) {
        CommandSourceStack source = context.getSource();
        MinecraftServer server = source.getServer();
        UUID petUuid = UuidArgument.getUuid(context, "pet");
        PetData pd = PetTracker.get(server).get(petUuid);
        if (pd == null) {
            source.sendFailure(Component.translatable("commands.friendsforlife.no_pet", petUuid.toString()));
            return 0;
        }
        String name = PetManagement.petName(pd);
        String owner = pd.OwnerName;
        switch (action) {
            case UNTRACK -> PetManagement.adminUntrack(server, pd);
            case RELEASE -> {
                if (!PetManagement.adminRelease(server, pd)) {
                    source.sendFailure(Component.translatable("commands.friendsforlife.release_not_loaded", name, owner,
                            pd.position.toShortString()));
                    return 0;
                }
            }
            case REMOVE -> PetManagement.adminRemove(server, pd);
        }
        String key = switch (action) {
            case UNTRACK -> "commands.friendsforlife.untracked";
            case RELEASE -> "commands.friendsforlife.released";
            case REMOVE -> "commands.friendsforlife.removed";
        };
        source.sendSuccess(() -> Component.translatable(key, name, owner), true);
        return 1;
    }

    // /friendsforlife pets [owner]
    private static int listAllPets(CommandContext<CommandSourceStack> context, @Nullable String owner) {
        CommandSourceStack source = context.getSource();
        List<PetData> pets = PetTracker.get(source.getServer()).getTrackedMap().values().stream()
                .filter(pd -> owner == null || owner.equalsIgnoreCase(pd.OwnerName))
                .sorted(Comparator.comparing((PetData pd) -> pd.OwnerName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(PetManagement::petName))
                .toList();
        if (pets.isEmpty()) {
            source.sendFailure(Component.translatable("commands.friendsforlife.no_pets"));
            return 0;
        }
        for (PetData pd : pets) {
            MutableComponent line = Component.literal(PetManagement.petName(pd) + " (" + pd.getEntityTypeId() + "), "
                    + pd.OwnerName + ", " + pd.position.toShortString() + " ");
            for (AdminAction action : AdminAction.values()) {
                String command = "/friendsforlife " + action.name().toLowerCase(Locale.ROOT) + " " + pd.uuid;
                line.append(Component.literal("[" + action.name().toLowerCase(Locale.ROOT) + "] ")
                        .withStyle(style -> style.withColor(ChatFormatting.AQUA).withClickEvent(suggestCommand(command))
                                .withHoverEvent(hoverText(command))));
            }
            source.sendSuccess(() -> line, false);
        }
        return pets.size();
    }

    private static ClickEvent suggestCommand(String command) {
        //? if >=1.21.5 {
        /*return new ClickEvent.SuggestCommand(command);
        *///?} else
        return new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command);
    }

    private static HoverEvent hoverText(String text) {
        //? if >=1.21.5 {
        /*return new HoverEvent.ShowText(Component.literal(text));
        *///?} else
        return new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(text));
    }

    private static int answerTransfer(CommandContext<CommandSourceStack> context, boolean accepted) throws CommandSyntaxException {
        PetManagement.answerTransfer(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "pet"), accepted);
        return 1;
    }

    // /listpets (no argument)
    public static int listPetsSelf(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        return listPetsInternal(context.getSource(), player);
    }

    // /listpets <player> (operators)
    public static int listPetsOther(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        return listPetsInternal(context.getSource(), player);
    }

    // Shared logic
    private static int listPetsInternal(CommandSourceStack source, ServerPlayer player) {
        MinecraftServer server = source.getServer();

        StringBuilder pets = new StringBuilder();
        List<PetData> petsList = PetTracker.get(server).getTrackedMap().values().stream()
                .filter(p -> p.ownerUuid.equals(player.getUUID()))
                .toList();

        for (int i = 0; i < petsList.size(); i++) {
            PetData pet = petsList.get(i);
            var pd = pet.getEntity(server).join();
            if (pd != null) {
                var tame = pd.entity();
                var nbt = pd.shoulderNbt();
                if (tame != null) {
                    // get custom customName or default name if there is none
                    String name = tame.hasCustomName() ? Objects.requireNonNull(tame.getCustomName()).getString()
                            : tame.getType().getDescription().getString();

                    pets.append(name)
                            .append(": ");
                } else if (nbt != null) {
                    String customName = CompatNbt.getCustomName(nbt);
                    String name = customName != null
                            ? customName
                            : CompatNbt.entityType(CompatNbt.getString(nbt, "id")).getDescription().getString();

                    pets.append(name)
                            .append(": ");
                }

                pets.append(pet.position.toShortString());

                if (i != petsList.size() - 1) {
                    pets.append("\n");
                }
            }
        }

        source.sendSuccess(() -> Component.literal(pets.toString()), false);
        return 1;
    }
}
