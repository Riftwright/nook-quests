package dev.nookquests.quest;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStackTemplate;

/**
 * A chapter as its file has it: {@code data/<namespace>/nookquests/chapter/<name>.json}. A chapter with no quest left
 * in it (all of them behind conditions not met) is not shown.
 *
 * @param icon        the item beside its name in the list; without one, a book
 * @param order       where it stands in the list: lower first, equal ones by id
 * @param title       its name; without one, the translation {@code quest_chapter.<namespace>.<name>.title}
 * @param description a line under the name; without one, {@code quest_chapter.<namespace>.<name>.desc}
 * @param group       the group it is listed under ({@link Group}); without one, at the top of the list, under no heading
 */
public record Chapter(Optional<ItemStackTemplate> icon, int order, Optional<Component> title, Optional<Component> description,
        Optional<Identifier> group) {
    public static final MapCodec<Chapter> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Quest.ICON_CODEC.optionalFieldOf("icon", Optional.empty()).forGetter(Chapter::icon),
            Codec.INT.optionalFieldOf("order", 0).forGetter(Chapter::order),
            ComponentSerialization.CODEC.optionalFieldOf("title").forGetter(Chapter::title),
            ComponentSerialization.CODEC.optionalFieldOf("description").forGetter(Chapter::description),
            Identifier.CODEC.optionalFieldOf("group").forGetter(Chapter::group)
    ).apply(i, Chapter::new));
    public static final Codec<Chapter> CODEC = MAP_CODEC.codec();
}
