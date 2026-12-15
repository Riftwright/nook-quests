package dev.nookquests.client;

import java.util.ArrayList;
import java.util.List;

import dev.nookquests.quest.BookData;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The book's toast, where the game's own come: a quest done (several at once on one toast), and once in a world the
 * key that opens the book. A plate of the book's steel and brass: an icon, a heading, a line.
 */
final class QuestToast implements Toast {
    private static final long SHOWN_MS = 5000L;
    /** The room for text beside the icon on a toast of the game's own width. */
    static final int TEXT_WIDTH = 122;
    /** How wide a toast may grow for words longer than the game's toasts hold (a language's longer words, a long title). */
    private static final int WIDEST = 240;

    /** The token of the toast of quests done: one at a time, on which those done while it shows (or waits) are added. */
    static final Object DONE = new Object();

    private final ItemStack icon;
    private Component heading;
    private Component line;
    private final Object token;
    /** The quests done it tells of; empty on the other toasts. */
    private final List<BookData.QuestEntry> quests = new ArrayList<>();
    private boolean changed;
    private long changedAt;
    private Toast.Visibility wanted = Toast.Visibility.HIDE;

    private QuestToast(ItemStack icon, Component heading, Component line) {
        this(icon, heading, line, NO_TOKEN);
    }

    private QuestToast(ItemStack icon, Component heading, Component line, Object token) {
        this.token = token;
        this.icon = icon;
        this.heading = heading;
        this.line = line;
    }

    static QuestToast done(List<BookData.QuestEntry> quests) {
        QuestToast toast = new QuestToast(quests.get(0).icon(), Component.empty(), Component.empty(), DONE);
        toast.add(quests);
        return toast;
    }

    /** Tells of {@code more} too, and stays up as long again: quests done one after another make one toast, not a column. */
    void add(List<BookData.QuestEntry> more) {
        more.stream().filter(quest -> this.quests.stream().noneMatch(told -> told.id().equals(quest.id()))).forEach(this.quests::add);
        Component names = this.quests.get(0).title();
        for (int i = 1; i < this.quests.size(); i++) {
            names = Component.translatable("nookquests.list.join", names, this.quests.get(i).title());
        }
        this.heading = this.quests.size() == 1 ? Component.translatable("toast.nookquests.done")
                : Component.translatable("toast.nookquests.done.many", this.quests.size());
        this.line = names;
        this.changed = true;
    }

    /** The quests done this toast tells of (none: it tells of something else). */
    List<BookData.QuestEntry> quests() {
        return this.quests;
    }

    @Override
    public Object getToken() {
        return this.token;
    }

    /** A quest found where it appears: it is in the book now. */
    static QuestToast found(BookData.QuestEntry quest) {
        return new QuestToast(quest.icon(), Component.translatable("toast.nookquests.found"), quest.title());
    }

    /** A quest on a clock a teammate started: it runs for the whole team. */
    static QuestToast started(BookData.QuestEntry quest) {
        return new QuestToast(quest.icon(), Component.translatable("toast.nookquests.started"), quest.title());
    }

    /** A quest whose time ran out: it can be started again. */
    static QuestToast timedOut(BookData.QuestEntry quest) {
        return new QuestToast(quest.icon(), Component.translatable("toast.nookquests.timed_out"), quest.title());
    }

    static QuestToast intro() {
        return new QuestToast(new ItemStack(Items.WRITABLE_BOOK), Component.translatable("gui.nookquests.title"),
                Component.translatable("toast.nookquests.intro", NookQuestsClient.OPEN.getTranslatedKeyMessage()));
    }

    /** As wide as its words want, from the game's own toast width up to {@link #WIDEST}: past that they are cut short. */
    @Override
    public int width() {
        Font font = net.minecraft.client.Minecraft.getInstance().font;
        int words = Math.max(font.width(this.heading), font.width(this.line));
        return Math.clamp(30 + words + 8, Toast.super.width(), WIDEST);
    }

    @Override
    public Toast.Visibility getWantedVisibility() {
        return this.wanted;
    }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        if (this.changed) {
            this.changed = false;
            this.changedAt = fullyVisibleForMs;
        }
        this.wanted = fullyVisibleForMs - this.changedAt >= SHOWN_MS * manager.getNotificationDisplayTimeMultiplier() ? Toast.Visibility.HIDE : Toast.Visibility.SHOW;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long fullyVisibleForMs) {
        Look.plate(graphics, 0, 0, this.width(), this.height());
        graphics.fakeItem(this.icon, 8, 8);
        int room = this.width() - 38;
        Look.fitText(graphics, font, this.heading, 30, 7, room, Look.TITLE);
        Look.fitText(graphics, font, this.line, 30, 18, room, Look.TEXT);
    }
}
