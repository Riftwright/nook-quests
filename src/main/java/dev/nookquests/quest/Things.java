package dev.nookquests.quest;

import java.util.Map;
import java.util.function.Predicate;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.locale.Language;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * A thing of one of the game's registries, or a tag of them, written {@code "minecraft:furnace"} or
 * {@code "#minecraft:logs"}: kept as its name and looked up when asked (a quest file is read before its reload's tags
 * are bound, and before the registries of biomes and structures can be read).
 */
public record Things(Identifier id, boolean tag) {
    public static final Codec<Things> CODEC = Codec.STRING.comapFlatMap(Things::read, Things::toString);
    /** Block state properties by name, each with the value it must have: {@code {"lit": "true"}}. */
    public static final Codec<Map<String, String>> STATE_CODEC = Codec.unboundedMap(Codec.STRING, Codec.STRING);
    /**
     * Whether a line is worded in the player's own language, not only in the English the game falls back to (the
     * names of the common {@code c:} tags are English alone): the client's answer, set as it starts; elsewhere,
     * whether the game has the line at all.
     */
    public static volatile Predicate<String> worded = key -> Language.getInstance().has(key);

    private static DataResult<Things> read(String text) {
        boolean tag = text.startsWith("#");
        Identifier id = Identifier.tryParse(tag ? text.substring(1) : text);
        return id == null ? DataResult.error(() -> "Not an id or a tag: " + text) : DataResult.success(new Things(id, tag));
    }

    @Override
    public String toString() {
        return (this.tag ? "#" : "") + this.id;
    }

    public <T> TagKey<T> tagKey(ResourceKey<? extends Registry<T>> registry) {
        return TagKey.create(registry, this.id);
    }

    /** Whether {@code thing} of {@code registry} is it, or has the tag. */
    public <T> boolean test(Registry<T> registry, T thing) {
        return this.tag ? registry.wrapAsHolder(thing).is(this.tagKey(registry.key())) : this.id.equals(registry.getKey(thing));
    }

    /** Why nothing here can be it (not registered, a tag nothing has), or null. */
    public <T> String missing(Registry<T> registry, String what) {
        if (this.tag) {
            return registry.getTagOrEmpty(this.tagKey(registry.key())).iterator().hasNext() ? null : "no " + what + " has the tag " + this;
        }
        return registry.containsKey(this.id) ? null : what + " " + this + " is not registered";
    }

    public boolean block(BlockState state, Map<String, String> properties) {
        if (!this.test(BuiltInRegistries.BLOCK, state.getBlock())) {
            return false;
        }
        for (Map.Entry<String, String> wanted : properties.entrySet()) {
            Property<?> property = state.getBlock().getStateDefinition().getProperty(wanted.getKey());
            if (property == null || !valueName(state, property).equals(wanted.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    /** Why a block of these properties cannot be, or null: a property the block (each of the tag's) does not have. */
    public String missingProperties(Map<String, String> properties) {
        if (this.tag || properties.isEmpty() || !BuiltInRegistries.BLOCK.containsKey(this.id)) {
            return null;
        }
        Block block = BuiltInRegistries.BLOCK.getValue(this.id);
        for (Map.Entry<String, String> wanted : properties.entrySet()) {
            Property<?> property = block.getStateDefinition().getProperty(wanted.getKey());
            if (property == null) {
                return "block " + this.id + " has no property \"" + wanted.getKey() + "\"";
            }
            if (property.getValue(wanted.getValue()).isEmpty()) {
                return "block " + this.id + "'s property \"" + wanted.getKey() + "\" is never \"" + wanted.getValue() + "\"";
            }
        }
        return null;
    }

    public Component blockName() {
        if (!this.tag && BuiltInRegistries.BLOCK.containsKey(this.id)) {
            return BuiltInRegistries.BLOCK.getValue(this.id).getName();
        }
        return this.tag ? this.tagName("block", BuiltInRegistries.BLOCK, Block::getName) : Component.literal(this.id.toString());
    }

    public Component entityName() {
        if (!this.tag && BuiltInRegistries.ENTITY_TYPE.containsKey(this.id)) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(this.id);
            return type.getDescription();
        }
        return this.tag ? this.tagName("entity_type", BuiltInRegistries.ENTITY_TYPE, EntityType::getDescription) : Component.literal(this.id.toString());
    }

    /** A biome's name as the game words it ({@code biome.<namespace>.<path>}), or its tag's. */
    public Component biomeName() {
        return this.tag ? this.tagName("worldgen.biome")
                : Component.translatableWithFallback("biome." + this.id.getNamespace() + "." + this.id.getPath(), this.id.toString());
    }

    /** A structure's name: a pack may word one ({@code structure.<namespace>.<path>}); else its id. */
    public Component structureName() {
        return this.tag ? this.tagName("worldgen.structure")
                : Component.translatableWithFallback("structure." + this.id.getNamespace() + "." + this.id.getPath().replace('/', '.'), this.id.toString());
    }

    /** A tag's name: its {@code tag.<kind>.<namespace>.<path>} line where a pack has one, else {@code #id}. */
    private Component tagName(String kind) {
        String key = "tag." + kind + "." + this.id.getNamespace() + "." + this.id.getPath().replace('/', '.');
        return Component.translatableWithFallback(key, "#" + this.id);
    }

    /**
     * A tag of blocks or creatures by name: its own line where the player's language has one ({@link #worded}; else
     * the item tag's of the same name: a mod names its item tags more often), else its first member's name, "and the
     * like"; else {@code #id}.
     */
    private <T> Component tagName(String kind, Registry<T> registry, java.util.function.Function<T, Component> name) {
        String key = "tag." + kind + "." + this.id.getNamespace() + "." + this.id.getPath().replace('/', '.');
        String itemKey = "tag.item." + this.id.getNamespace() + "." + this.id.getPath().replace('/', '.');
        if (worded.test(key)) {
            return Component.translatable(key);
        }
        if (worded.test(itemKey)) {
            return Component.translatable(itemKey);
        }
        var members = registry.getTagOrEmpty(this.tagKey(registry.key())).iterator();
        return members.hasNext() ? Component.translatable("nookquests.tag.like", name.apply(members.next().value())) : Component.literal("#" + this.id);
    }
}
