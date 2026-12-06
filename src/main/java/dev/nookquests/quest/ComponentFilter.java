package dev.nookquests.quest;

import java.util.Optional;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.advancements.predicates.DataComponentMatchers;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What an item's components must be, beside which item it is: {@code "components"} (exactly these) and
 * {@code "predicates"} (these tests), as the game's own item predicates write them - a lodestone pearl bound to a
 * lodestone, a potion of one kind, a battery charged full. Kept as written and read against the server's registries
 * when first used: while quest files are read there are none to read them with.
 */
public final class ComponentFilter {
    public static final ComponentFilter ANY = new ComponentFilter(Optional.empty(), Optional.empty());

    /** Read into the task's own fields, beside {@code item}. */
    public static final MapCodec<ComponentFilter> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.PASSTHROUGH.optionalFieldOf("components").forGetter((ComponentFilter f) -> f.components),
            Codec.PASSTHROUGH.optionalFieldOf("predicates").forGetter((ComponentFilter f) -> f.predicates)
    ).apply(i, ComponentFilter::new));

    private final Optional<Dynamic<?>> components;
    private final Optional<Dynamic<?>> predicates;
    /** What it was last read as, and against which registries. */
    private volatile @Nullable Pair<HolderLookup.Provider, DataResult<DataComponentMatchers>> read;

    private ComponentFilter(Optional<Dynamic<?>> components, Optional<Dynamic<?>> predicates) {
        this.components = components;
        this.predicates = predicates;
    }

    public boolean isEmpty() {
        return this.components.isEmpty() && this.predicates.isEmpty();
    }

    private DataResult<DataComponentMatchers> matchers(HolderLookup.Provider registries) {
        Pair<HolderLookup.Provider, DataResult<DataComponentMatchers>> last = this.read;
        if (last != null && last.getFirst() == registries) {
            return last.getSecond();
        }
        JsonObject json = new JsonObject();
        this.components.ifPresent(value -> json.add("components", value.convert(JsonOps.INSTANCE).getValue()));
        this.predicates.ifPresent(value -> json.add("predicates", value.convert(JsonOps.INSTANCE).getValue()));
        DataResult<DataComponentMatchers> result = DataComponentMatchers.CODEC.codec().parse(registries.createSerializationContext(JsonOps.INSTANCE),
                (JsonElement) json);
        this.read = Pair.of(registries, result);
        return result;
    }

    /** Whether {@code stack}'s components are as wanted (always, with none named). */
    public boolean test(ItemStack stack, HolderLookup.Provider registries) {
        return this.isEmpty() || this.matchers(registries).result().map(matchers -> matchers.test(stack)).orElse(false);
    }

    /** Why it cannot be read here (a component of no mod, a value of the wrong shape), or null. */
    public @Nullable String missing(HolderLookup.Provider registries) {
        return this.isEmpty() ? null : this.matchers(registries).error().map(error -> "its components cannot be read: " + error.message()).orElse(null);
    }
}
