package dev.nookquests.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;

import dev.nookquests.net.Network;
import dev.nookquests.progress.QuestState;
import dev.nookquests.progress.QuestState.Status;
import dev.nookquests.Editing;
import dev.nookquests.progress.TeamTalk;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.Repeat;
import dev.nookquests.quest.Mark;
import dev.nookquests.quest.PlayTasks;
import dev.nookquests.quest.Reward;
import dev.nookquests.quest.Rewards;
import dev.nookquests.quest.Task;
import dev.nookquests.quest.Totals;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * The quest book: one screen. On the left the chapters; beside them the chosen chapter's map - a plate a quest, lines
 * from each to the quests that require it, dragged about and zoomed with the wheel; a click on a quest lays its page
 * over the right of the map: what it says, what to do and how far that has got, what it gives, and the button that
 * claims it. The game goes on behind it.
 *
 * <p>Everything shown is what the server last said ({@link ClientQuests}); a claim or a tick is asked of the server,
 * and shows when the server says so.
 */
public final class QuestScreen extends Screen {
    /** From one place on the map to the next, across and down, and a quest's plate. */
    private static final int CELL_W = 40;
    private static final int CELL_H = 34;
    private static final int NODE = 26;
    /** The strip over the map: a name and {@link #STRIP_LINES} lines under it. */
    private static final int STRIP_H = 35;
    private static final int STRIP_LINES = 2;
    private static final float[] ZOOMS = {0.5F, 0.75F, 1.0F, 1.5F, 2.0F};
    private static final int ROW = 24;
    /** A group's name over its chapters in the list. */
    private static final int HEADING = 17;

    /** Kept while the game runs: the chapter last looked at, where each chapter's map was left, whether a map was ever moved. */
    private static @Nullable Identifier lastChapter;
    private static boolean mapMoved;
    private static final Map<Identifier, float[]> VIEWS = new HashMap<>();

    private int px;
    private int py;
    private int pw;
    private int ph;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int mapX;
    private int mapY;
    private int mapW;
    private int mapH;
    /** The chapter row under the pointer this frame, for the strip. */
    private BookData.@Nullable ChapterEntry overChapter;

    private @Nullable Identifier chapter;
    private @Nullable Identifier chosen;
    /** What the open page's own button does (claim, start, take the road), for the Enter key; none while it has none. */
    private @Nullable Runnable pageAction;
    /** The place on the map at the middle of its window, and which of {@link #ZOOMS}. */
    private float viewX;
    private float viewY;
    private int zoom = 2;
    private int listScroll;
    /** The chapter shown has changed: the list scrolls to its row, if it is out of sight (a book opened again, a search). */
    private boolean listToChapter;
    private int pageScroll;
    private int pageHeight;
    private int seenVersion = -1;

    private boolean dragging;
    private boolean dragMoved;
    private double dragTravel;
    private @Nullable Identifier pressed;
    /** In the edit mode: the quest (or link) pressed, which a drag moves, and where it is dragged to (in map places). */
    private ClientQuests.@Nullable Node pressedNode;
    private boolean moving;
    private float moveX;
    private float moveY;
    /** Whether the book is in its edit mode: a click opens a quest's editor, a drag moves it, shift-clicks join quests. */
    private static boolean editMode;
    /** In the edit mode, the quest shift-clicked first: the next shift-clicked one requires it (or no longer does). */
    private @Nullable Identifier linkFrom;
    /** In the edit mode, whether a click joins quests (as a shift-click does) instead of opening the editor. */
    private static boolean joining;
    /** The edit mode's hint is shown until the map is first clicked in it. */
    private static boolean editHintGone;

    /** What can be clicked this frame, last drawn last. */
    private final List<Hit> hits = new ArrayList<>();

    /** The chosen quest's page, worked out once a choice. */
    private @Nullable Identifier pageOf;
    /** The pages of quests with no tasks this book has told the server were read (quest@generation). */
    private final Set<String> readSent = new HashSet<>();
    private final List<Component> taskLines = new ArrayList<>();
    private final List<ItemStack> rewardIcons = new ArrayList<>();
    private final List<ItemStack> choiceIcons = new ArrayList<>();
    /** Of the open page's rewards to choose from, the one picked: -1, none yet. */
    private int choice = -1;

    /** How many pixels across a quest's frame is, by its size. */
    private static int across(ClientQuests.Node node) {
        return Math.round(NODE * node.mark().size());
    }

    /** Where {@code quest} stands on the chapter shown: itself, or a link to it; null if neither is there. */
    private ClientQuests.@Nullable Node nodeOf(Identifier quest) {
        if (this.chapter == null) {
            return null;
        }
        for (ClientQuests.Node node : ClientQuests.nodesIn(this.chapter, editMode)) {
            if (node.quest().id().equals(quest)) {
                return node;
            }
        }
        return null;
    }

    /** The items drawn on the page this frame, where they are: what JEI's R and U look up ({@link #itemAt}). */
    private final List<Shown> shown = new ArrayList<>();

    public record Shown(int x, int y, int w, int h, ItemStack stack) {}

