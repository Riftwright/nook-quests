package dev.nookquests.quest;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * One thing a quest asks for. A task counts from 0 to its {@link #goal}; the quest is done when every task has reached
 * its goal (and the quests it requires are done). A new kind of task is a class of this and a {@link TaskType}
 * registered in {@link Tasks}: nothing else in the mod names the kinds it has.
 */
public interface Task {
    TaskType<?> type();

    /** What every task may say of itself, whatever its kind. */
    Common common();

    /** How far the task counts: 1 for a thing that is done or not. */
    int goal();

    /**
     * How far {@code player} stands now, by what the game itself knows (an advancement, the inventory, a statistic),
     * leaving out what the mod has kept for this task.
     */
    int measure(ServerPlayer player);

    /**
     * Whether a goal once reached stays reached (the mod keeps it): true for a count that can fall again, false when the
     * game keeps the record itself (an advancement).
     */
    boolean kept();

    /** Whether the player does it in the book, by a press on its line (a box ticked). */
    default boolean byHand() {
        return false;
    }

    /**
     * The player pressed this task's line in the book, in an open quest: what the task's kept value is from now on
     * ({@code kept}: what it was), or -1 if a press does nothing to it. A box answers its goal; a task that takes
     * things from the player would answer how much it has now.
     */
    default int pressed(ServerPlayer player, int kept) {
        return -1;
    }

    /** The line the book shows for it, unless {@link Common#text} says another. */
    Component line();

    /** What the book draws beside the line: empty for none. */
    default ItemStack icon() {
        return ItemStack.EMPTY;
    }

    /**
     * Why nobody can do this task on {@code server} (its advancement is not loaded there, its item is not registered),
     * or null: a quest with such a task is left out of the book.
     */
    default @Nullable String missing(MinecraftServer server) {
        return null;
    }

    /**
     * What this task waits for on {@code server} that may come later (a dimension a mod makes while the game is played),
     * or null: the quest is kept, and the book's log says it.
     */
    default @Nullable String waits(MinecraftServer server) {
        return null;
    }

    /** This task as the book sends it to players: with what only the server knows (an advancement's title) filled in. */
    default Task resolved(MinecraftServer server) {
        return this;
    }

    /**
     * Whether its figure is a total kept by the game from the world's start (a statistic): with {@code since_open} the
     * book counts it from its total at the quest's opening ({@link #total}).
     */
    default boolean fromBase() {
        return false;
    }

    /** The whole figure, for {@link #fromBase}: not held under the goal. */
    default long total(ServerPlayer player) {
        return this.measure(player);
    }

    /** The line shown: the task's own text if it has one. */
    default Component shownLine() {
        return this.common().text().orElseGet(this::line);
    }

    /**
     * What any task may carry: an {@code id} its kept value is saved under (so tasks can be reordered or added to a
     * released quest; without one the task's place in the list is used), a {@code text} shown in place of the line
     * the mod would write, and {@code since_open}: what was done before the quest opened does not count.
     */
    record Common(Optional<String> id, Optional<Component> text, boolean sinceOpen) {
        public static final Common NONE = new Common(Optional.empty(), Optional.empty(), false);
        public static final MapCodec<Common> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.optionalFieldOf("id").forGetter(Common::id),
                ComponentSerialization.CODEC.optionalFieldOf("text").forGetter(Common::text),
                Codec.BOOL.optionalFieldOf("since_open", false).forGetter(Common::sinceOpen)
        ).apply(i, Common::new));

        public Common withText(Component text) {
            return new Common(this.id, Optional.of(text), this.sinceOpen);
        }
    }
}
