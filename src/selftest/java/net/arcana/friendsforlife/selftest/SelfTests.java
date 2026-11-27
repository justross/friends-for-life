package net.arcana.friendsforlife.selftest;

import com.mojang.authlib.GameProfile;
import net.arcana.friendsforlife.EventHandler;
import net.arcana.friendsforlife.Init;
import net.arcana.friendsforlife.TameableWanderHelper;
import net.arcana.friendsforlife.accessors.TrackableEntityDecorator;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

//? if >=1.21 {
/*import net.arcana.friendsforlife.components.Components;
import net.minecraft.world.item.crafting.CraftingInput;
*///?} else {
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
//?}
//? if >=1.21.10 {
/*import net.minecraft.world.level.storage.LevelData;
*///?}

/**
 * Gameplay checks from the testing checklist, run by the smoke tests on a real dedicated server with a fake player.
 * Only in the jar the smoke tests build (src/selftest), started by SelfTestHook when friendsforlife.selftest is set.
 * <p>
 * Each check is a series of steps run on server ticks, some waiting for a condition. Results are logged as
 * "FFL-SELFTEST PASS/FAIL/WARN/INFO name", then "FFL-SELFTEST DONE"; the smoke test reads them.
 * Checks work around x=100, z=100 (forceloaded), away from the smoke test's own commands near 0, 0.
 */
public final class SelfTests {
    private static final UUID PLAYER_UUID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final List<Check> CHECKS = new ArrayList<>();
    private static MinecraftServer server;
    private static ServerLevel overworld;
    private static ServerPlayer player;

    private SelfTests() {
    }

    @FunctionalInterface
    interface Step {
        void run() throws Exception;
    }

    @FunctionalInterface
    interface Condition {
        boolean test() throws Exception;
    }

    /** A step that runs once its delay has passed and, if it has one, its condition holds (failing on timeout). */
    record Timed(int delay, Condition condition, int timeout, String waitingFor, Step step) {
    }

    /** A named check: steps run in order; a failed step skips the rest of the check. */
    static final class Check {
        final String name;
        final List<Timed> steps = new ArrayList<>();
        boolean failed;

        Check(String name) {
            this.name = name;
            CHECKS.add(this);
        }

        /** Runs the step this many ticks after the previous one */
        Check then(int ticks, Step step) {
            steps.add(new Timed(ticks, null, 0, null, step));
            return this;
        }

        /** Runs the step as soon as the condition holds (checked every tick), failing if it doesn't within the timeout */
        Check when(String waitingFor, int timeoutTicks, Condition condition, Step step) {
            steps.add(new Timed(1, condition, timeoutTicks, waitingFor, step));
            return this;
        }
    }

    static void require(boolean condition, Supplier<String> message) {
        if (!condition) throw new AssertionError(message.get());
    }

    static void log(String line) {
        Init.LOGGER.info("FFL-SELFTEST " + line);
    }

    // Runner state, advanced once per server tick
    private static int checkIndex = -1, stepIndex, ticksInStep;
    private static boolean finished;

    public static void run(MinecraftServer minecraftServer) {
        server = minecraftServer;
        overworld = server.overworld();
        try {
            command("forceload add 96 96 111 111");
            command("forceload add 5000 5000");
            command("execute in minecraft:the_nether run forceload add 0 0"); // as if a player were there
            player = fakePlayer(overworld);
            player.setPos(100.5, -60, 100.5);
            overworld.addNewPlayer(player); // so pets can find their owner (TamableAnimal#getOwner looks in the level)
        } catch (Exception e) {
            Init.LOGGER.error("FFL-SELFTEST FAIL setup", e);
            log("DONE 0 passed, 1 failed");
            return;
        }
        craftAllItems();
        collarAndUncollarWhileWandering();
        homePositionFromCollar();
        summonFromUnloadedChunkAndAcrossDimensions();
        listPetsCommand();
        taskSchedulingFromATask();
        respawnPointAndDeath(); // last: the fake player dies
        //? if fabric {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> tick());
        //?} else {
        /*net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> tick());
        *///?}
    }