    /** The item drawn under the pointer: a task's or a reward's, on the open page. */
    public java.util.Optional<Shown> itemAt(double mouseX, double mouseY) {
        for (Shown item : this.shown) {
            if (mouseX >= item.x() && mouseX < item.x() + item.w() && mouseY >= item.y() && mouseY < item.y() + item.h()) {
                return java.util.Optional.of(item);
            }
        }
        return java.util.Optional.empty();
    }

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean holds(double mx, double my) {
            return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    public QuestScreen() {
        super(Component.translatable("gui.nookquests.title"));
    }

    /** What lies over the map, if anything: the team, the search, the editor's list of unused advancements or its totals. */
    private enum Panel { NONE, TEAM, SEARCH, UNUSED, TOTALS }

    private Panel panel = Panel.NONE;
    private int panelScroll;
    private int panelHeight;
    /** Where a player's name is typed, to invite them: shown on the team's panel. */
    private @Nullable EditBox teamName;
    /** What is searched for (the search; the list of unused advancements): shown on those panels. */
    private @Nullable EditBox findBox;
    /** The quests found for {@link #foundFor}, in the book's order. */
    private List<BookData.QuestEntry> found = List.of();
    private String foundFor = "";
    private int foundVersion = -1;

    private void open(Panel which) {
        this.panel = this.panel == which ? Panel.NONE : which;
        this.panelScroll = 0;
        if (this.panel == Panel.UNUSED) {
            ClientQuests.forgetUnused();
            ClientPacketDistributor.sendToServer(new Network.Act(Network.Act.UNUSED, this.chapter, "", ClientQuests.generation()));
        }
        if (this.findBox != null && (this.panel == Panel.SEARCH || this.panel == Panel.UNUSED)) {
            this.findBox.setValue("");
            this.findBox.setFocused(true);
            this.setFocused(this.findBox);
        }
    }

    @Override
    protected void init() {
        String typed = this.teamName == null ? "" : this.teamName.getValue();
        this.teamName = new HintBox(this.font, 0, 0, 100, 14, Component.translatable("gui.nookquests.team.invite_hint"));
        this.teamName.setMaxLength(16);
        this.teamName.setHint(Component.translatable("gui.nookquests.team.invite_hint"));
        this.teamName.setValue(typed);
        this.teamName.setVisible(false);
        this.addWidget(this.teamName);
        String sought = this.findBox == null ? "" : this.findBox.getValue();
        this.findBox = new HintBox(this.font, 0, 0, 100, 14, Component.translatable("gui.nookquests.search.hint"));
        this.findBox.setMaxLength(64);
        this.findBox.setValue(sought);
        this.findBox.setVisible(false);
        this.addWidget(this.findBox);
        this.pw = Math.min(this.width - 12, 640);
        this.ph = Math.min(this.height - 12, 360);
        this.px = (this.width - this.pw) / 2;
        this.py = (this.height - this.ph) / 2;
        this.listW = this.pw < 460 ? 118 : 132; // room for a name as long as "Nook of the Dead" beside its icon
        this.listX = this.px + 7;
        this.listY = this.py + 22;
        this.listH = this.ph - 29;
        this.mapX = this.listX + this.listW + 4;
        this.mapY = this.listY + STRIP_H + 3; // under the strip that says what the pointer is on
        this.mapW = this.px + this.pw - 7 - this.mapX;
        this.mapH = this.listH - STRIP_H - 3;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return true;
    }

    @Override
    public void removed() {
        this.leaveChapter();
        lastChapter = this.chapter;
        super.removed();
    }

    // ---- which chapter, which quest

    /** Follows the book: a book newly sent may have lost the chapter or the quest being looked at. */
    private void follow() {
        if (this.seenVersion != ClientQuests.version()) {
            this.seenVersion = ClientQuests.version();
            this.pageOf = null;
            if (this.chosen != null && ClientQuests.quest(this.chosen) == null) {
                this.chosen = null;
            }
            if (this.chapter != null && this.chapterEntry(this.chapter) == null) {
                this.chapter = null;
            }
        }
        if (this.chapter == null && !ClientQuests.book().chapters().isEmpty()) {
            Identifier first = lastChapter != null && this.chapterEntry(lastChapter) != null ? lastChapter : this.chapterToOpen();
            this.chapter = first;
            this.listToChapter = true;
            this.enterChapter();
        }
        if (this.chosen != null && this.nodeOf(this.chosen) == null) { // a page lies over a map the quest is on only
            this.chosen = null;
        }
    }

    private BookData.@Nullable ChapterEntry chapterEntry(Identifier id) {
        for (BookData.ChapterEntry entry : ClientQuests.book().chapters()) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /** The first chapter with a reward waiting; else the first with a quest open; else the first. */
    private Identifier chapterToOpen() {
        List<BookData.ChapterEntry> chapters = ClientQuests.book().chapters();
        for (BookData.ChapterEntry entry : chapters) {
            if (ClientQuests.waiting(entry.id()) > 0) {
                return entry.id();
            }
        }
        for (BookData.ChapterEntry entry : chapters) {
            for (BookData.QuestEntry quest : ClientQuests.questsOf(entry.id())) {
                if (ClientQuests.status(quest) == Status.OPEN) {
                    return entry.id();
                }
            }
        }
        return chapters.get(0).id();
    }

    private void showChapter(Identifier id) {
        if (id.equals(this.chapter)) {
            return;
        }
        this.leaveChapter();
        this.chapter = id;
        this.chosen = null;
        this.listToChapter = true;
        this.enterChapter();
    }

    private void leaveChapter() {
        if (this.chapter != null) {
            VIEWS.put(this.chapter, new float[] {this.viewX, this.viewY, this.zoom});
        }
    }

    /** The chapter's map where it was left; the first time, its quests in the middle, or their top left corner if they do not all fit. */
    private void enterChapter() {
        float[] left = VIEWS.get(this.chapter);
        if (left != null) {
            this.viewX = left[0];
            this.viewY = left[1];
            this.zoom = Math.clamp((int) left[2], 0, ZOOMS.length - 1);
            return;
        }
        float[] bounds = this.bounds();
        float wide = bounds[2] - bounds[0] + NODE + 24;
        float high = bounds[3] - bounds[1] + NODE + 24;
        // as it is if it all fits; a step smaller if it then fits; else as it is, from its top left corner
        this.zoom = (wide > this.mapW || high > this.mapH) && wide * ZOOMS[1] <= this.mapW && high * ZOOMS[1] <= this.mapH ? 1 : 2;
        float z = ZOOMS[this.zoom];
        this.viewX = wide * z <= this.mapW ? (bounds[0] + bounds[2]) / 2.0F : bounds[0] - NODE / 2.0F - 12 + this.mapW / (2 * z);
        this.viewY = high * z <= this.mapH ? (bounds[1] + bounds[3]) / 2.0F : bounds[1] - NODE / 2.0F - 12 + this.mapH / (2 * z);
    }

    /** The middles of the chapter's outermost quests: left, top, right, bottom. */
    private float[] bounds() {
        float[] bounds = {0, 0, 0, 0};
        boolean any = false;
        for (ClientQuests.Node quest : ClientQuests.nodesIn(this.chapter, editMode)) {
            float x = quest.x() * CELL_W;
            float y = quest.y() * CELL_H;
            bounds[0] = any ? Math.min(bounds[0], x) : x;
            bounds[1] = any ? Math.min(bounds[1], y) : y;
            bounds[2] = any ? Math.max(bounds[2], x) : x;
            bounds[3] = any ? Math.max(bounds[3], y) : y;
            any = true;
        }
        return bounds;
    }

    /** Whether every quest of the chapter is in the map's window: then there is nothing to move it for. */
    private boolean allInSight() {
        float[] bounds = this.bounds();
        float z = ZOOMS[this.zoom];
        float wide = this.mapW / (2 * z) - NODE / 2.0F;
        float high = this.mapH / (2 * z) - NODE / 2.0F;
        return bounds[0] >= this.viewX - wide && bounds[2] <= this.viewX + wide && bounds[1] >= this.viewY - high && bounds[3] <= this.viewY + high;
    }

    private void choose(@Nullable Identifier quest) {
        this.chosen = quest;
        this.pageScroll = 0;
        ClientQuests.Node entry = quest == null ? null : this.nodeOf(quest);
        if (entry == null) {
            return;
        }
        // the quest's plate out from under its page: into the middle of the map left uncovered
        float z = ZOOMS[this.zoom];
        float clear = this.mapW - this.pageWidth();
        float screenX = this.mapX + this.mapW / 2.0F + (entry.x() * CELL_W - this.viewX) * z;
        float screenY = this.mapY + this.mapH / 2.0F + (entry.y() * CELL_H - this.viewY) * z;
        if (screenX < this.mapX || screenX > this.mapX + this.mapW || screenY < this.mapY || screenY > this.mapY + this.mapH) {
            // come to from elsewhere (the search, a link's own chapter): out of sight on this map, so the map goes to it
            this.viewY = entry.y() * CELL_H;
            this.viewX = entry.x() * CELL_W + (clear >= NODE ? this.pageWidth() / (2 * z) : 0);
            return;
        }
        if (clear >= NODE && screenX > this.mapX + clear - NODE) { // (a page over the whole map: nothing to move)
            this.viewX += (screenX - (this.mapX + clear / 2.0F)) / z;
        }
    }

    /** The page's width: half the map, within reason; all of it when what would be left of the map is too narrow to use. */
    private int pageWidth() {
        int half = Math.clamp(this.mapW / 2, 150, 210);
        return this.mapW - half < 80 ? this.mapW : half;
    }

    private boolean overPage(double mx, double my) {
        return this.chosen != null && mx >= this.mapX + this.mapW - this.pageWidth() && mx < this.mapX + this.mapW
                && my >= this.mapY && my < this.mapY + this.mapH;
    }

    private boolean inMap(double mx, double my) {
        return mx >= this.mapX + 2 && mx < this.mapX + this.mapW - 2 && my >= this.mapY + 2 && my < this.mapY + this.mapH - 2;
    }

    private boolean inList(double mx, double my) {
        return mx >= this.listX && mx < this.listX + this.listW && my >= this.listY && my < this.listY + this.listH;
    }

    private BookData.@Nullable QuestEntry questAt(double mx, double my) {
        ClientQuests.Node node = this.nodeAt(mx, my);
        return node == null ? null : node.quest();
    }

    private ClientQuests.@Nullable Node nodeAt(double mx, double my) {
        if (this.chapter == null || !this.inMap(mx, my) || this.overPage(mx, my)) {
            return null;
        }
        float z = ZOOMS[this.zoom];
        double x = (mx - (this.mapX + this.mapW / 2.0)) / z + this.viewX;
        double y = (my - (this.mapY + this.mapH / 2.0)) / z + this.viewY;
        List<ClientQuests.Node> quests = ClientQuests.nodesIn(this.chapter, editMode);
        for (int i = quests.size() - 1; i >= 0; i--) { // the last drawn is on top
            ClientQuests.Node quest = quests.get(i);
            int s = across(quest);
            int left = Math.round(quest.x() * CELL_W) - s / 2;
            int top = Math.round(quest.y() * CELL_H) - s / 2;
            if (x >= left && x < left + s && y >= top && y < top + s && Look.inside(s, quest.mark().shape(), -1, (int) Math.floor(x - left),
                    (int) Math.floor(y - top))) {
                return quest;
            }
        }
        return null;
    }

    // ---- drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        this.follow();
        this.hits.clear();
        this.shown.clear();
        Look.panel(g, this.px, this.py, this.pw, this.ph);
        g.text(this.font, this.title, this.px + 10, this.py + 8, Look.TITLE, false);
        if (ClientQuests.book().isEmpty() || this.chapter == null) {
            Look.well(g, this.listX, this.listY, this.pw - 14, this.listH);
            int middle = this.py + this.ph / 2;
            g.centeredText(this.font, Component.translatable("gui.nookquests.empty"), this.px + this.pw / 2, middle - 10, Look.TEXT);
            g.centeredText(this.font, Component.translatable("gui.nookquests.empty.hint"), this.px + this.pw / 2, middle + 2, Look.DIM);
            return;
        }
        this.header(g, mouseX, mouseY);
        float pulse = (float) (Math.sin(Util.getMillis() / 280.0) * 0.5 + 0.5);
        ClientQuests.Node underNode = this.nodeAt(mouseX, mouseY);
        BookData.QuestEntry under = underNode == null ? null : underNode.quest();
        this.overChapter = null;
        this.chapters(g, mouseX, mouseY, false);
        this.map(g, underNode, pulse, false);
        g.nextStratum(); // over the item icons: the signs on them
        this.chapters(g, mouseX, mouseY, true);
        this.map(g, underNode, pulse, true);
        this.strip(g, this.panel == Panel.NONE && !this.dragMoved ? under : null);
        this.teamName.setVisible(false);
        this.findBox.setVisible(false);
        if (this.panel != Panel.NONE) {
            g.nextStratum(); // over the map and its icons: the panel
            switch (this.panel) {
                case TEAM -> this.teamPanel(g, mouseX, mouseY);
                case SEARCH -> this.searchPanel(g, mouseX, mouseY);
                case UNUSED -> this.unusedPanel(g, mouseX, mouseY);
                case TOTALS -> this.totalsPanel(g, mouseX, mouseY);
                default -> {}
            }
            if (this.teamName.isVisible()) {
                this.teamName.extractRenderState(g, mouseX, mouseY, a);
            }
            if (this.findBox.isVisible()) {
                this.findBox.extractRenderState(g, mouseX, mouseY, a);
            }
            return;
        }
        if (editMode) {
            this.editTools(g, mouseX, mouseY);
        }
        if (editMode && !editHintGone) {
            Component hint = Component.translatable("gui.nookquests.edit.hint");
            List<FormattedCharSequence> lines = Look.lines(this.font, hint, this.mapW - 12);
            int top = this.mapY + this.mapH - 4 - lines.size() * 9;
            g.nextStratum();
            g.fill(this.mapX + 3, top - 3, this.mapX + this.mapW - 3, this.mapY + this.mapH - 3, Look.HINT_BACK);
            for (int i = 0; i < lines.size(); i++) {
                g.text(this.font, lines.get(i), this.mapX + 6, top + i * 9, Look.DIM, false);
            }
        } else if (editMode) {
            // (no page in the edit mode: a click opens the editor) - why the server did not do what was asked, at the foot
            Component said = ClientQuests.said(Network.Said.EDITOR);
            if (said != null) {
                List<FormattedCharSequence> lines = Look.lines(this.font, said, this.mapW - 12);
                int top = this.mapY + this.mapH - 4 - lines.size() * 9;
                g.nextStratum();
                g.fill(this.mapX + 3, top - 3, this.mapX + this.mapW - 3, this.mapY + this.mapH - 3, Look.HINT_BACK);
                for (int i = 0; i < lines.size(); i++) {
                    g.text(this.font, lines.get(i), this.mapX + 6, top + i * 9, 0xFFFF6060, false);
                }
            }
        } else if (this.chosen != null) {
            g.nextStratum(); // over the map and its icons: the page
            this.page(g, mouseX, mouseY);
        } else if (!mapMoved && !this.allInSight()) {
            // until the map has been moved once: how it is moved, on a strip of the map's own dark so quests under it do not show through
            Component hint = Component.translatable("gui.nookquests.map_hint");
            int room = Math.min(this.font.width(hint), this.mapW - 12);
            g.nextStratum();
            g.fill(this.mapX + 3, this.mapY + this.mapH - 16, this.mapX + 9 + room, this.mapY + this.mapH - 3, Look.HINT_BACK);
            Look.fitText(g, this.font, hint, this.mapX + 6, this.mapY + this.mapH - 13, room, Look.DIM);
        }
    }

    /**
     * Beside the title: how much of the book is done, and the button that claims every reward waiting. All of it to the
     * left: toasts come in over the top right corner, and would lie on a button there just when it is wanted.
     */
    /** A button of the header: its words (none: the settings' gear), whether it is lit, its sign, what a press does. */
    private record HeaderItem(Component label, boolean lit, boolean waiting, @Nullable Runnable action) {}

    /** Whether the claim-all button was shown since the book was opened: it keeps its place once its rewards are taken. */
    private boolean claimAllSeen;

    private void header(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int end = this.px + this.pw - 10;
        int x = this.px + 10 + this.font.width(this.title) + 12;
        int total = ClientQuests.total(null);
        int waiting = editMode ? 0 : ClientQuests.claimable(); // (the edit mode's buttons take the room)
        List<HeaderItem> items = new ArrayList<>();
        if (waiting > 0) {
            this.claimAllSeen = true;
            items.add(new HeaderItem(Component.translatable("gui.nookquests.claim_all", waiting), false, false,
                    () -> ClientPacketDistributor.sendToServer(new Network.Claim(Optional.empty()))));
        } else if (this.claimAllSeen && !editMode) {
            // claimed: the button stays, unlit, till the book is closed, so the others do not slide under the mouse
            items.add(new HeaderItem(Component.translatable("gui.nookquests.claim_all", 0), false, false, null));
        }
        if (!editMode) {
            // the team's button: lit while an invite waits
            items.add(new HeaderItem(Component.translatable("gui.nookquests.team"), this.panel == Panel.TEAM, !ClientQuests.team().invites().isEmpty(),
                    () -> this.open(Panel.TEAM)));
        }
        if (!editMode && ClientConfig.on(ClientConfig.SEARCH)) {
            items.add(new HeaderItem(Component.translatable("gui.nookquests.search"), this.panel == Panel.SEARCH, false, () -> this.open(Panel.SEARCH)));
        }
        if (ClientQuests.mayEdit()) {
            items.add(new HeaderItem(Component.translatable(editMode ? "gui.nookquests.edit.done" : "gui.nookquests.edit"), editMode, false, () -> {
                editMode = !editMode;
                joining = false;
                this.linkFrom = null;
                this.panel = Panel.NONE;
            }));
            if (editMode && this.chapter != null) {
                Identifier chapterId = this.chapter;
                items.add(new HeaderItem(Component.translatable("gui.nookquests.edit.add"), false, false, () -> this.newQuest(chapterId)));
                items.add(new HeaderItem(Component.translatable("gui.nookquests.edit.join"), joining, false, () -> {
                    joining = !joining;
                    this.linkFrom = null;
                }));
                items.add(new HeaderItem(Component.translatable("gui.nookquests.edit.undo"), false, false,
                        () -> ClientPacketDistributor.sendToServer(new Network.EditAsk(Editing.UNDO, "quest", chapterId, "{}"))));
            }
        }
        // the player's own settings (the extras: search, the tracker...): a small gear at the end, always there
        items.add(new HeaderItem(Component.empty(), false, false, this::openSettings));
        // every button is drawn: the count gives up its room first, then the gaps, then the widest words are cut short
        // (their whole words show over them) - none is left out for want of room
        int[] widths = new int[items.size()];
        int need = 0;
        for (int i = 0; i < items.size(); i++) {
            widths[i] = items.get(i).label().getString().isEmpty() ? 14 : this.font.width(items.get(i).label()) + 12;
            need += widths[i];
        }
        Component count = Component.translatable("gui.nookquests.done_count", ClientQuests.done(null), total);
        int room = end - x;
        int gap = need + 6 * items.size() + this.font.width(count) + 10 <= room ? 6 : 4;
        need += gap * (items.size() - 1);
        for (int over = need - room; over > 0; ) {
            int widest = -1;
            for (int i = 0; i < widths.length; i++) {
                if (widths[i] > 34 && (widest < 0 || widths[i] > widths[widest])) {
                    widest = i;
                }
            }
            if (widest < 0) {
                break;
            }
            int cut = Math.min(over, widths[widest] - 34);
            widths[widest] -= cut;
            need -= cut;
            over -= cut;
        }
        int countRoom = room - need - 10;
        if (this.font.width(count) > countRoom) {
            count = Component.literal(ClientQuests.done(null) + " / " + total); // the figures rather than a word cut short
        }
        if (countRoom >= 24) {
            Look.fitText(g, this.font, count, x, this.py + 8, countRoom, Look.DIM);
            x += Math.min(this.font.width(count), countRoom) + 10;
        }
        int y = this.py + 5;
        for (int i = 0; i < items.size(); i++) {
            HeaderItem item = items.get(i);
            int w = widths[i];
            boolean enabled = item.action() != null;
            boolean over = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 14;
            Look.button(g, x, y, w, 14, over || item.lit(), enabled);
            if (item.label().getString().isEmpty()) {
                Look.gearSign(g, x + 3, y + 3, over ? Look.TEXT_HOVER : Look.BRASS_LIT);
                if (over) {
                    g.setTooltipForNextFrame(this.font, Component.translatable("gui.nookquests.settings"), mouseX, mouseY);
                }
            } else if (Look.fitText(g, this.font, item.label(), x + 6, y + 3, w - 12, !enabled ? Look.DIM : over ? Look.TEXT_HOVER : Look.TEXT) && over) {
                g.setTooltipForNextFrame(this.font, item.label(), mouseX, mouseY);
            }
            if (item.waiting()) {
                Look.sign(g, Look.Sign.WAITING, x + w - 5, y - 3);
            }
            if (enabled) {
                this.hits.add(new Hit(x, y, w, 14, item.action()));
            }
            x += w + gap;
        }
    }

    /** The mod's settings screen (Mods, Nook Quests): each player's extras, and the pack's rules where they may be changed. */
    private void openSettings() {
        net.neoforged.fml.ModList.get().getModContainerById(dev.nookquests.NookQuests.MODID).ifPresent(container ->
                this.minecraft.gui.setScreen(new dev.nookquests.client.settings.QuestSettingsScreen(container, this)));
    }

    /** Asks for the names of a new quest in {@code chapter}, then makes it, a box to tick; its editor opens on it. */
    private void newQuest(Identifier chapter) {
        String folder = chapter.getPath() + "/";
        this.minecraft.gui.setScreen(new NewQuestScreen(this, folder,
                name -> ClientQuests.quest(Identifier.fromNamespaceAndPath(chapter.getNamespace(), folder + name)) != null, (title, file) -> {
            com.google.gson.JsonArray tasks = new com.google.gson.JsonArray();
            tasks.add(TaskForms.CHECK.make(null));
            this.create(chapter, Identifier.fromNamespaceAndPath(chapter.getNamespace(), folder + file), title, "", tasks);
        }));
    }

    private void create(Identifier chapter, Identifier id, String title, String icon, com.google.gson.JsonArray tasks) {
        com.google.gson.JsonObject quest = new com.google.gson.JsonObject();
        quest.addProperty("chapter", chapter.toString());
        if (!icon.isEmpty()) {
            quest.addProperty("icon", icon);
        }
        quest.add("tasks", tasks);
        com.google.gson.JsonObject words = new com.google.gson.JsonObject();
        words.addProperty(this.minecraft.getLanguageManager().getSelected(), title);
        com.google.gson.JsonObject texts = new com.google.gson.JsonObject();
        texts.add("title", words);
        quest.add("texts", texts);
        // where the map is looked at: in sight, whatever the chapter's layout
        float[] at = this.freeSpot(chapter);
        com.google.gson.JsonArray pos = new com.google.gson.JsonArray();
        pos.add(at[0]);
        pos.add(at[1]);
        quest.add("pos", pos);
        ClientPacketDistributor.sendToServer(new Network.EditAsk(Editing.CREATE, "quest", id, quest.toString()));
    }

    /** Where a new quest goes on {@code chapter}'s map: where it is looked at, on no other quest (it hid under one there). */
    private float[] freeSpot(Identifier chapter) {
        return FreeSpot.near(this.viewX / CELL_W, this.viewY / CELL_H, ClientQuests.nodesIn(chapter, true).stream()
                .map(node -> new FreeSpot.Taken(node.x(), node.y(), node.mark().size())).toList());
    }

    /** A button of the team's panel at {@code x, y}, as wide as its words; returns its width. */
    private int panelButton(GuiGraphicsExtractor g, Component label, int x, int y, int mouseX, int mouseY, Runnable action) {
        int w = this.font.width(label) + 14;
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 15;
        Look.button(g, x, y, w, 15, over, true);
        g.text(this.font, label, x + 7, y + 4, over ? Look.TEXT_HOVER : Look.TEXT, false);
        this.hits.add(new Hit(x, y, w, 15, action));
        return w;
    }

    private static void ask(int action, String name, Optional<java.util.UUID> team) {
        ClientPacketDistributor.sendToServer(new Network.TeamAsk(action, name, team));
    }

    /** The team's panel, over the map: the invites waiting, then the team (or how to make one), its members, the invite box. */
    private void teamPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = this.mapX;
        int y = this.mapY;
        int w = this.mapW;
        int h = this.mapH;
        int left = x + 10;
        int right = x + w - 10;
        int inner = right - left;
        int cy = this.panelHead(g, Component.translatable("gui.nookquests.team"), x, y, w, mouseX, mouseY);
        Network.TeamView view = ClientQuests.team();
        for (Network.Invite invite : view.invites()) {
            cy = this.wrapped(g, Component.translatable("gui.nookquests.team.invited", invite.leader()), left, cy, inner, Look.TITLE);
            int bx = left;
            bx += this.panelButton(g, Component.translatable("gui.nookquests.team.accept"), bx, cy, mouseX, mouseY,
                    () -> ask(TeamTalk.ACCEPT, "", Optional.of(invite.team()))) + 6;
            this.panelButton(g, Component.translatable("gui.nookquests.team.decline"), bx, cy, mouseX, mouseY,
                    () -> ask(TeamTalk.DECLINE, "", Optional.of(invite.team())));
            cy += 22;
        }
        if (view.team().isEmpty()) {
            cy = this.wrapped(g, Component.translatable("gui.nookquests.team.about"), left, cy, inner, Look.TEXT);
            this.panelButton(g, Component.translatable("gui.nookquests.team.create"), left, cy + 4, mouseX, mouseY,
                    () -> ask(TeamTalk.CREATE, "", Optional.empty()));
            return;
        }
        g.text(this.font, Component.translatable("gui.nookquests.team.members"), left, cy, Look.TITLE, false);
        cy += 12;
        for (int i = 0; i < view.members().size(); i++) {
            Network.Member member = view.members().get(i);
            Component line = Component.literal(member.name());
            if (i == 0) {
                line = Component.translatable("gui.nookquests.team.leader", line);
            }
            if (!member.online()) {
                line = Component.translatable("gui.nookquests.team.away", line);
            }
            cy = this.wrapped(g, line, left + 4, cy, inner - 4, member.online() ? Look.TEXT : Look.DIM);
        }
        if (!view.invited().isEmpty()) {
            cy = this.wrapped(g, Component.translatable("gui.nookquests.team.invited_list", String.join(", ", view.invited())), left, cy + 2, inner,
                    Look.DIM);
        }
        if (this.inviting != null && view.invited().stream().anyMatch(this.inviting::equalsIgnoreCase)) {
            this.teamName.setValue(""); // (they are invited: the box is free again)
            this.inviting = null;
        }
        cy += 6;
        Component invite = Component.translatable("gui.nookquests.team.invite");
        int buttonW = this.font.width(invite) + 14;
        this.teamName.setX(left);
        this.teamName.setY(cy);
        this.teamName.setWidth(Math.min(140, inner - buttonW - 6));
        this.teamName.setVisible(true);
        this.panelButton(g, invite, left + this.teamName.getWidth() + 6, cy - 1, mouseX, mouseY, this::invite);
        Component said = ClientQuests.said(Network.Said.TEAM);
        if (said != null) {
            cy = this.wrapped(g, said, left, cy + 18, inner, Look.NEAR) - 18; // (why the invite went nowhere, under the box)
        }
        int bottom = y + h - 10;
        Component note = Component.translatable("gui.nookquests.team.leave_note");
        int noteY = bottom - 15 - 4 - Look.lines(this.font, note, inner).size() * 9;
        if (noteY > cy + 20) {
            this.wrapped(g, note, left, noteY, inner, Look.DIM);
        }
        this.panelButton(g, Component.translatable("gui.nookquests.team.leave"), left, bottom - 15, mouseX, mouseY,
                () -> ask(TeamTalk.LEAVE, "", Optional.empty()));
    }

