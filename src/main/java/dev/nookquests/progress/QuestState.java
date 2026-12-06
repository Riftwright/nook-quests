package dev.nookquests.progress;

import java.util.List;
import java.util.Objects;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Where a player stands with one quest: its status, and how far each of its tasks has counted (in the order the quest
 * lists them, each from 0 to its goal); of a quest that repeats, claimed and waiting, how many seconds until it opens
 * again ({@code againIn}, else -1), and how many times it has been claimed ({@code times}); of a quest with a time
 * limit, started, how many seconds of play are left ({@code limitIn}, else -1), and how many times it ran out
 * ({@code failures}).
 *
 * <p>Two states are the same when their status, values and counts are: the seconds left are told when the state
 * changes, and the player's book counts them down itself (so a quest on a clock does not send a new state every second).
 */
public record QuestState(Status status, List<Integer> values, int againIn, int times, int limitIn, int failures) {
    public static final StreamCodec<ByteBuf, QuestState> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(ordinal -> Status.values()[Math.clamp(ordinal, 0, Status.values().length - 1)], Status::ordinal),
            QuestState::status,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), QuestState::values, // (no limit: a quest's file sets none)
            ByteBufCodecs.VAR_INT.map(n -> n - 1, n -> n + 1), QuestState::againIn,
            ByteBufCodecs.VAR_INT, QuestState::times,
            ByteBufCodecs.VAR_INT.map(n -> n - 1, n -> n + 1), QuestState::limitIn,
            ByteBufCodecs.VAR_INT, QuestState::failures,
            QuestState::new);

    /**
     * {@link #againIn} of a quest that repeats at once, claimed, whose next round waits for the team's members here to
     * claim it too.
     */
    public static final int AFTER_TEAMMATES = -2;

    public QuestState(Status status, List<Integer> values) {
        this(status, values, -1, 0, -1, 0);
    }

    /**
     * Two states are the same within a few seconds of a clock: the book counts down by the wall's clock, the server by
     * the game's (it stands still while a world played alone is paused, and runs slow on a busy server), so a clock is
     * told again every so often - the time limit's every 5 seconds, a repeat's every minute.
     */
    @Override
    public boolean equals(Object other) {
        return other instanceof QuestState that && this.status == that.status && this.values.equals(that.values) && this.times == that.times
                && step(this.limitIn, 5) == step(that.limitIn, 5) && step(this.againIn, 60) == step(that.againIn, 60) && this.failures == that.failures;
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.status, this.values, this.times, step(this.limitIn, 5), step(this.againIn, 60), this.failures);
    }

    private static int step(int seconds, int size) {
        return seconds < 0 ? seconds : seconds / size; // (no clock, -1, is not a round waiting for teammates, AFTER_TEAMMATES)
    }

    /**
     * Whether a quest of these {@code tasks} in this state is nearly done: open, and three quarters of what it asks
     * counted, or all its tasks but one done (of two or more).
     */
    public boolean near(List<? extends dev.nookquests.quest.Task> tasks) {
        if (this.status != Status.OPEN || tasks.isEmpty() || tasks.size() != this.values.size()) {
            return false;
        }
        double sum = 0;
        int full = 0;
        for (int i = 0; i < tasks.size(); i++) {
            int goal = Math.max(1, tasks.get(i).goal());
            int value = Math.min(this.values.get(i), goal);
            sum += value / (double) goal;
            if (value >= goal) {
                full++;
            }
        }
        return sum / tasks.size() >= 0.75 || tasks.size() >= 2 && full == tasks.size() - 1;
    }

    public enum Status {
        /** A quest it requires is not done yet. Its tasks count all the same. */
        LOCKED,
        /** Open: what it requires is done, a task of its own is not. */
        OPEN,
        /** Done, its reward waiting to be claimed. */
        COMPLETE,
        /** Done and claimed (or done with nothing to claim). */
        CLAIMED,
        /** Open, and waiting for the player to start it (a time limit) or to pick it (a branch): its tasks do not count yet. */
        WAITING,
        /** Closed for good: another quest of its branch was picked, or it can no longer open (what it needs is closed). */
        CLOSED,
        /** Not found yet: no one has been to the place it appears at. Not shown. */
        UNFOUND;

        public boolean done() {
            return this == COMPLETE || this == CLAIMED;
        }
    }
}
