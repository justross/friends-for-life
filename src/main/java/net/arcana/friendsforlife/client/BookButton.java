package net.arcana.friendsforlife.client;

//? if >=26.1 {
/*import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.UIContainers;
*///?} else {
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
//?}
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextureComponent;
import io.wispforest.owo.ui.container.StackLayout;
import io.wispforest.owo.ui.core.*;
import io.wispforest.owo.ui.util.NinePatchTexture;
import net.arcana.friendsforlife.client.util.KeyHelper;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import java.util.function.BooleanSupplier;

/**
 * A button in the roster book's style, sized to its text: the text_button 9-slice texture (normal, hovered, disabled;
 * textures/gui/text_button.png and nine_patch_textures/text_button), with its label in cream over a dark brown shadow.
 * <p>
 * A click button acts when clicked. A hold button only acts once held for {@link #HOLD_TICKS}, while a line traces
 * its outline clockwise from 12 o'clock all the way round; letting go or moving off it starts over. Hold buttons are
 * for actions that can't be undone (releasing a pet, giving it away). Call {@link #tick()} from the screen's tick.
 */
public final class BookButton {
    public static final int HOLD_TICKS = 30; // 1.5 s
    private static final long HOLD_NANOS = HOLD_TICKS * 50_000_000L;

    /**
     * Around the text, the 1px outline and 1px bevel included. The text box is measured with its shadow: font.width
     * ends with the 1px gap the shadow fills, and a line is lineHeight - 1 tall (capitals plus shadow; descenders
     * hang into the padding below), so equal padding centres the text.
     */
    private static final int PAD_X = 5, PAD_Y = 4;
    private static final int TEXT = 0xFFFFFAF0, TEXT_SHADOW = 0xFF3D190C;
    /** Like the faded icons of the disabled command buttons */
    private static final int TEXT_DISABLED = 0xFF997B65, TEXT_DISABLED_SHADOW = 0xFF49230E;

    private static final CompatResourceLocation ACTIVE = new CompatResourceLocation("friendsforlife", "text_button/active");
    private static final CompatResourceLocation HOVERED = new CompatResourceLocation("friendsforlife", "text_button/hovered");
    private static final CompatResourceLocation DISABLED = new CompatResourceLocation("friendsforlife", "text_button/disabled");

    private final StackLayout root;
    private final LabelComponent label, shadow;
    private final boolean hold;
    private final int ringColor;
    private final Runnable action;

    private boolean enabled = true, holding;
    private boolean framed = true; // drawn with the button art
    private long holdStart; // System.nanoTime() when the hold started

    public static BookButton click(Component text, Runnable action) {
        return new BookButton(text, false, 0, action);
    }

    /** @param ringColor colour of the progress line drawn on the outline while it's held */
    public static BookButton hold(Component text, int ringColor, Runnable action) {
        return new BookButton(text, true, ringColor, action);
    }

    /**
     * A click button showing an icon instead of text, e.g. the back arrow. The icon is measured with its shadow, like
     * text, so the same padding centres it.
     *
     * @param tooltip what the icon means, shown on hover
     */
    public static BookButton icon(CompatResourceLocation texture, int width, int height, Component tooltip,
                                  Runnable action) {
        return icon(texture, width, height, tooltip, action, true);
    }

    /**
     * The icon alone, without the button art or padding, e.g. the back arrow, which sits on the page like the close
     * button. Like the close button, its texture has two states: normal on top, hovered below it.
     */
    public static BookButton plainIcon(CompatResourceLocation texture, int width, int height, Component tooltip,
                                       Runnable action) {
        return icon(texture, width, height, tooltip, action, false);
    }

