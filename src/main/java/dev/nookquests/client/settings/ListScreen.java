package dev.nookquests.client.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A screen of the series with a list on it, on the workshop's wall ({@link SettingsLook}): rows under headings, each with
 * its picture, its name and a control at its right end, in one column or two, scrolled by the wheel, the bar or the
 * keyboard, and a recess under the list for what the row under the pointer is about. The settings, a world's parts and
 * what switching them off takes are all laid out on it.
 */
public abstract class ListScreen extends Screen {
    protected static final int PAD = 8;
    protected static final int MAX_W = 500;
    protected static final int ROW = 18;
    protected static final int HEADING = 17;
    /** How wide a row's control is, but for a switch. */
    protected static final int CONTROL = 100;

    /**
     * A row of the list, or a heading ({@code heading}) over rows: what it is for, its name and picture, its control and
     * the arrow putting it back, and where it stands, before scrolling.
     */
    public record Line(@Nullable Object of, Component name, @Nullable String icon, boolean heading, @Nullable AbstractWidget widget,
            SettingsLook.@Nullable Reset reset, int x, int w, int top, int height) {}

    protected final List<Line> lines = new ArrayList<>();
    protected int scroll;
    /** Where the scrollbar's knob was taken hold of, or -1. */
    private double held = -1;

    // the panel the list is on, the list's frame in it, the recess for the note, and the rows' own room
    protected int rightX;
    protected int rightW;
    protected int listTop;
    protected int listBottom;
    protected int noteTop;
    protected int noteH;
    protected int listX;
    protected int listW;

    protected ListScreen(Component title) {
        super(title);
    }

    /** The panel at {@code x}, {@code w} wide: the list from {@code top} down to a recess {@code noteH} high over {@code bottom}. */
    protected final void frame(int x, int w, int top, int bottom, int noteH) {
        this.rightX = x;
        this.rightW = w;
        this.listX = x + 9;
        this.listW = w - 18 - 7;
        this.noteH = noteH;
        this.noteTop = bottom - noteH;
        this.listTop = top;
        this.listBottom = noteH == 0 ? bottom : this.noteTop - 4;
    }

    /** The list's and the note's recesses, over the panel. */
    protected final void bays(GuiGraphicsExtractor g) {
        SettingsLook.bay(g, this.rightX + 6, this.listTop - 1, this.rightW - 12, this.listBottom - this.listTop + 2);
        if (this.noteH > 0) {
            SettingsLook.bay(g, this.rightX + 6, this.noteTop, this.rightW - 12, this.noteH);
        }
    }

    /** A row's width with two abreast. */
    protected final int halfW() {
        return (this.listW - 8) / 2;
    }

    /** Whether a switch called {@code name} reads whole in half the list's width, in two lines at most; else its row is the list's. */
    protected final boolean fitsHalf(Component name) {
        int room = this.halfW() - 21 - SettingsLook.Switch.W - SettingsLook.Reset.SIZE - 5;
        return this.listW >= 236 && this.font.split(name, room).size() <= 2;
    }

    /** The rows gone, with their controls. */
    protected final void clearLines() {
        for (Line line : this.lines) {
            if (line.widget() != null) {
                this.removeWidget(line.widget());
            }
            if (line.reset() != null) {
                this.removeWidget(line.reset());
            }
        }
        this.lines.clear();
    }

    /** The rows' controls put in, once every row is in {@link #lines}: drawn by the list itself, inside its frame. */
    protected final void linesDone() {
        for (Line line : this.lines) {
            if (line.widget() != null) {
                this.addWidget(line.widget());
            }
            if (line.reset() != null) {
                this.addWidget(line.reset());
            }
        }
        this.place();
    }

    protected final int contentH() {
        int end = 0;
        for (Line line : this.lines) {
            end = Math.max(end, line.top() + line.height());
        }
        return end;
    }

    private int listH() {
        return this.listBottom - this.listTop - 4;
    }

    /** Sets each row's control at its place under the scroll. */
    protected final void place() {
        this.scroll = Math.max(0, Math.min(this.scroll, this.contentH() - this.listH()));
        for (Line line : this.lines) {
            int y = this.listTop + 2 + line.top() - this.scroll;
            AbstractWidget widget = line.widget();
            if (widget != null) {
                widget.setY(y + (line.height() - widget.getHeight()) / 2 + (widget instanceof EditBox ? 1 : 0));
            }
            if (line.reset() != null) {
                line.reset().setY(y + (line.height() - SettingsLook.Reset.SIZE) / 2);
            }
        }
    }

