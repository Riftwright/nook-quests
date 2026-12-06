package dev.nookquests.quest;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * The tasks that see what a player does in the world, not what they have: looking at a thing, using it, being
 * somewhere, handing items in. Those that watch a deed ({@link Look}, {@link Use}, {@link Submit}) count only while their
 * quest is open: the mod sees the deed as it happens and keeps the count, and what was done before is not known.
 */
public final class PlayTasks {
    private PlayTasks() {}

    /** A block (and its state) or a creature: one of the two, as a {@code look} or {@code use} task names it. */
    public record Target(Optional<Things> block, Map<String, String> state, Optional<Things> entity) {
        public static final MapCodec<Target> MAP_CODEC = RecordCodecBuilder.<Target>mapCodec(i -> i.group(
                Things.CODEC.optionalFieldOf("block").forGetter(Target::block),
                Things.STATE_CODEC.optionalFieldOf("state", Map.of()).forGetter(Target::state),
                Things.CODEC.optionalFieldOf("entity").forGetter(Target::entity)
        ).apply(i, Target::new)).validate(target -> target.block.isPresent() == target.entity.isPresent()
                ? DataResult.error(() -> "A task names a block or an entity: one of the two")
                : !target.state.isEmpty() && target.entity.isPresent() ? DataResult.error(() -> "A state is a block's, not an entity's")
                : DataResult.success(target));

        public boolean block(BlockState state) {
            return this.block.isPresent() && this.block.get().block(state, this.state);
        }

        public boolean entity(Entity entity) {
            return this.entity.isPresent() && this.entity.get().test(BuiltInRegistries.ENTITY_TYPE, entity.getType());
        }

        public @Nullable String missing() {
            if (this.block.isPresent()) {
                String why = this.block.get().missing(BuiltInRegistries.BLOCK, "block");
                return why != null ? why : this.block.get().missingProperties(this.state);
            }
            return this.entity.get().missing(BuiltInRegistries.ENTITY_TYPE, "entity type");
        }

        public Component name() {
            return this.block.map(Things::blockName).orElseGet(() -> this.entity.get().entityName());
        }

        /** The block's item, to draw: a block of one id that has one; else nothing. */
        public ItemStack icon() {
            if (this.block.isPresent() && !this.block.get().tag() && BuiltInRegistries.BLOCK.containsKey(this.block.get().id())) {
                return new ItemStack(BuiltInRegistries.BLOCK.getValue(this.block.get().id()));
            }
            return ItemStack.EMPTY;
        }
    }

    /**
     * Looking at a block or a creature, within {@code distance} blocks and with nothing between, for {@code ticks} in a
     * row: a machine built, seen whole. Looked for on every tick, only for players with such a task open. With
     * {@code spyglass} (a rule a pack turns on), only through a spyglass, and as far as {@link #FURTHEST_SPYGLASS}.
     */
    public record Look(Task.Common common, Target target, int distance, int ticks, Place place, boolean spyglass) implements Task {
        public static final int FURTHEST = 32;
        public static final int FURTHEST_SPYGLASS = 128;
        public static final MapCodec<Look> CODEC = RecordCodecBuilder.<Look>mapCodec(i -> i.group(
                Task.Common.CODEC.forGetter(Look::common),
                Target.MAP_CODEC.forGetter(Look::target),
                Codec.intRange(1, FURTHEST_SPYGLASS).optionalFieldOf("distance", 8).forGetter(Look::distance),
                Codec.intRange(1, 20 * 60).optionalFieldOf("ticks", 10).forGetter(Look::ticks),
                Place.MAP_CODEC.forGetter(Look::place),
                Codec.BOOL.optionalFieldOf("spyglass", false).forGetter(Look::spyglass)
        ).apply(i, Look::new)).validate(look -> look.distance > FURTHEST && !look.spyglass
                ? DataResult.error(() -> "A look task reaches " + FURTHEST + " blocks at most, " + FURTHEST_SPYGLASS + " with \"spyglass\": true")
                : DataResult.success(look));

        /** The same task with no spyglass (the rule switched off): as far as an eye reaches. */
        public Look withoutSpyglass() {
            return new Look(this.common, this.target, Math.min(this.distance, FURTHEST), this.ticks, this.place, false);
        }

        @Override
        public TaskType<?> type() {
            return Tasks.LOOK;
        }

        @Override
        public int goal() {
            return 1;
        }

        @Override
        public int measure(ServerPlayer player) {
            return 0; // (the mod keeps it, as the player is seen looking)
        }

        @Override
        public boolean kept() {
            return true;
        }

        @Override
        public Component line() {
            return this.place.after(Component.translatable(this.spyglass ? "nookquests.task.look_spyglass" : "nookquests.task.look", this.target.name()));
        }

