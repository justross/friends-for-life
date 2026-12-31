package net.arcana.friendsforlife.client;

import io.wispforest.owo.ui.base.BaseUIModelScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
//? if >=26.1 {
/*import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.UIContainers;
*///?} else {
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
//?}
import io.wispforest.owo.ui.component.EntityComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextureComponent;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.StackLayout;
import io.wispforest.owo.ui.core.*;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import net.arcana.friendsforlife.Init;
import net.arcana.friendsforlife.Net;
import net.arcana.friendsforlife.client.homeblock.ClientHomeBlock;
import net.arcana.friendsforlife.client.homeblock.HomeBlockUpdateEvents;
import net.arcana.friendsforlife.client.petdatabase.ClientPetData;
import net.arcana.friendsforlife.client.petdatabase.ClientPetList;
import net.arcana.friendsforlife.client.petdatabase.PetDataUpdateEvent;
import net.arcana.friendsforlife.packets.PetListRequestPacket;
import net.arcana.friendsforlife.packets.PetTeleportRequestPacket;
import net.arcana.friendsforlife.packets.ReleasePetRequestPacket;
import net.arcana.friendsforlife.packets.TransferPetRequestPacket;
import net.arcana.friendsforlife.packets.SetPetModePacket;
import net.arcana.friendsforlife.petdatabase.PetData;
import net.arcana.friendsforlife.util.CompatNbt;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class RosterScreen extends BaseUIModelScreen<StackLayout> {
    private EntityComponent<Entity> entityBox;

    private @Nullable StackLayout entityBoxContainer;

    private ClientPetData currentPet;
    /** Whether the current pet's mob was around at the last refreshManageTexts */
    private boolean petNearby;

    private @Nullable ButtonComponent homeButton; // Component for the send pet to home button
    private @Nullable ButtonComponent summonButton;
    private @Nullable LabelComponent homeLabel; // Component for the pet's home coordinates
    private @Nullable LabelComponent defaultHomeLabel; // Component for the default home coordinates
    private HomeBlockUpdateEvents.IListener homeUpdateListener;
    private PetDataUpdateEvent.IListener petDataUpdateListener;


    private List<ClientPetData> pets;

    // Manage pages: swapped in for the pet list (left) and the pet's info rows (right)
    private FlowLayout leftPage, rightPage, petListPage, transferPage, infoRows, releaseRows;
    private BookButton transferHold, releaseHold, manageButton, backButton;
    private FlowLayout backSlot, releaseSlot;
    private FlowLayout manageSlot; // holds manageButton while a pet is selected
    // The book: its spread and decorations differ on the Manage page
    private StackLayout book;
    private TextureComponent bookSpread, bookSpreadManage, manageDecoration;
    private boolean managing;
    private @Nullable UUID managedPet; // the pet the Manage page was opened for
    private @Nullable UUID selectedRecipient;
    private LabelComponent noPetsMessage;
    /** Test-only buttons on the Manage page, shown while the game folder has this file (never in a normal game) */
    /** One instance, so the same listener is added and removed (a new method reference each time wouldn't match) */
    private final Runnable onlinePlayersListener = this::onOnlinePlayersChanged; // shown on the right page while there are no pets

    public RosterScreen() {
        super(StackLayout.class, DataSource.asset(new CompatResourceLocation("friendsforlife", "roster").unwrap()));
    }

    public void renderFollowModeButton() {
        var companionButton = button(this.uiAdapter.rootComponent, "follow-mode-button-companion");
        var guardianButton = button(this.uiAdapter.rootComponent, "follow-mode-button-guardian");
        assert companionButton != null;
        assert guardianButton != null;

        guardianButton.visible = false;
        guardianButton.active = false;
        guardianButton.setWidth(0);
        companionButton.visible = false;
        companionButton.active = false;

        // Hide mode button if there is only 1 mode available for the pet
        boolean shouldRender = currentPet != null && currentPet.modes.size() >= 2;

        if (shouldRender) {
            PetData.FollowMode mode = currentPet.mode;
            companionButton.visible = mode.equals(PetData.FollowMode.COMPANION);
            companionButton.active = mode.equals(PetData.FollowMode.COMPANION);
            companionButton.setWidth(mode.equals(PetData.FollowMode.COMPANION) ? 9 : 0);

            guardianButton.visible = mode.equals(PetData.FollowMode.GUARDIAN);
            guardianButton.active = mode.equals(PetData.FollowMode.GUARDIAN);
            guardianButton.setWidth(mode.equals(PetData.FollowMode.GUARDIAN) ? 9 : 0);
            var currentButton = mode.equals(PetData.FollowMode.COMPANION) ? companionButton : guardianButton;
            currentButton.onPress(button -> {
                var currentMode = currentPet.mode;
                if (currentMode.equals(PetData.FollowMode.COMPANION)) {
                    currentMode = PetData.FollowMode.GUARDIAN;
                } else {
                    currentMode = PetData.FollowMode.COMPANION;
                }
                currentPet.mode = currentMode;

                Net.CHANNEL.clientHandle().send(new SetPetModePacket(currentPet.uuid, currentMode.id));
                renderFollowModeButton();

            });
        }
    }

    public void renderSummonButton() {
        // Summon button
        this.summonButton = button(this.uiAdapter.rootComponent, "summon-button");
        assert summonButton != null;

        summonButton.onPress(button -> {
            if (currentPet == null) {
                Init.LOGGER.error("Unable to find current pet.");
                return;
            }

            // Get player position
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null)
                return;
            BlockPos pos = mc.player.blockPosition();
            ResourceLocation dim = CompatResourceLocation.ofKey(mc.player.level().dimension());

            var packet = new PetTeleportRequestPacket(currentPet.uuid, pos, dim, false);
            Net.CHANNEL.clientHandle().send(packet);
        });

        summonButton.visible = currentPet != null;
        if (currentPet != null) {
            summonButton.active = !currentPet.isDowned;
        }
    }

    // @Override
    protected void init() {
        super.init();

        // Request pets from server
        Net.CHANNEL.clientHandle().send(new PetListRequestPacket());

        this.homeLabel = infoRows.childById(LabelComponent.class, "home-position-label");
        assert homeLabel != null;

        this.homeButton = button(this.uiAdapter.rootComponent, "home-button");
        assert homeButton != null;

        this.defaultHomeLabel = petListPage.childById(LabelComponent.class, "default-home-label");
        assert defaultHomeLabel != null;

        renderFollowModeButton();

        // Listen for default home block update
        homeUpdateListener = (uuid, newHomePos, newDim) -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (uuid.equals(player != null ? player.getUUID() : null)) {
                if (currentPet != null && currentPet.homePosition == null) {
                    homeLabel.text(Component.literal(newHomePos.toShortString()));
                    homeButton.visible = true;
                }
                defaultHomeLabel.text(Component.literal(newHomePos.toShortString()));
            }
        };

        HomeBlockUpdateEvents.subscribe(homeUpdateListener);

        // Listen for pet updates and render if needed
        petDataUpdateListener = (clientPetData) -> {
            if (currentPet != null && clientPetData.uuid.equals(currentPet.uuid)) {
                updateCurrentPet(clientPetData);
            }
        };

        PetDataUpdateEvent.subscribe(petDataUpdateListener);

        // Get home position
        BlockPos homePos;
        if (currentPet != null && currentPet.homePosition != null && currentPet.homeDimension != null) {
            homePos = currentPet.homePosition;
        } else {
            homePos = ClientHomeBlock.get();
        }

        if (currentPet != null) {
            homeLabel.text(Component.literal(homePos.toShortString()));
            homeButton.visible = true;
        } else {
            homeLabel.text(Component.literal(""));
        }

        BlockPos defaultHomePos = ClientHomeBlock.get();
        assert defaultHomeLabel != null;
        defaultHomeLabel.text(Component.literal(defaultHomePos.toShortString()));

        // Subscribe for live updates
        ClientPetList.addListener(this::fetchPetList);
        ClientOnlinePlayers.addListener(onlinePlayersListener);

        this.entityBoxContainer = this.uiAdapter.rootComponent.childById(StackLayout.class, "entity-box-container");

        assert minecraft != null;
        minecraft.execute(this::fetchPetList);
    }

    @Override
    protected void build(StackLayout rootComponent) {

        renderSummonButton();

        // Home button
        this.homeButton = button(this.uiAdapter.rootComponent, "home-button");
        assert homeButton != null;
        homeButton.visible = currentPet != null;

        this.homeLabel = this.uiAdapter.rootComponent.childById(LabelComponent.class, "home-position-label");
        assert homeLabel != null;

        if (currentPet == null) {
            homeLabel.text(Component.literal(""));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            this.homeButton.onPress(button -> {
                BlockPos homePos;
                ResourceLocation dimId;
                if (currentPet.homePosition != null && currentPet.homeDimension != null) {
                    homePos = currentPet.homePosition;
                    dimId = currentPet.homeDimension;
                } else {
                    homePos = ClientHomeBlock.get();
                    dimId = CompatResourceLocation.ofKey(ClientHomeBlock.getDimKey());
                }
                if (homePos == null) {
                    return;
                }

                assert currentPet != null;

                var packet = new PetTeleportRequestPacket(currentPet.uuid, homePos, dimId, true);
                Net.CHANNEL.clientHandle().send(packet);

            });
        }

        StackLayout container = rootComponent.childById(StackLayout.class, "entity-box-container");
        assert container != null;

        // Remove old entity component if present
        if (!container.children().isEmpty()) {
            container.removeChild(container.children().get(0));
        }

        // Insert the new one
        if (entityBox != null) {
            entityBox.lookAtCursor(true);
            entityBox.scaleToFit(true);
            container.child(entityBox);
        }

        // Close button
        ButtonComponent buttonComponent = button(rootComponent, "close-button");
        if (buttonComponent != null) {
            buttonComponent.onPress(button -> {
                onClose();
            });
        }

        renderFollowModeButton();
        setUpManagePages(rootComponent);
    }

    private void setUpManagePages(StackLayout root) {
        // The Manage page has its own spread (no paw prints under its text) and decoration; they're kept out of
        // the tree until it opens
        book = root.childById(StackLayout.class, "book-art");
        bookSpread = root.childById(TextureComponent.class, "book-spread");
        bookSpreadManage = root.childById(TextureComponent.class, "book-spread-manage");
        manageDecoration = root.childById(TextureComponent.class, "manage-deco");
        book.removeChild(bookSpreadManage);
        book.removeChild(manageDecoration);
        leftPage = root.childById(FlowLayout.class, "left-page");
        petListPage = root.childById(FlowLayout.class, "pet-list-page");
        transferPage = root.childById(FlowLayout.class, "transfer-page");
        infoRows = root.childById(FlowLayout.class, "info-rows");
        releaseRows = root.childById(FlowLayout.class, "release-rows");
        // By id: owo only sets parent() during layout, so infoRows.parent() is null here on some versions (NeoForge 1.21.1)
        rightPage = root.childById(FlowLayout.class, "right-page");
        noPetsMessage = root.childById(LabelComponent.class, "no-pets-message");
        managing = false; // a rebuild starts from the pet list again
        managedPet = null;
        selectedRecipient = null;

        transferHold = BookButton.hold(Component.translatable("gui.friendsforlife.roster.transfer_hold"), 0xFF4DFF3A, this::transferCurrentPet);
        releaseHold = BookButton.hold(Component.translatable("gui.friendsforlife.roster.release_hold"), 0xFFFF3F3F, this::releaseCurrentPet);
        root.childById(FlowLayout.class, "transfer-hold-slot").child(transferHold.component());
        // Back and Release sit at fixed places on the pages, only while Manage is open
        backSlot = root.childById(FlowLayout.class, "manage-back-slot");
        releaseSlot = root.childById(FlowLayout.class, "release-hold-slot");

        leftPage.removeChild(transferPage);
        rightPage.removeChild(releaseRows);

        manageButton = BookButton.click(Component.translatable("gui.friendsforlife.roster.manage"), this::enterManage);
        backButton = BookButton.plainIcon(new CompatResourceLocation("friendsforlife", "textures/gui/back_arrow.png"),
                13, 10, Component.translatable("gui.friendsforlife.roster.back"), this::exitManage);
        manageSlot = root.childById(FlowLayout.class, "manage-slot");
        showManageButton(currentPet != null);
        // From transferPage, not root: it was just taken out of the tree, so root can't find its children
    }

    /** Shows the Manage button while a pet is selected */
    private void showManageButton(boolean show) {
        if (manageSlot == null || manageButton == null) return;
        manageSlot.clearChildren();
        if (show) manageSlot.child(manageButton.component());
    }

    private void enterManage() {
        if (managing || currentPet == null) return;
        managing = true;
        managedPet = currentPet.uuid;
        swap(leftPage, petListPage, transferPage);
        swap(rightPage, infoRows, releaseRows);
        showManageBook(true);
        backSlot.child(backButton.component());
        releaseSlot.child(releaseHold.component());
        selectedRecipient = null;
        refreshManageTexts();
        populatePlayerList();
    }

    private void exitManage() {
        if (!managing) return;
        managing = false;
        managedPet = null;
        selectedRecipient = null;
        transferHold.cancel();
        releaseHold.cancel();
        swap(leftPage, transferPage, petListPage);
        swap(rightPage, releaseRows, infoRows);
        showManageBook(false);
        backSlot.clearChildren();
        releaseSlot.clearChildren();
    }

    /** The Manage page's spread and decoration, or the roster's */
    private void showManageBook(boolean manage) {
        if (book == null) return;
        TextureComponent out = manage ? bookSpread : bookSpreadManage, in = manage ? bookSpreadManage : bookSpread;
        if (!book.children().contains(in)) {
            book.removeChild(out);
            book.child(0, in); // first, so it's drawn under the pages
        }
        book.removeChild(manageDecoration);
        if (manage) book.child(manageDecoration);
    }

    /** Puts {@code in} where {@code out} is (or at the end, if {@code out} isn't there) */
    private static void swap(FlowLayout parent, FlowLayout out, FlowLayout in) {
        if (parent.children().contains(in)) {
            parent.removeChild(out); // no-op if it isn't there
            return;
        }
        int index = parent.children().indexOf(out);
        if (index < 0) {
            parent.child(in);
            return;
        }
        parent.removeChild(out);
        parent.child(index, in);
    }

    /** True while the Manage page is open on the pet it was opened for */
    private boolean managingCurrentPet() {
        return managing && currentPet != null && currentPet.uuid.equals(managedPet);
    }

    private void refreshManageTexts() {
        if (currentPet == null) return;
        String name = currentPet.getName();
        LabelComponent title = transferPage.childById(LabelComponent.class, "transfer-title");
        if (title != null) title.text(Component.translatable("gui.friendsforlife.roster.transfer_title", name));
        LabelComponent explanation = releaseRows.childById(LabelComponent.class, "release-explanation");
        if (explanation != null) {
            explanation.text(Component.translatable(currentPet.isDowned
                    ? "gui.friendsforlife.roster.release_downed"
                    : "gui.friendsforlife.roster.release_explanation", name));
        }
        // Both need the pet's mob loaded on the server (PetManagement.loadedEntity), which says "Summon your pet first"
        petNearby = petNearby(currentPet);
        boolean ready = !currentPet.isDowned && petNearby;
        Component why = !currentPet.isDowned && !petNearby
                ? Component.translatable("gui.friendsforlife.roster.summon_first") : null;
        releaseHold.setEnabled(ready);
        releaseHold.setTooltip(why);
        transferHold.setEnabled(selectedRecipient != null && ready);
        transferHold.setTooltip(why);
    }

    /**
     * Whether the pet's mob is in the world around the player. The server only releases or transfers a loaded pet,
     * and the client has the mob only then (a loaded pet out of the player's view counts as not here: summon it).
     */
    private static boolean petNearby(ClientPetData pet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || pet.entityData == null) return false;
        UUID id = CompatNbt.getUUID(pet.entityData, "UUID");
        if (id == null) return false;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.isAlive() && id.equals(entity.getUUID())) return true;
        }
        return false;
    }

    /** The other players online, to pick who gets the pet */
    private void populatePlayerList() {
        FlowLayout list = transferPage.childById(FlowLayout.class, "player-list");
        Minecraft mc = Minecraft.getInstance();
        if (list == null || mc.getConnection() == null || mc.player == null) return;
        list.clearChildren();

        // From the server (OnlinePlayersPacket), which sends it again whenever someone joins or leaves
        List<ClientOnlinePlayers.Player> players = new ArrayList<>();
        for (ClientOnlinePlayers.Player player : ClientOnlinePlayers.get()) {
            if (!player.id().equals(mc.player.getUUID())) players.add(player);
        }
        addStubPlayers(players, mc);
        players.sort(Comparator.comparing(player -> player.name().toLowerCase(Locale.ROOT)));

        if (players.isEmpty()) {
            //? if >=26.1 {
            /*LabelComponent none = UIComponents.label(Component.translatable("gui.friendsforlife.roster.no_players"));
            *///?} else
            LabelComponent none = Components.label(Component.translatable("gui.friendsforlife.roster.no_players"));
            // Wrapped to the list's frame, in the page's ink colour like the Manage page's other text
            none.maxWidth(90).shadow(false).color(Color.ofArgb(0xFF6B5440)).margins(Insets.of(2, 0, 3, 0));
            list.child(none);
            return;
        }
        List<StackLayout> entries = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        for (ClientOnlinePlayers.Player player : players) {
            UUID id = player.id();
            StackLayout entry = listEntry(player.name(), () -> id.equals(selectedRecipient), () -> {
                selectedRecipient = id;
                // Restyled in place, not rebuilt: rebuilding scrolls the list back to the top
                for (int i = 0; i < entries.size(); i++) styleEntry(entries.get(i), ids.get(i).equals(id));
                refreshManageTexts();
            });
            entries.add(entry);
            ids.add(id);
            list.child(entry);
        }
    }

    // TEMPORARY, for testing the list's layout and scrolling: remove before release
    private static final String STUB_PLAYERS_MARKER = "friendsforlife-stubplayers";

    /** Fake players after the real ones, while the marker file is in the game folder. Giving a pet to one fails. */
    private static void addStubPlayers(List<ClientOnlinePlayers.Player> players, Minecraft mc) {
        if (!new java.io.File(mc.gameDirectory, STUB_PLAYERS_MARKER).isFile()) return;
        String[] names = {"Alex", "Steve", "Notch_Fan_2011", "xX_DiamondDig_Xx", "Bee", "CreeperHugger",
                "SixteenCharsName", "Moss", "Pickaxe_Pete", "Q", "RedstoneRiley", "SheepShearer",
                "LlamaWhisperer16", "WWWWWWWWWWWWWWWW", "Villager42", "WolfPackLeader", "Zed", "Ender_Ellie", "FoxTrot",
                "Glow_Squid", "HorseGirl99"};
        for (int i = 0; i < names.length; i++) {
            players.add(new ClientOnlinePlayers.Player(new UUID(0xF00DL, i), names[i]));
        }
    }

    private void transferCurrentPet() {
        if (!managingCurrentPet() || selectedRecipient == null) return;
        Net.CHANNEL.clientHandle().send(new TransferPetRequestPacket(currentPet.uuid, selectedRecipient));
        exitManage();
    }

    private void releaseCurrentPet() {
        if (!managingCurrentPet()) return;
        Net.CHANNEL.clientHandle().send(new ReleasePetRequestPacket(currentPet.uuid));
        exitManage();
    }

    @Override
    public void tick() {
        super.tick();
        if (!managing) return;
        // The pet comes and goes as it's summoned, walks off or is unloaded
        if (currentPet != null && petNearby(currentPet) != petNearby) refreshManageTexts();
        if (transferHold != null) transferHold.tick();
        if (releaseHold != null) releaseHold.tick();
    }

    // Update the current pet
    protected void updateCurrentPet(ClientPetData newPet) {
        if (newPet == null) {
            this.currentPet = null;
            if (this.summonButton != null) {
                this.summonButton.visible = false;
            }
            if (this.homeButton != null) {
                this.homeButton.visible = false;
            }
            showManageButton(false);
            exitManage();
            // Nothing left of the last pet (e.g. it was just given away or released)
            if (entityBoxContainer != null && entityBox != null) entityBoxContainer.removeChild(entityBox);
            entityBox = null;
            LabelComponent nameLabel = this.uiAdapter.rootComponent.childById(LabelComponent.class, "pet-name-label");
            if (nameLabel != null) {
                nameLabel.text(Component.empty());
                nameLabel.tooltip((java.util.List<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent>) null);
            }
            LabelComponent positionLabel = infoRows.childById(LabelComponent.class, "pet-position-label");
            if (positionLabel != null) positionLabel.text(Component.empty());
            if (homeLabel != null) homeLabel.text(Component.empty());
            renderFollowModeButton();
            return;
        }

        assert pets != null;

        this.currentPet = newPet;

        // Update command buttons
        if (this.summonButton != null) {
            this.summonButton.visible = true;
            this.summonButton.active = !this.currentPet.isDowned;
        }
        if (this.homeButton != null) {
            this.homeButton.visible = true;
            this.homeButton.active = !this.currentPet.isDowned;
        }
        showManageButton(true);
        if (managing) {
            refreshManageTexts();
        }

        // Update entity box
        if (entityBoxContainer != null && entityBox != null) {
            entityBoxContainer.removeChild(entityBox);
        }
        //? if >=1.21.10 {
        /*var newEntityBox = new RosterEntityComponent(Sizing.fixed(50), (EntityType<Entity>) newPet.type,
                CompatNbt.saveEntityWithoutId(newPet.getRenderingEntity(Minecraft.getInstance().level)));
        *///?} else {

        CompoundTag previewData = newPet.getRenderingEntity(Minecraft.getInstance().level).saveWithoutId(new CompoundTag());
        var newEntityBox = Components.entity(Sizing.fixed(50), (EntityType<Entity>) newPet.type, previewData);
        RosterPreview.showEquipment(newEntityBox.entity(), previewData);
        //?}
        RosterPreview.fitInBox(newEntityBox);
        entityBox = newEntityBox;
        entityBoxContainer.child(entityBox);
        newEntityBox.lookAtCursor(true);
        newEntityBox.scaleToFit(true);

        // Update customName
        LabelComponent nameLabel = this.uiAdapter.rootComponent.childById(LabelComponent.class, "pet-name-label");
        if (nameLabel != null) {
            String clipped = Minecraft.getInstance().font.plainSubstrByWidth(
                    Component.literal(newPet.getName()).getString(),
                    nameLabel.maxWidth());
            nameLabel.text(Component.literal(clipped));
            nameLabel.tooltip(Component.literal(newPet.getName()));
        }

        // Update positions
        // From infoRows, not root: while Manage is open it's swapped out, and root can't find it
        LabelComponent positionLabel = infoRows.childById(LabelComponent.class, "pet-position-label");
        if (positionLabel != null) {
            positionLabel.text(Component.literal(newPet.position));
        }
        this.homeLabel = infoRows.childById(LabelComponent.class, "home-position-label");

        BlockPos homePos;
        if (currentPet.homePosition != null) {
            homePos = currentPet.homePosition;
        } else {
            homePos = ClientHomeBlock.get();
        }
        if (this.homeLabel != null) {
            if (homePos != null) {
                this.homeLabel.text(Component.literal(homePos.toShortString()));
            } else {
                Init.LOGGER.warn("Expected home position to be defined.");
            }
        }

        renderFollowModeButton();
    }

    public void setPets(List<ClientPetData> pets) {
        if (pets.isEmpty()) {
            this.pets = pets;
            FlowLayout petList = petListPage.childById(FlowLayout.class, "pet-list");
            if (petList != null) petList.clearChildren();
            updateCurrentPet(null);
            if (noPetsMessage != null && !rightPage.children().contains(noPetsMessage)) rightPage.child(noPetsMessage);
            return;
        }

        this.pets = pets;
        ClientPetData stillHere = currentPet == null ? null
                : pets.stream().filter(pet -> pet.uuid.equals(currentPet.uuid)).findFirst().orElse(null);
        if (stillHere == null) exitManage();
        updateCurrentPet(stillHere != null ? stillHere : pets.get(0));

        // Hide the empty pet list message
        if (noPetsMessage != null) rightPage.removeChild(noPetsMessage);

        // Find the container (from its page: while Manage is open the page is swapped out, and root can't find it)
        FlowLayout petListContainer = petListPage.childById(FlowLayout.class, "pet-list");

        // Clear old buttons if necessary
        if (petListContainer != null) {
            petListContainer.clearChildren();
        }

        // Generate buttons for all pets
        for (ClientPetData pet : pets) {
            if (petListContainer != null) {
                petListContainer.child(listEntry(pet.getName(), () -> false, () -> updateCurrentPet(pet)));
            }
        }

    }

    /** Indent of a row's text, and the most its text may take: from there to the frame's scrollbar */
    private static final int ENTRY_INDENT = 4, ENTRY_TEXT_WIDTH = 92;
    private static final int ENTRY_BG = 0x00000000, ENTRY_HIGHLIGHT_BG = 0xFFFFFFFF; // transparent, white
    private static final Color ENTRY_TEXT = Color.ofDye(DyeColor.WHITE), ENTRY_HIGHLIGHT_TEXT = Color.ofDye(DyeColor.BROWN);

    /** A row of {@link #listEntry} in its highlighted (hovered or selected) look, or its normal one */
    private static void styleEntry(StackLayout entry, boolean highlighted) {
        entry.surface(Surface.flat(highlighted ? ENTRY_HIGHLIGHT_BG : ENTRY_BG));
        if (!entry.children().isEmpty() && entry.children().get(0) instanceof LabelComponent label) {
            label.color(highlighted ? ENTRY_HIGHLIGHT_TEXT : ENTRY_TEXT);
        }
    }

    /**
     * A clickable row in the pet list or the player list; white while hovered or selected.
     *
     * @param selected asked again when the cursor leaves, so a row selected meanwhile stays white
     */
    private StackLayout listEntry(String text, java.util.function.BooleanSupplier selected, Runnable onClick) {
        // One line always: a name too wide for the frame is cut short with "…", and shown whole on hover. (Wrapped,
        // a row grew a line taller.)
        var font = Minecraft.getInstance().font;
        String shown = text;
        if (font.width(text) > ENTRY_TEXT_WIDTH) {
            shown = font.plainSubstrByWidth(text, ENTRY_TEXT_WIDTH - font.width("…")) + "…";
        }

        //? if >=26.1 {
        /*StackLayout wrapper = UIContainers.stack(Sizing.fill(95), Sizing.content());
        *///?} else
        StackLayout wrapper = Containers.stack(Sizing.fill(95), Sizing.content());

        //? if >=26.1 {
        /*LabelComponent label = (LabelComponent) UIComponents.label(Component.literal(shown))
        *///?} else
        LabelComponent label = (LabelComponent) Components.label(Component.literal(shown))
                .cursorStyle(CursorStyle.HAND)
                .horizontalSizing(Sizing.fill(100))
                .margins(Insets.of(2, 2, ENTRY_INDENT, 0));
        if (!shown.equals(text)) label.tooltip(Component.literal(text));

        //? if >=1.21.10 {
        /*label.mouseDown().subscribe((click, doubled) -> {
            if (click.button() == 0) {
                onClick.run();
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
            return false;
        });
        *///?} else {
        label.mouseDown().subscribe((mouseX, mouseY, button) -> {
            if (button == 0) {
                onClick.run();
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
            return false;
        });
        //?}

        label.mouseEnter().subscribe(() -> {
            styleEntry(wrapper, true);
        });

        label.mouseLeave().subscribe(() -> {
            styleEntry(wrapper, selected.getAsBoolean());
        });

        wrapper.child(label);
        styleEntry(wrapper, selected.getAsBoolean());
        return wrapper;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        super.removed();
        ClientOnlinePlayers.removeListener(onlinePlayersListener);
    }

    /** Someone joined or left: redraw the Manage page's player list, dropping the choice if they left */
    private void onOnlinePlayersChanged() {
        if (!managing) return;
        if (selectedRecipient != null && ClientOnlinePlayers.get().stream().noneMatch(p -> p.id().equals(selectedRecipient))) {
            selectedRecipient = null;
        }
        populatePlayerList();
        refreshManageTexts();
    }

    @Override
    public void onClose() {
        super.onClose();
        ClientPetList.removeListener(this::fetchPetList);
        HomeBlockUpdateEvents.unsubscribe(homeUpdateListener);
    }

    private void fetchPetList() {
        List<ClientPetData> pets = ClientPetList.getAllForPlayer(Minecraft.getInstance().player);
        setPets(pets);
    }


    /**
     * Looks up a button by id. Looked up as a plain component and cast, since on NeoForge owo's ButtonComponent
     * doesn't meet childById's type bound. owo 0.13 (26.1) renamed Component/ParentComponent to UIComponent/ParentUIComponent.
     */
    //? if >=26.1 {
    /*private static ButtonComponent button(io.wispforest.owo.ui.core.ParentUIComponent root, String id) {
        return (ButtonComponent) root.childById(io.wispforest.owo.ui.core.UIComponent.class, id);
    }
    *///?} else {
    private static ButtonComponent button(io.wispforest.owo.ui.core.ParentComponent root, String id) {
        return (ButtonComponent) root.childById(io.wispforest.owo.ui.core.Component.class, id);
    }
    //?}
}
