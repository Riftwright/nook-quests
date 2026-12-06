package dev.nookquests.quest;

import java.util.List;
import java.util.Optional;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookquests.NookQuests;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStackTemplate;

/**
 * A quest as its file has it: {@code data/<namespace>/nookquests/quest/<path>.json}. Every field but the chapter may be
 * left out; one added in a later version is given a default here, so older files go on being read.
 *
 * @param chapter     the chapter it is shown in (any namespace's)
 * @param icon        the item drawn on its place on the map; without one, its first task's, or a book
 * @param pos         where it stands on the chapter's map, in places across and down; without one the mod lays it out
 * @param requires    the quests to be done before it opens
 * @param requiresCount how many of them: without it, all; 1 for any one of them
 * @param title       its name; without one, the translation {@code quest.<namespace>.<path>.title}
 * @param description what the book says under the name; without one, {@code quest.<namespace>.<path>.desc}
 * @param mark        how it stands on the map: optional, hidden until open, its shape and size
 * @param repeat      whether, and when, it opens again after it is claimed
 * @param chooseOne   rewards the player picks one of as they claim it (beside {@code rewards}, which are all given)
 * @param rules       a time limit, a branch, a place it is found at: fields of the file's own, each a rule a pack turns on
 */
public record Quest(Identifier chapter, Optional<ItemStackTemplate> icon, Optional<Pos> pos, List<Identifier> requires,
        Optional<Integer> requiresCount, List<Task> tasks, List<Reward> rewards, Optional<Component> title, Optional<Component> description,
        Mark mark, Optional<Repeat> repeat, List<Reward> chooseOne, Rules rules) {

    /**
     * An icon, written as an item's id or as a whole stack ({@code "id"}, {@code "components"}), as an advancement's is.
     * A template, as everything read from data files is: while they are read, items have no components yet, and no
     * stack can be made.
     */
    public static final Codec<Optional<ItemStackTemplate>> ICON_CODEC = new Codec<>() {
        /** An icon that cannot be read (an item of a mod not installed) is none, with a line in the log: the file is kept. */
        @Override
        public <T> DataResult<Pair<Optional<ItemStackTemplate>, T>> decode(DynamicOps<T> ops, T input) {
            DataResult<Pair<ItemStackTemplate, T>> read = ItemStackTemplate.CODEC.decode(ops, input);
            if (read.isError()) {
                NookQuests.LOGGER.warn("A quest book icon is left out: {}", read.error().map(DataResult.Error::message).orElse("unreadable"));
                return DataResult.success(Pair.of(Optional.empty(), ops.empty()));
            }
            return read.map(pair -> pair.mapFirst(Optional::of));
        }

        @Override
        public <T> DataResult<T> encode(Optional<ItemStackTemplate> input, DynamicOps<T> ops, T prefix) {
            return input.isPresent() ? ItemStackTemplate.CODEC.encode(input.get(), ops, prefix) : DataResult.success(prefix);
        }
    };

    public static final MapCodec<Quest> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.fieldOf("chapter").forGetter(Quest::chapter),
            ICON_CODEC.optionalFieldOf("icon", Optional.empty()).forGetter(Quest::icon),
            Pos.CODEC.optionalFieldOf("pos").forGetter(Quest::pos),
            Identifier.CODEC.listOf().optionalFieldOf("requires", List.of()).forGetter(Quest::requires),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("requires_count").forGetter(Quest::requiresCount),
            Tasks.CODEC.listOf().optionalFieldOf("tasks", List.of()).forGetter(Quest::tasks),
            Rewards.LIST_CODEC.optionalFieldOf("rewards", List.of()).forGetter(Quest::rewards),
            ComponentSerialization.CODEC.optionalFieldOf("title").forGetter(Quest::title),
            ComponentSerialization.CODEC.optionalFieldOf("description").forGetter(Quest::description),
            Mark.MAP_CODEC.forGetter(Quest::mark),
            Repeat.CODEC.optionalFieldOf("repeat").forGetter(Quest::repeat),
            Rewards.LIST_CODEC.optionalFieldOf("choose_one", List.of()).forGetter(Quest::chooseOne),
            Rules.MAP_CODEC.forGetter(Quest::rules)
    ).apply(i, Quest::new));
    public static final Codec<Quest> CODEC = MAP_CODEC.codec();

    /** A place on a chapter's map: {@code [across, down]}, a whole number a place, fractions between; within {@link #FURTHEST} of the corner. */
    public record Pos(float x, float y) {
        /** No place is further off: a figure with a slip in it (sixty million) would send the map's drawing astray. */
        public static final float FURTHEST = 10000.0F;
        public static final Codec<Pos> CODEC = Codec.FLOAT.listOf().comapFlatMap(
                list -> list.size() != 2 ? DataResult.error(() -> "A quest's pos is [across, down]: two numbers")
                        : Math.abs(list.get(0)) > FURTHEST || Math.abs(list.get(1)) > FURTHEST
                                ? DataResult.error(() -> "A quest's pos is within " + (int) FURTHEST + " places of the corner")
                                : DataResult.success(new Pos(list.get(0), list.get(1))),
                pos -> List.of(pos.x, pos.y));
    }
}