    // ---- the mouse and the keyboard

    /** Whether {@code child} is of a row, which is neither seen nor clicked outside the list's frame. */
    private boolean cutOff(GuiEventListener child, double y) {
        return (y < this.listTop || y >= this.listBottom)
                && this.lines.stream().anyMatch(line -> line.widget() == child || line.reset() == child);
    }

    /** The arrow back stands on a switch's row, which is a button whole: the arrow is asked first. */
    @Override
    public Optional<GuiEventListener> getChildAt(double x, double y) {
        for (Line line : this.lines) {
            if (line.reset() != null && line.reset().isMouseOver(x, y) && !this.cutOff(line.reset(), y)) {
                return Optional.of(line.reset());
            }
        }
        for (GuiEventListener child : this.children()) {
            if (child.isMouseOver(x, y) && !this.cutOff(child, y)) {
                return Optional.of(child);
            }
        }
        return Optional.empty();
    }

    private boolean overList(double x, double y) {
        return x >= this.rightX && x < this.rightX + this.rightW && y >= this.listTop && y < this.listBottom;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.overList(mouseX, mouseY)) {
            this.scroll -= (int) Math.round(scrollY * ROW * 2);
            this.place();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private int barX() {
        return this.rightX + this.rightW - 7 - 5;
    }

    private int knobH() {
        int h = this.listBottom - this.listTop;
        return this.contentH() <= this.listH() ? h : Math.max(14, h * this.listH() / this.contentH());
    }

    private int knobY() {
        int max = this.contentH() - this.listH();
        return this.listTop + (max <= 0 ? 0 : (this.listBottom - this.listTop - this.knobH()) * this.scroll / max);
    }

    private void drag(double mouseY) {
        int room = this.listBottom - this.listTop - this.knobH();
        this.scroll = room <= 0 ? 0 : (int) Math.round((mouseY - this.held - this.listTop) * (this.contentH() - this.listH()) / room);
        this.place();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && event.x() >= this.barX() - 1 && event.x() < this.barX() + 7
                && event.y() >= this.listTop && event.y() < this.listBottom && this.contentH() > this.listH()) {
            boolean onKnob = event.y() >= this.knobY() && event.y() < this.knobY() + this.knobH();
            this.held = onKnob ? event.y() - this.knobY() : this.knobH() / 2.0;
            this.drag(event.y());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.held >= 0) {
            this.drag(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.held = -1;
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean done = super.keyPressed(event);
        // Tab or an arrow may have gone to a row out of sight: brought into the list
        for (Line line : this.lines) {
            if (line.widget() != null && line.widget() == this.getFocused()) {
                if (line.top() < this.scroll) {
                    this.scroll = line.top();
                } else if (line.top() + line.height() > this.scroll + this.listH()) {
                    this.scroll = line.top() + line.height() - this.listH();
                }
                this.place();
                break;
            }
        }
        return done;
    }

    // ---- drawing

    /** The rows in their frame and the bar beside them; the row under the pointer, or the one the keyboard is on. */
    protected final @Nullable Line drawList(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        Line at = null;
        boolean inList = this.overList(mouseX, mouseY);
        g.enableScissor(this.rightX + 7, this.listTop, this.rightX + this.rightW - 7, this.listBottom);
        for (Line line : this.lines) {
            int y = this.listTop + 2 + line.top() - this.scroll;
            if (y + line.height() <= this.listTop || y >= this.listBottom) {
                continue;
            }
            AbstractWidget w = line.widget();
            boolean over = inList && mouseX >= line.x() - 2 && mouseX < line.x() + line.w() + 2 && mouseY >= y && mouseY < y + line.height();
            boolean on = !line.heading() && (over || w != null && w.isFocused());
            if (over && line.of() != null || at == null && w != null && w.isFocused()) {
                at = line;
            }
            if (on) {
                g.fill(line.x() - 1, y, line.x() + line.w() + 1, y + line.height(), 0x1CFFFFFF);
            }
            this.row(g, line, y);
            if (w instanceof EditBox) {
                SettingsLook.well(g, w.getX() - 4, w.getY() - 3, CONTROL, 14, w.isFocused());
            }
            if (w != null) {
                w.extractRenderState(g, mouseX, mouseY, a);
            }
            if (line.reset() != null) {
                line.reset().extractRenderState(g, mouseX, mouseY, a);
            }
        }
        g.disableScissor();
        SettingsLook.scrollbar(g, this.barX(), this.listTop, this.listBottom - this.listTop, this.knobY(), this.knobH(), this.held >= 0);
        return at;
    }

    /** A row's picture and name; a name longer than its room goes on two lines, or ends in "…" where two are too few. */
    private void row(GuiGraphicsExtractor g, Line line, int y) {
        int x = line.x() + 1;
        if (line.heading() ? line.icon() != null && itemsReady() : itemsReady()) {
            if (line.icon() != null) {
                g.fakeItem(stack(line.icon()), x, y + (line.heading() ? 0 : 1));
            }
            x += 20;
        }
        AbstractWidget w = line.widget();
        int taken = w == null ? 0 : w instanceof SettingsLook.Switch ? SettingsLook.Switch.W : CONTROL;
        int room = line.x() + line.w() - taken - (line.reset() != null ? SettingsLook.Reset.SIZE + 5 : 4) - x;
        if (line.heading()) {
            SettingsLook.fit(g, this.font, line.name(), x, y + 5, room, SettingsLook.TITLE);
            int from = x + Math.min(room, this.font.width(line.name())) + 5;
            if (from < x + room) {
                g.horizontalLine(from, x + room, y + 9, 0x50B08A3E);
            }
            return;
        }
        int colour = w == null || w.active ? SettingsLook.TEXT : SettingsLook.FAINT;
        List<FormattedCharSequence> split = this.font.width(line.name()) <= room ? List.of() : this.font.split(line.name(), Math.max(20, room));
        if (split.size() != 2) {
            SettingsLook.fit(g, this.font, line.name(), x, y + 5, room, colour);
            return;
        }
        g.text(this.font, split.get(0), x, y, colour, false);
        g.text(this.font, split.get(1), x, y + 9, colour, false);
    }

    /**
     * The note under the list: a title, words of small print beside it (or under it where they do not fit), a warning and
     * the explanation, starting {@code indent} in from the recess's side.
     */
    protected final void note(GuiGraphicsExtractor g, int mouseX, int mouseY, int indent, Component title, @Nullable Component print,
            @Nullable Component warning, Component body) {
        Font font = this.font;
        int x0 = this.rightX + 6;
        int x1 = x0 + this.rightW - 12;
        int x = x0 + 7 + indent;
        int y = this.noteTop + 6;
        int width = x1 - 6 - x;
        SettingsLook.fit(g, font, title, x, y, width, 0xFFFFE9B8);
        int used = Math.min(width, font.width(title));
        y += 11;
        if (print != null) {
            int w = font.width(print);
            if (used + 10 + w <= width) {
                g.text(font, print, x1 - 6 - w, y - 11, SettingsLook.FAINT, false);
            } else {
                SettingsLook.fit(g, font, print, x, y, width, SettingsLook.FAINT);
                y += 10;
            }
        }
        if (warning != null) {
            for (FormattedCharSequence line : SettingsLook.wrap(font, warning, width)) {
                g.text(font, line, x, y, 0xFFE88A78, false);
                y += 9;
            }
            y += 1;
        }
        List<FormattedCharSequence> split = SettingsLook.wrap(font, body, width);
        int fits = Math.max(0, (this.noteTop + this.noteH - 3 - y) / 9);
        for (int i = 0; i < Math.min(fits, split.size()); i++) {
            g.text(font, split.get(i), x, y + i * 9, SettingsLook.TEXT, false);
        }
        if (split.size() > fits) {
            // more than the room holds: marked, and the whole of it shown with the pointer over it
            g.text(font, "…", x1 - 5 - font.width("…"), this.noteTop + this.noteH - 11, SettingsLook.TITLE, false);
            if (mouseX >= x0 && mouseX < x1 && mouseY >= this.noteTop && mouseY < this.noteTop + this.noteH) {
                g.setTooltipForNextFrame(SettingsLook.wrap(font, body, Math.min(320, this.width - 40)), mouseX, mouseY);
            }
        }
    }

    protected static ItemStack stack(String id) {
        if (!itemsReady()) {
            return ItemStack.EMPTY;
        }
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    /**
     * Whether an item can be made at all: in 26.3 items have their components only once a world's registries are in,
     * so on the title screen the pictures are left out (making one threw and closed the game, the 1.8 review).
     */
    protected static boolean itemsReady() {
        return Items.BARRIER.builtInRegistryHolder().areComponentsBound();
    }

    /** The keyboard kept on the row for {@code of}, its rows made again. */
    protected final void focusRow(@Nullable Object of) {
        for (Line line : this.lines) {
            if (of != null && Objects.equals(line.of(), of) && line.widget() != null) {
                this.setFocused(line.widget());
            }
        }
    }
}