    /** A panel's plate over the map, its heading and the cross that closes it; returns where its content starts. */
    private int panelHead(GuiGraphicsExtractor g, Component heading, int x, int y, int w, int mouseX, int mouseY) {
        Look.plate(g, x, y, w, this.mapH);
        int left = x + 10;
        int right = x + w - 10;
        g.text(this.font, heading, left, y + 8, Look.TITLE, false);
        boolean overCross = mouseX >= right - 10 && mouseX < right + 1 && mouseY >= y + 6 && mouseY < y + 17;
        if (overCross) {
            g.fill(right - 10, y + 6, right + 1, y + 17, Look.HOVER_FILL);
        }
        Look.sign(g, Look.Sign.CROSS, right - 9, y + 7);
        this.hits.add(new Hit(right - 10, y + 6, 11, 11, () -> this.panel = Panel.NONE));
        g.fill(left, y + 21, right, y + 22, Look.FACE_DARK);
        return y + 28;
    }

    /** The search box at the top of a panel, {@code y}, saying what it looks through; returns where what is under it starts. */
    private int findBoxAt(int left, int y, int inner, String hint) {
        this.findBox.setHint(Component.translatable(hint));
        this.findBox.setX(left);
        this.findBox.setY(y);
        this.findBox.setWidth(Math.min(200, inner));
        this.findBox.setVisible(true);
        return y + 20;
    }

    /** A list of rows on a panel, from {@code top} to the panel's foot: each an icon, a line, a quieter line, and a click. */
    private record Row(ItemStack icon, Component line, Component under, Runnable action) {}

