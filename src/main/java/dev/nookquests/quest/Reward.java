package dev.nookquests.quest;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * One thing a finished quest gives, when the player claims it in the book. A new kind of reward is a class of this and
 * a {@link RewardType} registered in {@link Rewards}.
 */
public interface Reward {
    RewardType<?> type();

    /**
     * Why this cannot be given on this server - its loot table is in no data pack, its item's parts do not go
     * together - or null. Asked as the book is worked out: such a reward is left out with a line in the log, and its
     * quest kept. (A claim is written down before the reward is given: one that then gave nothing would be lost.)
     */
    default @Nullable String missing(MinecraftServer server) {
        return null;
    }

    /** Gives it to {@code player}: once, on the server, after the claim has been written down. */
    void grant(ServerPlayer player);

    /** What the book draws for it. */
    ItemStack icon();

    /** Its name, for the hover text. */
    Component label();

    /** A figure drawn over the icon as a stack's count is ({@code "16"}), or empty. */
    default String countText() {
        return "";
    }
}
