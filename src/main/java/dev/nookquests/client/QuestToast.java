package dev.nookquests.client;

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

    private final ItemStack icon;
    private final Component heading;
    private final Component line;
    private Toast.Visibility wanted = Toast.Visibility.HIDE;

    private QuestToast(ItemStack icon, Component heading, Component line) {
        this.icon = icon;
        this.heading = heading;
        this.line = line;
    }

    static QuestToast done(List<BookData.QuestEntry> quests) {
        BookData.QuestEntry first = quests.get(0);
        if (quests.size() == 1) {
            return new QuestToast(first.icon(), Component.translatable("toast.nookquests.done"), first.title());
        }
        Component names = first.title();
        for (int i = 1; i < quests.size(); i++) {
            names = Component.translatable("nookquests.list.join", names, quests.get(i).title());
        }
        return new QuestToast(first.icon(), Component.translatable("toast.nookquests.done.many", quests.size()), names);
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
        this.wanted = fullyVisibleForMs >= SHOWN_MS * manager.getNotificationDisplayTimeMultiplier() ? Toast.Visibility.HIDE : Toast.Visibility.SHOW;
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
