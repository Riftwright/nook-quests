package dev.nookquests.quest;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.Identifier;

/**
 * A quest shown on another chapter's map as well, as its file has it: {@code data/<namespace>/nookquests/link/<path>.json}.
 * It is the quest itself, not a copy: its progress, its reward and its page are the quest's own. Lines are drawn to and
 * from it as to the quest, from and to whatever else that chapter shows.
 *
 * @param chapter the chapter it is shown in
 * @param quest   the quest it shows
 * @param pos     where it stands there; without one the mod lays it out with the chapter's quests
 * @param shape   its frame there; without one, the quest's own
 * @param size    the same
 */
public record Link(Identifier chapter, Identifier quest, Optional<Quest.Pos> pos, Optional<Mark.Shape> shape, Optional<Float> size) {
    public static final MapCodec<Link> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.fieldOf("chapter").forGetter(Link::chapter),
            Identifier.CODEC.fieldOf("quest").forGetter(Link::quest),
            Quest.Pos.CODEC.optionalFieldOf("pos").forGetter(Link::pos),
            Mark.Shape.CODEC.optionalFieldOf("shape").forGetter(Link::shape),
            Codec.floatRange(1.0F, Mark.LARGEST).optionalFieldOf("size").forGetter(Link::size)
    ).apply(i, Link::new));
    public static final Codec<Link> CODEC = MAP_CODEC.codec();
}