    private static BookButton icon(CompatResourceLocation texture, int width, int height, Component tooltip,
                                   Runnable action, boolean framed) {
        BookButton button = new BookButton(Component.empty(), false, 0, action);
        button.framed = framed;
        int padX = framed ? PAD_X : 0, padY = framed ? PAD_Y : 0;
        button.root.clearChildren();
        if (framed) {
            //? if >=26.1 {
            /*var icon = UIComponents.texture(texture.unwrap(), 0, 0, width, height, width, height);
            *///?} else
            var icon = Components.texture(texture.unwrap(), 0, 0, width, height, width, height);
            icon.margins(Insets.of(padY, 0, padX, 0));
            button.root.child(icon);
        } else {
            // Both states in the same place; each draws only while it's the one to show
            button.root.child(new StateTexture(texture, 0, width, height, () -> !button.hot()));
            button.root.child(new StateTexture(texture, height, width, height, button::hot));
        }
        button.root.horizontalSizing(Sizing.fixed(width + 2 * padX));
        button.root.verticalSizing(Sizing.fixed(height + 2 * padY));
        // On the icon too: owo shows the tooltip of the innermost component under the cursor, which is the icon
        button.root.tooltip(tooltip);
        button.root.children().forEach(child -> child.tooltip(tooltip));
        return button;
    }

    private BookButton(Component text, boolean hold, int ringColor, Runnable action) {
        this.hold = hold;
        this.ringColor = ringColor;
        this.action = action;

        //? if >=26.1 {
        /*root = UIContainers.stack(Sizing.fixed(0), Sizing.fixed(0));
        label = UIComponents.label(text);
        shadow = UIComponents.label(text);
        *///?} else {
        root = Containers.stack(Sizing.fixed(0), Sizing.fixed(0));
        label = Components.label(text);
        shadow = Components.label(text);
        //?}
        // The shadow is a second label 1px down and right: owo's own label shadow is grey, the art's is dark brown
        label.shadow(false);
        shadow.shadow(false);
        label.margins(Insets.of(PAD_Y, 0, PAD_X, 0));
        shadow.margins(Insets.of(PAD_Y + 1, 0, PAD_X + 1, 0));
        root.cursorStyle(CursorStyle.HAND);
        root.surface(background());

        //? if >=1.21.10 {
        /*root.mouseDown().subscribe((click, doubled) -> click.button() == 0 && press());
        *///?} else
        root.mouseDown().subscribe((mouseX, mouseY, button) -> button == 0 && press());

        root.child(shadow);
        root.child(label);
        setText(text);
        setEnabled(true);
    }

    public StackLayout component() {
        return root;
    }

