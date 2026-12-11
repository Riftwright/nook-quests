package dev.nookquests.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import dev.nookquests.net.Network;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.QuestNotes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * The notes stuck on a quest, and a box to stick another: for those who may edit the book, as they play. Each note
 * says who stuck it and when, and the answer of whoever keeps the book; it is marked done, or taken off, from here.
 */
final class NoteScreen extends Screen {
    /**
     * How long the notes' buttons rest after one is pressed, and after the notes shown change (ms): a click doubled
     * may find, by its second press, the server's answer to the first come and the next note slid into the place
     * pressed (seen in the game at 0.3 s and at 0.5 s) - a note is pressed only once it has been seen where it is.
     */
    private static final long SETTLE = 500;
    private final Screen parent;
    private long pressedAt = Long.MIN_VALUE / 2;
    private long changedAt = Long.MIN_VALUE / 2;
    private @Nullable List<QuestNotes.Note> seen;
    private final BookData.QuestEntry quest;
    private int px;
    private int py;
    private int pw;
    private int ph;
    private int scroll;
    private int listHeight;
    private MultiLineEditBox box;
    private final List<Hit> hits = new ArrayList<>();

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean holds(double mx, double my) {
            return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    NoteScreen(Screen parent, BookData.QuestEntry quest) {
        super(Component.translatable("gui.nookquests.notes"));
        this.parent = parent;
        this.quest = quest;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        this.pw = Math.min(this.width - 12, 360);
        this.ph = Math.min(this.height - 12, 240);
        this.px = (this.width - this.pw) / 2;
        this.py = (this.height - this.ph) / 2;
        String typed = this.box == null ? "" : this.box.getValue();
        this.box = MultiLineEditBox.builder().setX(this.px + 8).setY(this.py + this.ph - 26 - 44).build(this.font, this.pw - 16, 32,
                Component.translatable("gui.nookquests.notes.hint"));
        this.box.setCharacterLimit(QuestNotes.LONGEST);
        this.box.setValue(typed);
        this.addRenderableWidget(this.box);
        Component stick = Component.translatable("gui.nookquests.notes.add");
        int sw = this.font.width(stick) + 16;
        this.addRenderableWidget(BrassButton.of(stick, b -> this.stick(), this.px + 8, this.py + this.ph - 22, sw, 16));
        Component close = Component.translatable("gui.nookquests.edit.close");
        int cw = this.font.width(close) + 16;
        this.addRenderableWidget(BrassButton.of(close, b -> this.onClose(), this.px + this.pw - 8 - cw, this.py + this.ph - 22, cw, 16));
        this.setInitialFocus(this.box);
    }

    /** The words of the note last stuck: the box keeps them until the note is on the list (a note refused is not lost). */
    private @Nullable String sticking;

    private void stick() {
        String text = this.box.getValue().strip();
        if (!text.isEmpty()) {
            ClientPacketDistributor.sendToServer(new Network.Act(Network.Act.NOTE_ADD, this.quest.id(), text, ClientQuests.generation()));
            this.sticking = text;
        }
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float a = g.partialTicks();
        super.extractBackground(g);
        Look.panel(g, this.px, this.py, this.pw, this.ph);
        Look.fitText(g, this.font, Component.translatable("gui.nookquests.notes.heading", this.quest.title()), this.px + 10, this.py + 8,
                this.pw - 20, Look.TITLE);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = Look.pointerX(g), mouseY = Look.pointerY(g);
        float a = g.partialTicks();
        super.extractRenderState(g);
        this.hits.clear();
        int left = this.px + 10;
        int right = this.px + this.pw - 10;
        int top = this.py + 22;
        int bottom = this.py + this.ph - 26 - 48;
        Look.well(g, this.px + 6, top - 2, this.pw - 12, bottom - top + 4);
        List<QuestNotes.Note> notes = ClientQuests.notes(this.quest.id());
        if (!notes.equals(this.seen)) {
            if (this.seen != null) {
                this.changedAt = Util.getMillis();
            }
            this.seen = notes;
            if (this.sticking != null && notes.stream().anyMatch(note -> note.text().equals(this.sticking))) {
                this.box.setValue(""); // (it is stuck: the box is free again)
                this.sticking = null;
            }
        }
        this.scroll = Math.clamp(this.scroll, 0, Math.max(0, this.listHeight - (bottom - top)));
        g.enableScissor(this.px + 7, top, this.px + this.pw - 7, bottom);
        int y = top + 2 - this.scroll;
        if (notes.isEmpty()) {
            g.text(this.font, Component.translatable("gui.nookquests.notes.none"), left, y, Look.DIM, false);
        }
        for (int i = 0; i < notes.size(); i++) {
            QuestNotes.Note note = notes.get(i);
            int index = i;
            // the note's own buttons at the right of its first line: done (or not), off
            Component doneLabel = Component.translatable(note.done() ? "gui.nookquests.notes.undo" : "gui.nookquests.notes.done");
            int dw = this.font.width(doneLabel) + 8;
            int xw = 13;
            int bx = right - xw - 4 - dw;
            boolean visible = y >= top && y + 14 <= bottom; // (a button cut by the list's edge is not pressed: the box lies below)
            this.button(g, doneLabel, bx, y, dw, mouseX, mouseY, visible, () -> this.act(Network.Act.NOTE_DONE, index, note));
            this.button(g, Component.empty(), right - xw, y, xw, mouseX, mouseY, visible, () -> this.act(Network.Act.NOTE_REMOVE, index, note));
            Look.sign(g, Look.Sign.CROSS, right - xw + 2, y + 3);
            int textRight = bx - 6;
            int rowTop = y;
            for (FormattedCharSequence line : Look.lines(this.font, Component.literal(note.text()), textRight - left)) {
                g.text(this.font, line, left, y + 3, note.done() ? Look.DIM : Look.TEXT, false);
                y += 9;
            }
            y = Math.max(y + 4, rowTop + 16);
            Component by = Component.translatable(note.done() ? "gui.nookquests.notes.by_done" : "gui.nookquests.notes.by", note.by(), note.at());
            g.text(this.font, by, left, y, note.done() ? Look.GOOD : Look.DIM, false);
            y += 10;
            if (!note.answer().isEmpty()) {
                for (FormattedCharSequence line : Look.lines(this.font, Component.translatable("gui.nookquests.notes.answer", note.answer()), right - left - 8)) {
                    g.text(this.font, line, left + 8, y, Look.TITLE, false);
                    y += 9;
                }
            }
            y += 4;
            g.fill(left, y - 2, right, y - 1, Look.FACE_DARK);
            y += 2;
        }
        g.disableScissor();
        this.listHeight = y + this.scroll - top;
        Look.scrollBar(g, this.px + this.pw - 6, top, bottom, this.scroll, this.listHeight);
    }

    private void button(GuiGraphicsExtractor g, Component label, int x, int y, int w, int mouseX, int mouseY, boolean visible, Runnable action) {
        boolean over = visible && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 14;
        Look.button(g, x, y, w, 14, over, true);
        g.text(this.font, label, x + (w - this.font.width(label)) / 2, y + 3, over ? Look.TEXT_HOVER : Look.TEXT, false);
        if (visible) {
            this.hits.add(new Hit(x, y, w, 14, action));
        }
    }

    private void act(int action, int index, QuestNotes.Note note) {
        long now = Util.getMillis();
        if (now - this.pressedAt < SETTLE || now - this.changedAt < SETTLE) {
            return; // (a click doubled, or the notes moved under the pointer: see SETTLE)
        }
        this.pressedAt = now;
        ClientPacketDistributor.sendToServer(new Network.Act(action, this.quest.id(), QuestNotes.Note.named(index, note), ClientQuests.generation()));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (Hit hit : this.hits) {
                if (hit.holds(event.x(), event.y())) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
                    hit.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (y < this.py + this.ph - 26 - 48) {
            this.scroll -= (int) Math.round(scrollY * 12);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }
}
