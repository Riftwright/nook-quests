package dev.nookquests.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nookquests.progress.QuestState.Status;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.Task;
import dev.nookquests.quest.Tasks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * An item's tooltip names the quests that want it, not done yet: "Quest «Sifting» wants 8 (not open yet)". The
 * player's setting {@link ClientConfig#ITEM_TOOLTIPS}. Item, items and hand-in tasks are read; their component
 * filters are not (a tooltip line, not a test).
 */
public final class ItemUses {
    private ItemUses() {}

    /** The most quests named on one tooltip; more are counted on a line after them. */
    private static final int MOST = 3;

    /** What each item is wanted for, worked out for the book of {@link #version}. */
    private static final Map<Item, List<Component>> SAID = new HashMap<>();
    private static int version = -1;
    private static long statesSeen = -1;

    static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        // only for the tooltips drawn: another thread (the recipe book's search, a recipe viewer's) works tooltips
        // out too, and what is kept here is not for two threads at once
        if (!Minecraft.getInstance().isSameThread()) {
            return;
        }
        if (!ClientConfig.on(ClientConfig.ITEM_TOOLTIPS) || stack.isEmpty() || ClientQuests.book().isEmpty()
                || Minecraft.getInstance().gui.screen() instanceof QuestScreen) {
            return;
        }
        // worked out again with each book, and once a second for what has been done since
        long second = System.currentTimeMillis() / 1000;
        if (version != ClientQuests.version() || statesSeen != second) {
            SAID.clear();
            version = ClientQuests.version();
            statesSeen = second;
        }
        event.getToolTip().addAll(SAID.computeIfAbsent(stack.getItem(), item -> lines(stack)));
    }

    private static List<Component> lines(ItemStack stack) {
        List<Component> wanted = new ArrayList<>();
        for (BookData.QuestEntry quest : ClientQuests.book().quests()) {
            Status status = ClientQuests.status(quest);
            if (status.done() || status == Status.CLOSED || !ClientQuests.shown(quest)) {
                continue;
            }
            int count = 0;
            for (Task task : quest.tasks()) {
                count = Math.max(count, Tasks.wants(task, stack));
            }
            if (count > 0) {
                Component line = Component.translatable("gui.nookquests.wanted_by", quest.title(), count);
                if (status == Status.LOCKED) {
                    line = Component.translatable("gui.nookquests.wanted_by.locked", line);
                }
                wanted.add(line.copy().withStyle(ChatFormatting.GRAY));
            }
        }
        if (wanted.size() > MOST) {
            int more = wanted.size() - MOST;
            wanted = new ArrayList<>(wanted.subList(0, MOST));
            wanted.add(Component.translatable("gui.nookquests.wanted_by.more", more).withStyle(ChatFormatting.DARK_GRAY));
        }
        return List.copyOf(wanted);
    }

}
