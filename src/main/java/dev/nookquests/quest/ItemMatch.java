package dev.nookquests.quest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * An item or an item tag, written {@code "minecraft:iron_ingot"} or {@code "#c:ingots/iron"}. Kept as its name and
 * looked up when asked: a quest file is read before the tags of its reload are bound.
 */
public record ItemMatch(Identifier id, boolean tag) {
    public static final Codec<ItemMatch> CODEC = Codec.STRING.comapFlatMap(ItemMatch::read, ItemMatch::toString);

    private static DataResult<ItemMatch> read(String text) {
        boolean tag = text.startsWith("#");
        Identifier id = Identifier.tryParse(tag ? text.substring(1) : text);
        return id == null ? DataResult.error(() -> "Not an item or item tag: " + text) : DataResult.success(new ItemMatch(id, tag));
    }

    @Override
    public String toString() {
        return (this.tag ? "#" : "") + this.id;
    }

    public boolean test(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return this.tag ? stack.is(this.tagKey()) : BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(this.id);
    }

    public TagKey<Item> tagKey() {
        return TagKey.create(Registries.ITEM, this.id);
    }

    /** Whether the item is registered; a tag, whether any item has it here (an empty one could never be held). */
    public boolean known() {
        return this.tag ? BuiltInRegistries.ITEM.getTagOrEmpty(this.tagKey()).iterator().hasNext() : BuiltInRegistries.ITEM.containsKey(this.id);
    }

    /**
     * The item's name, or the tag's: its {@code tag.item.<namespace>.<path>} line where the player's language has one
     * ({@link Things#worded}), else its first item's name "and the like", else its id.
     */
    public Component name() {
        if (!this.tag) {
            return BuiltInRegistries.ITEM.getOptional(this.id).map(item -> new ItemStack(item).getItemName())
                    .orElseGet(() -> Component.literal(this.id.toString()));
        }
        String key = "tag.item." + this.id.getNamespace() + "." + this.id.getPath().replace('/', '.');
        if (Things.worded.test(key)) {
            return Component.translatable(key);
        }
        // the player's language does not name the tag: its first item's name, "and the like"
        var members = BuiltInRegistries.ITEM.getTagOrEmpty(this.tagKey()).iterator();
        return members.hasNext() ? Component.translatable("nookquests.tag.like", new ItemStack(members.next()).getItemName())
                : Component.literal("#" + this.id);
    }

    /** The items it stands for, to draw: the one item, or the tag's (none while the tag is empty or unknown here). */
    public List<ItemStack> stacks() {
        List<ItemStack> stacks = new ArrayList<>();
        if (!this.tag) {
            BuiltInRegistries.ITEM.getOptional(this.id).ifPresent(item -> stacks.add(new ItemStack(item)));
            return stacks;
        }
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(this.tagKey())) {
            stacks.add(new ItemStack(holder));
        }
        return stacks;
    }
}
