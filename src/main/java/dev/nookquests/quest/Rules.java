package dev.nookquests.quest;

import java.util.Optional;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.Identifier;

/**
 * The rules a quest may have beyond its tasks, each a field of the quest file and each one a pack turns on
 * ({@link dev.nookquests.ServerConfig}):
 *
 * @param timeLimit how long it may take once started ({@code time_limit}); it waits in the book to be started
 * @param branch    a branch it is one way of ({@code branch}: any id the pack likes): the quests of one branch wait in the
 *                  book to be picked, and once one is, the others close for good - and what can then never open closes too
 * @param appearsAt where it is found ({@code appears_at}: a place as a location task names one): not shown, nor done,
 *                  until a player (of a team, any member) has been there
 */
public record Rules(Optional<TimeLimit> timeLimit, Optional<Identifier> branch, Optional<PlayTasks.Place> appearsAt) {
    public static final Rules NONE = new Rules(Optional.empty(), Optional.empty(), Optional.empty());

    private static final com.mojang.serialization.Codec<PlayTasks.Place> PLACE = PlayTasks.Place.MAP_CODEC.codec().validate(place -> place.anywhere()
            ? DataResult.error(() -> "appears_at names a dimension, a biome or a structure") : DataResult.success(place));

    public static final MapCodec<Rules> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            TimeLimit.CODEC.optionalFieldOf("time_limit").forGetter(Rules::timeLimit),
            Identifier.CODEC.optionalFieldOf("branch").forGetter(Rules::branch),
            PLACE.optionalFieldOf("appears_at").forGetter(Rules::appearsAt)
    ).apply(i, Rules::new));

    /** Whether the player must press its button in the book before its tasks count: to start its clock, or to pick its way. */
    public boolean waitsForPress() {
        return this.timeLimit.isPresent() || this.branch.isPresent();
    }
}