    private static void tick() {
        if (finished) return;
        if (checkIndex < 0) { // let the forceloaded test areas load first
            if (++ticksInStep < 40) return;
            checkIndex = 0;
            ticksInStep = 0;
        }
        if (checkIndex >= CHECKS.size()) {
            finished = true;
            long failed = CHECKS.stream().filter(c -> c.failed).count();
            command("forceload remove all");
            command("execute in minecraft:the_nether run forceload remove all");
            log("DONE " + (CHECKS.size() - failed) + " passed, " + failed + " failed");
            return;
        }
        Check check = CHECKS.get(checkIndex);
        if (check.failed || stepIndex >= check.steps.size()) {
            if (!check.failed) log("PASS " + check.name);
            checkIndex++;
            stepIndex = 0;
            ticksInStep = 0;
            return;
        }
        Timed step = check.steps.get(stepIndex);
        ticksInStep++;
        try {
            if (ticksInStep < step.delay()) return;
            if (step.condition() != null && !step.condition().test()) {
                if (ticksInStep - step.delay() < step.timeout()) return;
                throw new AssertionError("timed out after " + step.timeout() + " ticks waiting for " + step.waitingFor() + diagnostics());
            }
            if (step.waitingFor() != null && ticksInStep - step.delay() > 20) {
                log("INFO " + check.name + ": waited " + (ticksInStep - step.delay()) + " ticks for " + step.waitingFor());
            }
            step.step().run();
        } catch (Throwable t) {
            check.failed = true;
            if (t instanceof AssertionError) {
                log("FAIL " + check.name + ": " + t.getMessage());
            } else {
                Init.LOGGER.error("FFL-SELFTEST FAIL " + check.name + ": " + t, t);
            }
        }
        stepIndex++;
        ticksInStep = 0;
    }

    // --- Checks ----------------------------------------------------------------------------------------------------

    /** Checklist: craft all items. Each recipe is matched and assembled the way a crafting table does. */
    private static void craftAllItems() {
        new Check("craft_all_items").then(1, () -> {
            List<String> problems = new ArrayList<>();
            craft(problems, "collar", net.minecraft.world.item.Items.LEATHER, net.minecraft.world.item.Items.GOLD_INGOT);
            craft(problems, "pet_roster", net.minecraft.world.item.Items.BOOK, net.minecraft.world.item.Items.GOLD_INGOT);
            List<Item> terracotta = List.of(
                    net.minecraft.world.item.Items.TERRACOTTA, net.minecraft.world.item.Items.WHITE_TERRACOTTA,
                    net.minecraft.world.item.Items.ORANGE_TERRACOTTA, net.minecraft.world.item.Items.MAGENTA_TERRACOTTA,
                    net.minecraft.world.item.Items.LIGHT_BLUE_TERRACOTTA, net.minecraft.world.item.Items.YELLOW_TERRACOTTA,
                    net.minecraft.world.item.Items.LIME_TERRACOTTA, net.minecraft.world.item.Items.PINK_TERRACOTTA,
                    net.minecraft.world.item.Items.GRAY_TERRACOTTA, net.minecraft.world.item.Items.LIGHT_GRAY_TERRACOTTA,
                    net.minecraft.world.item.Items.CYAN_TERRACOTTA, net.minecraft.world.item.Items.PURPLE_TERRACOTTA,
                    net.minecraft.world.item.Items.BLUE_TERRACOTTA, net.minecraft.world.item.Items.BROWN_TERRACOTTA,
                    net.minecraft.world.item.Items.GREEN_TERRACOTTA, net.minecraft.world.item.Items.RED_TERRACOTTA,
                    net.minecraft.world.item.Items.BLACK_TERRACOTTA);
            for (Item block : terracotta) {
                String color = BuiltInRegistries.ITEM.getKey(block).getPath().replace("terracotta", "");
                ItemStack t = new ItemStack(block);
                ItemStack e = ItemStack.EMPTY;
                // A row of three in the middle of the grid
                craftGrid(problems, color + "ocarina", List.of(e, e, e, t, t.copy(), t.copy(), e, e, e));
            }
            require(problems.isEmpty(), () -> String.join("; ", problems));
        });
    }

