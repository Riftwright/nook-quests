package dev.nookquests.quest;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/**
 * A group of chapters as its file has it: {@code data/<namespace>/nookquests/group/<name>.json}. The chapter list
 * shows its name as a heading over the chapters that name it ({@code "group"} in a chapter's file). A group with no
 * chapter shown is not shown.
 *
 * @param order where it stands among the groups: lower first, equal ones by id (chapters with no group come first)
 * @param title its name; without one, the translation {@code quest_group.<namespace>.<name>.title}
 */
public record Group(int order, Optional<Component> title) {
    public static final MapCodec<Group> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.optionalFieldOf("order", 0).forGetter(Group::order),
            ComponentSerialization.CODEC.optionalFieldOf("title").forGetter(Group::title)
    ).apply(i, Group::new));
    public static final Codec<Group> CODEC = MAP_CODEC.codec();
}