    private void rows(GuiGraphicsExtractor g, List<Row> rows, int left, int top, int inner, int mouseX, int mouseY) {
        int bottom = this.mapY + this.mapH - 8;
        this.panelHeight = rows.size() * 20;
        this.panelScroll = Math.clamp(this.panelScroll, 0, Math.max(0, this.panelHeight - (bottom - top)));
        g.enableScissor(left - 4, top, left + inner + 4, bottom);
        int y = top - this.panelScroll;
        for (Row row : rows) {
            if (y + 20 > top && y < bottom) {
                boolean over = mouseX >= left - 2 && mouseX < left + inner + 2 && mouseY >= Math.max(y, top) && mouseY < Math.min(y + 20, bottom);
                if (over) {
                    g.fill(left - 2, y, left + inner + 2, y + 19, Look.HOVER_FILL);
                }
                g.fakeItem(row.icon(), left, y + 1);
                Look.fitText(g, this.font, row.line(), left + 20, y + 1, inner - 20, over ? Look.TEXT_HOVER : Look.TEXT);
                Look.fitText(g, this.font, row.under(), left + 20, y + 10, inner - 20, Look.DIM);
                int hitTop = Math.max(y, top);
                this.hits.add(new Hit(left - 2, hitTop, inner + 4, Math.min(y + 20, bottom) - hitTop, row.action()));
            }
            y += 20;
        }
        g.disableScissor();
        Look.scrollBar(g, left + inner + 1, top, bottom, this.panelScroll, this.panelHeight);
    }

