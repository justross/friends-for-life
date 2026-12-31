package net.arcana.friendsforlife.selftest;

import com.mojang.authlib.GameProfile;
import net.arcana.friendsforlife.EventHandler;
import net.arcana.friendsforlife.PetManagement;
import net.arcana.friendsforlife.Init;
import net.arcana.friendsforlife.TameableWanderHelper;
import net.arcana.friendsforlife.accessors.HappyGhastDecorator;
import net.arcana.friendsforlife.accessors.TrackableEntityDecorator;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.petdatabase.PetTracker;
import net.arcana.friendsforlife.util.CompatNbt;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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
    private static final UUID OTHER_PLAYER_UUID = UUID.fromString("00000000-0000-0000-0000-0000000000f2");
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
        brokenPetsAreUntrackedOnLoad();
        leftoverPigOfAPetIsRemoved();
        summonUsesThePetsCurrentState();
        collarAndUncollarWhileWandering();
        homePositionFromCollar();
        collarPetKey();
        releasePet();
        transferPet();
        summonFromUnloadedChunkAndAcrossDimensions();
        oldCopiesOfUntrackedPetsAreRemoved();
        collarWhileRidingAndSummon();
        oldCopyGetsAnotherEntityUuid();
        downedPetRespawnsAtHomeAsItself();
        guardianPets();
        collarInvulnerabilityIsNotSaved();
        //? if >=26.1
        /*collarAndSummonNautilus();*/
        //? if <1.21.10
        if (CompatNbt.entityTypeOrNull("minecraft:nautilus") != null) collarAndSummonBackportedNautilus();
        if (CompatNbt.entityTypeOrNull("minecraft:nautilus") != null) nautilusNeedsWater();
        // From 1.21.6, or the Vanilla Backport mod (the smoke tests run with and without it, and expect this check with it)
        if (CompatNbt.entityTypeOrNull("minecraft:happy_ghast") != null) happyGhast();
        //? if <1.21.10 {
        addonPet("clutter:mossbloom", "Owner");
        addonPet("wildernature:minisheep", "Owner");
        addonPet("ribbits:ribbit", "TameableRibbitsOwner");
        if (CompatNbt.entityTypeOrNull("spawn:hamster") != null) hamsterItems();
        if (CompatNbt.entityTypeOrNull(HORSE_CART) != null) {
            horseCart();
            horseCartLeftInUnloadedChunk("same_dimension", Level.OVERWORLD);
            horseCartLeftInUnloadedChunk("other_dimension", Level.NETHER);
        }
        //?}
        riddenPetsStay();
        listPetsCommand();
        petListOnlyHasOwnPets();
        guardianDownedWhileOwnerOffline();
        unreadablePetNames();
        sentHomeStaysHome();
        homeWanderWithOwnerOffline();
        uncollarableTag();
        packetsOnlyForOwnPets();
        horseSavedWhenUnloaded();
        ocarinaSendsPetsToTheirHomesDimension();
        adminCommandsOnLoadedPets();
        adminCommandsOnUnloadedPet();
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
        //? if >=26.1 {
        /*CraftingInput input = CraftingInput.of(3, 3, grid);
        return server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, overworld)
                .map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
        *///?} else if >=1.21.10 {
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

    /**
     * 1.4.0: pets that 1.3.x turned into pigs, and pets of a type from a removed mod, are untracked when the world loads
     * (records written into the smoke test world by the build), and the pig left over from the first one is removed
     * when it loads. The world's good records are still there: from 26.1 that means they were moved to the new
     * location (they're written where earlier versions keep them).
     */
    private static void brokenPetsAreUntrackedOnLoad() {
        UUID good = new UUID(0, 1), pig = new UUID(0, 3), removedMod = new UUID(0, 4), leftoverPig = new UUID(0, 40);
        new Check("broken_pets_are_untracked_on_load")
                .then(1, () -> {
                    PetTracker tracker = PetTracker.get(server);
                    require(tracker.get(good) != null, () -> "the smoke test world's pet records weren't loaded (from 26.1: weren't moved to the new location)");
                    require(tracker.get(pig) == null, () -> "a pet that 1.3.x turned into a pig is still tracked");
                    require(tracker.get(removedMod) == null, () -> "a pet of a removed mod's type is still tracked");
                    command("summon minecraft:pig 104 -60 96 {UUID:" + snbtUuid(leftoverPig) + "}");
                })
                .then(5, () -> {
                    Entity left = overworld.getEntity(leftoverPig);
                    require(left == null || left.isRemoved(), () -> "the pig left over from a broken pet wasn't removed");
                });
    }

    /** 1.4.0: a pet's entity that loads as another mob (a pig that 1.3.x recreated it as) is removed, and the pet untracked */
    private static void leftoverPigOfAPetIsRemoved() {
        UUID wolf = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("leftover_pig_of_a_pet_is_removed")
                .then(1, () -> summonTamed("wolf", wolf, 104, 98, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    pet[0] = pd.uuid;
                    entity(wolf).discard();
                    clearInventory();
                })
                .then(2, () -> command("summon minecraft:pig 104 -60 98 {UUID:" + snbtUuid(wolf) + "}"))
                .then(5, () -> {
                    Entity left = overworld.getEntity(wolf);
                    require(left == null || left.isRemoved(), () -> "a pig with the pet's entity UUID wasn't removed");
                    require(PetTracker.get(server).get(pet[0]) == null, () -> "the pet that turned into a pig is still tracked");
                });
    }

    /**
     * 1.4.0 (GitHub issue #2): summoning rebuilt the pet from its last snapshot, which is only taken at certain times,
     * so cargo taken out of a donkey's chest since then came back with every summon (item duplication). Summoning must
     * use the pet's current state.
     */
    private static void summonUsesThePetsCurrentState() {
        UUID donkey = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("summon_uses_the_pets_current_state")
                .then(1, () -> {
                    command("summon minecraft:donkey 108 -60 96 {UUID:" + snbtUuid(donkey) + ",Owner:" + snbtUuid(PLAYER_UUID)
                            + ",Tame:1b,ChestedHorse:1b}");
                    command("item replace entity " + donkey + " horse.0 with minecraft:sand 64");
                    require(CompatNbt.saveEntity(entity(donkey)).toString().contains("minecraft:sand"), () -> "couldn't put sand in the donkey's chest");
                })
                .then(2, () -> {
                    useOn(entity(donkey), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(donkey);
                    require(pd != null, () -> "applying a collar didn't track the donkey");
                    pet[0] = pd.uuid;
                    require(pd.getEntityData().toString().contains("minecraft:sand"), () -> "the collared donkey's snapshot has no sand to begin with");
                    // Emptied without the chest screen (whose closing takes a snapshot), e.g. by a hopper or another mod
                    command("item replace entity " + donkey + " horse.0 with minecraft:air");
                    require(!CompatNbt.saveEntity(entity(donkey)).toString().contains("minecraft:sand"), () -> "couldn't empty the donkey's chest");
                    require(pd.recreateEntity(server, Level.OVERWORLD, 108, -60, 98) != null, () -> "summoning returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    require(!CompatNbt.saveEntity(copies.get(0)).toString().contains("minecraft:sand"),
                            () -> "the sand taken out of the chest came back with the summon");
                    useOn(copies.get(0), ItemStack.EMPTY, true);
                    clearInventory();
                });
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
                    ItemStack collar = collarWithHome(home);
                    useOn(entity(cat), collar, false);
                    PetData pd = PetTracker.get(server).getByEntityId(cat);
                    require(pd != null, () -> "applying a collar didn't track the cat");
                    require(home.equals(pd.homePosition), () -> "the home position is " + pd.homePosition + ", not " + home);
                    require(pd.homeDimension != null && pd.homeDimension.equals(Level.OVERWORLD), () -> "the home dimension is " + pd.homeDimension);
                });
    }

    /**
     * The Collar Pet key (what the server does with the pet the client picked): the collar comes from the inventory
     * when it isn't in hand, and someone else's pet or a pet that's too far away is left alone. On a pet that has a
     * collar the key takes it off, and drops it if the inventory is full.
     */
    private static void collarPetKey() {
        UUID mine = UUID.randomUUID(), theirs = UUID.randomUUID(), far = UUID.randomUUID();
        new Check("collar_pet_key")
                .then(1, () -> {
                    summonTamed("wolf", mine, 98, 101, true);
                    summonTamed("wolf", far, 100, 112, true);
                    command("summon minecraft:wolf 99 -60 99 {UUID:" + snbtUuid(theirs) + ",Owner:"
                            + snbtUuid(UUID.randomUUID()) + ",Sitting:1b}");
                    require(overworld.getEntity(theirs) != null, () -> "couldn't summon someone else's wolf");
                })
                .then(2, () -> {
                    clearInventory();
                    player.getInventory().setItem(20, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR, 2));

                    EventHandler.collarPetByKey(player, entity(theirs).getId());
                    require(PetTracker.get(server).getByEntityId(theirs) == null, () -> "collared someone else's wolf");
                    EventHandler.collarPetByKey(player, entity(far).getId());
                    require(PetTracker.get(server).getByEntityId(far) == null, () -> "collared a wolf 11 blocks away");

                    EventHandler.collarPetByKey(player, entity(mine).getId());
                    require(PetTracker.get(server).getByEntityId(mine) != null, () -> "the key didn't collar the wolf");
                    require(countInInventory(net.arcana.friendsforlife.items.Items.COLLAR) == 1,
                            () -> "the collar wasn't taken from the inventory");

                    EventHandler.collarPetByKey(player, entity(mine).getId());
                    require(PetTracker.get(server).getByEntityId(mine) == null, () -> "the key didn't take the collar off");
                    require(!entity(mine).isInvulnerable(), () -> "the uncollared wolf is still invulnerable");
                    require(countInInventory(net.arcana.friendsforlife.items.Items.COLLAR) == 2,
                            () -> "the collar wasn't given back");

                    EventHandler.collarPetByKey(player, entity(mine).getId());
                    require(PetTracker.get(server).getByEntityId(mine) != null, () -> "the key didn't put the collar back on");
                    for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                        player.getInventory().setItem(i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                    }
                    EventHandler.collarPetByKey(player, entity(mine).getId());
                    require(PetTracker.get(server).getByEntityId(mine) == null, () -> "the key didn't take the collar off with a full inventory");
                    var dropped = overworld.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            player.getBoundingBox().inflate(4),
                            item -> item.getItem().getItem() == net.arcana.friendsforlife.items.Items.COLLAR);
                    require(dropped.size() == 1, () -> dropped.size() + " collars were dropped with a full inventory, not 1");
                    dropped.forEach(Entity::discard);
                    clearInventory();
                });
    }

    /** Releasing a pet from the roster: it goes wild, leaves the roster and the collar comes back. Not while downed. */
    private static void releasePet() {
        UUID wolf = UUID.randomUUID();
        new Check("release_pet")
                .then(1, () -> summonTamed("wolf", wolf, 97, 98, true))
                .then(2, () -> {
                    clearInventory();
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");

                    pd.isDowned = true;
                    PetManagement.release(player, pd.uuid);
                    require(PetTracker.get(server).get(pd.uuid) != null, () -> "released a downed pet");
                    pd.isDowned = false;

                    PetManagement.release(player, pd.uuid);
                    TamableAnimal pet = (TamableAnimal) entity(wolf);
                    require(PetTracker.get(server).get(pd.uuid) == null, () -> "the released wolf is still on the roster");
                    require(!pet.isTame(), () -> "the released wolf is still tame");
                    require(!pet.isOwnedBy(player), () -> "the released wolf still has its owner");
                    require(!pet.isInvulnerable(), () -> "the released wolf is still invulnerable");
                    require(countInInventory(net.arcana.friendsforlife.items.Items.COLLAR) == 1, () -> "the collar wasn't given back");
                    clearInventory();
                });
    }

    /**
     * Giving a pet to another player: nothing changes until they accept; declining, or someone else answering,
     * leaves the pet with its owner; accepting moves it to their roster without the old owner's home, and it stops
     * wandering around that home. 1.4.1: requests are limited to one every TRANSFER_COOLDOWN_TICKS per player (a
     * modified client could flood another player's chat), and untracking the pet cancels its request.
     */
    private static void transferPet() {
        UUID cat = UUID.randomUUID();
        ServerPlayer[] other = new ServerPlayer[1];
        PetData[] pet = new PetData[1];
        new Check("transfer_pet")
                .then(1, () -> {
                    other[0] = fakePlayer(overworld, OTHER_PLAYER_UUID, "FFLSelfTest2");
                    other[0].setPos(99.5, -60, 96.5);
                    overworld.addNewPlayer(other[0]);
                    PetManagement.onlinePlayer = (s, uuid) -> uuid.equals(PLAYER_UUID) ? player
                            : uuid.equals(OTHER_PLAYER_UUID) ? other[0] : s.getPlayerList().getPlayer(uuid);
                    summonTamed("cat", cat, 99, 97, true);
                })
                .then(2, () -> {
                    useOn(entity(cat), collarWithHome(new BlockPos(104, -60, 108)), false);
                    PetData pd = PetTracker.get(server).getByEntityId(cat);
                    require(pd != null, () -> "applying a collar didn't track the cat");
                    pet[0] = pd;

                    PetManagement.requestTransfer(player, pd.uuid, OTHER_PLAYER_UUID);
                    require(OTHER_PLAYER_UUID.equals(PetManagement.pendingTransferTo(pd.uuid)), () -> "the request wasn't made");
                    require(PLAYER_UUID.equals(pd.ownerUuid), () -> "the pet changed hands before it was accepted");
                    PetManagement.answerTransfer(player, pd.uuid, true); // not the recipient
                    require(PLAYER_UUID.equals(pd.ownerUuid), () -> "the owner accepted their own transfer");
                    PetManagement.answerTransfer(other[0], pd.uuid, false);
                    require(PLAYER_UUID.equals(pd.ownerUuid), () -> "declining a transfer gave the pet away");
                    PetManagement.answerTransfer(other[0], pd.uuid, true); // the declined request is gone
                    require(PLAYER_UUID.equals(pd.ownerUuid), () -> "accepting a declined request gave the pet away");

                    PetManagement.requestTransfer(player, pd.uuid, OTHER_PLAYER_UUID);
                    require(PetManagement.pendingTransferTo(pd.uuid) == null, () -> "a second request right after the first went through");
                    TameableWanderHelper.makeTameableWander((TamableAnimal) entity(cat)); // sent home
                })
                .then(PetManagement.TRANSFER_COOLDOWN_TICKS, () -> {
                    PetData pd = pet[0];
                    PetManagement.requestTransfer(player, pd.uuid, OTHER_PLAYER_UUID);
                    require(OTHER_PLAYER_UUID.equals(PetManagement.pendingTransferTo(pd.uuid)), () -> "a request after the cooldown wasn't made");
                    PetManagement.answerTransfer(other[0], pd.uuid, true);
                    TamableAnimal animal = (TamableAnimal) entity(cat);
                    require(OTHER_PLAYER_UUID.equals(pd.ownerUuid), () -> "the accepted pet's owner is " + pd.ownerUuid);
                    require(animal.isOwnedBy(other[0]), () -> "the cat itself didn't change owner");
                    require(OTHER_PLAYER_UUID.equals(CompatNbt.getUUID(pd.getEntityData(), "Owner")),
                            () -> "the saved snapshot (which the roster reads) still has the old owner");
                    require(pd.homePosition == null, () -> "the old owner's home came with the pet");
                    require(!wandering(animal), () -> "the given pet still wanders around the old owner's home");
                    require(animal.isInvulnerable(), () -> "the transferred pet lost its collar's invulnerability");

                    // A request is cancelled when the pet is untracked (e.g. its collar taken off, and put back on)
                    PetManagement.requestTransfer(other[0], pd.uuid, PLAYER_UUID);
                    require(PLAYER_UUID.equals(PetManagement.pendingTransferTo(pd.uuid)), () -> "the new owner's request wasn't made");
                    PetTracker.get(server).removePet(server, pd.uuid);
                    require(PetManagement.pendingTransferTo(pd.uuid) == null, () -> "untracking the pet didn't cancel its transfer request");
                })
                .then(1, () -> {
                    PetManagement.onlinePlayer = (s, uuid) -> s.getPlayerList().getPlayer(uuid);
                    overworld.removePlayerImmediately(other[0], Entity.RemovalReason.DISCARDED);
                });
    }

    /**
     * Checklist: summon a pet that's far from spawn (here in an unloaded chunk), and summon across dimensions.
     * Also checks that its old copy doesn't come back when its chunk loads again, and that the pet keeps its entity
     * UUID (which resource packs pick random skins from).
     */
    private static void summonFromUnloadedChunkAndAcrossDimensions() {
        UUID wolf = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("summon_from_unloaded_chunk")
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> summonTamed("wolf", wolf, 5000, 5000, true))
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
                    require(copies.get(0).getUUID().equals(wolf), () -> "summoning changed the pet's entity UUID");
                    command("forceload add 5000 5000"); // reload the old copy's chunk: it must be removed
                })
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> {})
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after the old chunk loaded: " + describe(copies));
                    require(copies.get(0).getUUID().equals(wolf) && copies.get(0).blockPosition().closerThan(new BlockPos(106, -60, 100), 16),
                            () -> "the old copy replaced the pet when its chunk loaded: " + describe(copies));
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
                    require(copies.get(0).level().dimension().equals(Level.NETHER), () -> "the pet is in " + CompatResourceLocation.ofKey(copies.get(0).level().dimension()));
                })
                .then(1, () -> {
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]));
                    require(pd.recreateEntity(server, Level.OVERWORLD, 108, -60, 100) != null, () -> "summoning back returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1 && copies.get(0).level().dimension().equals(Level.OVERWORLD),
                            () -> "after summoning back to the overworld: " + describe(copies));
                    require(copies.get(0).getUUID().equals(wolf), () -> "summoning across dimensions changed the pet's entity UUID");
                });
    }

    /**
     * 1.4.0: pets collared while riding something were saved without their type (Entity#save writes nothing for a
     * passenger), and summoning them made a pig. Checks a pet collared in a minecart, and a pet whose saved data has no
     * type the way 1.3.x left it (first summon after a restart, so there's no loaded entity to repair it from).
     */
    private static void collarWhileRidingAndSummon() {
        UUID wolf = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("collar_while_riding_and_summon")
                .then(1, () -> {
                    command("summon minecraft:minecart 102 -60 104 {Passengers:[{id:\"minecraft:wolf\",UUID:" + snbtUuid(wolf)
                            + ",Owner:" + snbtUuid(PLAYER_UUID) + ",Sitting:1b}]}");
                    require(entity(wolf).isPassenger(), () -> "couldn't summon a wolf riding a minecart");
                })
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the riding wolf");
                    pet[0] = pd.uuid;
                    require("minecraft:wolf".equals(CompatNbt.getString(pd.getEntityData(), "id")),
                            () -> "a pet collared while riding was saved as '" + CompatNbt.getString(pd.getEntityData(), "id") + "'");
                    require(pd.recreateEntity(server, Level.OVERWORLD, 104, -60, 104) != null, () -> "summoning returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    require(copies.get(0).getType() == EntityType.WOLF, () -> "the pet was summoned as a " + copies.get(0).getType());
                    require(!copies.get(0).isPassenger(), () -> "the summoned pet is still riding");
                    // As 1.3.x left such a pet: no type in its saved data, and its entity not loaded
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]));
                    copies.get(0).discard();
                    pd.updateEntityData(server, tag -> tag.remove("id"));
                    require(pd.getBrokenReason() == null, () -> "a pet saved without its type counts as broken: " + pd.getBrokenReason());
                    require(pd.recreateEntity(server, Level.OVERWORLD, 104, -60, 104) != null, () -> "summoning a pet saved without its type returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies of the pet saved without its type: " + describe(copies));
                    require(copies.get(0).getType() == EntityType.WOLF, () -> "a pet saved without its type was summoned as a " + copies.get(0).getType());
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]));
                    require("minecraft:wolf".equals(CompatNbt.getString(pd.getEntityData(), "id")), () -> "summoning didn't repair the saved type");
                    useOn(copies.get(0), ItemStack.EMPTY, true);
                    clearInventory();
                });
    }

    /**
     * 1.4.1: a summoned pet keeps its entity UUID, so a copy from before the summon has the same one. Whichever of two
     * entities with one UUID loads second is dropped by the game, which could be the pet: the old copy must get another
     * UUID before it joins the world (EventHandler#separateOldCopy). The pet itself must keep its own.
     */
    private static void oldCopyGetsAnotherEntityUuid() {
        UUID wolf = UUID.randomUUID();
        new Check("old_copy_gets_another_entity_uuid")
                .then(1, () -> summonTamed("wolf", wolf, 100, 106, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 106) != null, () -> "summoning returned nothing");
                    require(wolf.equals(pd.entityUuid), () -> "summoning changed the pet's entity UUID");

                    Entity oldCopy = CompatNbt.createEntity(EntityType.WOLF, overworld);
                    oldCopy.setUUID(wolf);
                    ((TrackableEntityDecorator) oldCopy).friendsforlife_setUuid(pd.uuid);
                    ((TrackableEntityDecorator) oldCopy).friendsforlife_setGeneration(pd.generation - 1);
                    EventHandler.separateOldCopy(oldCopy, server);
                    require(!wolf.equals(oldCopy.getUUID()), () -> "a copy from before the summon kept the pet's entity UUID");

                    Entity current = CompatNbt.createEntity(EntityType.WOLF, overworld);
                    current.setUUID(wolf);
                    ((TrackableEntityDecorator) current).friendsforlife_setUuid(pd.uuid);
                    ((TrackableEntityDecorator) current).friendsforlife_setGeneration(pd.generation);
                    EventHandler.separateOldCopy(current, server);
                    require(wolf.equals(current.getUUID()), () -> "the pet's current copy was given another entity UUID");

                    // The same through the world, in the order that loses the pet without it: the old copy's chunk loads
                    // first, then the pet's. (The other way round the game's own duplicate check drops the old copy.)
                    Entity pet = entity(wolf);
                    var saved = CompatNbt.saveEntity(pet);
                    pet.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    oldCopy.setUUID(wolf);
                    oldCopy.setPos(100.5, -60, 108.5);
                    overworld.addFreshEntity(oldCopy);
                    Entity reloaded = CompatNbt.createEntity(EntityType.WOLF, overworld);
                    CompatNbt.loadEntity(reloaded, saved);
                    require(wolf.equals(reloaded.getUUID()), () -> "the reloaded pet has another entity UUID");
                    require(overworld.addFreshEntity(reloaded), () -> "the pet couldn't load: an old copy that loaded first took its entity UUID");
                })
                .then(5, () -> {
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).getByEntityId(wolf));
                    List<Entity> copies = copies(pd.uuid);
                    require(copies.size() == 1 && copies.get(0).getUUID().equals(wolf),
                            () -> "after an old copy joined the world: " + describe(copies));
                    useOn(copies.get(0), ItemStack.EMPTY, true);
                    clearInventory();
                });
    }

    /**
     * 1.4.1: once a pet is untracked (here released), a copy saved before its last summon is still removed when its
     * chunk loads, instead of coming back as a second tamed pet (with its chest's items, for a donkey).
     */
    private static void oldCopiesOfUntrackedPetsAreRemoved() {
        UUID wolf = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("old_copies_of_untracked_pets_are_removed")
                .then(1, () -> command("forceload add 5000 5000"))
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> summonTamed("wolf", wolf, 5002, 5002, true))
                .then(2, () -> {
                    clearInventory();
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the far wolf");
                    pet[0] = pd.uuid;
                    command("forceload remove 5000 5000");
                })
                .when("the far wolf's chunk to unload", 600, () -> overworld.getEntity(wolf) == null, () -> {
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]));
                    // To the Nether: in the same level the game would drop the old copy for its entity UUID anyway
                    require(pd.recreateEntity(server, Level.NETHER, 2, 70, 2) != null, () -> "summoning to the Nether returned nothing");
                })
                .then(5, () -> {
                    PetManagement.release(player, pet[0]);
                    require(PetTracker.get(server).get(pet[0]) == null, () -> "releasing the wolf didn't untrack it");
                    clearInventory();
                    command("forceload add 5000 5000");
                })
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> {})
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1 && copies.get(0).level().dimension().equals(Level.NETHER),
                            () -> "after the released pet's old chunk loaded: " + describe(copies));
                    copies.get(0).discard();
                    command("forceload remove 5000 5000");
                });
    }

    /**
     * Guardian pets pick targets like any tamed pet (every tracked pet used to be kept from it); Companions don't.
     * 1.4.1: a second lethal hit on a downed pet doesn't send it home twice, and a released Guardian dies like any mob.
     */
    private static void guardianPets() {
        UUID guardian = UUID.randomUUID(), companion = UUID.randomUUID(), freed = UUID.randomUUID(), pig = UUID.randomUUID();
        PetData[] pets = new PetData[3];
        new Check("guardian_pets")
                .then(1, () -> {
                    summonTamed("wolf", guardian, 106, 106, true);
                    summonTamed("wolf", companion, 107, 106, true);
                    summonTamed("wolf", freed, 108, 106, true);
                    command("summon minecraft:pig 107 -60 108 {UUID:" + snbtUuid(pig) + "}");
                    require(overworld.getEntity(pig) != null, () -> "couldn't summon a pig");
                })
                .then(2, () -> {
                    clearInventory();
                    UUID[] mobs = {guardian, companion, freed};
                    for (int i = 0; i < 3; i++) {
                        useOn(entity(mobs[i]), collarWithHome(new BlockPos(110, -60, 106)), false);
                        pets[i] = PetTracker.get(server).getByEntityId(mobs[i]);
                        UUID mob = mobs[i];
                        require(pets[i] != null, () -> "applying a collar didn't track " + mob);
                    }
                    pets[0].trySetMode(PetData.FollowMode.GUARDIAN, entity(guardian));
                    pets[2].trySetMode(PetData.FollowMode.GUARDIAN, entity(freed));

                    var target = (net.minecraft.world.entity.LivingEntity) entity(pig);
                    require(canTarget(entity(guardian), target), () -> "a Guardian pet can't pick a target");
                    require(!canTarget(entity(companion), target), () -> "a Companion pet can pick a target");

                    command("damage " + guardian + " 1000");
                    command("damage " + guardian + " 1000"); // again in the same tick, while it's downed

                    PetManagement.release(player, pets[2].uuid);
                    require(PetTracker.get(server).get(pets[2].uuid) == null, () -> "releasing the Guardian didn't untrack it");
                    command("damage " + freed + " 1000");
                    clearInventory();
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pets[0].uuid);
                    require(copies.size() == 1, () -> copies.size() + " copies of a pet hit twice while downed: " + describe(copies));
                    Entity left = overworld.getEntity(freed);
                    require(left == null || !left.isAlive(), () -> "a released Guardian pet didn't die");
                    PetManagement.adminRemove(server, pets[0]);
                    PetManagement.adminRemove(server, pets[1]);
                    entity(pig).discard();
                });
    }

    private static boolean canTarget(Entity attacker, net.minecraft.world.entity.LivingEntity target) {
        var conditions = net.minecraft.world.entity.ai.targeting.TargetingConditions.forCombat();
        //? if >=1.21.2 {
        /*return conditions.test(overworld, (net.minecraft.world.entity.LivingEntity) attacker, target);
        *///?} else
        return conditions.test((net.minecraft.world.entity.LivingEntity) attacker, target);
    }

    /**
     * A Guardian pet that would die is downed and comes back at its home instead. 1.4.1: it's still itself there, with
     * the same entity UUID (resource packs pick random skins from it), not a second copy or another mob.
     */
    private static void downedPetRespawnsAtHomeAsItself() {
        UUID wolf = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        BlockPos home = new BlockPos(108, -60, 108);
        new Check("downed_pet_respawns_at_home_as_itself")
                .then(1, () -> summonTamed("wolf", wolf, 98, 98, true))
                .then(2, () -> {
                    useOn(entity(wolf), collarWithHome(home), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    pet[0] = pd.uuid;
                    require(pd.trySetMode(PetData.FollowMode.GUARDIAN, entity(wolf)) == PetData.FollowMode.GUARDIAN,
                            () -> "a wolf can't be set to Guardian mode");
                    require(!entity(wolf).isInvulnerable(), () -> "a Guardian pet is invulnerable");
                    command("damage " + wolf + " 1000");
                })
                .then(5, () -> {
                    PetData pd = Objects.requireNonNull(PetTracker.get(server).get(pet[0]), "the pet was untracked");
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after the pet was downed: " + describe(copies));
                    Entity respawned = copies.get(0);
                    require(respawned.getType() == EntityType.WOLF && respawned.isAlive(), () -> "the pet came back as a " + respawned.getType() + ", alive=" + respawned.isAlive());
                    require(respawned.blockPosition().closerThan(home, 6), () -> "the pet came back at " + respawned.blockPosition() + ", not at its home " + home);
                    require(respawned.getUUID().equals(wolf), () -> "the pet came back with another entity UUID");
                    require(pd.isDowned, () -> "the pet isn't marked as downed");
                });
    }

    /**
     * 1.4.0: collared Companion pets stayed invulnerable after the mod was removed, because the flag was saved. They're
     * invulnerable while the mod runs, but saved as vulnerable.
     */
    private static void collarInvulnerabilityIsNotSaved() {
        UUID wolf = UUID.randomUUID();
        new Check("collar_invulnerability_is_not_saved")
                .then(1, () -> summonTamed("wolf", wolf, 98, 102, true))
                .then(2, () -> {
                    Entity pet = entity(wolf);
                    require(!CompatNbt.getBoolean(CompatNbt.saveEntity(pet), "Invulnerable"), () -> "an uncollared wolf is saved as invulnerable");
                    useOn(pet, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    require(pet.isInvulnerable(), () -> "a collared Companion pet isn't invulnerable");
                    require(!CompatNbt.getBoolean(CompatNbt.saveEntity(pet), "Invulnerable"), () -> "a collared Companion pet is saved as invulnerable");
                    useOn(pet, ItemStack.EMPTY, true);
                    clearInventory();
                });
    }

    /** A 3x3 pool, 2 blocks deep, in the test area's ground (or the ground again) */
    private static void pool(boolean water, int x, int z) {
        command("fill " + x + " -62 " + z + " " + (x + 2) + " -61 " + (z + 2) + " minecraft:" + (water ? "water" : "grass_block"));
    }

    /**
     * 1.4.1: a nautilus could be summoned on land, where it can't move and may dry out. It goes to water nearby, or stays where
     * it is if there's none.
     */
    private static void nautilusNeedsWater() {
        UUID nautilus = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("nautilus_needs_water")
                .then(1, () -> command("summon minecraft:nautilus 108 -60 100 {UUID:" + snbtUuid(nautilus) + ",Owner:" + snbtUuid(PLAYER_UUID) + "}"))
                .then(2, () -> {
                    useOn(entity(nautilus), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(nautilus);
                    require(pd != null, () -> "applying a collar didn't track the nautilus");
                    pet[0] = pd.uuid;
                    Entity before = entity(nautilus);
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 104) == null, () -> "the nautilus could be summoned on land");
                    require(entity(nautilus) == before && !before.isRemoved(), () -> "refusing to summon the nautilus removed it");
                    pool(true, 100, 107);
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 104) != null, () -> "the nautilus couldn't be summoned near water");
                })
                .then(20, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    require(copies.get(0).isInWater(), () -> "the nautilus isn't in the water: " + describe(copies));
                    useOn(copies.get(0), ItemStack.EMPTY, true);
                    copies.get(0).discard();
                    pool(false, 100, 107);
                    clearInventory();
                });
    }

    //? if >=26.1 {
    /*/^*
     * Checklist (26.1): the nautilus, a tamable mount that's neither a horse nor goal-driven, can be collared, summoned
     * (as the ocarina does) and uncollared, keeping its saddle and armor.
     ^/
    private static void collarAndSummonNautilus() {
        UUID nautilus = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("collar_and_summon_nautilus")
                .then(1, () -> {
                    pool(true, 110, 103);
                    command("summon minecraft:nautilus 110 -60 100 {UUID:" + snbtUuid(nautilus) + ",Owner:" + snbtUuid(PLAYER_UUID)
                            + ",equipment:{saddle:{id:\"minecraft:saddle\",count:1},body:{id:\"minecraft:iron_nautilus_armor\",count:1}}}");
                    require(entity(nautilus) instanceof TamableAnimal t && t.isTame(), () -> "couldn't summon a tamed nautilus");
                })
                .then(2, () -> {
                    useOn(entity(nautilus), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(nautilus);
                    require(pd != null, () -> "applying a collar didn't track the nautilus");
                    require(entity(nautilus).isInvulnerable(), () -> "a collared Companion nautilus isn't invulnerable");
                    pet[0] = pd.uuid;
                    require(pd.recreateEntity(server, Level.OVERWORLD, 112, -60, 104) != null, () -> "summoning the nautilus returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    var summoned = (net.minecraft.world.entity.LivingEntity) copies.get(0);
                    require(summoned.getType() == net.minecraft.world.entity.EntityType.NAUTILUS, () -> "summoned a " + summoned.getType());
                    require(summoned.blockPosition().closerThan(new BlockPos(112, -60, 104), 3), () -> "summoned to " + summoned.blockPosition());
                    require(summoned.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.SADDLE).is(net.minecraft.world.item.Items.SADDLE),
                            () -> "the summoned nautilus lost its saddle");
                    require(summoned.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.BODY).is(net.minecraft.world.item.Items.IRON_NAUTILUS_ARMOR),
                            () -> "the summoned nautilus lost its armor");
                    useOn(summoned, ItemStack.EMPTY, true);
                    require(PetTracker.get(server).get(pet[0]) == null, () -> "removing the collar didn't untrack the nautilus");
                    require(!summoned.isInvulnerable(), () -> "the uncollared nautilus is still invulnerable");
                    pool(false, 110, 103);
                    clearInventory();
                });
    }
    *///?}

    //? if <1.21.10 {
    /** Vanilla Backport's nautilus is a TamableAnimal like the real one, so it needs nothing of its own */
    private static void collarAndSummonBackportedNautilus() {
        UUID nautilus = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("collar_and_summon_backported_nautilus")
                .then(1, () -> {
                    pool(true, 110, 103);
                    command("summon minecraft:nautilus 110 -60 100 {UUID:" + snbtUuid(nautilus) + ",Owner:" + snbtUuid(PLAYER_UUID)
                            + ",SaddleItem:{id:\"minecraft:saddle\"," + COUNT_ONE + "}}");
                    require(entity(nautilus) instanceof TamableAnimal t && t.isTame(), () -> "couldn't summon a tamed nautilus");
                })
                .then(2, () -> {
                    useOn(entity(nautilus), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(nautilus);
                    require(pd != null, () -> "applying a collar didn't track the nautilus");
                    pet[0] = pd.uuid;
                    require(pd.recreateEntity(server, Level.OVERWORLD, 112, -60, 104) != null, () -> "summoning the nautilus returned nothing");
                })
                .then(5, () -> {
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    Entity summoned = copies.get(0);
                    require(CompatNbt.saveEntity(summoned).contains("SaddleItem"), () -> "the summoned nautilus lost its saddle");
                    useOn(summoned, ItemStack.EMPTY, true);
                    require(PetTracker.get(server).get(pet[0]) == null, () -> "removing the collar didn't untrack the nautilus");
                    summoned.discard();
                    pool(false, 110, 103);
                    clearInventory();
                });
    }
    //?}

    //? if <1.21.10 {
    /**
     * A mob that an add-on mod makes tamable (AddonPetKind), if it's installed: only its owner can collar it, and it can
     * be summoned, given away and released.
     */
    private static void addonPet(String type, String ownerKey) {
        if (CompatNbt.entityTypeOrNull(type) == null) return;
        String name = type.substring(type.indexOf(':') + 1);
        UUID mob = UUID.randomUUID();
        ServerPlayer[] other = new ServerPlayer[1];
        PetData[] pet = new PetData[1];
        new Check("addon_pet_" + name)
                .then(1, () -> {
                    other[0] = fakePlayer(overworld, OTHER_PLAYER_UUID, "FFLSelfTest2");
                    other[0].setPos(97.5, -60, 97.5);
                    overworld.addNewPlayer(other[0]);
                    PetManagement.onlinePlayer = (s, uuid) -> uuid.equals(PLAYER_UUID) ? player
                            : uuid.equals(OTHER_PLAYER_UUID) ? other[0] : s.getPlayerList().getPlayer(uuid);
                    command("summon " + type + " 106 -60 106 {UUID:" + snbtUuid(mob) + "}");
                    useOn(entity(mob), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    require(PetTracker.get(server).getByEntityId(mob) == null, () -> "a wild " + name + " could be collared");
                    entity(mob).discard();
                })
                .then(3, () -> command("summon " + type + " 106 -60 106 {UUID:" + snbtUuid(mob) + "," + ownerKey + ":" + snbtUuid(PLAYER_UUID) + "}"))
                .then(2, () -> {
                    other[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR));
                    EventHandler.handleEntityUse(other[0], overworld, InteractionHand.MAIN_HAND, entity(mob));
                    other[0].getInventory().clearContent();
                    require(PetTracker.get(server).getByEntityId(mob) == null, () -> "another player could collar the " + name);
                    useOn(entity(mob), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(mob);
                    require(pd != null, () -> "applying a collar didn't track the " + name);
                    pet[0] = pd;
                    require(entity(mob).isInvulnerable(), () -> "the collared " + name + " isn't invulnerable");
                    require(pd.getModes().size() == 1, () -> "the " + name + ", which can't fight, has modes " + pd.getModes());
                    require(PLAYER_UUID.equals(CompatNbt.getUUID(pd.toEntry().nbt(), "Owner")), () -> "the roster isn't told who owns the " + name);
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 104) != null, () -> "summoning the " + name + " returned nothing");
                })
                .then(PetManagement.TRANSFER_COOLDOWN_TICKS, () -> {
                    PetData pd = pet[0];
                    List<Entity> copies = copies(pd.uuid);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    Entity summoned = copies.get(0);
                    require(EventHandler.isCollarablePetOf(player, summoned), () -> "the summoned " + name + " forgot its owner");
                    PetManagement.requestTransfer(player, pd.uuid, OTHER_PLAYER_UUID);
                    PetManagement.answerTransfer(other[0], pd.uuid, true);
                    require(EventHandler.isCollarablePetOf(other[0], summoned), () -> "the " + name + " itself didn't change owner");
                    require(!EventHandler.isCollarablePetOf(player, summoned), () -> "the given " + name + " is still its old owner's");
                    PetManagement.release(other[0], pd.uuid);
                    require(PetTracker.get(server).get(pd.uuid) == null, () -> "releasing the " + name + " didn't untrack it");
                    require(!EventHandler.isCollarablePetOf(other[0], summoned), () -> "the released " + name + " is still tamed");
                    require(!summoned.isInvulnerable(), () -> "the released " + name + " is still invulnerable");
                    summoned.discard();
                    clearInventory();
                })
                .then(1, () -> {
                    PetManagement.onlinePlayer = (s, uuid) -> s.getPlayerList().getPlayer(uuid);
                    overworld.removePlayerImmediately(other[0], Entity.RemovalReason.DISCARDED);
                });
    }

    /**
     * 1.4.1: the Spawn mod's hamster loads the items it carries twice, so every summon duplicated those past its second
     * slot. Summoned over and over, loaded or from its saved data, it keeps exactly what it has, where it was.
     */
    private static void hamsterItems() {
        UUID hamster = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("hamster_items")
                .then(1, () -> command("summon spawn:hamster 104 -60 104 {UUID:" + snbtUuid(hamster) + ",Sitting:1b,Owner:" + snbtUuid(PLAYER_UUID) + "}"))
                .then(2, () -> {
                    useOn(entity(hamster), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(hamster);
                    require(pd != null, () -> "applying a collar didn't track the hamster");
                    pet[0] = pd.uuid;
                    var items = ((net.minecraft.world.entity.npc.InventoryCarrier) entity(hamster)).getInventory();
                    items.setItem(0, new ItemStack(net.minecraft.world.item.Items.SAND, 10));
                    items.setItem(5, new ItemStack(net.minecraft.world.item.Items.DIRT, 11));
                    for (int i = 1; i <= 3; i++) {
                        requireHamsterItems(summon(pd.uuid, Level.OVERWORLD, 104, -60, 104), "after summon " + i);
                    }
                    entity(hamster).remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    for (int i = 1; i <= 2; i++) {
                        Entity summoned = summon(pd.uuid, Level.OVERWORLD, 104, -60, 104);
                        requireHamsterItems(summoned, "after unloading and summon " + i);
                    }
                    copies(pd.uuid).forEach(Entity::discard);
                    PetManagement.adminRemove(server, pd);
                    clearInventory();
                });
    }

    private static void requireHamsterItems(Entity hamster, String when) {
        var items = ((net.minecraft.world.entity.npc.InventoryCarrier) hamster).getInventory();
        List<String> found = new ArrayList<>();
        for (int i = 0; i < items.getContainerSize(); i++) {
            if (!items.getItem(i).isEmpty()) found.add(i + ": " + items.getItem(i));
        }
        require(found.equals(List.of("0: 10 sand", "5: 11 dirt")), () -> "the hamster has " + found + " " + when);
    }

    // --- Horse carts of Icy's Better Horses (GitHub issue #2) ---
    // The cart is an entity of its own that finds its horse by entity UUID; its chest's items are saved with the horse.

    private static final String HORSE_CART = "icys-better-horses:horse_cart";
    /** The mod gives a horse a new cart once its old one has been missing for 100 ticks */
    private static final int NEW_CART_TICKS = 140;

    /** Every loaded cart that says it belongs to this horse, in every dimension */
    private static List<Entity> carts(UUID horse) {
        List<Entity> carts = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!entity.isRemoved() && HORSE_CART.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString())
                        && horse.equals(CompatNbt.getUUID(CompatNbt.saveEntity(entity), "BhHorse"))) {
                    carts.add(entity);
                }
            }
        }
        return carts;
    }

    /** What the cart's chest screen shows, or null when the cart can't find its horse: then the screen doesn't open */
    private static net.minecraft.world.Container cargo(Entity cart) throws ReflectiveOperationException {
        return (net.minecraft.world.Container) cart.getClass().getMethod("chestContainer").invoke(cart);
    }

    private static int sandIn(Entity cart) throws ReflectiveOperationException {
        return Objects.requireNonNull(cargo(cart)).countItem(net.minecraft.world.item.Items.SAND);
    }

    /** The horse has one cart, at the horse, whose chest can be opened and has this much sand */
    private static void requireWorkingCart(UUID pet, int sand, String when) throws ReflectiveOperationException {
        List<Entity> horses = copies(pet);
        require(horses.size() == 1, () -> horses.size() + " horses " + when + ": " + describe(horses));
        Entity horse = horses.get(0);
        List<Entity> carts = carts(horse.getUUID());
        require(carts.size() == 1, () -> carts.size() + " carts " + when + ": " + describe(carts));
        Entity cart = carts.get(0);
        require(cart.level() == horse.level() && cart.distanceTo(horse) < 8,
                () -> "the cart isn't at its horse " + when + ": " + describe(List.of(horse, cart)));
        require(cargo(cart) != null, () -> "the cart's chest can't be opened " + when);
        int found = sandIn(cart);
        require(found == sand, () -> "the cart has " + found + " sand instead of " + sand + " " + when);
        if (player.level() == cart.level()) {
            player.setPos(cart.getX(), cart.getY(), cart.getZ() + 2);
            boolean staysOpen = (boolean) cart.getClass().getMethod("mayKeepMenuOpen", net.minecraft.world.entity.player.Player.class)
                    .invoke(cart, player);
            player.setPos(100.5, -60, 100.5);
            require(staysOpen, () -> "the cart's chest screen would close " + when);
        }
    }

    private static void summonCartHorse(UUID horse, int x, int z) {
        command("summon minecraft:horse " + x + " -60 " + z + " {UUID:" + snbtUuid(horse) + ",Owner:" + snbtUuid(PLAYER_UUID)
                + ",Tame:1b,BH_Gear:[{Slot:3b,id:\"icys-better-horses:horse_cart_gear\"," + COUNT_ONE + "}]}");
        require(overworld.getEntity(horse) != null, () -> "couldn't summon the horse");
    }

    /** Puts a chest on the cart the way a player does, 64 sand in it and a collar on the horse */
    private static UUID loadCartAndCollar(UUID horse) throws ReflectiveOperationException {
        Entity cart = carts(horse).get(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.CHEST));
        cart.interactAt(player, net.minecraft.world.phys.Vec3.ZERO, InteractionHand.MAIN_HAND);
        clearInventory();
        require(CompatNbt.saveEntity(entity(horse)).toString().contains("BH_CartChestOn:1b"), () -> "couldn't put a chest on the cart");
        cargo(cart).setItem(0, new ItemStack(net.minecraft.world.item.Items.SAND, 64));
        useOn(entity(horse), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
        PetData pd = PetTracker.get(server).getByEntityId(horse);
        require(pd != null, () -> "applying a collar didn't track the horse");
        return pd.uuid;
    }

    private static void removeCartHorse(UUID pet) {
        PetData pd = PetTracker.get(server).get(pet);
        for (Entity horse : copies(pet)) {
            carts(horse.getUUID()).forEach(Entity::discard);
        }
        if (pd != null) PetManagement.adminRemove(server, pd);
        clearInventory();
    }

    /**
     * A horse summoned with its cart loaded: the cart follows, its chest still opens (it was orphaned when summoning
     * changed the horse's entity UUID, before 1.4.1), and items taken out don't come back (1.4.0). Then to the Nether
     * and back, where the cart can't follow and the mod gives the horse another one.
     */
    private static void horseCart() {
        UUID horse = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("horse_cart")
                .then(1, () -> summonCartHorse(horse, 108, 98))
                .when("the horse to get its cart", 200, () -> carts(horse).size() == 1, () -> pet[0] = loadCartAndCollar(horse))
                .then(5, () -> {
                    requireWorkingCart(pet[0], 64, "before summoning");
                    require(summon(pet[0], Level.OVERWORLD, 100, -60, 104) != null, () -> "summoning returned nothing");
                })
                .then(5, () -> requireWorkingCart(pet[0], 64, "right after summoning"))
                .then(NEW_CART_TICKS, () -> {
                    requireWorkingCart(pet[0], 64, "a while after summoning");
                    cargo(carts(horse).get(0)).clearContent();
                    require(summon(pet[0], Level.OVERWORLD, 108, -60, 98) != null, () -> "summoning returned nothing");
                })
                .then(5, () -> requireWorkingCart(pet[0], 0, "after summoning with the chest emptied"))
                .then(1, () -> {
                    cargo(carts(horse).get(0)).setItem(0, new ItemStack(net.minecraft.world.item.Items.SAND, 32));
                    require(summon(pet[0], Level.NETHER, 0, 70, 0) != null, () -> "summoning to the Nether returned nothing");
                })
                .then(NEW_CART_TICKS, () -> {
                    requireWorkingCart(pet[0], 32, "after summoning to the Nether");
                    require(summon(pet[0], Level.OVERWORLD, 108, -60, 98) != null, () -> "summoning back returned nothing");
                })
                .then(NEW_CART_TICKS, () -> {
                    requireWorkingCart(pet[0], 32, "after summoning back from the Nether");
                    removeCartHorse(pet[0]);
                });
    }

    /**
     * A horse summoned while it and its cart are in an unloaded chunk: it gets another cart with the same items, and the
     * old one is gone once the horse and the old cart's chunk are loaded in the same dimension.
     */
    private static void horseCartLeftInUnloadedChunk(String name, net.minecraft.resources.ResourceKey<Level> target) {
        UUID horse = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        new Check("horse_cart_left_in_unloaded_chunk_" + name)
                .then(1, () -> command("forceload add 5000 5000"))
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> summonCartHorse(horse, 5004, 5004))
                .when("the horse to get its cart", 200, () -> carts(horse).size() == 1, () -> pet[0] = loadCartAndCollar(horse))
                .then(5, () -> command("forceload remove 5000 5000"))
                .when("the far chunk to unload", 600, () -> overworld.getEntity(horse) == null && carts(horse).isEmpty(),
                        () -> require(summon(pet[0], target, target == Level.NETHER ? 0 : 108, target == Level.NETHER ? 70 : -60,
                                target == Level.NETHER ? 0 : 98) != null, () -> "summoning returned nothing"))
                .then(NEW_CART_TICKS, () -> {
                    requireWorkingCart(pet[0], 64, "after summoning");
                    command("forceload add 5000 5000");
                })
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> {})
                .then(NEW_CART_TICKS, () -> {
                    // Known limitation: the mod only removes the old cart once it finds its horse in the same dimension.
                    // Until then it stays behind, but only as an empty shell: the items are with the horse
                    for (Entity cart : carts(horse)) {
                        if (cart.level().dimension() == target) continue; // counted below
                        require(cargo(cart) == null, () -> "the old cart left in the other dimension can still be opened");
                        log("INFO horse_cart_left_in_unloaded_chunk_" + name + ": an empty cart stayed behind");
                    }
                    if (target == Level.OVERWORLD) requireWorkingCart(pet[0], 64, "after the old cart's chunk loaded");
                    require(summon(pet[0], Level.OVERWORLD, 5004, -60, 5000) != null, () -> "summoning to the old cart returned nothing");
                })
                .then(NEW_CART_TICKS, () -> requireWorkingCart(pet[0], 64, "after summoning to where the old cart was"))
                .then(1, () -> {
                    removeCartHorse(pet[0]);
                    command("forceload remove 5000 5000");
                });
    }

    private static Entity summon(UUID pet, net.minecraft.resources.ResourceKey<Level> level, int x, int y, int z) {
        return Objects.requireNonNull(PetTracker.get(server).get(pet)).recreateEntity(server, level, x, y, z);
    }
    //?}

    //? if >=1.21 {
    /*private static final String COUNT_ONE = "count:1";
    *///?} else
    private static final String COUNT_ONE = "Count:1b";

    /**
     * The happy ghast, which has no owner in the game: the first player to put a harness on it claims it and only they
     * can collar it, even if someone else swaps the harness. It
     * can be summoned (not onto the player: it's 4 blocks wide), given away and uncollared, keeping its harness.
     */
    private static void happyGhast() {
        UUID ghast = UUID.randomUUID(), rider = UUID.randomUUID();
        ServerPlayer[] other = new ServerPlayer[1];
        PetData[] pet = new PetData[1];
        new Check("happy_ghast")
                .then(1, () -> {
                    other[0] = fakePlayer(overworld, OTHER_PLAYER_UUID, "FFLSelfTest2");
                    other[0].setPos(97.5, -60, 97.5);
                    overworld.addNewPlayer(other[0]);
                    PetManagement.onlinePlayer = (s, uuid) -> uuid.equals(PLAYER_UUID) ? player
                            : uuid.equals(OTHER_PLAYER_UUID) ? other[0] : s.getPlayerList().getPlayer(uuid);
                    String harness = "{id:\"minecraft:white_harness\"," + COUNT_ONE + "}";
                    //? if >=1.21.10 {
                    /*String equipment = "equipment:{body:" + harness + "}";
                    *///?} else
                    String equipment = "ArmorItems:[{},{}," + harness + ",{}]";
                    command("summon minecraft:happy_ghast 106 -56 106 {UUID:" + snbtUuid(ghast) + "," + equipment + "}");
                    require(hasHarness(entity(ghast)), () -> "couldn't summon a happy ghast with a harness");
                    require(entity(ghast) instanceof HappyGhastDecorator, () -> "the happy ghast mixin wasn't applied to " + entity(ghast).getClass());
                    // Harnessed by nobody known (e.g. a dispenser): no one can take it with a collar
                    useOn(entity(ghast), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    require(PetTracker.get(server).getByEntityId(ghast) == null, () -> "an unclaimed happy ghast could be collared");
                    interact(player, entity(ghast), new ItemStack(net.minecraft.world.item.Items.SHEARS));
                    require(!hasHarness(entity(ghast)), () -> "the harness couldn't be sheared off");
                })
                .then(3, () -> {
                    interact(player, entity(ghast), whiteHarness());
                    require(hasHarness(entity(ghast)), () -> "the harness couldn't be put on");
                })
                .then(3, () -> {
                    require(PLAYER_UUID.equals(claimant(ghast)), () -> "putting the harness on didn't claim the happy ghast: " + claimant(ghast));
                    interact(other[0], entity(ghast), new ItemStack(net.minecraft.world.item.Items.SHEARS));
                    require(!hasHarness(entity(ghast)), () -> "another player couldn't shear the harness off");
                })
                .then(3, () -> interact(other[0], entity(ghast), whiteHarness()))
                .then(3, () -> {
                    require(hasHarness(entity(ghast)), () -> "another player couldn't put a harness on");
                    require(PLAYER_UUID.equals(claimant(ghast)), () -> "another player took the claim by swapping the harness: " + claimant(ghast));
                    other[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR));
                    EventHandler.handleEntityUse(other[0], overworld, InteractionHand.MAIN_HAND, entity(ghast));
                    EventHandler.collarPetByKey(other[0], entity(ghast).getId());
                    require(PetTracker.get(server).getByEntityId(ghast) == null, () -> "another player collared a claimed happy ghast");
                    other[0].getInventory().clearContent();
                })
                .then(2, () -> {
                    Entity entity = entity(ghast);
                    require(!entity.isInvulnerable(), () -> "an uncollared happy ghast is invulnerable");
                    useOn(entity, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(ghast);
                    require(pd != null, () -> "applying a collar didn't track the happy ghast");
                    pet[0] = pd;
                    require(PLAYER_UUID.equals(pd.ownerUuid), () -> "the collared happy ghast's owner is " + pd.ownerUuid);
                    require(entity.isInvulnerable(), () -> "a collared happy ghast isn't invulnerable");
                    require(PLAYER_UUID.equals(CompatNbt.getUUID(pd.toEntry().nbt(), "Owner")), () -> "the roster isn't told who owns the happy ghast");
                    require(pd.getModes().size() == 1, () -> "a happy ghast, which can't fight, has modes " + pd.getModes());
                    require(EventHandler.isCollarablePetOf(player, entity), () -> "the happy ghast isn't its owner's");
                    require(!EventHandler.isCollarablePetOf(other[0], entity), () -> "another player can take a collared happy ghast");
                    other[0].setShiftKeyDown(true);
                    EventHandler.handleEntityUse(other[0], overworld, InteractionHand.MAIN_HAND, entity);
                    other[0].setShiftKeyDown(false);
                    require(PetTracker.get(server).get(pd.uuid) == pd, () -> "another player took the happy ghast's collar off");
                    // A pig as the rider: the loaders' fake players can't ride
                    command("summon minecraft:pig 106 -52 106 {UUID:" + snbtUuid(rider) + "}");
                    var pig = (net.minecraft.world.entity.LivingEntity) entity(rider);
                    pig.startRiding(entity);
                    require(entity.hasPassenger(pig), () -> "a pig couldn't ride the happy ghast");
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 100) == null, () -> "a ridden happy ghast could be summoned");
                    pd.homePosition = new BlockPos(100, -60, 100);
                    pd.homeDimension = Level.OVERWORLD;
                    require(net.arcana.friendsforlife.items.OcarinaItem.sendHome(server, pd, PLAYER_UUID, Level.OVERWORLD) == null,
                            () -> "a ridden happy ghast could be sent home");
                    require(entity(ghast) == entity && entity.hasPassenger(pig), () -> "refusing to summon the happy ghast dropped its rider");
                    pig.discard();
                    // Standing on it isn't riding it, but they'd fall all the same
                    other[0].setPos(entity.getX() + entity.getBbWidth() / 2, entity.getBoundingBox().maxY, entity.getZ()); // on its edge
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 100) == null, () -> "a happy ghast with a player standing on it could be summoned");
                    require(entity(ghast) == entity, () -> "refusing to summon the happy ghast removed it");
                    other[0].setPos(97.5, -60, 97.5);
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 100) != null, () -> "summoning the happy ghast returned nothing");
                    List<Entity> copies = copies(pd.uuid);
                    require(copies.size() == 1, () -> copies.size() + " copies after summoning: " + describe(copies));
                    Entity summoned = copies.get(0);
                    require(summoned.blockPosition().closerThan(new BlockPos(100, -60, 100), 9), () -> "summoned to " + summoned.blockPosition());
                    require(!summoned.getBoundingBox().intersects(player.getBoundingBox()), () -> "the happy ghast was summoned onto the player");
                    require(overworld.noCollision(summoned), () -> "the happy ghast was summoned into blocks");
                })
                .then(PetManagement.TRANSFER_COOLDOWN_TICKS, () -> {
                    PetData pd = pet[0];
                    List<Entity> copies = copies(pd.uuid);
                    require(copies.size() == 1, () -> copies.size() + " copies some time after summoning: " + describe(copies));
                    Entity summoned = copies.get(0);
                    require(hasHarness(summoned), () -> "the summoned happy ghast lost its harness");
                    require(summoned.isInvulnerable(), () -> "the summoned happy ghast isn't invulnerable");

                    PetManagement.requestTransfer(player, pd.uuid, OTHER_PLAYER_UUID);
                    PetManagement.answerTransfer(other[0], pd.uuid, true);
                    require(OTHER_PLAYER_UUID.equals(CompatNbt.getUUID(pd.toEntry().nbt(), "Owner")), () -> "giving the happy ghast away didn't change its owner");
                    require(!EventHandler.isCollarablePetOf(player, summoned), () -> "the given happy ghast is still its old owner's");
                    PetManagement.release(other[0], pd.uuid);
                    require(PetTracker.get(server).get(pd.uuid) == null, () -> "releasing the happy ghast didn't untrack it");
                    require(!summoned.isInvulnerable(), () -> "the released happy ghast is still invulnerable");

                    // Free again, but a collar alone still doesn't take it
                    require(((HappyGhastDecorator) summoned).friendsforlife_state().claimant == null, () -> "the released happy ghast is still claimed");
                    useOn(summoned, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    require(PetTracker.get(server).get(pd.uuid) == null, () -> "a released happy ghast could be collared without claiming it");
                    // Its owner sneaking with an empty hand takes the collar off, and it stays claimed
                    ((HappyGhastDecorator) summoned).friendsforlife_state().claimant = PLAYER_UUID;
                    useOn(summoned, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    require(PetTracker.get(server).get(pd.uuid) != null, () -> "a claimed happy ghast couldn't be collared again");
                    clearInventory();
                    useOn(summoned, ItemStack.EMPTY, true);
                    require(PetTracker.get(server).get(pd.uuid) == null, () -> "removing the collar didn't untrack the happy ghast");
                    require(countInInventory(net.arcana.friendsforlife.items.Items.COLLAR) == 1, () -> "the collar wasn't given back");
                    require(PLAYER_UUID.equals(((HappyGhastDecorator) summoned).friendsforlife_state().claimant), () -> "taking the collar off ended the claim");
                    summoned.discard();
                    clearInventory();
                })
                .then(1, () -> {
                    PetManagement.onlinePlayer = (s, uuid) -> s.getPlayerList().getPlayer(uuid);
                    overworld.removePlayerImmediately(other[0], Entity.RemovalReason.DISCARDED);
                });
    }

    /** A real click: every mod's listeners, then (if they pass) the game's own handling, as the loaders do */
    private static void interact(ServerPlayer by, Entity entity, ItemStack stack) {
        by.setItemInHand(InteractionHand.MAIN_HAND, stack);
        // Fabric's network handler calls the event; NeoForge's is in interactOn
        boolean handled = false;
        //? if fabric {
        handled = net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker()
                .interact(by, entity.level(), InteractionHand.MAIN_HAND, entity, null) != net.minecraft.world.InteractionResult.PASS;
        //?}
        if (!handled) {
            //? if >=26.1 {
            /*by.interactOn(entity, InteractionHand.MAIN_HAND, entity.position());
            *///?} else
            by.interactOn(entity, InteractionHand.MAIN_HAND);
        }
        by.getInventory().clearContent();
    }

    private static ItemStack whiteHarness() {
        Item harness = BuiltInRegistries.ITEM.stream()
                .filter(item -> BuiltInRegistries.ITEM.getKey(item).toString().equals("minecraft:white_harness")).findFirst().orElseThrow();
        return new ItemStack(harness);
    }

    private static UUID claimant(UUID ghast) {
        return ((HappyGhastDecorator) entity(ghast)).friendsforlife_state().claimant;
    }

    private static boolean hasHarness(Entity entity) {
        return CompatNbt.saveEntity(entity).toString().contains("minecraft:white_harness");
    }

    /** A pet that's being ridden can't be summoned or sent home, whatever it is; once its rider is off, it can */
    private static void riddenPetsStay() {
        UUID horse = UUID.randomUUID(), rider = UUID.randomUUID();
        new Check("ridden_pets_stay")
                .then(1, () -> {
                    command("summon minecraft:horse 106 -60 100 {UUID:" + snbtUuid(horse) + ",Owner:" + snbtUuid(PLAYER_UUID) + ",Tame:1b}");
                    command("summon minecraft:pig 106 -58 100 {UUID:" + snbtUuid(rider) + "}");
                })
                .then(2, () -> {
                    Entity entity = entity(horse), pig = entity(rider);
                    useOn(entity, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(horse);
                    require(pd != null, () -> "applying a collar didn't track the horse");
                    pig.startRiding(entity);
                    require(entity.hasPassenger(pig), () -> "a pig couldn't ride the horse");
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 104) == null, () -> "a ridden horse could be summoned");
                    pd.homePosition = new BlockPos(100, -60, 104);
                    pd.homeDimension = Level.OVERWORLD;
                    require(net.arcana.friendsforlife.items.OcarinaItem.sendHome(server, pd, PLAYER_UUID, Level.OVERWORLD) == null,
                            () -> "a ridden horse could be sent home");
                    require(entity(horse) == entity && entity.hasPassenger(pig), () -> "refusing to summon the horse dropped its rider");
                    pig.stopRiding();
                    require(pd.recreateEntity(server, Level.OVERWORLD, 100, -60, 104) != null, () -> "the horse couldn't be summoned once its rider was off");
                    pig.discard();
                    Entity summoned = entity(horse);
                    useOn(summoned, ItemStack.EMPTY, true);
                    summoned.discard();
                    clearInventory();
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
            require(result == 1, () -> "/listpets returned " + result);
            var other = server.getCommands().getDispatcher().getRoot().getChild("listpets").getChild("player");
            require(!other.canUse(player.createCommandSourceStack()), () -> "a player who isn't an operator can list someone else's pets");
            require(other.canUse(server.createCommandSourceStack()), () -> "the server can't list a player's pets");
        });
    }

    /** 1.4.1: every client was sent every player's pets, with their positions */
    private static void petListOnlyHasOwnPets() {
        UUID wolf = UUID.randomUUID();
        new Check("pet_list_only_has_own_pets")
                .then(1, () -> summonTamed("wolf", wolf, 118, 118, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    require(PetTracker.toEntries(server, player.getUUID()).pets().stream().anyMatch(pet -> pet.uuid().equals(pd.uuid)),
                            () -> "the owner's list doesn't have their pet");
                    require(PetTracker.toEntries(server, UUID.randomUUID()).pets().isEmpty(),
                            () -> "a player without pets is sent someone else's");
                    PetManagement.adminRemove(server, pd);
                });
    }

    /**
     * 1.4.1: a Guardian pet downed while its owner is offline crashed the server (the "retreated" message needs the
     * owner). With no home of its own and none for an offline owner, it goes to the world spawn.
     */
    private static void guardianDownedWhileOwnerOffline() {
        UUID wolf = UUID.randomUUID();
        UUID[] pet = new UUID[1];
        BlockPos[] spawn = new BlockPos[1];
        new Check("guardian_downed_while_owner_offline")
                .then(1, () -> summonTamed("wolf", wolf, 96, 104, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false); // no home
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    pet[0] = pd.uuid;
                    require(pd.trySetMode(PetData.FollowMode.GUARDIAN, entity(wolf)) == PetData.FollowMode.GUARDIAN,
                            () -> "a wolf can't be set to Guardian mode");
                    // Owned by someone who isn't online: TamableAnimal#getOwner finds nobody
                    command("data merge entity " + wolf + " {Owner:" + snbtUuid(UUID.randomUUID()) + "}");
                    require(((TamableAnimal) entity(wolf)).getOwner() == null, () -> "the wolf's owner is still found");
                    //? if >=1.21.10 {
                    /*spawn[0] = overworld.getRespawnData().pos();
                    *///?} else {
                    spawn[0] = overworld.getSharedSpawnPos();
                    //?}
                    command("forceload add " + spawn[0].getX() + " " + spawn[0].getZ());
                })
                .then(2, () -> command("damage " + wolf + " 1000"))
                .then(5, () -> {
                    PetData pd = PetTracker.get(server).get(pet[0]);
                    require(pd != null, () -> "the pet was untracked");
                    require(pd.isDowned, () -> "the pet wasn't downed (the damage handler failed with its owner offline)");
                    List<Entity> copies = copies(pet[0]);
                    require(copies.size() == 1, () -> copies.size() + " copies after the pet was downed: " + describe(copies));
                    require(copies.get(0).blockPosition().closerThan(spawn[0], 8),
                            () -> "the pet went to " + copies.get(0).blockPosition() + ", not the world spawn " + spawn[0]);
                    command("forceload remove " + spawn[0].getX() + " " + spawn[0].getZ());
                    PetManagement.adminRemove(server, pd);
                });
    }

    /** 1.4.1: a saved name that isn't valid JSON (e.g. from Cozy's Improved Wolves) crashed the roster on 1.20.1 and 1.21.1 */
    private static void unreadablePetNames() {
        new Check("unreadable_pet_names").then(1, () -> {
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            tag.putString("CustomName", "\"Rex\"");
            require("Rex".equals(CompatNbt.getCustomName(tag)), () -> "a JSON name reads as " + CompatNbt.getCustomName(tag));
            for (String broken : List.of("{\"text\":\"Rex\"", "Rex the {Great}", "[unclosed")) {
                tag.putString("CustomName", broken);
                String name = CompatNbt.getCustomName(tag); // threw before
                require(name != null && !name.isBlank(), () -> "the unreadable name '" + broken + "' reads as " + name);
            }
            // A client connected to a dedicated server has no server to read names with (1.21.1 showed "Rex" in quotes)
            MinecraftServer running = net.arcana.friendsforlife.util.ServerContext.getServer();
            net.arcana.friendsforlife.util.ServerContext.setServer(null);
            try {
                tag.putString("CustomName", "\"Rex\"");
                String name = CompatNbt.getCustomName(tag);
                require("Rex".equals(name), () -> "without a server, a JSON name reads as " + name);
            } finally {
                net.arcana.friendsforlife.util.ServerContext.setServer(running);
            }
        });
    }

    /**
     * 1.4.1: a pet sent home went back to its owner as soon as anything stood it up (e.g. a wolf being hurt), and lost
     * its wandering when its chunk reloaded. Also: stopping the wandering removed the mob's own stroll goal too.
     */
    private static void sentHomeStaysHome() {
        UUID wolf = UUID.randomUUID();
        new Check("sent_home_stays_home")
                .then(1, () -> summonTamed("wolf", wolf, 110, 110, true))
                .then(2, () -> {
                    TamableAnimal pet = (TamableAnimal) entity(wolf);
                    useOn(pet, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    require(PetTracker.get(server).getByEntityId(wolf) != null, () -> "applying a collar didn't track the wolf");
                    int ownStrollGoals = strollGoals(pet, false);
                    require(ownStrollGoals > 0, () -> "a wolf has no stroll goal of its own to check");

                    TameableWanderHelper.makeTameableWander(pet); // what sending it home does
                    require(wandering(pet) && strollGoals(pet, true) == 1, () -> "sending the wolf home didn't make it wander");
                    TameableWanderHelper.makeTameableWander(pet);
                    require(strollGoals(pet, true) == 1, () -> "sending it home twice added a second stroll goal");

                    pet.setOrderedToSit(false); // e.g. Wolf#hurt
                    require(wandering(pet), () -> "standing the wolf up ended its stay at home");

                    // As if its chunk reloaded: a new mob from its saved data
                    Entity reloaded = CompatNbt.createEntity(EntityType.WOLF, overworld);
                    CompatNbt.loadEntity(reloaded, CompatNbt.saveEntity(pet));
                    require(wandering((TamableAnimal) reloaded), () -> "the reloaded wolf forgot it was sent home");
                    require(strollGoals((TamableAnimal) reloaded, true) == 1, () -> "the reloaded wolf doesn't wander around its home");

                    pet.setOrderedToSit(true); // telling it to sit ends its stay at home
                    require(!wandering(pet), () -> "telling the wolf to sit didn't end its stay at home");

                    TameableWanderHelper.makeTameableWander(pet);
                    TameableWanderHelper.stopWandering(pet); // e.g. summoned back
                    require(strollGoals(pet, true) == 0, () -> "the home stroll goal is still there");
                    require(strollGoals(pet, false) == ownStrollGoals, () -> "the wolf lost its own stroll goal");
                    useOn(pet, ItemStack.EMPTY, true);
                    clearInventory();
                });
    }

    private static boolean wandering(TamableAnimal pet) {
        return ((net.arcana.friendsforlife.accessors.TameableEntityDecorator) pet).friendsforlife_isForceWander();
    }

    /** The mob's stroll goals: the one added for wandering around home, or its own (e.g. a wolf's) */
    private static int strollGoals(TamableAnimal pet, boolean home) {
        return (int) ((net.arcana.friendsforlife.accessors.MobEntityAccessor) pet).friendsforlife_getGoalSelector()
                .getAvailableGoals().stream()
                .filter(goal -> goal.getGoal() instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal)
                .filter(goal -> goal.getGoal().getClass().getSimpleName().equals("HomeStrollGoal") == home)
                .count();
    }

    /**
     * 1.4.1: a pet wandering around its owner's home while the owner was offline crashed the server on 1.21.10 and 26.1
     * (the Guardian fix sends a pet downed while its owner is away home to wander). Also: a pet sent home that's told
     * to sit and stood up again follows its owner, instead of strolling off on its own.
     */
    private static void homeWanderWithOwnerOffline() {
        UUID wolf = UUID.randomUUID();
        new Check("home_wander_with_owner_offline")
                .then(1, () -> summonTamed("wolf", wolf, 96, 96, true))
                .then(2, () -> {
                    TamableAnimal pet = (TamableAnimal) entity(wolf);
                    useOn(pet, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false); // no home of its own
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    command("data merge entity " + wolf + " {Owner:" + snbtUuid(UUID.randomUUID()) + "}");
                    require(pet.getOwner() == null, () -> "the wolf's owner is still found");

                    TameableWanderHelper.makeTameableWander(pet);
                    var goal = homeStrollGoal(pet);
                    goal.trigger();
                    goal.canUse(); // picks a spot near the owner's home: crashed with the owner offline

                    pet.setOrderedToSit(true);
                    pet.setOrderedToSit(false);
                    goal.trigger();
                    require(!goal.canUse(), () -> "a pet told to sit and stood up again still strolls instead of following");
                    PetManagement.adminRemove(server, pd);
                });
    }

    private static net.minecraft.world.entity.ai.goal.RandomStrollGoal homeStrollGoal(TamableAnimal pet) {
        return ((net.arcana.friendsforlife.accessors.MobEntityAccessor) pet).friendsforlife_getGoalSelector()
                .getAvailableGoals().stream()
                .map(net.minecraft.world.entity.ai.goal.WrappedGoal::getGoal)
                .filter(goal -> goal.getClass().getSimpleName().equals("HomeStrollGoal"))
                .map(goal -> (net.minecraft.world.entity.ai.goal.RandomStrollGoal) goal)
                .findFirst()
                .orElseThrow(() -> new AssertionError("the pet has no home stroll goal"));
    }

    /** 1.4.1: the summon, mode and home packets only act on the sender's own pets (they name pets by UUID) */
    private static void packetsOnlyForOwnPets() {
        UUID wolf = UUID.randomUUID();
        new Check("packets_only_for_own_pets")
                .then(1, () -> summonTamed("wolf", wolf, 110, 96, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    ServerPlayer stranger = fakePlayer(overworld, UUID.randomUUID(), "FFLSelfTest3");
                    require(net.arcana.friendsforlife.Net.ownedPet(player, pd.uuid) == pd, () -> "the owner's packets can't name their own pet");
                    require(net.arcana.friendsforlife.Net.ownedPet(stranger, pd.uuid) == null, () -> "another player's packets can name the pet");
                    useOn(entity(wolf), ItemStack.EMPTY, true);
                    clearInventory();
                });
    }

    /** 1.4.1: on Fabric only tameable pets were saved when they unloaded, not horses, donkeys or llamas */
    private static void horseSavedWhenUnloaded() {
        UUID donkey = UUID.randomUUID();
        new Check("horse_saved_when_unloaded")
                .then(1, () -> command("summon minecraft:donkey 110 -60 104 {UUID:" + snbtUuid(donkey) + ",Owner:"
                        + snbtUuid(PLAYER_UUID) + ",Tame:1b,ChestedHorse:1b}"))
                .then(2, () -> {
                    useOn(entity(donkey), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(donkey);
                    require(pd != null, () -> "applying a collar didn't track the donkey");
                    command("item replace entity " + donkey + " horse.0 with minecraft:sand 64");
                    require(!pd.getEntityData().toString().contains("minecraft:sand"), () -> "the snapshot already had the sand");
                    entity(donkey).remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    require(pd.getEntityData().toString().contains("minecraft:sand"), () -> "the donkey wasn't saved when it unloaded");
                    PetManagement.adminRemove(server, pd);
                    clearInventory();
                });
    }

    /** 1.4.1: the Ocarina sent a pet home in the player's dimension instead of its home's */
    private static void ocarinaSendsPetsToTheirHomesDimension() {
        UUID wolf = UUID.randomUUID();
        new Check("ocarina_sends_pets_to_their_homes_dimension")
                .then(1, () -> summonTamed("wolf", wolf, 96, 100, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    PetData pd = PetTracker.get(server).getByEntityId(wolf);
                    require(pd != null, () -> "applying a collar didn't track the wolf");
                    pd.homePosition = new BlockPos(4, 70, 4);
                    pd.homeDimension = Level.NETHER;
                    Entity sent = net.arcana.friendsforlife.items.OcarinaItem.sendHome(server, pd, PLAYER_UUID, Level.OVERWORLD);
                    require(sent != null && sent.level().dimension().equals(Level.NETHER),
                            () -> "the pet was sent to " + (sent == null ? "nowhere" : CompatResourceLocation.ofKey(sent.level().dimension())));
                    PetManagement.adminRemove(server, pd);
                    clearInventory();
                });
    }

    /** 1.4.1: mobs in friendsforlife:uncollarable (parrots, by the smoke test's data pack) can't be collared */
    private static void uncollarableTag() {
        UUID parrot = UUID.randomUUID();
        new Check("uncollarable_tag")
                .then(1, () -> summonTamed("parrot", parrot, 106, 96, true))
                .then(2, () -> {
                    Entity bird = entity(parrot);
                    require(net.arcana.friendsforlife.Tags.isUncollarable(bird), () -> "parrots aren't in the tag: the smoke test's data pack didn't load");
                    require(!EventHandler.isCollarablePetOf(player, bird), () -> "the Collar Pet key would pick an uncollarable parrot");
                    clearInventory();
                    useOn(bird, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    require(PetTracker.get(server).getByEntityId(parrot) == null, () -> "collared an uncollarable parrot");
                    require(!player.getMainHandItem().isEmpty(), () -> "the collar was used up on an uncollarable parrot");
                    clearInventory();
                    player.getInventory().setItem(20, new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR));
                    EventHandler.collarPetByKey(player, bird.getId());
                    require(PetTracker.get(server).getByEntityId(parrot) == null, () -> "the Collar Pet key collared an uncollarable parrot");
                    clearInventory();
                });
    }

    /** 1.4.1: /friendsforlife pets|untrack|release|remove, for operators only */
    private static void adminCommandsOnLoadedPets() {
        UUID untracked = UUID.randomUUID(), released = UUID.randomUUID(), removed = UUID.randomUUID();
        PetData[] pets = new PetData[3];
        new Check("admin_commands_on_loaded_pets")
                .then(1, () -> {
                    summonTamed("wolf", untracked, 96, 110, true);
                    summonTamed("cat", released, 98, 110, true);
                    summonTamed("wolf", removed, 100, 110, true);
                })
                .then(2, () -> {
                    UUID[] mobs = {untracked, released, removed};
                    for (int i = 0; i < 3; i++) {
                        useOn(entity(mobs[i]), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                        pets[i] = PetTracker.get(server).getByEntityId(mobs[i]);
                        UUID mob = mobs[i];
                        require(pets[i] != null, () -> "applying a collar didn't track " + mob);
                    }
                    var root = server.getCommands().getDispatcher().getRoot().getChild("friendsforlife");
                    for (String name : List.of("pets", "untrack", "release", "remove")) {
                        require(root.getChild(name) != null, () -> "/friendsforlife " + name + " isn't registered");
                        require(!root.getChild(name).canUse(player.createCommandSourceStack()), () -> "a player who isn't an operator can use /friendsforlife " + name);
                        require(root.getChild(name).canUse(server.createCommandSourceStack()), () -> "the server can't use /friendsforlife " + name);
                    }
                    int listed = adminCommand("friendsforlife pets FFLSelfTest");
                    int owned = PetTracker.getAllForPlayer(player).size();
                    require(listed == owned, () -> "/friendsforlife pets FFLSelfTest listed " + listed + " pets, not " + owned);
                    require(adminCommand("friendsforlife untrack " + UUID.randomUUID()) == 0, () -> "untracking an unknown pet succeeded");

                    require(adminCommand("friendsforlife untrack " + pets[0].uuid) == 1, () -> "untrack failed");
                    TamableAnimal a = (TamableAnimal) entity(untracked);
                    require(PetTracker.get(server).get(pets[0].uuid) == null, () -> "the untracked pet is still tracked");
                    require(a.isAlive() && a.isOwnedBy(player), () -> "untracking changed the mob (alive=" + a.isAlive() + ")");
                    require(!a.isInvulnerable(), () -> "the untracked pet is still invulnerable");

                    require(adminCommand("friendsforlife release " + pets[1].uuid) == 1, () -> "release failed");
                    TamableAnimal b = (TamableAnimal) entity(released);
                    require(PetTracker.get(server).get(pets[1].uuid) == null, () -> "the released pet is still tracked");
                    require(!b.isTame() && !b.isInvulnerable(), () -> "the released pet isn't wild (tame=" + b.isTame() + ")");

                    require(adminCommand("friendsforlife remove " + pets[2].uuid) == 1, () -> "remove failed");
                    require(PetTracker.get(server).get(pets[2].uuid) == null, () -> "the removed pet is still tracked");
                    require(overworld.getEntity(removed) == null, () -> "the removed pet's mob is still there");
                });
    }

    /** 1.4.1: release refuses a pet that isn't loaded; remove deletes its mob when the chunk loads again */
    private static void adminCommandsOnUnloadedPet() {
        UUID wolf = UUID.randomUUID();
        PetData[] pet = new PetData[1];
        new Check("admin_commands_on_unloaded_pet")
                .then(1, () -> command("forceload add 5000 5000"))
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> summonTamed("wolf", wolf, 5004, 5004, true))
                .then(2, () -> {
                    useOn(entity(wolf), new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR), false);
                    pet[0] = PetTracker.get(server).getByEntityId(wolf);
                    require(pet[0] != null, () -> "applying a collar didn't track the far wolf");
                    command("forceload remove 5000 5000");
                })
                .when("the far wolf's chunk to unload", 600, () -> overworld.getEntity(wolf) == null, () -> {
                    require(adminCommand("friendsforlife release " + pet[0].uuid) == 0, () -> "released a pet that isn't loaded");
                    require(PetTracker.get(server).get(pet[0].uuid) != null, () -> "a refused release untracked the pet");
                    require(adminCommand("friendsforlife remove " + pet[0].uuid) == 1, () -> "remove failed");
                    require(PetTracker.get(server).get(pet[0].uuid) == null, () -> "the removed pet is still tracked");
                    command("forceload add 5000 5000");
                })
                .when("the far chunk to load", 600, SelfTests::farChunkLoaded, () -> {})
                .then(5, () -> {
                    Entity left = overworld.getEntity(wolf);
                    require(left == null || left.isRemoved(), () -> "the removed pet's mob came back when its chunk loaded, at " + left.blockPosition());
                    command("forceload remove 5000 5000");
                });
    }

    /** Runs a command as the server (an operator) and returns its result (0 when it reports a failure) */
    private static int adminCommand(String command) {
        try {
            return server.getCommands().getDispatcher().execute(command, server.createCommandSourceStack());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new AssertionError("/" + command + ": " + e.getMessage());
        }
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
                    player.die(player.damageSources().generic()); // passes if it doesn't throw
                })
                .then(5, () -> overworld.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED));
    }

    // --- Helpers ---------------------------------------------------------------------------------------------------

    /** Whether the far test chunk (5000, 5000) is loaded with its entities */
    private static boolean farChunkLoaded() {
        return overworld.isPositionEntityTicking(new BlockPos(5000, -60, 5000));
    }

    /** State of the far test chunk, for when waiting on it times out */
    private static String diagnostics() {
        BlockPos far = new BlockPos(5000, -60, 5000);
        return " (far chunk: loaded=" + overworld.isLoaded(far) + ", entity ticking=" + overworld.isPositionEntityTicking(far)
                + ", players in level=" + overworld.players().size() + ")";
    }

    private static ServerPlayer fakePlayer(ServerLevel level) {
        return fakePlayer(level, PLAYER_UUID, "FFLSelfTest");
    }

    private static ServerPlayer fakePlayer(ServerLevel level, UUID uuid, String name) {
        GameProfile profile = new GameProfile(uuid, name);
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

    /** A collar that sets the pet's home to this position in the overworld */
    private static ItemStack collarWithHome(BlockPos home) {
        ItemStack collar = new ItemStack(net.arcana.friendsforlife.items.Items.COLLAR);
        //? if >=1.21 {
        /*collar.set(Components.HOME_POS, home.asLong());
        collar.set(Components.HOME_DIM, "minecraft:overworld");
        *///?} else {
        CompoundTag tag = collar.getOrCreateTag();
        tag.putLong("HomePos", home.asLong());
        tag.putString("HomeDim", "minecraft:overworld");
        //?}
        return collar;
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
        for (Entity e : entities) parts.add(e.getUUID() + " in " + CompatResourceLocation.ofKey(e.level().dimension()) + " at " + e.blockPosition().toShortString());
        return parts.toString();
    }
}