    private static void craft(List<String> problems, String expected, Item... ingredients) {
        List<ItemStack> grid = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        for (int i = 0; i < ingredients.length; i++) grid.set(i, new ItemStack(ingredients[i]));
        craftGrid(problems, expected, grid);
    }

    private static void craftGrid(List<String> problems, String expected, List<ItemStack> grid) {
        ItemStack result = assemble(grid);
        String id = result.isEmpty() ? "nothing" : BuiltInRegistries.ITEM.getKey(result.getItem()).toString();
        if (!id.equals("friendsforlife:" + expected)) problems.add(expected + " crafted " + id);
    }

    private static ItemStack assemble(List<ItemStack> grid) {
        //? if >=1.21.10 {
        /*CraftingInput input = CraftingInput.of(3, 3, grid);
        return server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, overworld)
                .map(holder -> holder.value().assemble(input, server.registryAccess())).orElse(ItemStack.EMPTY);
        *///?} else if >=1.21 {
        /*CraftingInput input = CraftingInput.of(3, 3, grid);
        return server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, overworld)
                .map(holder -> holder.value().assemble(input, server.registryAccess())).orElse(ItemStack.EMPTY);
        *///?} else {
        AbstractContainerMenu menu = new AbstractContainerMenu(null, 0) {
            @Override
            public ItemStack quickMoveStack(Player p, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player p) {
                return true;
            }
        };
        TransientCraftingContainer input = new TransientCraftingContainer(menu, 3, 3);
        for (int i = 0; i < 9; i++) input.setItem(i, grid.get(i));
        return server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, overworld)
                .map(recipe -> recipe.assemble(input, server.registryAccess())).orElse(ItemStack.EMPTY);
        //?}
    }

    /** Checklist: remove a pet's collar while it's wandering. Also checks collaring and Companion invulnerability. */
    private static void collarAndUncollarWhileWandering() {
        UUID wolf = UUID.randomUUID();
        new Check("collar_and_uncollar_while_wandering")
                .then(1, () -> summonTamed("wolf", wolf, 100, 100))
                .then(2, () -> {
                    TamableAnimal pet = (TamableAnimal) entity(wolf);
                    useOn(pet, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    require(PLAYER_UUID.equals(pd.ownerUuid), () -> "the pet's owner is " + pd.ownerUuid);
                    require(player.getMainHandItem().isEmpty(), () -> "the collar wasn't used up");
                    require(pet.isInvulnerable(), () -> "a collared Companion pet isn't invulnerable");
                    TameableWanderHelper.makeTameableWander(pet);
                })
                .then(40, () -> {
                    Entity pet = entity(wolf);
                    useOn(pet, ItemStack.EMPTY, true);
                    require(PetTracker.get(server).getByEntityId(wolf) == null, () -> "removing the collar didn't untrack the wolf");
                    require(countInInventory(net.arcana.friendsforlife.items.Items.COLLAR) == 1, () -> "the collar wasn't given back");
                    require(!pet.isRemoved(), () -> "the wolf disappeared");
                    require(!pet.isInvulnerable(), () -> "the uncollared wolf is still invulnerable");
                    clearInventory();
                });
    }

    /** Checklist: the home position is taken from the collar when it has one. */
    private static void homePositionFromCollar() {
        UUID cat = UUID.randomUUID();
        BlockPos home = new BlockPos(104, -60, 108);
        new Check("home_position_from_collar")
                .then(1, () -> summonTamed("cat", cat, 102, 100))
                .then(2, () -> {
                    ItemStack collar = new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR);
                    //? if >=1.21 {
                    /*collar.set(Components.HOME_POS, home.asLong());
                    collar.set(Components.HOME_DIM, "minecraft:overworld");
                    *///?} else {
                    CompoundTag tag = collar.getOrCreateTag();
                    tag.putLong("HomePos", home.asLong());
                    tag.putString("HomeDim", "minecraft:overworld");
                    //?}
                    useOn(entity(cat), collar, false);
                    PetData pd = PetTracker.get(server).getByEntityId(cat);
                    require(pd != null, () -> "applying a collar didn't track the cat");
                    require(home.equals(pd.homePosition), () -> "the home position is " + pd.homePosition + ", not " + home);
                    require(pd.homeDimension != null && pd.homeDimension.equals(Level.OVERWORLD), () -> "the home dimension is " + pd.homeDimension);
                });
    }

    /**
     * Checklist: summon a pet that's far from spawn (here in an unloaded chunk), and summon across dimensions.
     * Also checks that its old copy doesn't come back when its chunk loads again.
     */
    private static void summonFromUnloadedChunkAndAcrossDimensions() {
        UUID wolf = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("summon_from_unloaded_chunk")
                .then(1, () -> summonTamed("wolf", wolf, 5000, 5000, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the far wolf");
                    pet[0] = pd.uuid;
                    command("forceload remove 5000 5000");
                })
                .when("the far wolf's chunk to unload", 600, () -> overworld.getEntity(wolf) == null, () -> {
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]));
                    require(pd.recreateEntity(server, Level.OVERWORLD, 106, -60, 100) != null, () -> "summoning returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    require(copies.get(0).blockPosition().closerThan(new BlockPos(106, -60, 100), 3), () -> "summoned to " + copies.get(0).blockPosition());
                    command("forceload add 5000 5000"); // reload the old copy's chunk: it must be removed
                })
                .then(100, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after the old chunk loaded: " + describe(copies));
                    command("forceload remove 5000 5000");
                });
        new Check("summon_across_dimensions")
                .then(1, () -> {
                    require(pet[0] != null, () -> "needs summon_from_unloaded_chunk to pass");
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]));
                    require(pd.recreateEntity(server, Level.NETHER, 0, 70, 0) != null, () -> "summoning to the Nether returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning to the Nether: " + describe(copies));
                    require(copies.get(0).level().dimension().equals(Level.NETHER), () -> "the pet is in " + copies.get(0).level().dimension().location());
                })
                .then(1, () -> {
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]));
                    require(pd.recreateEntity(server, Level.OVERWORLD, 108, -60, 100) != null, () -> "summoning back returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1 && copies.get(0).level().dimension().equals(Level.OVERWORLD),
                            () -> "after summoning back to the overworld: " + describe(copies));
                });
    }

    /** Checklist: commands. */
    /** A scheduled task that schedules another (e.g. a summon whose pet joining the level schedules a check) */
    private static void taskSchedulingFromATask() {
        boolean[] ran = new boolean[2];
        new Check("task_scheduling_from_a_task")
                .then(1, () -> net.arcana.friendsforlife.TaskScheduler.schedule(() -> {
                    ran[0] = true;
                    net.arcana.friendsforlife.TaskScheduler.schedule(() -> ran[1] = true, 1);
                }, 1))
                .then(10, () -> {
                    require(ran[0], () -> "the first task didn't run");
                    require(ran[1], () -> "the task it scheduled didn't run");
                });
    }

    private static void listPetsCommand() {
        new Check("listpets_command").then(1, () -> {
            require(server.getCommands().getDispatcher().getRoot().getChild("listpets") != null, () -> "/listpets isn't registered");
            int result = server.getCommands().getDispatcher().execute("listpets", player.createCommandSourceStack());
            require(result >= 0, () -> "/listpets returned " + result);
        });
    }

    /** Checklist: dying doesn't crash a dedicated server (previously: setting the spawn point used a client handle). */
    private static void respawnPointAndDeath() {
        new Check("respawn_point_and_death")
                .then(1, () -> {
                    BlockPos pos = new BlockPos(100, -60, 104);
                    //? if >=1.21.10 {
                    /*player.setRespawnPosition(new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(Level.OVERWORLD, pos, 0, 0), true), false);
                    *///?} else {
                    player.setRespawnPosition(Level.OVERWORLD, pos, 0, true, false);
                    //?}
                    // What happens when health reaches 0 (fake players ignore damage)
                    player.setHealth(0);
                    player.die(player.damageSources().generic());
                    require(player.isDeadOrDying(), () -> "the player didn't die");
                })
                .then(5, () -> overworld.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED));
    }

    // --- Helpers ---------------------------------------------------------------------------------------------------

    /** State of the far test chunk, for when waiting on it times out */
    private static String diagnostics() {
        BlockPos far = new BlockPos(5000, -60, 5000);
        return " (far chunk: loaded=" + overworld.isLoaded(far) + ", entity ticking=" + overworld.isPositionEntityTicking(far)
                + ", players in level=" + overworld.players().size() + ")";
    }

    private static ServerPlayer fakePlayer(ServerLevel level) {
        GameProfile profile = new GameProfile(PLAYER_UUID, "FFLSelfTest");
        //? if fabric {
        return net.fabricmc.fabric.api.entity.FakePlayer.get(level, profile);
        //?} else {
        /*return net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, profile);
        *///?}
    }

    private static void command(String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
    }

    private static String snbtUuid(UUID uuid) {
        long most = uuid.getMostSignificantBits(), least = uuid.getLeastSignificantBits();
        return "[I;" + (int) (most >> 32) + "," + (int) most + "," + (int) (least >> 32) + "," + (int) least + "]";
    }

    private static void summonTamed(String type, UUID uuid, int x, int z) {
        summonTamed(type, uuid, x, z, false);
    }

    /** A sitting pet stays put; otherwise a tamed wolf or cat teleports to its owner (the fake player) when far away */
    private static void summonTamed(String type, UUID uuid, int x, int z, boolean sitting) {
        command("summon minecraft:" + type + " " + x + " -60 " + z + " {UUID:" + snbtUuid(uuid) + ",Owner:" + snbtUuid(PLAYER_UUID)
                + (sitting ? ",Sitting:1b" : "") + "}");
        require(overworld.getEntity(uuid) != null, () -> "couldn't summon a " + type + " at " + x + ", " + z);
    }

    private static Entity entity(UUID uuid) {
        Entity entity = overworld.getEntity(uuid);
        require(entity != null, () -> "entity " + uuid + " isn't loaded");
        return entity;
    }

    /** Uses the stack on the entity as the fake player, the way the loaders' entity interaction events call the mod. */
    private static void useOn(Entity entity, ItemStack stack, boolean sneaking) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setShiftKeyDown(sneaking);
        try {
            EventHandler.handleEntityUse(player, entity.level(), InteractionHand.MAIN_HAND, entity);
        } finally {
            player.setShiftKeyDown(false);
        }
    }

    private static int countInInventory(Item item) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() == item) count += stack.getCount();
        }
        return count;
    }

    private static void clearInventory() {
        player.getInventory().clearContent();
    }

    /** All loaded entities of a pet, in every dimension. */
    private static List<Entity> copies(UUID pet) {
        List<Entity> copies = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof TrackableEntityDecorator t && pet.equals(t.friendsforlife_getUuid()) && !entity.isRemoved()) {
                    copies.add(entity);
                }
            }
        }
        return copies;
    }

    private static String describe(List<Entity> entities) {
        List<String> parts = new ArrayList<>();
        for (Entity e : entities) parts.add(e.getUUID() + " in " + e.level().dimension().location() + " at " + e.blockPosition().toShortString());
        return parts.toString();
    }
}