    /** The search: quests of every chapter by name, description, what they ask and what they give; a click goes to one. */
    private void searchPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = this.mapX;
        int y = this.mapY;
        int left = x + 10;
        int inner = this.mapW - 20;
        int cy = this.panelHead(g, Component.translatable("gui.nookquests.search"), x, y, this.mapW, mouseX, mouseY);
        cy = this.findBoxAt(left, cy, inner, "gui.nookquests.search.hint");
        String query = this.findBox.getValue().strip().toLowerCase(java.util.Locale.ROOT);
        if (!query.equals(this.foundFor) || this.foundVersion != ClientQuests.version()) {
            this.foundFor = query;
            this.foundVersion = ClientQuests.version();
            this.found = query.isEmpty() ? List.of() : search(query);
            this.panelScroll = 0;
        }
        if (query.isEmpty()) {
            return; // (the box says what it looks through)
        }
        if (this.found.isEmpty()) {
            this.wrapped(g, Component.translatable("gui.nookquests.search.none"), left, cy, inner, Look.DIM);
            return;
        }
        List<Row> rows = new ArrayList<>();
        for (BookData.QuestEntry quest : this.found) {
            BookData.ChapterEntry home = this.chapterEntry(quest.chapter());
            Identifier id = quest.id();
            Identifier chapterId = quest.chapter();
            rows.add(new Row(quest.icon(), quest.title(), home == null ? Component.empty() : home.title(), () -> {
                this.panel = Panel.NONE;
                this.showChapter(chapterId);
                this.choose(id);
            }));
        }
        this.rows(g, rows, left, cy, inner, mouseX, mouseY);
    }

    /** The quests the player sees that {@code query} finds ({@link BookData.QuestEntry#holds}), in the book's order. */
    static List<BookData.QuestEntry> search(String query) {
        List<BookData.QuestEntry> found = new ArrayList<>();
        for (BookData.QuestEntry quest : ClientQuests.book().quests()) {
            if (ClientQuests.shown(quest) && quest.holds(query)) {
                found.add(quest);
            }
        }
        return found;
    }

    /** In the edit mode, at the map's top left: the extras the player turned on (the unused advancements, the totals). */
    private void editTools(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = this.mapX + 5;
        int y = this.mapY + 5;
        if (ClientConfig.on(ClientConfig.UNUSED_ADVANCEMENTS)) {
            x += this.panelButton(g, Component.translatable("gui.nookquests.edit.unused"), x, y, mouseX, mouseY, () -> this.open(Panel.UNUSED)) + 4;
        }
        if (ClientConfig.on(ClientConfig.REWARD_TOTALS)) {
            this.panelButton(g, Component.translatable("gui.nookquests.edit.totals"), x, y, mouseX, mouseY, () -> this.open(Panel.TOTALS));
        }
    }

    /** The advancements no quest uses, as the server said: a click makes a quest of one, here, in the chapter shown. */
    private void unusedPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = this.mapX;
        int y = this.mapY;
        int left = x + 10;
        int inner = this.mapW - 20;
        int cy = this.panelHead(g, Component.translatable("gui.nookquests.edit.unused"), x, y, this.mapW, mouseX, mouseY);
        cy = this.findBoxAt(left, cy, inner, "gui.nookquests.edit.unused.hint");
        List<Network.Unused> unused = ClientQuests.unused();
        if (unused == null) {
            this.wrapped(g, Component.translatable("gui.nookquests.edit.unused.asking"), left, cy, inner, Look.DIM);
            return;
        }
        String query = this.findBox.getValue().strip().toLowerCase(java.util.Locale.ROOT);
        List<Row> rows = new ArrayList<>();
        for (Network.Unused one : List.copyOf(unused)) {
            if (!query.isEmpty() && !one.title().getString().toLowerCase(java.util.Locale.ROOT).contains(query) && !one.id().toString().contains(query)) {
                continue;
            }
            rows.add(new Row(one.icon(), one.title(), Component.literal(one.id().toString()), () -> {
                this.newQuestFrom(one);
                unused.remove(one);
            }));
        }
        if (rows.isEmpty()) {
            this.wrapped(g, Component.translatable("gui.nookquests.edit.unused.none"), left, cy, inner, Look.DIM);
            return;
        }
        cy = this.wrapped(g, Component.translatable("gui.nookquests.edit.unused.about"), left, cy, inner, Look.DIM) + 2;
        this.rows(g, rows, left, cy, inner, mouseX, mouseY);
    }

    /** A quest of the advancement {@code one}, named and drawn as it is, in the middle of the map shown. */
    private void newQuestFrom(Network.Unused one) {
        if (this.chapter == null) {
            return;
        }
        Identifier chapterId = this.chapter;
        String path = chapterId.getPath() + "/" + one.id().getPath().replaceAll("[^a-z0-9/._-]", "_").replace('/', '_');
        Identifier id = Identifier.fromNamespaceAndPath(chapterId.getNamespace(), path);
        for (int n = 2; ClientQuests.quest(id) != null; n++) { // (a quest of that name there already: another name)
            id = Identifier.fromNamespaceAndPath(chapterId.getNamespace(), path + "_" + n);
        }
        com.google.gson.JsonArray tasks = new com.google.gson.JsonArray();
        tasks.add(TaskForms.ADVANCEMENT.make(one.id()));
        this.create(chapterId, id, one.title().getString(), one.icon().isEmpty() ? ""
                : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(one.icon().getItem()).toString(), tasks);
    }

    /** What the chapter shown gives, all its quests' rewards added up: items, experience, loot rolls, commands. */
    private void totalsPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = this.mapX;
        int y = this.mapY;
        int left = x + 10;
        int right = x + this.mapW - 10;
        int inner = right - left;
        BookData.ChapterEntry entry = this.chapter == null ? null : this.chapterEntry(this.chapter);
        int cy = this.panelHead(g, Component.translatable("gui.nookquests.edit.totals.heading", entry == null ? Component.empty() : entry.title()),
                x, y, this.mapW, mouseX, mouseY);
        Totals totals = Totals.of(this.chapter == null ? List.of() : ClientQuests.questsOf(this.chapter));
        int bottom = this.mapY + this.mapH - 8;
        g.enableScissor(x + 4, cy, x + this.mapW - 4, bottom);
        int top = cy;
        cy -= this.panelScroll;
        if (!totals.items().isEmpty()) {
            g.text(this.font, Component.translatable("gui.nookquests.edit.totals.items"), left, cy, Look.TITLE, false);
            cy += 12;
            int sx = left;
            for (ItemStack stack : totals.items()) {
                if (sx + 18 > right) {
                    sx = left;
                    cy += 20;
                }
                Look.slot(g, sx, cy);
                g.fakeItem(stack, sx + 1, cy + 1);
                g.itemDecorations(this.font, stack, sx + 1, cy + 1, Integer.toString(stack.getCount()));
                if (mouseX >= sx && mouseX < sx + 18 && mouseY >= Math.max(cy, top) && mouseY < Math.min(cy + 18, bottom)) {
                    g.setTooltipForNextFrame(this.font, stack, mouseX, mouseY);
                }
                sx += 20;
            }
            cy += 24;
        }
        for (Component line : totals.lines()) {
            cy = this.wrapped(g, line, left, cy, inner, Look.TEXT);
        }
        if (totals.items().isEmpty() && totals.lines().isEmpty()) {
            this.wrapped(g, Component.translatable("gui.nookquests.edit.totals.none"), left, cy, inner, Look.DIM);
        }
        g.disableScissor();
        this.panelHeight = cy + this.panelScroll - top;
        this.panelScroll = Math.clamp(this.panelScroll, 0, Math.max(0, this.panelHeight - (bottom - top)));
    }

    /** The name last asked to invite: the box keeps it until the team's list shows them invited (else why not shows). */
    private @Nullable String inviting;

    private void invite() {
        String name = this.teamName.getValue().trim();
        if (!name.isEmpty()) {
            ClientQuests.forgetSaid(Network.Said.TEAM);
            ask(TeamTalk.INVITE, name, Optional.empty());
            this.inviting = name;
        }
    }

    /** The chapter list, each group's name over its chapters; {@code signs}: the second pass, the marks that go over the icons. */
    private void chapters(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean signs) {
        List<BookData.ChapterEntry> chapters = ClientQuests.book().chapters();
        int headings = (int) chapters.stream().map(BookData.ChapterEntry::group).filter(Optional::isPresent).distinct().count();
        int listContent = chapters.size() * ROW + headings * HEADING + 4;
        boolean listTall = listContent > this.listH;
        if (this.listToChapter) {
            this.listToChapter = false;
            int at = 2;
            Optional<Identifier> over = Optional.empty();
            for (BookData.ChapterEntry entry : chapters) {
                boolean heads = entry.group().isPresent() && !entry.group().equals(over);
                int from = at; // (with its group's name, if it is the first under it)
                at += heads ? HEADING : 0;
                over = heads ? entry.group() : over;
                if (entry.id().equals(this.chapter)) {
                    this.listScroll = from < this.listScroll + 2 ? from - 2 : Math.max(this.listScroll, at + ROW + 2 - this.listH);
                    break;
                }
                at += ROW;
            }
        }
        this.listScroll = Math.clamp(this.listScroll, 0, Math.max(0, listContent - this.listH));
        if (!signs) {
            Look.bay(g, this.listX, this.listY, this.listW, this.listH);
        }
        g.enableScissor(this.listX + 1, this.listY + 1, this.listX + this.listW - 1, this.listY + this.listH - 1);
        int y = this.listY + 2 - this.listScroll;
        Optional<Identifier> group = Optional.empty();
        for (BookData.ChapterEntry entry : chapters) {
            if (entry.group().isPresent() && !entry.group().equals(group)) {
                group = entry.group();
                if (!signs) {
                    Component name = ClientQuests.groupTitle(group.get());
                    Look.fitText(g, this.font, name, this.listX + 5, y + 5, this.listW - 10, Look.TITLE);
                    g.fill(this.listX + 5, y + HEADING - 3, this.listX + this.listW - 5, y + HEADING - 2, Look.BRASS_DARK);
                }
                y += HEADING;
            }
            boolean current = entry.id().equals(this.chapter);
            boolean over = this.inList(mouseX, mouseY) && mouseY >= y && mouseY < y + ROW;
            if (signs) {
                if (ClientQuests.waiting(entry.id()) > 0) {
                    Look.sign(g, Look.Sign.WAITING, this.listX + 14, y + 1);
                }
            } else {
                if (current) {
                    g.fill(this.listX + 1, y, this.listX + this.listW - 1, y + ROW - 1, Look.ROW_CHOSEN);
                    g.fill(this.listX + 1, y, this.listX + 3, y + ROW - 1, Look.BRASS_LIT);
                } else if (over) {
                    g.fill(this.listX + 1, y, this.listX + this.listW - 1, y + ROW - 1, Look.ROW_HOVER);
                }
                g.fakeItem(entry.icon(), this.listX + 5, y + 3);
                boolean cut = Look.fitText(g, this.font, entry.title(), this.listX + 24, y + 3, this.listW - 28, current ? Look.TITLE : Look.TEXT);
                int total = ClientQuests.total(entry.id());
                int done = ClientQuests.done(entry.id());
                g.text(this.font, done + " / " + total, this.listX + 24, y + 13, done == total ? Look.GOOD : Look.DIM, false);
                int near = ClientConfig.on(ClientConfig.NEARLY_DONE) ? ClientQuests.nearIn(entry.id()) : 0;
                if (near > 0) {
                    // at the row's right, clear of the count by 6 at least: else the number alone
                    int right = this.listX + this.listW - 5 - (listTall ? 5 : 0);
                    Component soon = Component.translatable("gui.nookquests.near_count", near);
                    if (this.listX + 24 + this.font.width(done + " / " + total) + 6 > right - this.font.width(soon)) {
                        soon = Component.literal(Integer.toString(near));
                    }
                    g.text(this.font, soon, right - this.font.width(soon), y + 13, Look.NEAR, false);
                }
                if (over) {
                    this.overChapter = entry; // its whole name and what it is about: in the strip over the map
                }
                Identifier id = entry.id();
                if (y + ROW > this.listY && y < this.listY + this.listH) {
                    int top = Math.max(y, this.listY);
                    this.hits.add(new Hit(this.listX, top, this.listW, Math.min(y + ROW, this.listY + this.listH) - top, () -> this.showChapter(id)));
                }
            }
            y += ROW;
        }
        g.disableScissor();
        if (!signs) {
            Look.scrollBar(g, this.listX + this.listW - 5, this.listY + 2, this.listY + this.listH - 2, this.listScroll, listContent);
        }
    }

    /** The map; {@code signs}: the second pass, what goes over the quests' icons. */
    private void map(GuiGraphicsExtractor g, ClientQuests.@Nullable Node under, float pulse, boolean signs) {
        List<ClientQuests.Node> quests = ClientQuests.nodesIn(this.chapter, editMode);
        if (this.moving && this.pressedNode != null) {
            List<ClientQuests.Node> moved = new ArrayList<>();
            for (ClientQuests.Node node : quests) {
                moved.add(node.equals(this.pressedNode)
                        ? new ClientQuests.Node(node.quest(), this.moveX, this.moveY, node.mark(), node.link()) : node);
            }
            quests = moved;
        }
        this.keepInSight();
        if (!signs) {
            Look.well(g, this.mapX, this.mapY, this.mapW, this.mapH);
        }
        float z = ZOOMS[this.zoom];
        g.enableScissor(this.mapX + 2, this.mapY + 2, this.mapX + this.mapW - 2, this.mapY + this.mapH - 2);
        g.pose().pushMatrix();
        g.pose().translate(this.mapX + this.mapW / 2.0F, this.mapY + this.mapH / 2.0F);
        g.pose().scale(z, z);
        g.pose().translate(-this.viewX, -this.viewY);
        if (!signs) {
            this.dots(g, z);
            // a line from whatever stands on this map for a required quest (itself, or a link to it) to what requires it
            for (ClientQuests.Node node : quests) {
                for (Identifier before : node.quest().requires()) {
                    for (ClientQuests.Node required : quests) {
                        if (required.quest().id().equals(before)) {
                            // a requirement no longer wanted (enough of the others are done): a quieter line
                            boolean wanted = node.quest().waitsOn(before, ClientQuests::isDone);
                            this.line(g, required, node, wanted ? Look.line(ClientQuests.status(required.quest()).done()) : Look.LINE_PASSED);
                        }
                    }
                }
            }
        }
        for (ClientQuests.Node quest : quests) {
            int s = across(quest);
            int x = Math.round(quest.x() * CELL_W) - s / 2;
            int y = Math.round(quest.y() * CELL_H) - s / 2;
            Status status = ClientQuests.status(quest.quest());
            // the signs sit where a square's corners would be, pulled in on the round shapes
            int in = quest.mark().shape() == Mark.Shape.SQUARE ? 0 : s / 7;
            if (!signs) {
                boolean picked = editMode ? quest.link() == null && quest.quest().id().equals(this.linkFrom) : quest.quest().id().equals(this.chosen);
                if (!editMode && !picked && !quest.equals(under) && ClientConfig.on(ClientConfig.NEARLY_DONE) && ClientQuests.near(quest.quest())) {
                    Look.halo(g, x, y, s, quest.mark().shape(), pulse);
                }
                Look.node(g, x, y, s, quest.mark().shape(), status, quest.mark().optional(), quest.equals(under), picked, pulse);
                float k = quest.mark().size();
                g.pose().pushMatrix();
                g.pose().translate(x + s / 2.0F, y + s / 2.0F);
                g.pose().scale(k, k);
                g.fakeItem(quest.quest().icon(), -8, -8);
                g.pose().popMatrix();
            } else if (status == Status.LOCKED) {
                Look.shade(g, x, y, s, quest.mark().shape()); // the icon in shadow
                Look.sign(g, Look.Sign.LOCK, x + s - 11 - in, y + s - 11 - in);
            } else if (status == Status.CLOSED) {
                Look.shade(g, x, y, s, quest.mark().shape());
                Look.shade(g, x, y, s, quest.mark().shape()); // deeper than locked: it will not open
                Look.sign(g, Look.Sign.CROSS, x + s - 10 - in, y + s - 10 - in);
            } else if (status == Status.COMPLETE) {
                Look.sign(g, Look.Sign.WAITING, x + s - 7 - in, y - 2 + in);
            } else if (status == Status.CLAIMED) {
                Look.sign(g, Look.Sign.TICK, x + s - 7 - in, y + s - 7 - in);
            }
            if (signs && quest.link() != null) {
                Look.linkSign(g, x - 2 + in, y + s - 8 - in); // a quest of another chapter, shown here as well
            }
            if (signs && quest.link() == null) {
                List<dev.nookquests.quest.QuestNotes.Note> notes = ClientQuests.notes(quest.quest().id());
                if (!notes.isEmpty()) {
                    // a slip of paper at the top left: notes stuck on it, dimmed once all are dealt with
                    boolean open = notes.stream().anyMatch(note -> !note.done());
                    g.fill(x - 1 + in, y - 1 + in, x + 5 + in, y + 6 + in, Look.EDGE);
                    g.fill(x + in, y + in, x + 4 + in, y + 5 + in, open ? Look.NOTE : Look.NOTE_DONE);
                }
                if (!editMode && ClientConfig.on(ClientConfig.TEAMMATES)) {
                    int at = 0;
                    for (Network.Member member : this.workingOn(quest.quest().id())) {
                        // a teammate's face at the bottom left, overlapping the next: who is on it now
                        net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g, skin(member), x - 3 + in + at * 6,
                                y + s - 6 - in, 8);
                        at++;
                    }
                }
            }
        }
        g.pose().popMatrix();
        g.disableScissor();
    }

    /** The player's teammates (not the player) who last moved on {@code quest}. */
    private List<Network.Member> workingOn(Identifier quest) {
        List<Network.Member> members = new ArrayList<>();
        java.util.UUID self = this.minecraft.player == null ? null : this.minecraft.player.getUUID();
        for (Network.Member member : ClientQuests.team().members()) {
            if (!member.id().equals(self) && member.working().filter(quest::equals).isPresent()) {
                members.add(member);
            }
        }
        return members;
    }

    /** A teammate's skin: the one their game shows them in if they are about, else the default for their id. */
    private net.minecraft.world.entity.player.PlayerSkin skin(Network.Member member) {
        net.minecraft.client.multiplayer.PlayerInfo info = this.minecraft.getConnection() == null ? null
                : this.minecraft.getConnection().getPlayerInfo(member.id());
        return info != null ? info.getSkin() : net.minecraft.client.resources.DefaultPlayerSkin.get(member.id());
    }

    /** Faint dots over the map's ground, half a place apart, moving with it: something to see it move against. */
    private void dots(GuiGraphicsExtractor g, float z) {
        int step = CELL_W / 2;
        int dot = z < 1.0F ? 2 : 1;
        int left = (int) Math.floor((this.viewX - this.mapW / (2 * z)) / step) * step;
        int right = (int) Math.ceil(this.viewX + this.mapW / (2 * z));
        int top = (int) Math.floor((this.viewY - this.mapH / (2 * z)) / step) * step;
        int bottom = (int) Math.ceil(this.viewY + this.mapH / (2 * z));
        for (int x = left; x <= right; x += step) {
            for (int y = top; y <= bottom; y += step) {
                g.fill(x, y, x + dot, y + dot, Look.MAP_DOT);
            }
        }
    }

    /** The middle of the window stays within the chapter's quests, so the map cannot be dragged out of sight. */
    private void keepInSight() {
        float[] bounds = this.bounds();
        this.viewX = Math.clamp(this.viewX, Math.min(bounds[0], bounds[2]), Math.max(bounds[0], bounds[2] + this.pageShift()));
        this.viewY = Math.clamp(this.viewY, bounds[1], bounds[3]);
    }

    /** With a page open, the map may go further left: its rightmost quest out from under the page. */
    private float pageShift() {
        return this.chosen == null ? 0.0F : this.pageWidth() / ZOOMS[this.zoom];
    }

    /** A line from a quest to one that requires it: out of its side, a bend close to the other, into the other's side. */
    private void line(GuiGraphicsExtractor g, ClientQuests.Node from, ClientQuests.Node to, int color) {
        int fx = Math.round(from.x() * CELL_W);
        int fy = Math.round(from.y() * CELL_H);
        int tx = Math.round(to.x() * CELL_W);
        int ty = Math.round(to.y() * CELL_H);
        int fromHalf = across(from) / 2;
        int half = across(to) / 2;
        if (tx == fx) {
            int upper = fy < ty ? fromHalf : half;
            int lower = fy < ty ? half : fromHalf;
            g.fill(fx - 1, Math.min(fy, ty) + upper, fx + 1, Math.max(fy, ty) - lower, color);
            return;
        }
        int side = tx > fx ? 1 : -1;
        int bend = tx - side * (half + 7);
        if ((bend - (fx + side * fromHalf)) * side < 3) {
            bend = (fx + side * fromHalf + tx - side * half) / 2;
        }
        g.fill(Math.min(fx + side * fromHalf, bend) - (side < 0 ? 1 : 0), fy - 1, Math.max(fx + side * fromHalf, bend) + (side > 0 ? 1 : 0), fy + 1, color);
        g.fill(bend - 1, Math.min(fy, ty) - 1, bend + 1, Math.max(fy, ty) + 1, color);
        g.fill(Math.min(bend, tx - side * half), ty - 1, Math.max(bend, tx - side * half), ty + 1, color);
    }

    /**
     * The strip over the map: what the pointer is on - a quest of the map, else a chapter of the list, else the chapter
     * open - said in a place of its own, where no tooltip lies over the map or the page (the author's word, 2026-12-11).
     */
    private void strip(GuiGraphicsExtractor g, BookData.@Nullable QuestEntry quest) {
        int x = this.mapX;
        int y = this.listY;
        Look.bay(g, x, y, this.mapW, STRIP_H);
        int left = x + 6;
        int inner = this.mapW - 12;
        Component head;
        int headColor;
        Component side = null;
        List<Component> body = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        if (quest != null) {
            Status status = ClientQuests.status(quest);
            head = quest.title();
            headColor = switch (status) {
                case LOCKED, CLOSED, UNFOUND -> Look.DIM;
                case OPEN, WAITING -> Look.TEXT;
                case COMPLETE -> Look.TITLE;
                case CLAIMED -> Look.GOOD;
            };
            side = quest.mark().optional() ? Component.translatable("gui.nookquests.strip.side", statusLine(status),
                    Component.translatable("gui.nookquests.optional")) : statusLine(status);
            if (status == Status.LOCKED) {
                // on one line: "First: A, B", or "First, 1 of these: A, B"
                Component names = null;
                for (Identifier before : quest.requires()) {
                    BookData.QuestEntry required = ClientQuests.quest(before);
                    if (required != null && !ClientQuests.status(required).done() && ClientQuests.shown(required)) {
                        names = names == null ? required.title() : Component.translatable("gui.nookquests.strip.list", names, required.title());
                    }
                }
                if (names != null) {
                    body.add(quest.need() < quest.needs().size()
                            ? Component.translatable("gui.nookquests.strip.then", Component.translatable("gui.nookquests.requires_some", quest.need() - met(quest)), names)
                            : Component.translatable("gui.nookquests.requires", names));
                    colors.add(Look.DIM);
                }
            }
            if (!editMode && ClientConfig.on(ClientConfig.TEAMMATES)) {
                for (Network.Member member : this.workingOn(quest.id())) {
                    body.add(Component.translatable("gui.nookquests.teammate_on", member.name()));
                    colors.add(Look.DIM);
                }
            }
            if (!ClientQuests.notes(quest.id()).isEmpty()) {
                body.add(Component.translatable("gui.nookquests.notes.count", ClientQuests.notes(quest.id()).size()));
                colors.add(Look.NEAR);
            }
            if (!quest.description().getString().isEmpty()) {
                body.add(quest.description());
                colors.add(Look.TEXT);
            }
        } else {
            BookData.ChapterEntry chapter = this.overChapter != null ? this.overChapter : this.chapter == null ? null : this.chapterEntry(this.chapter);
            if (chapter == null) {
                return;
            }
            head = chapter.title();
            headColor = Look.TITLE;
            if (!chapter.description().getString().isEmpty()) {
                body.add(chapter.description());
                colors.add(Look.TEXT);
            }
        }
        int sideW = side == null ? 0 : Math.min(this.font.width(side), inner / 2);
        Look.fitText(g, this.font, head, left, y + 4, inner - (sideW > 0 ? sideW + 8 : 0), headColor);
        if (side != null) {
            Look.fitText(g, this.font, side, left + inner - sideW, y + 4, sideW, Look.DIM);
        }
        // two lines under the name; what does not fit is cut short with an ellipsis (the page says it whole)
        List<String> texts = body.stream().map(Component::getString).toList();
        List<StripLines.Line> lines = StripLines.fold(texts, STRIP_LINES, text -> Look.lines(this.font, Component.literal(text), inner).stream()
                .map(StripLines::plain).toList(), this.font::width, inner);
        for (int row = 0; row < lines.size(); row++) {
            g.text(this.font, lines.get(row).words(), left, y + 15 + row * 10, colors.get(lines.get(row).text()), false);
        }
    }

    /** How a quest repeats, as its page says it before it is claimed. */
    private static Component repeats(Repeat repeat) {
        if (repeat.onGameClock()) {
            return Component.translatable("gui.nookquests.repeats.game_days", repeat.gameDays());
        }
        return repeat.seconds() == 0 ? Component.translatable("gui.nookquests.repeats.at_once")
                : Component.translatable("gui.nookquests.repeats.after", time(repeat.seconds()));
    }

    /** A length of time in its two largest units: "1h 20m", "2d 3h", "45s". */
    static Component time(long seconds) {
        long[] sizes = {86400, 3600, 60, 1};
        String[] units = {"d", "h", "m", "s"};
        Component said = null;
        int parts = 0;
        for (int i = 0; i < sizes.length && parts < 2; i++) {
            long count = seconds / sizes[i];
            if (count > 0 || i == sizes.length - 1 && said == null) {
                Component part = Component.translatable("gui.nookquests.time." + units[i], count);
                said = said == null ? part : Component.translatable("gui.nookquests.time.join", said, part);
                seconds -= count * sizes[i];
                parts++;
            } else if (said != null) {
                parts++; // "1h" and nothing of the minutes: not "1h 5s"
            }
        }
        return said;
    }

    private static Component statusLine(Status status) {
        return Component.translatable("gui.nookquests.status." + status.name().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * What {@code quest} still waits on, a line each: "First: <name>" for each quest it requires that is not done (a
     * hidden one is not named); where only some of them are needed, a line saying how many, then their names.
     */
    private List<Component> stillRequired(BookData.QuestEntry quest) {
        List<Component> lines = new ArrayList<>();
        boolean some = quest.need() < quest.needs().size();
        for (Identifier before : quest.requires()) {
            BookData.QuestEntry required = ClientQuests.quest(before);
            if (required != null && !ClientQuests.status(required).done() && ClientQuests.shown(required)) {
                lines.add(some ? Component.literal("  ").append(required.title()) : Component.translatable("gui.nookquests.requires", required.title()));
            }
        }
        if (some && !lines.isEmpty()) {
            lines.addFirst(Component.translatable("gui.nookquests.requires_some", quest.need() - met(quest)));
        }
        return lines;
    }

    /** How many of {@code quest}'s requirements are met. */
    private static int met(BookData.QuestEntry quest) {
        int met = 0;
        for (List<Identifier> one : quest.needs()) {
            if (one.stream().allMatch(ClientQuests::isDone)) {
                met++;
            }
        }
        return met;
    }

    /** The chosen quest's page, over the right of the map. */
    private void page(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        this.pageAction = null;
        BookData.QuestEntry quest = ClientQuests.quest(this.chosen);
        if (quest == null) {
            return;
        }
        if (!quest.id().equals(this.pageOf)) {
            this.pageOf = quest.id();
            this.taskLines.clear();
            quest.tasks().forEach(task -> this.taskLines.add(task.shownLine()));
            this.rewardIcons.clear();
            quest.rewards().forEach(reward -> this.rewardIcons.add(reward.icon()));
            this.choiceIcons.clear();
            quest.chooseOne().forEach(reward -> this.choiceIcons.add(reward.icon()));
            this.choice = -1;
        }
        QuestState state = ClientQuests.state(quest);
        Status status = state.status();
        if (quest.tasks().isEmpty() && quest.hasRewards() && !editMode) {
            String read = quest.id() + "@" + ClientQuests.generation();
            if (status != Status.OPEN) {
                this.readSent.remove(read); // done, waiting, or failed: open again (a repeat, a reset), it is read again
            } else if (this.readSent.add(read)) {
                // nothing to do but read it: its page is open, so it is read
                ClientPacketDistributor.sendToServer(new Network.Press(quest.id(), Network.Press.READ, ClientQuests.generation()));
            }
        }
        int w = this.pageWidth();
        int x = this.mapX + this.mapW - w;
        int y = this.mapY;
        int h = this.mapH;
        Look.plate(g, x, y, w, h);
        int left = x + 8;
        int right = x + w - 8;
        int inner = right - left;

        // the head: icon, name, the cross that closes it
        g.fakeItem(quest.icon(), left, y + 7);
        List<FormattedCharSequence> name = Look.lines(this.font, quest.title(), inner - 20 - 13);
        int nameLines = Math.min(3, name.size());
        int nameY = y + 7 + (nameLines == 1 ? 4 : 0);
        for (int i = 0; i < nameLines; i++) {
            g.text(this.font, name.get(i), left + 20, nameY + i * 9, Look.TITLE, false);
        }
        if (name.size() > nameLines && mouseX >= left + 20 && mouseX < right - 12 && mouseY >= nameY && mouseY < nameY + nameLines * 9) {
            g.setTooltipForNextFrame(this.font, Look.lines(this.font, quest.title(), 200), mouseX, mouseY); // a name longer still: all of it
        }
        boolean overCross = mouseX >= right - 10 && mouseX < right + 1 && mouseY >= y + 6 && mouseY < y + 17;
        if (overCross) {
            g.fill(right - 10, y + 6, right + 1, y + 17, Look.HOVER_FILL);
        }
        Look.sign(g, Look.Sign.CROSS, right - 9, y + 7);
        this.hits.add(new Hit(right - 10, y + 6, 11, 11, () -> this.choose(null)));

        boolean hasRewards = quest.hasRewards();
        boolean footer = hasRewards && status != Status.CLOSED || status == Status.WAITING;
        int top = y + 29 + (nameLines == 3 ? 9 : 0);
        int bottom = y + h - 7 - (footer ? 20 : 0);
        g.fill(left, top - 3, right, top - 2, Look.FACE_DARK);
        this.pageScroll = Math.clamp(this.pageScroll, 0, Math.max(0, this.pageHeight - (bottom - top)));
        g.enableScissor(x + 4, top, x + w - 4, bottom);
        int cy = top - this.pageScroll;

        // the page's own small buttons: follow it while playing, the notes stuck on it
        boolean follow = ClientConfig.on(ClientConfig.TRACKER);
        boolean notes = ClientQuests.notesOn();
        if (follow || notes) {
            // side by side while they fit, else one under the other; a word too long for the page is cut, whole on hover
            int bx = left;
            Identifier id = quest.id();
            if (follow) {
                Component label = Component.translatable(Tracking.follows(id) ? "gui.nookquests.tracker.stop" : "gui.nookquests.tracker.follow");
                bx += this.pageButton(g, label, bx, cy, inner, top, bottom, mouseX, mouseY, Tracking.follows(id), () -> Tracking.toggle(id)) + 4;
            }
            if (notes) {
                int count = ClientQuests.notes(id).size();
                Component label = count > 0 ? Component.translatable("gui.nookquests.notes.button_count", count) : Component.translatable("gui.nookquests.notes");
                if (bx > left && bx + this.font.width(label) + 10 > left + inner) {
                    bx = left;
                    cy += 17;
                }
                this.pageButton(g, label, bx, cy, left + inner - bx, top, bottom, mouseX, mouseY, false,
                        () -> this.minecraft.gui.setScreen(new NoteScreen(this, quest)));
            }
            cy += 17;
        }

        // the state, where nothing else on the page says it: the claim button does (lit, or "Claimed"), and so do the
        // quests it still waits for, the start button, and the boxes to tick of a quest under way
        boolean told = switch (status) {
            case OPEN, WAITING -> true;
            case COMPLETE, CLAIMED -> quest.hasRewards();
            case LOCKED -> !this.stillRequired(quest).isEmpty();
            case CLOSED, UNFOUND -> false;
        };
        if (!told) {
            cy = this.wrapped(g, statusLine(status), left, cy, inner, status.done() ? Look.GOOD : Look.DIM);
        }
        if (quest.mark().optional()) {
            cy = this.wrapped(g, Component.translatable("gui.nookquests.optional"), left, cy, inner, Look.DIM);
        }
        if (quest.repeat().isPresent()) {
            int againIn = status == Status.CLAIMED ? ClientQuests.againIn(quest.id()) : -1;
            Component when = againIn == QuestState.AFTER_TEAMMATES ? Component.translatable("gui.nookquests.again_teammates")
                    : againIn >= 0 ? Component.translatable("gui.nookquests.again_in", time(againIn)) : repeats(quest.repeat().get());
            cy = this.wrapped(g, when, left, cy, inner, againIn >= 0 || againIn == QuestState.AFTER_TEAMMATES ? Look.TEXT : Look.DIM);
            if (state.times() > 0) {
                cy = this.wrapped(g, Component.translatable("gui.nookquests.times", state.times()), left, cy, inner, Look.DIM);
            }
        }
        if (quest.rules().timeLimit().isPresent() && !status.done()) {
            int limitIn = status == Status.OPEN ? ClientQuests.limitIn(quest.id()) : -1;
            cy = this.wrapped(g, limitIn >= 0 ? Component.translatable("gui.nookquests.time_left", time(limitIn))
                    : Component.translatable("gui.nookquests.time_limit", limitText(quest.rules().timeLimit().get())), left, cy, inner,
                    limitIn >= 0 ? Look.NEAR : Look.DIM);
            if (state.failures() > 0) {
                cy = this.wrapped(g, Component.translatable("gui.nookquests.timed_out_times", state.failures()), left, cy, inner, Look.DIM);
            }
        }
        if (quest.rules().branch().isPresent()) {
            List<BookData.QuestEntry> others = ClientQuests.branchOf(quest);
            if (status == Status.WAITING || status == Status.LOCKED) {
                cy = this.wrapped(g, Component.translatable("gui.nookquests.branch.about"), left, cy, inner, Look.TITLE);
                for (BookData.QuestEntry other : others) {
                    if (ClientQuests.shown(other)) {
                        cy = this.wrapped(g, Component.translatable("gui.nookquests.branch.other", other.title()), left, cy, inner, Look.DIM);
                    }
                }
            } else if (status == Status.CLOSED) {
                cy = this.wrapped(g, Component.translatable("gui.nookquests.branch.closed"), left, cy, inner, Look.DIM);
            }
        } else if (status == Status.CLOSED) {
            cy = this.wrapped(g, Component.translatable("gui.nookquests.closed.about"), left, cy, inner, Look.DIM);
        }
        if (!quest.chapter().equals(this.chapter)) {
            BookData.ChapterEntry home = this.chapterEntry(quest.chapter());
            if (home != null) {
                Component from = Component.translatable("gui.nookquests.from_chapter", home.title());
                int fromTop = cy;
                boolean overFrom = mouseX >= left && mouseX < right && mouseY >= Math.max(cy, top) && mouseY < Math.min(cy + 10, bottom);
                cy = this.wrapped(g, from, left, cy, inner, overFrom ? Look.TEXT_HOVER : Look.TITLE);
                if (fromTop + 10 > top && fromTop < bottom) {
                    Identifier id = quest.id();
                    Identifier chapterId = quest.chapter();
                    int hitTop = Math.max(fromTop, top);
                    this.hits.add(new Hit(left, hitTop, inner, Math.min(cy, bottom) - hitTop, () -> {
                        this.showChapter(chapterId);
                        this.choose(id);
                    }));
                }
            }
        }
        if (status == Status.LOCKED) {
            for (Component line : this.stillRequired(quest)) {
                cy = this.wrapped(g, line, left, cy, inner, Look.DIM);
            }
        }
        if (!quest.description().getString().isEmpty()) {
            cy = this.wrapped(g, quest.description(), left, cy + (cy == top - this.pageScroll ? 0 : 4), inner, Look.TEXT);
        }
        Photos.Shown photo = status.done() ? Photos.of(quest.id()) : null;
        if (photo != null) {
            // the moment it was done, as wide as the page, under a thin frame
            int pw = inner;
            int ph = Math.max(1, Math.min(120, pw * photo.height() / Math.max(1, photo.width())));
            int px0 = left;
            cy += 6;
            g.fill(px0 - 1, cy - 1, px0 + pw + 1, cy + ph + 1, Look.EDGE);
            g.blit(photo.texture(), px0, cy, px0 + pw, cy + ph, 0.0F, 1.0F, 0.0F, 1.0F);
            cy += ph + 3;
            cy = this.wrapped(g, photo.caption(), left, cy, inner, Look.DIM);
        }

        if (!quest.tasks().isEmpty()) {
            cy += 6;
            g.text(this.font, Component.translatable("gui.nookquests.tasks"), left, cy, Look.TITLE, false);
            cy += 12;
            for (int index = 0; index < quest.tasks().size(); index++) {
                Task task = quest.tasks().get(index);
                int goal = task.goal();
                int value = state.values().get(index);
                boolean done = value >= goal || status.done();
                String counter = goal > 1 ? Math.min(value, goal) + "/" + goal : "";
                int counterW = counter.isEmpty() ? 0 : this.font.width(counter) + 4;
                List<FormattedCharSequence> lines = Look.lines(this.font, this.taskLines.get(index), inner - 14 - counterW);
                int rowH = Math.max(11, lines.size() * 9 + 2);
                boolean tickable = task.byHand() && !done && status == Status.OPEN;
                boolean over = tickable && mouseX >= left && mouseX < right && mouseY >= cy && mouseY < cy + rowH
                        && mouseY >= top && mouseY < bottom;
                if (over) {
                    g.fill(left - 2, cy - 1, right + 2, cy + rowH - 1, Look.HOVER_FILL);
                }
                Look.sign(g, done ? Look.Sign.BOX_TICKED : Look.Sign.BOX, left, cy);
                for (int i = 0; i < lines.size(); i++) {
                    g.text(this.font, lines.get(i), left + 14, cy + 1 + i * 9, done ? Look.DIM : Look.TEXT, false);
                }
                if (!counter.isEmpty()) {
                    g.text(this.font, counter, right - this.font.width(counter), cy + 1, done ? Look.GOOD : Look.DIM, false);
                }
                Component found = done ? null : ClientQuests.checked(quest.id(), index);
                if (found != null) {
                    // what the last press found (a nearby task's blocks), under its line
                    int foundY = cy + rowH;
                    int after = this.wrapped(g, found, left + 14, foundY, inner - 14, Look.DIM);
                    rowH += after - foundY;
                }
                ItemStack taskItem = task.icon();
                if (!taskItem.isEmpty() && cy + rowH > top && cy < bottom) {
                    int rowTop = Math.max(cy, top);
                    this.shown.add(new Shown(left - 2, rowTop, inner + 4, Math.min(cy + rowH, bottom) - rowTop, taskItem));
                }
                if (tickable && cy + rowH > top && cy < bottom) {
                    Identifier id = quest.id();
                    int task1 = index;
                    int hitTop = Math.max(cy, top);
                    this.hits.add(new Hit(left - 2, hitTop, inner + 4, Math.min(cy + rowH, bottom) - hitTop,
                            () -> ClientPacketDistributor.sendToServer(new Network.Press(id, task1, ClientQuests.generation()))));
                    if (over && (task instanceof PlayTasks.Submit || task instanceof PlayTasks.Nearby)) { // (a box to tick says so itself)
                        g.setTooltipForNextFrame(this.font, Component.translatable(task instanceof PlayTasks.Submit ? "gui.nookquests.submit"
                                : "gui.nookquests.check_around"), mouseX, mouseY);
                    }
                }
                cy += rowH + 2;
            }
        }

        if (!quest.rewards().isEmpty()) { // (a quest whose rewards are all to choose from has only that heading)
            cy += 6;
            g.text(this.font, Component.translatable("gui.nookquests.rewards"), left, cy, Look.TITLE, false);
            cy += 12;
            int sx = left;
            for (int index = 0; index < quest.rewards().size(); index++) {
                if (sx + 18 > right) {
                    sx = left;
                    cy += 20;
                }
                Reward reward = quest.rewards().get(index);
                ItemStack icon = this.rewardIcons.get(index);
                Look.slot(g, sx, cy);
                g.fakeItem(icon, sx + 1, cy + 1);
                this.rewardCount(g, reward, icon, sx, cy);
                if (reward instanceof Rewards.OfItem && cy + 18 > top && cy < bottom) {
                    this.shown.add(new Shown(sx, Math.max(cy, top), 18, Math.min(cy + 18, bottom) - Math.max(cy, top), icon));
                }
                if (mouseX >= sx && mouseX < sx + 18 && mouseY >= Math.max(cy, top) && mouseY < Math.min(cy + 18, bottom)) {
                    if (reward instanceof Rewards.OfItem) {
                        g.setTooltipForNextFrame(this.font, icon, mouseX, mouseY);
                    } else {
                        g.setTooltipForNextFrame(this.font, reward.label(), mouseX, mouseY);
                    }
                }
                sx += 20;
            }
            cy += 20;
        }
        if (!quest.chooseOne().isEmpty()) {
            cy += 6;
            g.text(this.font, Component.translatable("gui.nookquests.choose_one"), left, cy, Look.TITLE, false);
            cy += 12;
            int sx = left;
            boolean picking = status == Status.COMPLETE;
            for (int index = 0; index < quest.chooseOne().size(); index++) {
                if (sx + 18 > right) {
                    sx = left;
                    cy += 20;
                }
                Reward reward = quest.chooseOne().get(index);
                ItemStack icon = this.choiceIcons.get(index);
                boolean visible = cy + 18 > top && cy < bottom;
                boolean over = mouseX >= sx && mouseX < sx + 18 && mouseY >= Math.max(cy, top) && mouseY < Math.min(cy + 18, bottom);
                if (index == this.choice) {
                    g.fill(sx - 2, cy - 2, sx + 20, cy + 20, Look.BRASS_LIT);
                } else if (picking && over) {
                    g.fill(sx - 1, cy - 1, sx + 19, cy + 19, Look.HOVER_RIM);
                }
                Look.slot(g, sx, cy);
                g.fakeItem(icon, sx + 1, cy + 1);
                this.rewardCount(g, reward, icon, sx, cy);
                if (visible && reward instanceof Rewards.OfItem) {
                    this.shown.add(new Shown(sx, Math.max(cy, top), 18, Math.min(cy + 18, bottom) - Math.max(cy, top), icon));
                }
                if (over) {
                    if (reward instanceof Rewards.OfItem) {
                        g.setTooltipForNextFrame(this.font, icon, mouseX, mouseY);
                    } else {
                        g.setTooltipForNextFrame(this.font, reward.label(), mouseX, mouseY);
                    }
                }
                if (picking && visible) {
                    int picked = index;
                    int hitTop = Math.max(cy, top);
                    this.hits.add(new Hit(sx, hitTop, 18, Math.min(cy + 18, bottom) - hitTop, () -> this.choice = picked));
                }
                sx += 20;
            }
            cy += 20;
        }
        g.disableScissor();
        this.pageHeight = cy + 6 + this.pageScroll - top; // (room under the last row, clear of the arrow)
        int room = bottom - top;
        if (this.pageHeight > room) {
            int thumb = Math.max(10, room * room / this.pageHeight);
            int thumbY = top + (room - thumb) * this.pageScroll / Math.max(1, this.pageHeight - room);
            // in from the plate's brass edge, on a dark groove, so it is not read as the edge itself
            g.fill(right + 1, top, right + 4, bottom, Look.SCROLL_TRACK);
            g.fill(right + 1, thumbY, right + 4, thumbY + thumb, Look.BRASS_LIT);
            if (this.pageScroll < this.pageHeight - room - 4) {
                // more below: a small arrow at the foot of the page's text, on a strip of the plate's dark
                int mid = (left + right) / 2;
                g.fill(left, bottom - 6, right, bottom, Look.PAGE_FADE);
                for (int row = 0; row < 4; row++) {
                    g.fill(mid - 3 + row, bottom - 5 + row, mid + 4 - row, bottom - 4 + row, Look.BRASS_LIT);
                }
            }
        }

        if (status == Status.WAITING) {
            // picked, or started: what it waits for
            boolean branch = quest.rules().branch().isPresent();
            boolean clock = quest.rules().timeLimit().isPresent();
            Component label = Component.translatable(branch && clock ? "gui.nookquests.branch.pick_start" : branch ? "gui.nookquests.branch.pick"
                    : "gui.nookquests.start");
            int bw = Math.min(inner, Math.max(64, this.font.width(label) + 16));
            int bx = x + (w - bw) / 2;
            int by = y + h - 7 - 16;
            boolean over = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + 15;
            g.fill(left, by - 4, right, by - 3, Look.FACE_DARK);
            Look.button(g, bx, by, bw, 15, over, true);
            boolean cut = Look.fitText(g, this.font, label, bx + Math.max(4, (bw - this.font.width(label)) / 2), by + 4, bw - 8,
                    over ? Look.TEXT_HOVER : Look.TEXT);
            Identifier id = quest.id();
            Runnable start = () -> ClientPacketDistributor.sendToServer(new Network.Act(Network.Act.START, id, "", ClientQuests.generation()));
            this.hits.add(new Hit(bx, by, bw, 15, start));
            this.pageAction = start;
            if (over && (branch || cut)) {
                // the button's whole words when they were cut short, and what taking a road does
                List<Component> said = new ArrayList<>();
                if (cut) {
                    said.add(label);
                }
                if (branch) {
                    said.add(Component.translatable("gui.nookquests.branch.pick_note").withStyle(ChatFormatting.GRAY));
                }
                g.setComponentTooltipForNextFrame(this.font, said, mouseX, mouseY);
            }
        } else if (hasRewards && status != Status.CLOSED) {
            boolean mustChoose = status == Status.COMPLETE && !quest.chooseOne().isEmpty() && this.choice < 0;
            boolean can = status == Status.COMPLETE && !mustChoose;
            Component label = Component.translatable(status == Status.CLAIMED ? "gui.nookquests.claimed"
                    : mustChoose ? "gui.nookquests.choose_first" : "gui.nookquests.claim");
            int bw = Math.min(inner, Math.max(64, this.font.width(label) + 16));
            int bx = x + (w - bw) / 2;
            int by = y + h - 7 - 16;
            boolean over = can && mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + 15;
            g.fill(left, by - 4, right, by - 3, Look.FACE_DARK);
            Look.button(g, bx, by, bw, 15, over, can);
            int labelColor = can ? (over ? Look.TEXT_HOVER : Look.TEXT) : (status == Status.CLAIMED ? Look.GOOD : Look.DIM);
            if (this.font.width(label) <= bw - 8) {
                g.centeredText(this.font, label, bx + bw / 2, by + 4, labelColor);
            } else {
                Look.fitText(g, this.font, label, bx + 4, by + 4, bw - 8, labelColor);
            }
            if (can) {
                Identifier id = quest.id();
                int picked = quest.chooseOne().isEmpty() ? -1 : this.choice;
                Runnable claim = () -> ClientPacketDistributor.sendToServer(new Network.Claim(Optional.of(id), picked, ClientQuests.generation()));
                this.hits.add(new Hit(bx, by, bw, 15, claim));
                this.pageAction = claim;
            }
        }
    }

    /**
     * A reward's count in its slot at {@code sx, cy}, as the same reward shows wherever it is (a fixed one or one to
     * choose): an item's as the game writes it; experience in its own green outlined in black, as over the hotbar (not
     * to be read as so many bottles); anything else's in white.
     */
    private void rewardCount(GuiGraphicsExtractor g, Reward reward, ItemStack icon, int sx, int cy) {
        String count = reward.countText();
        if (reward instanceof Rewards.OfItem) {
            g.itemDecorations(this.font, icon, sx + 1, cy + 1, null);
        } else if (!count.isEmpty()) {
            int tx = sx + 1 + 17 - this.font.width(count);
            int ty = cy + 1 + 9;
            if (reward instanceof Rewards.Experience) {
                g.text(this.font, count, tx - 1, ty, 0xFF000000, false);
                g.text(this.font, count, tx + 1, ty, 0xFF000000, false);
                g.text(this.font, count, tx, ty - 1, 0xFF000000, false);
                g.text(this.font, count, tx, ty + 1, 0xFF000000, false);
                g.text(this.font, count, tx, ty, Look.EXPERIENCE, false);
            } else {
                g.text(this.font, count, tx, ty, 0xFFFFFFFF, true);
            }
        }
    }

    /** A small button on the page, at most {@code room} wide (its words cut short to it, whole on hover); returns its width. */
    private int pageButton(GuiGraphicsExtractor g, Component label, int x, int y, int room, int top, int bottom, int mouseX, int mouseY,
            boolean lit, Runnable action) {
        int w = Math.min(this.font.width(label) + 10, Math.max(24, room));
        boolean visible = y + 14 > top && y < bottom;
        boolean over = visible && mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, top) && mouseY < Math.min(y + 14, bottom);
        Look.button(g, x, y, w, 14, over || lit, true);
        if (Look.fitText(g, this.font, label, x + 5, y + 3, w - 10, over ? Look.TEXT_HOVER : Look.TEXT) && over) {
            g.setTooltipForNextFrame(this.font, label, mouseX, mouseY);
        }
        if (visible) {
            int hitTop = Math.max(y, top);
            this.hits.add(new Hit(x, hitTop, w, Math.min(y + 14, bottom) - hitTop, action));
        }
        return w;
    }

    /** A time limit as its page says it: "5m", "1 day". */
    private static Component limitText(dev.nookquests.quest.TimeLimit limit) {
        return limit.gameDays() > 0 ? Component.translatable("gui.nookquests.game_days", limit.gameDays()) : time(limit.seconds());
    }

    /** Draws {@code text} broken at {@code width}; returns where the next line goes. */
    private int wrapped(GuiGraphicsExtractor g, Component text, int x, int y, int width, int color) {
        for (FormattedCharSequence line : Look.lines(this.font, text, width)) {
            g.text(this.font, line, x, y, color, false);
            y += 9;
        }
        return y + 1;
    }

    // ---- the mouse and the keys

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.teamName.isVisible() && this.teamName.isMouseOver(event.x(), event.y())) {
            this.findBox.setFocused(false);
            return super.mouseClicked(event, doubleClick); // into the name box
        }
        if (this.findBox.isVisible() && this.findBox.isMouseOver(event.x(), event.y())) {
            this.teamName.setFocused(false);
            return super.mouseClicked(event, doubleClick); // into the search box
        }
        this.teamName.setFocused(false);
        this.findBox.setFocused(false);
        this.setFocused(null);
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) { // (not 0: 26.3 counts buttons as SDL does)
            for (int i = this.hits.size() - 1; i >= 0; i--) {
                Hit hit = this.hits.get(i);
                if (hit.holds(event.x(), event.y())) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    hit.action().run();
                    return true;
                }
            }
            if (this.overPage(event.x(), event.y()) || this.panel != Panel.NONE && this.inMap(event.x(), event.y())) {
                return true;
            }
            if (this.chapter != null && this.inMap(event.x(), event.y())) {
                BookData.QuestEntry quest = this.questAt(event.x(), event.y());
                this.dragging = true;
                this.dragMoved = false;
                this.dragTravel = 0;
                this.pressed = quest == null ? null : quest.id();
                this.pressedNode = this.nodeAt(event.x(), event.y());
                this.moving = false;
                if (editMode) {
                    editHintGone = true;
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.dragging && editMode && this.pressedNode != null) {
            float z = ZOOMS[this.zoom];
            this.dragTravel += Math.abs(dx) + Math.abs(dy);
            if (this.dragTravel > 3) {
                this.dragMoved = true;
                this.moving = true;
                // in places, snapped to halves: the map's own grid
                double x = (event.x() - (this.mapX + this.mapW / 2.0)) / z + this.viewX;
                double y = (event.y() - (this.mapY + this.mapH / 2.0)) / z + this.viewY;
                this.moveX = Math.round(x / CELL_W * 2) / 2.0F;
                this.moveY = Math.round(y / CELL_H * 2) / 2.0F;
            }
            return true;
        }
        if (this.dragging) {
            float z = ZOOMS[this.zoom];
            this.viewX -= (float) (dx / z);
            this.viewY -= (float) (dy / z);
            this.dragTravel += Math.abs(dx) + Math.abs(dy);
            if (this.dragTravel > 3) {
                this.dragMoved = true;
                mapMoved = true;
            }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.dragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT && editMode) {
            this.dragging = false;
            ClientQuests.Node node = this.pressedNode;
            if (this.moving && node != null) {
                // where it was dropped: kept by the server, which may set the chapter's other quests where they stand first
                boolean link = node.link() != null;
                Identifier id = link ? node.link().id() : node.quest().id();
                ClientPacketDistributor.sendToServer(new Network.EditAsk(Editing.MOVE, link ? "link" : "quest", id,
                        "{\"x\": " + this.moveX + ", \"y\": " + this.moveY + "}"));
            } else if (node != null && (joining || event.hasShiftDown())) {
                Identifier id = node.quest().id();
                if (this.linkFrom == null || this.linkFrom.equals(id)) {
                    this.linkFrom = this.linkFrom == null ? id : null;
                } else {
                    ClientPacketDistributor.sendToServer(new Network.EditAsk(Editing.TOGGLE_REQUIRE, "quest", id, this.linkFrom.toString()));
                    this.linkFrom = null;
                }
            } else if (node != null) {
                this.linkFrom = null; // (a join begun and left: the next one starts anew)
                ClientPacketDistributor.sendToServer(new Network.EditAsk(Network.EditAsk.OPEN, "quest", node.quest().id(), ""));
            }
            this.moving = false;
            this.dragMoved = false;
            this.pressedNode = null;
            return true;
        }
        if (this.dragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.dragging = false;
            if (!this.dragMoved) {
                if (this.pressed != null && !this.pressed.equals(this.chosen)) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                }
                this.choose(this.pressed);
            }
            this.dragMoved = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (this.panel != Panel.NONE && this.inMap(x, y)) {
            this.panelScroll -= (int) Math.round(scrollY * 12);
            return true;
        }
        if (this.overPage(x, y)) {
            this.pageScroll -= (int) Math.round(scrollY * 12);
            return true;
        }
        if (this.inList(x, y)) {
            this.listScroll -= (int) Math.round(scrollY * 12);
            return true;
        }
        if (this.chapter != null && this.inMap(x, y) && scrollY != 0) {
            int next = Math.clamp(this.zoom + (scrollY > 0 ? 1 : -1), 0, ZOOMS.length - 1);
            if (next != this.zoom) {
                // the place under the pointer stays under it
                float before = ZOOMS[this.zoom];
                float after = ZOOMS[next];
                double offX = x - (this.mapX + this.mapW / 2.0);
                double offY = y - (this.mapY + this.mapH / 2.0);
                this.viewX += (float) (offX / before - offX / after);
                this.viewY += (float) (offY / before - offY / after);
                this.zoom = next;
                mapMoved = true;
            }
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.teamName.isVisible() && this.teamName.isFocused() && event.key() != InputConstants.KEY_ESCAPE) {
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                this.invite();
                return true;
            }
            this.teamName.keyPressed(event);
            return true; // what is typed is a name: not J, not the inventory's key
        }
        if (this.findBox.isVisible() && this.findBox.isFocused() && event.key() != InputConstants.KEY_ESCAPE) {
            this.findBox.keyPressed(event);
            return true; // what is typed is sought
        }
        if (NookQuestsClient.OPEN.matches(event) || this.minecraft.options.keyInventory.matches(event)) {
            this.onClose();
            return true;
        }
        if (event.key() == InputConstants.KEY_ESCAPE) {
            // a step back at a time: what is typed in a box, then a panel, then the page, then the book
            if (this.findBox.isVisible() && this.findBox.isFocused() && !this.findBox.getValue().isEmpty()) {
                this.findBox.setValue("");
                return true;
            }
            if (this.panel != Panel.NONE) {
                this.panel = Panel.NONE;
                return true;
            }
            if (this.chosen != null) {
                this.chosen = null;
                return true;
            }
        }
        if ((event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) && this.chosen != null
                && this.pageAction != null) {
            // the open page's own button (claim, start, take the road) from the keyboard
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            this.pageAction.run();
            return true;
        }
        return super.keyPressed(event);
    }
}
