package dev.nookquests.quest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * What a chapter's quests give, added up, for the editor: each item's count (whatever its components), the experience
 * in points and in levels, how many loot rolls and commands, and how many quests have a reward to choose (not added:
 * one of them is given) or repeat (added once).
 *
 * @param items each item given and how many, in the order first met
 * @param lines the rest, a line each
 */
public record Totals(List<ItemStack> items, List<Component> lines) {
    public static Totals of(List<BookData.QuestEntry> quests) {
        Map<Item, Integer> counts = new LinkedHashMap<>();
        Map<Item, ItemStack> firstStack = new LinkedHashMap<>();
        int points = 0;
        int levels = 0;
        int loot = 0;
        int commands = 0;
        int choosing = 0;
        int repeating = 0;
        for (BookData.QuestEntry quest : quests) {
            for (Reward reward : quest.rewards()) {
                switch (reward) {
                    case Rewards.OfItem item -> {
                        ItemStack stack = item.icon();
                        if (!stack.isEmpty()) {
                            counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                            firstStack.putIfAbsent(stack.getItem(), stack);
                        }
                    }
                    case Rewards.Experience experience -> {
                        points += experience.points();
                        levels += experience.levels();
                    }
                    case Rewards.Loot ignored -> loot++;
                    case Rewards.Command ignored -> commands++;
                    default -> {}
                }
            }
            if (!quest.chooseOne().isEmpty()) {
                choosing++;
            }
            if (quest.repeat().isPresent()) {
                repeating++;
            }
        }
        List<ItemStack> items = new ArrayList<>();
        counts.forEach((item, count) -> items.add(firstStack.get(item).copyWithCount(count)));
        List<Component> lines = new ArrayList<>();
        if (points > 0 && levels > 0) {
            lines.add(Component.translatable("gui.nookquests.edit.totals.xp", points, levels));
        } else if (points > 0) {
            lines.add(Component.translatable("gui.nookquests.edit.totals.xp_points", points));
        } else if (levels > 0) {
            lines.add(Component.translatable("gui.nookquests.edit.totals.xp_levels", levels));
        }
        if (loot > 0) {
            lines.add(Component.translatable("gui.nookquests.edit.totals.loot", loot));
        }
        if (commands > 0) {
            lines.add(Component.translatable("gui.nookquests.edit.totals.commands", commands));
        }
        if (choosing > 0) {
            lines.add(Component.translatable("gui.nookquests.edit.totals.choosing", choosing));
        }
        if (repeating > 0) {
            lines.add(Component.translatable("gui.nookquests.edit.totals.repeating", repeating));
        }
        return new Totals(List.copyOf(items), List.copyOf(lines));
    }
}
