package dev.nookquests.quest;

import java.util.Optional;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ExtraCodecs;

/**
 * A quest done again: {@code "repeat": true} opens it again as soon as it is claimed; {@code {"after": "20m"}} that
 * long after (real time: {@code s}, {@code m}, {@code h}, {@code d}); {@code {"game_days": 1}} so many days of the
 * game's time after (a day is 24000 ticks of the world's clock, which stands still while no one plays).
 * Each time it opens again its tasks count from then, as {@code since_open} tasks do.
 *
 * @param seconds  how long after the claim, in real time
 * @param gameDays how many of the game's days after the claim; when above 0, {@code seconds} is not used
 */
public record Repeat(long seconds, int gameDays) {
    public static final Repeat AT_ONCE = new Repeat(0, 0);
    private static final long TICKS_A_DAY = 24000L;

    private static final Codec<Repeat> OBJECT = RecordCodecBuilder.<Repeat>create(i -> i.group(
            Codec.STRING.comapFlatMap(Repeat::seconds, Repeat::written).optionalFieldOf("after", 0L).forGetter(Repeat::seconds),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("game_days").forGetter(r -> r.gameDays > 0 ? Optional.of(r.gameDays) : Optional.empty())
    ).apply(i, (seconds, days) -> new Repeat(seconds, days.orElse(0)))).validate(r -> r.seconds > 0 && r.gameDays > 0
            ? DataResult.error(() -> "A quest repeats after a time (\"after\") or after days of the game (\"game_days\"), not both")
            : DataResult.success(r));

    public static final Codec<Repeat> CODEC = Codec.either(Codec.BOOL, OBJECT).comapFlatMap(
            either -> either.map(yes -> yes ? DataResult.success(AT_ONCE) : DataResult.error(() -> "\"repeat\": false is the same as no \"repeat\""),
                    DataResult::success),
            repeat -> repeat.equals(AT_ONCE) ? Either.left(true) : Either.right(repeat));

    static DataResult<Long> seconds(String text) {
        if (text.length() >= 2) {
            long unit = switch (text.charAt(text.length() - 1)) {
                case 's' -> 1;
                case 'm' -> 60;
                case 'h' -> 3600;
                case 'd' -> 86400;
                default -> 0;
            };
            try {
                long count = Long.parseLong(text.substring(0, text.length() - 1));
                if (unit > 0 && count > 0 && count <= 3650L * 86400 / unit) {
                    return DataResult.success(count * unit);
                }
            } catch (NumberFormatException e) {
                // below
            }
        }
        return DataResult.error(() -> "A time is a whole number and s, m, h or d (\"20m\", \"1d\"): " + text);
    }

    static String written(long seconds) {
        return seconds % 86400 == 0 ? seconds / 86400 + "d" : seconds % 3600 == 0 ? seconds / 3600 + "h" : seconds % 60 == 0 ? seconds / 60 + "m" : seconds + "s";
    }

    public boolean onGameClock() {
        return this.gameDays > 0;
    }

    /** Now, on this repeat's clock: milliseconds of real time, or ticks of the world's. */
    public long now(MinecraftServer server) {
        return onGameClock() ? server.overworld().getGameTime() : System.currentTimeMillis();
    }

    /** When a quest claimed now opens again, on this repeat's clock. */
    public long next(MinecraftServer server) {
        return now(server) + (onGameClock() ? this.gameDays * TICKS_A_DAY : this.seconds * 1000L);
    }

    /** How many seconds until {@code at}, 0 once it has come. */
    public int secondsUntil(MinecraftServer server, long at) {
        long left = at - now(server);
        return (int) Math.clamp(onGameClock() ? (left + 19) / 20 : (left + 999) / 1000, 0, Integer.MAX_VALUE);
    }
}