        @Override
        public ItemStack icon() {
            return this.target.icon();
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            String why = this.target.missing();
            return why != null ? why : this.place.missing(server);
        }

        @Override
        public @Nullable String waits(MinecraftServer server) {
            return this.place.waits(server);
        }
    }

    /** A right-click on a block or a creature, {@code count} times, with {@code item} in hand if it names one. */
    public record Use(Task.Common common, Target target, Optional<ItemMatch> item, int count, Place place) implements Task {
        public static final MapCodec<Use> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Task.Common.CODEC.forGetter(Use::common),
                Target.MAP_CODEC.forGetter(Use::target),
                ItemMatch.CODEC.optionalFieldOf("item").forGetter(Use::item),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Use::count),
                Place.MAP_CODEC.forGetter(Use::place)
        ).apply(i, Use::new));

        @Override
        public TaskType<?> type() {
            return Tasks.USE;
        }

        @Override
        public int goal() {
            return this.count;
        }

        @Override
        public int measure(ServerPlayer player) {
            return 0;
        }

        @Override
        public boolean kept() {
            return true;
        }

        /** Whether a click of {@code player}'s holding {@code held} is one this task counts. */
        public boolean holding(ItemStack held) {
            return this.item.isEmpty() || this.item.get().test(held);
        }

        @Override
        public Component line() {
            return this.place.after(this.item.isPresent()
                    ? Component.translatable("nookquests.task.use_with", this.target.name(), this.item.get().name())
                    : Component.translatable("nookquests.task.use", this.target.name()));
        }

        @Override
        public ItemStack icon() {
            return this.target.icon();
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            String why = this.target.missing();
            if (why == null && this.item.isPresent() && !this.item.get().known()) {
                why = this.item.get().tag() ? "no item has the tag " + this.item.get() : "item " + this.item.get() + " is not registered";
            }
            return why != null ? why : this.place.missing(server);
        }

        @Override
        public @Nullable String waits(MinecraftServer server) {
            return this.place.waits(server);
        }
    }

    /**
     * A place: a dimension, a biome, inside a structure's pieces - all the ones named at once; none named, anywhere.
     * A {@code location} task's, and where a {@code use} or {@code look} task counts.
     */
    public record Place(Optional<ResourceKey<Level>> dimension, Optional<Things> biome, Optional<Things> structure) {
        public static final MapCodec<Place> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceKey.codec(Registries.DIMENSION).optionalFieldOf("dimension").forGetter(Place::dimension),
                Things.CODEC.optionalFieldOf("biome").forGetter(Place::biome),
                Things.CODEC.optionalFieldOf("structure").forGetter(Place::structure)
        ).apply(i, Place::new));

        public boolean anywhere() {
            return this.dimension.isEmpty() && this.biome.isEmpty() && this.structure.isEmpty();
        }

        /** Whether {@code player} stands in it. */
        public boolean holds(ServerPlayer player) {
            ServerLevel level = player.level();
            if (this.dimension.isPresent() && !this.dimension.get().equals(level.dimension())) {
                return false;
            }
            BlockPos pos = player.blockPosition();
            if (this.biome.isPresent()) {
                Holder<Biome> here = level.getBiome(pos);
                if (!(this.biome.get().tag() ? here.is(this.biome.get().tagKey(Registries.BIOME)) : here.is(this.biome.get().id()))) {
                    return false;
                }
            }
            if (this.structure.isPresent()) {
                Things wanted = this.structure.get();
                if (wanted.tag()) {
                    return level.structureManager().getStructureWithPieceAt(pos, wanted.tagKey(Registries.STRUCTURE)).isValid();
                }
                Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
                Optional<Holder.Reference<Structure>> structure = structures.get(wanted.id());
                return structure.isPresent() && level.structureManager().getStructureWithPieceAt(pos, HolderSet.direct(structure.get())).isValid();
            }
            return true;
        }

        /** Its name: the dimension's, the biome's, the structure's, joined. */
        public Component name() {
            Component where = null;
            for (Component part : List.of(
                    this.dimension.<Component>map(key -> Component.translatableWithFallback(
                            "dimension." + key.identifier().getNamespace() + "." + key.identifier().getPath().replace('/', '.'), key.identifier().toString()))
                            .orElse(Component.empty()),
                    this.biome.map(Things::biomeName).orElse(Component.empty()),
                    this.structure.map(Things::structureName).orElse(Component.empty()))) {
                if (!part.getString().isEmpty()) {
                    where = where == null ? part : Component.translatable("nookquests.list.join", where, part);
                }
            }
            return where == null ? Component.empty() : where;
        }

        /** A task's line, with the place it must be done in after it. */
        public Component after(Component line) {
            return this.anywhere() ? line : Component.translatable("nookquests.task.where", line, this.name());
        }

        /**
         * A dimension is not asked for: a mod may make one while the game is played (Nookworks' If, after the dice are
         * thrown), and the task counts once it is there. Biomes and structures are registries, there from the start.
         */
        public @Nullable String missing(MinecraftServer server) {
            if (this.biome.isPresent()) {
                String why = this.biome.get().missing(server.registryAccess().lookupOrThrow(Registries.BIOME), "biome");
                if (why != null) {
                    return why;
                }
            }
            return this.structure.isPresent() ? this.structure.get().missing(server.registryAccess().lookupOrThrow(Registries.STRUCTURE), "structure") : null;
        }

        public @Nullable String waits(MinecraftServer server) {
            return this.dimension.isPresent() && server.getLevel(this.dimension.get()) == null
                    ? "dimension " + this.dimension.get().identifier() + " is not on this server yet: the task counts once it is made"
                    : null;
        }
    }

    /** Being in a place ({@link Place}). Looked at with the rest of the quest; once there, it stays done. */
    public record Location(Task.Common common, Place place) implements Task {
        public static final MapCodec<Location> CODEC = RecordCodecBuilder.<Location>mapCodec(i -> i.group(
                Task.Common.CODEC.forGetter(Location::common),
                Place.MAP_CODEC.forGetter(Location::place)
        ).apply(i, Location::new)).validate(location -> location.place.anywhere()
                ? DataResult.error(() -> "A location task names a dimension, a biome or a structure") : DataResult.success(location));

        @Override
        public TaskType<?> type() {
            return Tasks.LOCATION;
        }

        @Override
        public int goal() {
            return 1;
        }

        @Override
        public int measure(ServerPlayer player) {
            return this.place.holds(player) ? 1 : 0;
        }

        @Override
        public boolean kept() {
            return true;
        }

        @Override
        public Component line() {
            return Component.translatable("nookquests.task.location", this.place.name());
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            return this.place.missing(server);
        }

        @Override
        public @Nullable String waits(MinecraftServer server) {
            return this.place.waits(server);
        }
    }

    /**
     * Items handed in, in the book: a press on the task's line takes what the player holds of them, up to what is still
     * wanted, and the count adds up over presses. Never taken by itself.
     */
    public record Submit(Task.Common common, ItemMatch item, int count, ComponentFilter filter) implements Task {
        public static final MapCodec<Submit> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Task.Common.CODEC.forGetter(Submit::common),
                ItemMatch.CODEC.fieldOf("item").forGetter(Submit::item),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Submit::count),
                ComponentFilter.MAP_CODEC.forGetter(Submit::filter)
        ).apply(i, Submit::new));

        @Override
        public TaskType<?> type() {
            return Tasks.SUBMIT;
        }

        @Override
        public int goal() {
            return this.count;
        }

        @Override
        public int measure(ServerPlayer player) {
            return 0;
        }

        @Override
        public boolean kept() {
            return true;
        }

        @Override
        public boolean byHand() {
            return true;
        }

        /** Takes what the player holds of the item, up to what is still wanted: the count after, or -1 if they hold none. */
        @Override
        public int pressed(ServerPlayer player, int kept) {
            int wanted = this.count - kept;
            Inventory inventory = player.getInventory();
            int taken = 0;
            for (int slot = 0; slot < inventory.getContainerSize() && taken < wanted; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (this.item.test(stack) && this.filter.test(stack, player.level().registryAccess())) {
                    int take = Math.min(stack.getCount(), wanted - taken);
                    stack.shrink(take);
                    taken += take;
                }
            }
            if (taken == 0) {
                return -1;
            }
            inventory.setChanged();
            player.inventoryMenu.broadcastChanges();
            return kept + taken;
        }

        @Override
        public Component line() {
            return Component.translatable("nookquests.task.submit", this.item.name());
        }

        @Override
        public ItemStack icon() {
            List<ItemStack> stacks = this.item.stacks();
            return stacks.isEmpty() ? ItemStack.EMPTY : stacks.get(0);
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            String why = this.item.known() ? null : this.item.tag() ? "no item has the tag " + this.item : "item " + this.item + " is not registered";
            return why != null ? why : this.filter.missing(server.registryAccess());
        }
    }

    /** A block wanted around the player for a {@code nearby} task: {@code count} of them, of {@code state} if it names one. */
    public record Around(Things block, Map<String, String> state, int count) {
        public static final Codec<Around> CODEC = RecordCodecBuilder.create(i -> i.group(
                Things.CODEC.fieldOf("block").forGetter(Around::block),
                Things.STATE_CODEC.optionalFieldOf("state", Map.of()).forGetter(Around::state),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Around::count)
        ).apply(i, Around::new));

        public Component line() {
            return Component.translatable("nookquests.task.items.one", this.block.blockName(), this.count);
        }
    }

    /**
     * Blocks around the player: within {@code radius} blocks every way, each of {@code blocks} so many times - a base
     * with two beds, a furnace and four chests. Looked at only at a press of its line in the book (a rule a pack turns
     * on), where the player stands then; once all are there, it stays done.
     */
    public record Nearby(Task.Common common, List<Around> blocks, int radius) implements Task {
        public static final int FURTHEST = 16;
        public static final MapCodec<Nearby> CODEC = RecordCodecBuilder.<Nearby>mapCodec(i -> i.group(
                Task.Common.CODEC.forGetter(Nearby::common),
                Around.CODEC.listOf().fieldOf("blocks").forGetter(Nearby::blocks),
                Codec.intRange(1, FURTHEST).optionalFieldOf("radius", 8).forGetter(Nearby::radius)
        ).apply(i, Nearby::new)).validate(nearby -> nearby.blocks.isEmpty()
                ? DataResult.error(() -> "A nearby task names at least one block") : DataResult.success(nearby));

        @Override
        public TaskType<?> type() {
            return Tasks.NEARBY;
        }

        @Override
        public int goal() {
            return 1;
        }

        @Override
        public int measure(ServerPlayer player) {
            return 0; // (looked at only at a press)
        }

        @Override
        public boolean kept() {
            return true;
        }

        @Override
        public boolean byHand() {
            return true;
        }

        /** How many of each block stand within the radius of {@code player}, in the order of {@link #blocks}. */
        public int[] count(ServerPlayer player) {
            int[] found = new int[this.blocks.size()];
            ServerLevel level = player.level();
            BlockPos at = player.blockPosition();
            int bottom = Math.max(level.getMinY(), at.getY() - this.radius);
            int top = Math.min(level.getMaxY(), at.getY() + this.radius);
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = at.getX() - this.radius; x <= at.getX() + this.radius; x++) {
                for (int z = at.getZ() - this.radius; z <= at.getZ() + this.radius; z++) {
                    for (int y = bottom; y <= top; y++) {
                        pos.set(x, y, z);
                        if (!level.isLoaded(pos)) {
                            continue;
                        }
                        BlockState state = level.getBlockState(pos);
                        if (state.isAir()) {
                            continue;
                        }
                        for (int i = 0; i < found.length; i++) {
                            if (this.blocks.get(i).block().block(state, this.blocks.get(i).state())) {
                                found[i]++;
                            }
                        }
                    }
                }
            }
            return found;
        }

        /** Done if every block is there in its count; else -1 ({@link #report} says what was found). */
        @Override
        public int pressed(ServerPlayer player, int kept) {
            return all(count(player)) ? 1 : -1;
        }

        /** Whether {@code found} ({@link #count}) holds every block in its count. */
        public boolean all(int[] found) {
            for (int i = 0; i < found.length; i++) {
                if (found[i] < this.blocks.get(i).count()) {
                    return false;
                }
            }
            return true;
        }

        /** What was found of each block ({@link #count}): "Within 8 blocks of you: a bed 0/1, a furnace 1/1". */
        public Component report(int[] found) {
            Component said = null;
            for (int i = 0; i < found.length; i++) {
                Around wanted = this.blocks.get(i);
                Component part = Component.translatable("nookquests.nearby.one", wanted.block().blockName(), Math.min(found[i], wanted.count()), wanted.count());
                said = said == null ? part : Component.translatable("nookquests.list.join", said, part);
            }
            return Component.translatable("nookquests.nearby.found", this.radius, said);
        }

        @Override
        public Component line() {
            Component list = null;
            for (Around one : this.blocks) {
                list = list == null ? one.line() : Component.translatable("nookquests.list.join", list, one.line());
            }
            return Component.translatable("nookquests.task.nearby", list);
        }

        @Override
        public ItemStack icon() {
            Around first = this.blocks.get(0);
            if (!first.block().tag() && BuiltInRegistries.BLOCK.containsKey(first.block().id())) {
                return new ItemStack(BuiltInRegistries.BLOCK.getValue(first.block().id()));
            }
            return ItemStack.EMPTY;
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            for (Around one : this.blocks) {
                String why = one.block().missing(BuiltInRegistries.BLOCK, "block");
                if (why == null) {
                    why = one.block().missingProperties(one.state());
                }
                if (why != null) {
                    return why;
                }
            }
            return null;
        }
    }
}