    /** Also resizes the button to the text (lines split with \n are stacked) */
    public void setText(Component text) {
        label.text(text);
        shadow.text(text);
        var font = Minecraft.getInstance().font;
        String[] lines = text.getString().split("\n", -1);
        int width = 0;
        for (String line : lines) width = Math.max(width, font.width(line));
        root.horizontalSizing(Sizing.fixed(width + 2 * PAD_X));
        root.verticalSizing(Sizing.fixed(lines.length * font.lineHeight - 1 + 2 * PAD_Y));
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) holding = false;
        label.color(Color.ofArgb(enabled ? TEXT : TEXT_DISABLED));
        shadow.color(Color.ofArgb(enabled ? TEXT_SHADOW : TEXT_DISABLED_SHADOW));
    }

    /**
     * Shown on hover, e.g. why the button is disabled; null for none. Also on the labels: owo shows the tooltip of the
     * innermost component under the cursor.
     */
    public void setTooltip(@Nullable Component tooltip) {
        // An empty list for none: owo's tooltip(Component) doesn't take null, and an empty tooltip draws nothing
        List<Component> lines = tooltip == null ? List.of() : List.of(tooltip);
        root.tooltip(lines);
        root.children().forEach(child -> child.tooltip(lines));
    }

    private boolean press() {
        if (!enabled) return false;
        if (hold) {
            holding = true;
            holdStart = System.nanoTime();
        } else {
            playClick();
            action.run();
        }
        return true;
    }

    /** Drops any hold in progress, e.g. when the button is taken off screen */
    public void cancel() {
        holding = false;
    }

    /** How far the hold is, 0 to 1. From the time held rather than ticks, so the line moves smoothly every frame. */
    private float progress() {
        return holding ? Math.min(1f, (System.nanoTime() - holdStart) / (float) HOLD_NANOS) : 0f;
    }

    /** Shown in its hovered state: hovered or held, and enabled */
    private boolean hot() {
        return enabled && (holding || cursorOver());
    }

    /** One state of a two-state icon texture (normal on top, hovered below), drawn only while {@code shown} */
    private static final class StateTexture extends TextureComponent {
        private final BooleanSupplier shown;

        StateTexture(CompatResourceLocation texture, int v, int width, int height, BooleanSupplier shown) {
            super(texture.unwrap(), 0, v, width, height, width, 2 * height);
            this.shown = shown;
        }

        @Override
        //? if >=26.1 {
        /*public void draw(OwoUIGraphics context, int mouseX, int mouseY, float partialTicks, float delta) {
        *///?} else
        public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
            if (shown.getAsBoolean()) super.draw(context, mouseX, mouseY, partialTicks, delta);
        }
    }

    /** Whether the cursor is over the button, its text included, in GUI coordinates */
    private boolean cursorOver() {
        Minecraft mc = Minecraft.getInstance();
        double scale = (double) mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
        return root.isInBoundingBox(mc.mouseHandler.xpos() * scale, mc.mouseHandler.ypos() * scale);
    }

    /** The drawing context's type differs between owo versions (OwoUIDrawContext, OwoUIGraphics): a lambda infers it */
    private Surface background() {
        return (context, component) -> {
            if (!framed) return;
            int x = component.x(), y = component.y(), w = component.width(), h = component.height();
            CompatResourceLocation state = !enabled ? DISABLED : (holding || cursorOver()) ? HOVERED : ACTIVE;
            NinePatchTexture.draw(state.unwrap(), context, x, y, w, h);

            // Progress: the outline's pixels in clockwise order from 12 o'clock, coloured up to how far the hold is
            List<int[]> ring = outline(w, h);
            int lit = Math.round(progress() * ring.size());
            for (int i = 0; i < lit; i++) {
                int[] p = ring.get(i);
                context.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, ringColor);
            }
        };
    }

    /**
     * The outline of the button art for a w x h button, pixel by pixel, clockwise from the middle of the top edge.
     * Its corners are cut by one pixel: the top edge runs from x 2 to w - 3, with a pixel at (w - 2, 1) before the
     * right side, which runs from y 2 to h - 3, and so on round.
     */
    private static List<int[]> outline(int w, int h) {
        List<int[]> points = new ArrayList<>(2 * w + 2 * h);
        for (int x = w / 2; x <= w - 3; x++) points.add(new int[]{x, 0});
        points.add(new int[]{w - 2, 1});
        for (int y = 2; y <= h - 3; y++) points.add(new int[]{w - 1, y});
        points.add(new int[]{w - 2, h - 2});
        for (int x = w - 3; x >= 2; x--) points.add(new int[]{x, h - 1});
        points.add(new int[]{1, h - 2});
        for (int y = h - 3; y >= 2; y--) points.add(new int[]{0, y});
        points.add(new int[]{1, 1});
        for (int x = 2; x < w / 2; x++) points.add(new int[]{x, 0});
        return points;
    }

    public void tick() {
        if (!holding) return;
        // Both read directly each tick: owo's mouseEnter only counts the deepest component under the cursor (so
        // the text would "leave" the button), and MouseHandler.isLeftPressed() isn't updated while a screen is open
        if (!enabled || !cursorOver() || !KeyHelper.isLeftMouseDown()) {
            holding = false;
            return;
        }
        if (progress() >= 1f) {
            holding = false;
            playClick();
            action.run();
        }
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
