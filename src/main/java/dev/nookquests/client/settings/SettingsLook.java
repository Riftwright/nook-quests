package dev.nookquests.client.settings;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

import com.mojang.blaze3d.platform.InputConstants;

import dev.nookquests.NookQuests;
import dev.nookquests.client.CjkLines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * The look of the series' settings screens (the user, 2026-12-14: 「できれば背景とかも、NWらしさにこだわって作って欲しい」): a
 * workshop's wall of dark boards under a beam, Thin Rope strung along it with Filament Bulbs alight, the title on a plate
 * the rope holds, and the panels of brushed steel in brass that the machines' screens have. The boards and the beam are
 * vanilla's own block textures by name; the rest is drawn here in code but for the steel and the bulbs' glow
 * (tools/textures/gen_gui.py).
 * <p>
 * The controls are here too: a switch that lights up, a button that steps through choices (right click: back), a slider
 * over steps, a small arrow that puts a setting back. An add-on carries a copy of this file with its own {@link #STEEL}
 * and {@link #GLOW}.
 */
public final class SettingsLook {
    private SettingsLook() {}

    private static final Identifier STEEL = NookQuests.id("textures/gui/steel.png");
    private static final int STEEL_SIZE = 64;
    private static final Identifier GLOW = NookQuests.id("textures/gui/glow.png");
    private static final int GLOW_SIZE = 64;
    private static final Identifier BOARDS = Identifier.withDefaultNamespace("textures/block/spruce_planks.png");
    private static final Identifier BEAM = Identifier.withDefaultNamespace("textures/block/stripped_dark_oak_log.png");

    public static final int TITLE = 0xFFE2C27A;
    public static final int TEXT = 0xFFE6E0CE;
    public static final int DIM = 0xFFA3A9B2;
    public static final int FAINT = 0xFF7C828B;
    private static final int EDGE = 0xFF121418;
    private static final int BRASS = 0xFFB08A3E;
    private static final int BRASS_DARK = 0xFF6E5424;
    private static final int BRASS_LIT = 0xFFE2C27A;
    private static final int FACE = 0xFF3B4048;
    private static final int FACE_LIT = 0xFF4A5059;
    private static final int FACE_DARK = 0xFF2B2F35;
    private static final int WELL = 0xFF15171B;
    private static final int LIT = 0xFFC88A2E;
    private static final int LIT_TOP = 0xFFF0BC5C;

    // ---- the wall

    /** How far down the wall the rope and the title's plate reach: what stands on the wall starts under it. */
    public static final int TOP = 33;
    private static final int BEAM_H = 7;

    /**
     * The whole wall: boards, dark towards the floor, the beam along the top, the rope with {@code bulbs} bulbs strung
     * either side of the title's plate - the one of the group on show ({@code lit}, -1 for none) the brightest.
     */
    public static void wall(GuiGraphicsExtractor g, Font font, int width, int height, Component title, int bulbs, int lit) {
        g.blit(RenderPipelines.GUI_TEXTURED, BOARDS, 0, 0, 0.0F, 0.0F, width, height, 16, 16, 0xFF8C7C78);
        g.fillGradient(0, 0, width, height, 0x10000000, 0xA0080608);
        // the beam, and its shadow on the boards
        for (int x = 0; x < width; x += 16) {
            g.pose().pushMatrix();
            g.pose().translate(x, BEAM_H);
            g.pose().rotate((float) -Math.PI / 2); // the log's grain along the beam
            g.blit(RenderPipelines.GUI_TEXTURED, BEAM, 0, 0, 4.0F, 0.0F, BEAM_H, 16, 16, 16, 0xFF9A8C84);
            g.pose().popMatrix();
        }
        g.fill(0, BEAM_H - 1, width, BEAM_H, 0x90000000);
        g.fillGradient(0, BEAM_H, width, BEAM_H + 7, 0x70000000, 0x00000000);

        int plateW = font.width(title) + 26;
        int plateX = (width - plateW) / 2;
        int plateY = 11;
        int half = (bulbs + 1) / 2;
        for (int pass = 0; pass < 2; pass++) { // every glow first, so none lies over the next bulb
            string(g, -6, BEAM_H - 1, plateX + 4, plateY + 2, half, 0, lit, pass == 0);
            string(g, plateX + plateW - 4, plateY + 2, width + 6, BEAM_H - 1, bulbs - half, half, lit, pass == 0);
        }
        panel(g, plateX, plateY, plateW, 18, false);
        rivet(g, plateX + 5, plateY + 8);
        rivet(g, plateX + plateW - 7, plateY + 8);
        g.centeredText(font, title, width / 2, plateY + 5, TITLE);
    }

    /** One run of rope from (x0, y0) to (x1, y1), sagging between, with {@code n} bulbs on it numbered from {@code first}. */
    private static void string(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int n, int first, int lit, boolean glow) {
        int w = x1 - x0;
        if (w < 8) {
            return;
        }
        float sag = Math.min(9.0F, w / 14.0F);
        if (!glow) {
            for (int x = Math.max(0, x0); x < x1; x++) {
                int y = ropeY(x, x0, y0, w, y1, sag);
                g.fill(x, y + 1, x + 1, y + 3, 0x50000000); // its shadow on the boards
                int twist = Math.floorMod(x, 3);
                g.fill(x, y, x + 1, y + 1, twist == 0 ? 0xFF968060 : twist == 1 ? 0xFFE0D0B0 : 0xFFC4B08C);
                g.fill(x, y + 1, x + 1, y + 2, twist == 0 ? 0xFF6A5840 : 0xFF968060);
            }
        }
        for (int i = 0; i < n; i++) {
            int x = x0 + w * (2 * i + 1) / (2 * n);
            bulb(g, x, ropeY(x, x0, y0, w, y1, sag) + 2, first + i == lit, glow);
        }
    }

    private static int ropeY(int x, int x0, int y0, int w, int y1, float sag) {
        float t = (x - x0) / (float) w;
        return Math.round(y0 + (y1 - y0) * t + sag * 4 * t * (1 - t));
    }

    /** A Filament Bulb hung at (x, y), its cord down the middle: the light it throws, or the bulb itself. */
    private static void bulb(GuiGraphicsExtractor g, int x, int y, boolean bright, boolean glow) {
        if (glow) {
            glow(g, x, y + 7, bright ? 74 : 46, bright ? 0x90FFB964 : 0x50FFA850);
            return;
        }
        g.fill(x, y, x + 1, y + 2, 0xFF1C1A1E);
        g.fill(x - 1, y + 2, x + 2, y + 4, 0xFF3A3432);
        g.fill(x - 1, y + 2, x, y + 4, 0xFF5A4C40);
        int glass = bright ? 0xFFFFE2A4 : 0xFFC98F4A;
        int core = bright ? 0xFFFFFFF2 : 0xFFFFD890;
        g.fill(x - 1, y + 4, x + 2, y + 9, glass);
        g.fill(x - 2, y + 5, x + 3, y + 8, glass);
        g.fill(x, y + 5, x + 1, y + 8, core);
        g.fill(x - 1, y + 6, x + 2, y + 7, core);
        g.fill(x - 1, y + 5, x, y + 6, bright ? 0xFFFFFFFF : 0xFFF0C080);
    }

    /** A soft round light, {@code size} across, centred on (x, y). */
    public static void glow(GuiGraphicsExtractor g, int x, int y, int size, int colour) {
        g.blit(RenderPipelines.GUI_TEXTURED, GLOW, x - size / 2, y - size / 2, 0.0F, 0.0F, size, size,
                GLOW_SIZE, GLOW_SIZE, GLOW_SIZE, GLOW_SIZE, colour);
    }

    // ---- panels

    /** A panel of steel in a brass rim, with rivets in its corners. */
    public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean rivets) {
        g.fill(x + 2, y + h, x + w + 1, y + h + 2, 0x60000000); // its shadow on the wall
        g.fill(x + 1, y, x + w - 1, y + h, EDGE);
        g.fill(x, y + 1, x + w, y + h - 1, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, BRASS_DARK);
        g.fill(x + 1, y + 1, x + w - 2, y + h - 2, BRASS_LIT);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, BRASS);
        g.fill(x + 3, y + 3, x + w - 3, y + h - 3, FACE_DARK);
        steel(g, x + 4, y + 4, w - 7, h - 7, -1);
        if (rivets) {
            rivet(g, x + 5, y + 5);
            rivet(g, x + w - 7, y + 5);
            rivet(g, x + 5, y + h - 7);
            rivet(g, x + w - 7, y + h - 7);
        }
    }

    private static void rivet(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 2, y + 2, BRASS);
        g.fill(x, y, x + 1, y + 1, BRASS_LIT);
        g.fill(x + 1, y + 1, x + 2, y + 2, BRASS_DARK);
    }

    private static void steel(GuiGraphicsExtractor g, int x, int y, int w, int h, int tint) {
        g.blit(RenderPipelines.GUI_TEXTURED, STEEL, x, y, 0.0F, 0.0F, w, h, STEEL_SIZE, STEEL_SIZE, tint);
    }

    /** A recess in a panel, a shade darker: the list, the explanation. */
    public static void bay(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, FACE_LIT);
        g.fill(x, y, x + w - 1, y + h - 1, EDGE);
        steel(g, x + 1, y + 1, w - 2, h - 2, 0xFF8A8E98);
    }

    /** A dark glass, for words typed or shown. */
    public static void well(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean lit) {
        g.fill(x, y, x + w, y + h, lit ? BRASS : FACE_LIT);
        g.fill(x, y, x + w - 1, y + h - 1, lit ? BRASS : EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, WELL);
    }

    private static void key(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover, boolean active) {
        g.fill(x, y, x + w, y + h, EDGE);
        if (!active) {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, FACE_DARK);
            return;
        }
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, hover ? BRASS_LIT : FACE_LIT);
        g.fill(x + 2, y + 2, x + w - 1, y + h - 1, FACE_DARK);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, hover ? FACE_LIT : FACE);
    }

    /** {@code text} in {@code room}, ended with "…" where it does not fit; whether it was cut. */
    public static boolean fit(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int room, int colour) {
        if (font.width(text) <= room) {
            g.text(font, text, x, y, colour, false);
            return false;
        }
        String cut = font.plainSubstrByWidth(text.getString(), Math.max(0, room - font.width("…"))) + "…";
        g.text(font, Component.literal(cut).withStyle(text.getStyle()), x, y, colour, false);
        return true;
    }

    /** {@code text} in lines {@code width} wide, Japanese and Chinese broken between words and never before a 、 or 。 */
    public static List<FormattedCharSequence> wrap(Font font, Component text, int width) {
        String plain = text.getString();
        if (!CjkLines.needed(plain) || !text.getSiblings().isEmpty()) {
            return font.split(text, width);
        }
        List<FormattedCharSequence> lines = new java.util.ArrayList<>();
        for (String piece : CjkLines.wrap(plain, width, font::width).split("\n")) {
            lines.add(Component.literal(piece).withStyle(text.getStyle()).getVisualOrderText());
        }
        return lines;
    }

    // ---- the controls

    /** A button of steel with words on it. */
    public static class Key extends AbstractButton {
        private final Runnable action;

        public Key(int x, int y, int w, int h, Component message, Runnable action) {
            super(x, y, w, h, message);
            this.action = action;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            this.action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            key(g, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isHoveredOrFocused(), this.active);
            Font font = Minecraft.getInstance().font;
            Component text = this.getMessage();
            int room = this.getWidth() - 6;
            int w = Math.min(room, font.width(text));
            fit(g, font, text, this.getX() + (this.getWidth() - w) / 2, this.getY() + (this.getHeight() - 8) / 2, room,
                    this.active ? TEXT : FAINT);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /** The button to the game's own list of every setting: lines, as on paper. */
    public static final class ListKey extends Key {
        public ListKey(int x, int y, int size, Component name, Runnable action) {
            super(x, y, size, size, name, action);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            key(g, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isHoveredOrFocused(), this.active);
            int x = this.getX() + (this.getWidth() - 8) / 2;
            int y = this.getY() + (this.getHeight() - 7) / 2;
            for (int i = 0; i < 3; i++) {
                g.fill(x, y + i * 3, x + 1, y + i * 3 + 1, BRASS_LIT);
                g.fill(x + 2, y + i * 3, x + 8, y + i * 3 + 1, TEXT);
            }
        }
    }

    /** A group on the left: its item's picture and its name; the one on show lit, its edge in brass. */
    public static final class GroupKey extends Key {
        private final ItemStack icon;
        private final BooleanSupplier chosen;

        public GroupKey(int x, int y, int w, int h, Component name, ItemStack icon, BooleanSupplier chosen, Runnable press) {
            super(x, y, w, h, name, press);
            this.icon = icon;
            this.chosen = chosen;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            int x = this.getX();
            int y = this.getY();
            int w = this.getWidth();
            int h = this.getHeight();
            boolean on = this.chosen.getAsBoolean();
            boolean over = this.isHoveredOrFocused();
            if (on) {
                g.fill(x, y, x + w, y + h, 0x50FFB050);
                g.fill(x, y, x + 2, y + h, BRASS_LIT);
            } else if (over) {
                g.fill(x, y, x + w, y + h, 0x28FFFFFF);
            }
            int textX = x + 6;
            if (!this.icon.isEmpty()) {
                g.fakeItem(this.icon, x + 4, y + (h - 16) / 2);
                textX = x + 23;
            }
            fit(g, Minecraft.getInstance().font, this.getMessage(), textX, y + (h - 8) / 2 + (h % 2), x + w - 3 - textX,
                    on ? 0xFFFFE9B8 : over ? 0xFFFFFFFF : TEXT);
        }
    }

    /**
     * On or off: a switch at the right end of its row, its knob a bulb that lights. The whole row is the switch, so the
     * name may be clicked as well; the screen draws the rest of the row.
     */
    public static final class Switch extends AbstractButton {
        public static final int W = 25;
        public static final int H = 12;
        private final java.util.function.Consumer<Boolean> set;
        private boolean on;
        private boolean some;

        public Switch(int x, int y, int w, int h, Component name, boolean on, java.util.function.Consumer<Boolean> set) {
            super(x, y, w, h, name);
            this.on = on;
            this.set = set;
        }

        /** Shown on or off; {@code some}: neither, a switch for several things of which some are on. */
        public void show(boolean on, boolean some) {
            this.on = on;
            this.some = some;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            this.on = !this.on;
            this.set.accept(this.on);
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return CommonComponents.optionStatus(this.getMessage(), this.on);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            int x = this.getX() + this.getWidth() - W;
            int y = this.getY() + (this.getHeight() - H) / 2;
            boolean over = this.active && this.isHoveredOrFocused();
            g.fill(x + 1, y, x + W - 1, y + H, over ? BRASS_LIT : EDGE);
            g.fill(x, y + 1, x + W, y + H - 1, over ? BRASS_LIT : EDGE);
            g.fill(x + 1, y + 1, x + W - 1, y + H - 1, this.on ? this.active ? LIT : 0xFF6E5A38 : WELL);
            if (this.on && this.active) {
                g.fill(x + 1, y + 1, x + W - 1, y + 2, LIT_TOP);
            }
            int kx = this.on ? x + W - 11 : this.some ? x + (W - 10) / 2 : x + 1;
            g.fill(kx + 1, y + 1, kx + 9, y + H - 1, EDGE);
            g.fill(kx, y + 2, kx + 10, y + H - 2, EDGE);
            int glass = !this.on ? this.some && this.active ? 0xFFA8783C : 0xFF5A616B : this.active ? 0xFFFFDF9C : 0xFFA89468;
            int core = !this.on ? this.some && this.active ? 0xFFD8A860 : 0xFF7C838D : this.active ? 0xFFFFFFF0 : 0xFFC4B48C;
            g.fill(kx + 2, y + 2, kx + 8, y + H - 2, glass);
            g.fill(kx + 1, y + 3, kx + 9, y + H - 3, glass);
            g.fill(kx + 3, y + 3, kx + 6, y + 6, core);
            if (this.on && this.active) {
                glow(g, kx + 5, y + 6, 26, 0x60FFC878);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /** One of a few choices: a click goes to the next, one on the arrow at its left end (or a right click) to the one before. */
    public static final class Choice extends AbstractButton {
        private static final int ARROW = 13;
        private final int count;
        private final IntFunction<Component> label;
        private final IntConsumer set;
        private int index;

        public Choice(int x, int y, int w, int h, Component name, int count, int index, IntFunction<Component> label, IntConsumer set) {
            super(x, y, w, h, name);
            this.count = count;
            this.index = index;
            this.label = label;
            this.set = set;
        }

        @Override
        protected boolean isValidClickButton(MouseButtonInfo info) {
            return info.button() == InputConstants.MOUSE_BUTTON_LEFT || info.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            this.step(event.button() == InputConstants.MOUSE_BUTTON_RIGHT || event.hasShiftDown() || event.x() < this.getX() + ARROW ? -1 : 1);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            this.step(input.hasShiftDown() ? -1 : 1);
        }

        private void step(int by) {
            this.index = Math.floorMod(this.index + by, this.count);
            this.set.accept(this.index);
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return CommonComponents.optionNameValue(this.getMessage(), this.label.apply(this.index));
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            int x = this.getX();
            int y = this.getY();
            boolean over = this.active && this.isHoveredOrFocused();
            key(g, x, y, this.getWidth(), this.getHeight(), over, this.active);
            Font font = Minecraft.getInstance().font;
            Component text = this.label.apply(this.index);
            int room = this.getWidth() - 2 * ARROW + 4;
            int w = Math.min(room, font.width(text));
            fit(g, font, text, x + (this.getWidth() - w) / 2, y + (this.getHeight() - 8) / 2, room, this.active ? TEXT : FAINT);
            boolean back = over && this.isHovered() && mouseX < x + ARROW;
            boolean onward = over && this.isHovered() && !back;
            for (int i = 0; i < 3; i++) { // how it goes: one to the left, one to the right
                int up = y + this.getHeight() / 2 - 1 - i;
                g.fill(x + 5 + i, up, x + 6 + i, up + 1 + 2 * i, back ? 0xFFFFE9B8 : this.active ? BRASS_LIT : FAINT);
                g.fill(x + this.getWidth() - 6 - i, up, x + this.getWidth() - 5 - i, up + 1 + 2 * i, onward ? 0xFFFFE9B8 : this.active ? BRASS_LIT : FAINT);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /** A number chosen from steps: the number, and a groove beside it that fills with light up to the knob. */
    public static final class Slider extends AbstractWidget {
        private final int count;
        private final IntFunction<Component> label;
        private final IntConsumer set;
        /** The room the number has at the left, as wide as the widest of the steps'. */
        private final int number;
        private int index;

        public Slider(int x, int y, int w, int h, Component name, int count, int index, IntFunction<Component> label, IntConsumer set) {
            super(x, y, w, h, name);
            this.count = count;
            this.index = index;
            this.label = label;
            this.set = set;
            int widest = 0;
            for (int i = 0; i < count; i++) {
                widest = Math.max(widest, Minecraft.getInstance().font.width(label.apply(i)));
            }
            this.number = Math.min(widest + 5, w / 2);
        }

        private void to(int index) {
            int i = Math.max(0, Math.min(this.count - 1, index));
            if (i != this.index) {
                this.index = i;
                this.set.accept(i);
            }
        }

        private void at(double mouseX) {
            this.to((int) Math.round((mouseX - this.getX() - this.number - 3) / (this.width - this.number - 6) * (this.count - 1)));
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            this.at(event.x());
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dx, double dy) {
            this.at(event.x());
        }

        /** The arrow keys go a step at a time, for a number the pointer is too coarse for. */
        @Override
        public boolean keyPressed(KeyEvent event) {
            if (this.active && (event.isLeft() || event.isRight())) {
                this.to(this.index + (event.isLeft() ? -1 : 1));
                return true;
            }
            return false;
        }

        @Override
        public void playDownSound(SoundManager sounds) {}

        @Override
        public void onRelease(MouseButtonEvent event) {
            super.playDownSound(Minecraft.getInstance().getSoundManager());
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            int x = this.getX() + this.number;
            int w = this.width - this.number;
            int y = this.getY() + this.height / 2 - 3;
            boolean over = this.active && this.isHoveredOrFocused();
            Font font = Minecraft.getInstance().font;
            Component text = this.label.apply(this.index);
            int room = this.number - 4;
            fit(g, font, text, x - 5 - Math.min(room, font.width(text)), this.getY() + (this.height - 8) / 2, room, this.active ? TEXT : FAINT);
            g.fill(x, y, x + w, y + 6, over ? BRASS : EDGE);
            g.fill(x + 1, y + 1, x + w - 1, y + 5, WELL);
            int knob = x + 3 + (this.count < 2 ? 0 : Math.round((w - 6) * this.index / (float) (this.count - 1)));
            g.fill(x + 1, y + 1, knob, y + 5, this.active ? LIT : 0xFF6E5A38);
            if (this.active) {
                g.fill(x + 1, y + 1, knob, y + 2, LIT_TOP);
            }
            g.fill(knob - 3, y - 3, knob + 4, y + 9, EDGE);
            g.fill(knob - 2, y - 2, knob + 3, y + 8, !this.active ? FACE_LIT : over ? BRASS_LIT : BRASS);
            g.fill(knob - 2, y - 2, knob + 2, y - 1, this.active ? BRASS_LIT : FACE_LIT);
            g.fill(knob, y, knob + 1, y + 6, BRASS_DARK);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, Component.translatable("gui.narrate.slider",
                    CommonComponents.optionNameValue(this.getMessage(), this.label.apply(this.index))));
        }
    }

    /** A small arrow turning back: puts the setting beside it back to its default. Only there while it is not. */
    public static final class Reset extends AbstractButton {
        public static final int SIZE = 11;
        private static final String[] ARROW = {
            "..#....",
            ".####..",
            "#.#..#.",
            ".....#.",
            "#....#.",
            ".####.."};
        private final Runnable action;

        public Reset(int x, int y, Component name, Runnable action) {
            super(x, y, SIZE, SIZE, name);
            this.action = action;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            this.action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            int colour = this.isHoveredOrFocused() ? 0xFFFFE9B8 : BRASS;
            for (int row = 0; row < ARROW.length; row++) {
                for (int col = 0; col < ARROW[row].length(); col++) {
                    if (ARROW[row].charAt(col) == '#') {
                        g.fill(this.getX() + 2 + col, this.getY() + 2 + row, this.getX() + 3 + col, this.getY() + 3 + row, colour);
                    }
                }
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /** A magnifying glass, 8 square. */
    public static void lens(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x + 1, y, x + 5, y + 1, DIM);
        g.fill(x + 1, y + 5, x + 5, y + 6, DIM);
        g.fill(x, y + 1, x + 1, y + 5, DIM);
        g.fill(x + 5, y + 1, x + 6, y + 5, DIM);
        g.fill(x + 5, y + 5, x + 6, y + 6, BRASS_LIT);
        g.fill(x + 6, y + 6, x + 8, y + 8, BRASS_LIT);
    }

    /** The scrollbar of a list: its groove, and the knob while there is something to scroll. */
    public static void scrollbar(GuiGraphicsExtractor g, int x, int y, int h, int knobY, int knobH, boolean held) {
        g.fill(x, y, x + 5, y + h, EDGE);
        if (knobH < h) {
            g.fill(x + 1, knobY + 1, x + 4, knobY + knobH - 1, held ? BRASS_LIT : BRASS);
            g.fill(x + 1, knobY + 1, x + 2, knobY + knobH - 1, BRASS_LIT);
        }
    }
}
