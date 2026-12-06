package dev.nookquests.quest;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ExtraCodecs;

/**
 * How long a quest may take once it is started from the book: {@code "time_limit": "5m"} (time played: {@code s},
 * {@code m}, {@code h}, {@code d}, counted on the world's clock, which stands still while nobody plays and while a world
 * played alone is paused) or {@code {"game_days": 1}}. Not done in time, it fails: what its tasks counted is forgotten,
 * and it can be started again.
 *
 * @param seconds  how long, in seconds of play
 * @param gameDays how many of the game's days (24000 ticks); when above 0, {@code seconds} is not used
 */
public record TimeLimit(long seconds, int gameDays) {
    private static final long TICKS_A_DAY = 24000L;

    private static final Codec<TimeLimit> DAYS = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.POSITIVE_INT.fieldOf("game_days").forGetter(TimeLimit::gameDays)
    ).apply(i, days -> new TimeLimit(0, days)));

    public static final Codec<TimeLimit> CODEC = Codec.either(Codec.STRING, DAYS).comapFlatMap(
            either -> either.map(text -> Repeat.seconds(text).map(seconds -> new TimeLimit(seconds, 0)), DataResult::success),
            limit -> limit.gameDays > 0 ? Either.right(limit) : Either.left(Repeat.written(limit.seconds)));

    /** How long, in ticks of the world's clock. */
    public long ticks() {
        return this.gameDays > 0 ? this.gameDays * TICKS_A_DAY : this.seconds * 20L;
    }

    /** Now on the clock time limits count by: the overworld's ticks. */
    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** How many seconds of play are left of a quest started at {@code startedAt}: 0 once the time is up. */
    public int secondsLeft(MinecraftServer server, long startedAt) {
        long left = startedAt + ticks() - now(server);
        return (int) Math.clamp((left + 19) / 20, 0, Integer.MAX_VALUE);
    }

    public boolean over(MinecraftServer server, long startedAt) {
        return now(server) >= startedAt + ticks();
    }
}
