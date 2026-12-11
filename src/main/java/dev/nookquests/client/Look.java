package dev.nookquests.client;

import java.util.ArrayList;
import java.util.List;

import dev.nookquests.NookQuests;
import dev.nookquests.progress.QuestState.Status;
import dev.nookquests.quest.Mark;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * The quest book's look: brushed steel in a bevelled brass rim held by rivets, the look of Nookworks' machine screens
 * (the author's own; drawn here anew, as the mod stands alone). The shapes are drawn in code so they fit any size; the
 * steel and the small signs are textures ({@code tools/textures/gen_gui.py}), which a resource pack can repaint.
 */
final class Look {
    private Look() {}

    /**
     * Where the pointer is, for the book's own hovering: nowhere (-1) after a key was the last input. 26.4 hides the
     * cursor when a key is pressed in a screen and lights no widget under it; the book's own map, list and page do the
     * same, or a quest under the hidden cursor would stay lit with its tooltip.
     */
    static int pointerX(GuiGraphicsExtractor g) {
        return net.minecraft.client.Minecraft.getInstance().getLastInputType().isKeyboard() ? -1 : g.mouseX();
    }

    static int pointerY(GuiGraphicsExtractor g) {
        return net.minecraft.client.Minecraft.getInstance().getLastInputType().isKeyboard() ? -1 : g.mouseY();
    }

    static final Identifier STEEL = NookQuests.id("textures/gui/steel.png");
    static final Identifier ICONS = NookQuests.id("textures/gui/icons.png");
    private static final int STEEL_SIZE = 64;
    private static final int ICONS_W = 112;

    // Every color the book draws. Not final: a resource pack's assets/nookquests/nookquests/theme.json sets them by
    // name ("brass_dark": "#6E5424"), read by Theme on every resource reload; these are the defaults.
    static int TITLE = 0xFFE2C27A;
    static int TEXT = 0xFFE6E0CE;
    static int DIM = 0xFFA3A9B2;
    static int GOOD = 0xFF9AD27E;
    /** The green of the game's own experience numbers. */
    static int EXPERIENCE = 0xFF80FF20;
    /** Words and a hovered label under the pointer. */
    static int TEXT_HOVER = 0xFFFFFFFF;

    static int EDGE = 0xFF121418;
    static int BRASS = 0xFFB08A3E;
    static int BRASS_DARK = 0xFF6E5424;
    static int BRASS_LIT = 0xFFE2C27A;
    static int FACE_LIT = 0xFF4A5059;
    static int FACE_DARK = 0xFF2B2F35;
    static int WELL = 0xFF15171B;
    static int SLOT = 0xFF23262B;
    static int SLOT_LIT = 0xFF5A616B;
    static int GREEN = 0xFF5E9A4A;
    static int GREEN_DARK = 0xFF36602C;
    static int GREEN_LIT = 0xFF9AD27E;
    /** The tint the steel texture is drawn with, in a bay and on a quest's face. */
    static int STEEL_TINT = 0xFFB4B8C0;
    static int FACE_TINT = 0xFFC4C8D0;
    static int FACE_TINT_HOVER = 0xFFE8EAEE;
    static int BUTTON = 0xFF3F454E;
    static int BUTTON_HOVER = 0xFF565D68;
    static int BUTTON_OFF = 0xFF30343B;
    static int LOCKED_LIT = 0xFF4A5059;
    static int LOCKED_RIM = 0xFF3A3F47;
    static int LOCKED_DARK = 0xFF24272C;
    /** A quest whose reward waits breathes between these. */
    static int READY_LIT = 0xFFFFE9A8;
    static int READY_GLOW = 0xFFFFFFFF;
    /** The rim around the quest whose page is open: a warm white, not the bare white a frame stands out from. */
    static int CHOSEN = 0xFFFFF1CC;
    static int HOVER_RIM = 0x80FFFFFF;
    static int SHADE = 0xA0181A1E;
    static int LINE = 0xFF4A5059;
    static int LINE_PASSED = 0xFF2E3238;
    static int MAP_DOT = 0xFF24282E;
    static int HINT_BACK = 0xE015171B;
    static int ROW_CHOSEN = 0x50E2C27A;
    static int ROW_HOVER = 0x20FFFFFF;
    static int HOVER_FILL = 0x28FFFFFF;
    static int SCROLL_TRACK = 0x90000000;
    static int PAGE_FADE = 0xC0202328;
    /** A quest nearly done: the glow around it, at its brightest. */
    static int NEAR = 0xFFFFD27A;
    /** Behind the quests followed on the screen while playing. */
    static int HUD_BACK = 0xA015171B;
    /** A note stuck on a quest, on the map; one dealt with. */
    static int NOTE = 0xFFF2E394;
    static int NOTE_DONE = 0xFF8FA08A;

    /** The small signs of {@link #ICONS}: which cell, and how big the sign in it is. */
    enum Sign {
        TICK(0, 9), WAITING(1, 9), LOCK(2, 9), BOX(3, 10), BOX_TICKED(4, 10), BOOK(5, 16), CROSS(6, 9);

        final int cell;
        final int size;

        Sign(int cell, int size) {
            this.cell = cell;
            this.size = size;
        }
    }

    static void sign(GuiGraphicsExtractor g, Sign sign, int x, int y) {
        g.blit(GuiPipeline.TEXTURED, ICONS, x, y, sign.cell * 16, 0, sign.size, sign.size, ICONS_W, 16);
    }

    /** The screen's panel: a black outline with its corners cut, a brass rim lit from the top left, the steel face, a rivet in each corner. */
    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h);
        for (int[] corner : new int[][] {{x + 6, y + 6}, {x + w - 8, y + 6}, {x + 6, y + h - 8}, {x + w - 8, y + h - 8}}) {
            rivet(g, corner[0], corner[1]);
        }
    }

    /** A plate lying on the panel (a quest's page, a toast): the rim and the face, no rivets. */
    static void plate(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h);
    }

    private static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x + 1, y, x + w - 1, y + h, EDGE);
        g.fill(x, y + 1, x + w, y + h - 1, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, BRASS_DARK);  // the rim's shaded side, bottom and right
        g.fill(x + 1, y + 1, x + w - 2, y + h - 2, BRASS_LIT);   // its lit side, top and left
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, BRASS);
        g.fill(x + 3, y + 3, x + w - 3, y + h - 3, FACE_DARK);   // the face sits a little below the rim
        steel(g, x + 4, y + 4, w - 7, h - 7, -1);
        g.fill(x + 4, y + h - 4, x + w - 3, y + h - 3, FACE_LIT);
        g.fill(x + w - 4, y + 4, x + w - 3, y + h - 3, FACE_LIT);
    }

    /** A domed rivet head, 2x2, lit from the top left. */
    static void rivet(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 2, y + 2, FACE_DARK);
        g.fill(x, y, x + 1, y + 1, SLOT_LIT);
        g.fill(x + 1, y + 1, x + 2, y + 2, EDGE);
    }

    /** Steel from the texture over a rectangle, tiled, in {@code tint} (-1: as it is). */
    static void steel(GuiGraphicsExtractor g, int x, int y, int w, int h, int tint) {
        for (int ty = 0; ty < h; ty += STEEL_SIZE) {
            for (int tx = 0; tx < w; tx += STEEL_SIZE) {
                int bw = Math.min(STEEL_SIZE, w - tx);
                int bh = Math.min(STEEL_SIZE, h - ty);
                g.blit(GuiPipeline.TEXTURED, STEEL, x + tx, y + ty, 0, 0, bw, bh, STEEL_SIZE, STEEL_SIZE, tint);
            }
        }
    }

    /** A recess in the panel, a shade darker: its top and left edges in shadow, its bottom and right catching the light. */
    static void bay(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + 1, FACE_DARK);
        g.fill(x, y, x + 1, y + h, FACE_DARK);
        g.fill(x, y + h - 1, x + w, y + h, FACE_LIT);
        g.fill(x + w - 1, y, x + w, y + h, FACE_LIT);
        steel(g, x + 1, y + 1, w - 2, h - 2, STEEL_TINT);
    }

    /** A deep recess, dark as a display's glass: the map lies in it. */
    static void well(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, FACE_DARK);
        g.fill(x + 1, y + 1, x + w, y + h, FACE_LIT);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, EDGE);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, WELL);
    }

    /** A dark sunken slot, 18x18, for an item shown. */
    static void slot(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, FACE_DARK);
        g.fill(x + 1, y + 1, x + 18, y + 18, SLOT_LIT);
        g.fill(x + 1, y + 1, x + 17, y + 17, SLOT);
    }

    /** A button: a brass-rimmed key, lit under the pointer, dull when it does nothing. */
    static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hovered, boolean enabled) {
        g.fill(x + 1, y, x + w - 1, y + h, EDGE);
        g.fill(x, y + 1, x + w, y + h - 1, EDGE);
        int lit = enabled ? BRASS_LIT : SLOT_LIT;
        int dark = enabled ? BRASS_DARK : FACE_DARK;
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, dark);
        g.fill(x + 1, y + 1, x + w - 2, y + h - 2, lit);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, enabled ? (hovered ? BUTTON_HOVER : BUTTON) : BUTTON_OFF);
    }

    /**
     * A quest's place on the map, {@code s} across (26 for a quest of size 1), in its {@code shape}: a plate whose rim
     * says where the quest stands - dull steel while it is not open, brass when open, bright and breathing ({@code pulse}
     * 0 to 1) while its reward waits, green when done. An optional quest's rim is drawn half sunk into the dark.
     */
    static void node(GuiGraphicsExtractor g, int x, int y, int s, Mark.Shape shape, Status status, boolean optional, boolean hovered,
            boolean chosen, float pulse) {
        int lit;
        int rim;
        int dark;
        switch (status) {
            case LOCKED -> {
                lit = LOCKED_LIT;
                rim = LOCKED_RIM;
                dark = LOCKED_DARK;
            }
            case OPEN, WAITING -> {
                lit = BRASS_LIT;
                rim = BRASS;
                dark = BRASS_DARK;
            }
            case CLOSED, UNFOUND -> {
                lit = LOCKED_DARK;
                rim = LOCKED_DARK;
                dark = EDGE;
            }
            case COMPLETE -> {
                lit = mix(READY_LIT, READY_GLOW, pulse);
                rim = mix(BRASS_LIT, READY_LIT, pulse);
                dark = mix(BRASS, BRASS_LIT, pulse);
            }
            default -> {
                lit = GREEN_LIT;
                rim = GREEN;
                dark = GREEN_DARK;
            }
        }
        if (optional) {
            lit = mix(lit, EDGE, 0.45F);
            rim = mix(rim, EDGE, 0.45F);
            dark = mix(dark, EDGE, 0.45F);
        }
        if (chosen) {
            area(g, x, y, s, shape, -2, 0, CHOSEN);
        } else if (hovered) {
            area(g, x, y, s, shape, -1, 0, HOVER_RIM);
        }
        area(g, x, y, s, shape, 0, 0, EDGE);
        area(g, x, y, s, shape, 1, 0, dark);   // the rim's shaded side, bottom and right
        area(g, x, y, s, shape, 1, -1, lit);   // its lit side, top and left
        area(g, x, y, s, shape, 2, 0, rim);
        area(g, x, y, s, shape, 3, 0, EDGE);
        if (status == Status.LOCKED) {
            area(g, x, y, s, shape, 4, 0, SLOT);
        } else {
            int tint = hovered ? FACE_TINT_HOVER : FACE_TINT;
            spans(s, shape, 4, 0, (row, from, to) -> steel(g, x + from, y + row, to - from, 1, tint));
        }
    }

    @FunctionalInterface
    private interface Span {
        void accept(int row, int from, int to);
    }

    /** Fills the shape drawn {@code inset} pixels in from its edge (less than 0: out from it), shifted {@code shift} up and left on its right and bottom. */
    private static void area(GuiGraphicsExtractor g, int x, int y, int s, Mark.Shape shape, int inset, int shift, int color) {
        spans(s, shape, inset, shift, (row, from, to) -> g.fill(x + from, y + row, x + to, y + row + 1, color));
    }

    /**
     * The shape row by row, as runs of pixels from {@code from} to {@code to} (relative to the node's corner). A square
     * has its corners cut by a pixel, as the book's other plates have.
     */
    private static void spans(int s, Mark.Shape shape, int inset, int shift, Span into) {
        for (int row = -2; row < s + 2; row++) {
            int from = Integer.MIN_VALUE;
            for (int col = -2; col <= s + 2; col++) {
                boolean in = col < s + 2 && inside(s, shape, inset, col, row) && (shift == 0 || inside(s, shape, inset, col - shift, row - shift));
                if (in && from == Integer.MIN_VALUE) {
                    from = col;
                } else if (!in && from != Integer.MIN_VALUE) {
                    into.accept(row, from, col);
                    from = Integer.MIN_VALUE;
                }
            }
        }
    }

    /** Whether the pixel at {@code col, row} of a node {@code s} across lies in its shape drawn {@code inset} in. */
    static boolean inside(int s, Mark.Shape shape, int inset, int col, int row) {
        double half = s / 2.0;
        double dx = col + 0.5 - half;
        double dy = row + 0.5 - half;
        double edge = half - inset;
        return switch (shape) {
            case SQUARE -> {
                int lo = inset;
                int hi = s - inset;
                boolean box = col >= lo && col < hi && row >= lo && row < hi;
                boolean corner = (col == lo || col == hi - 1) && (row == lo || row == hi - 1);
                yield box && !(inset <= 0 && corner);
            }
            case ROUND -> dx * dx + dy * dy <= edge * edge;
            case DIAMOND -> Math.abs(dx) + Math.abs(dy) <= edge * 1.15 - 0.2 * inset;
            case HEXAGON -> {
                // flat on top and bottom: its corners at the left and right
                double r = edge + 0.6;
                double ax = Math.abs(dx);
                double ay = Math.abs(dy);
                yield ay <= r * 0.87 && ax * 0.87 + ay * 0.5 <= r * 0.87;
            }
            case GEAR -> {
                double r = Math.sqrt(dx * dx + dy * dy);
                double angle = Math.atan2(dy, dx);
                double teeth = 8;
                double phase = ((angle / (2 * Math.PI) * teeth) % 1 + 1) % 1;
                // the teeth are of the rim alone: from the black line inside the rim in, a plain disc - drawn within the
                // valleys' brass (2 pixels of it), so the teeth stand on a ring and do not float apart from the body
                double tooth = Math.max(2, s / 9.0);
                if (inset >= 3) {
                    yield r <= half - tooth - inset;
                }
                double outer = half - inset;
                yield r <= (phase > 0.25 && phase < 0.75 ? outer : outer - tooth);
            }
        };
    }

    /**
     * A list's scroll bar at {@code x}, from {@code top} to {@code bottom}, when its {@code content} is taller than that:
     * a dark groove and a brass thumb 3 wide, as the page's.
     */
    static void scrollBar(GuiGraphicsExtractor g, int x, int top, int bottom, int scroll, int content) {
        int room = bottom - top;
        if (content <= room) {
            return;
        }
        int thumb = Math.max(10, room * room / content);
        int thumbY = top + (room - thumb) * Math.clamp(scroll, 0, content - room) / Math.max(1, content - room);
        g.fill(x, top, x + 3, bottom, SCROLL_TRACK);
        g.fill(x, thumbY, x + 3, thumbY + thumb, BRASS_LIT);
    }

    /** A small gear, 9 across, for the settings' button: eight teeth around a ring with a hole (pixel art: at this size a shape worked out does not read). */
    private static final String[] GEAR_SIGN = {
            "...#.#...",
            ".#.###.#.",
            "..##.##..",
            ".##...##.",
            "###...###",
            ".##...##.",
            "..##.##..",
            ".#.###.#.",
            "...#.#...",
    };

    static void gearSign(GuiGraphicsExtractor g, int x, int y, int color) {
        for (int row = 0; row < GEAR_SIGN.length; row++) {
            for (int col = 0; col < GEAR_SIGN[row].length(); col++) {
                if (GEAR_SIGN[row].charAt(col) == '#') {
                    g.fill(x + col, y + row, x + col + 1, y + row + 1, color);
                }
            }
        }
    }

    /** The mark of a link: a small brass arrow pointing up and out, as to somewhere else. */
    static void linkSign(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 9, y + 9, EDGE);
        g.fill(x + 1, y + 1, x + 8, y + 8, BRASS_DARK);
        g.fill(x + 3, y + 2, x + 7, y + 3, BRASS_LIT);   // the arrow's head, top right
        g.fill(x + 6, y + 2, x + 7, y + 6, BRASS_LIT);
        for (int i = 0; i < 4; i++) {                     // its shaft, down to the bottom left
            g.fill(x + 5 - i, y + 3 + i, x + 6 - i, y + 4 + i, BRASS_LIT);
        }
    }

    /** The icon of a quest not open yet, in shadow: the inside of its frame darkened. */
    /** The glow around a quest nearly done, breathing with {@code pulse}: drawn before the quest, which covers its inside. */
    static void halo(GuiGraphicsExtractor g, int x, int y, int s, Mark.Shape shape, float pulse) {
        area(g, x, y, s, shape, -2, 0, mix(BRASS_DARK, NEAR, pulse));
    }

    static void shade(GuiGraphicsExtractor g, int x, int y, int s, Mark.Shape shape) {
        area(g, x, y, s, shape, 4, 0, SHADE);
    }

    /** The color of the line from a quest to one that requires it: brass once it is done, dull steel before. */
    static int line(boolean done) {
        return done ? BRASS : LINE;
    }

    static int mix(int from, int to, float t) {
        float u = Math.clamp(t, 0.0F, 1.0F);
        int a = Math.round((from >>> 24) + ((to >>> 24) - (from >>> 24)) * u);
        int r = Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * u);
        int gr = Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * u);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * u);
        return a << 24 | r << 16 | gr << 8 | b;
    }

    /**
     * {@code text} broken into lines no wider than {@code width}: as the game breaks them, but Japanese and Chinese by
     * {@link CjkLines}, each piece in the text's own style - a text of one part; one put together of several styled
     * parts is left to the game, which keeps their styles.
     */
    static List<FormattedCharSequence> lines(Font font, Component text, int width) {
        String plain = text.getString();
        if (!CjkLines.needed(plain) || !text.getSiblings().isEmpty()) {
            return font.split(text, width); // (a text of several parts keeps each part's style: the game's own breaking)
        }
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (String piece : CjkLines.wrap(plain, width, font::width).split("\n")) {
            lines.add(Component.literal(piece).withStyle(text.getStyle()).getVisualOrderText());
        }
        return lines;
    }

    /**
     * Draws {@code text} at most {@code width} wide: cut short with an ellipsis if it is longer. Returns whether it was
     * cut, so the caller can show the whole of it on hover. No text is ever shrunk.
     */
    static boolean fitText(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int width, int color) {
        if (font.width(text) <= width) {
            g.text(font, text, x, y, color, false);
            return false;
        }
        String ellipsis = "…";
        FormattedText cut = font.substrByWidth(text, width - font.width(ellipsis));
        g.text(font, Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of(ellipsis))), x, y, color, false);
        return true;
    }
}
