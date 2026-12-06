package dev.nookquests.quest;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookquests.NookQuests;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.StatType;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * The kinds of task, by name. The mod's own four are here; another mod adds its kind with {@link #register} while it
 * is being constructed, and quests name it {@code "type": "<its namespace>:<its name>"} (the mod's own go by their bare
 * names). A kind must be registered on the server and on every client alike: the book is sent as the data it is
 * written in, and a client that does not know a kind cannot read the book. The same holds for {@link Rewards}.
 */
public final class Tasks {
    private Tasks() {}

    private static final Map<Identifier, TaskType<?>> TYPES = new ConcurrentHashMap<>();

    public static final Codec<TaskType<?>> TYPE_CODEC = Codec.STRING.comapFlatMap(Tasks::typeNamed, Tasks::nameOf);
    public static final Codec<Task> CODEC = TYPE_CODEC.dispatch("type", Task::type, TaskType::codec);

    public static final TaskType<OfAdvancement> ADVANCEMENT = register(NookQuests.id("advancement"), OfAdvancement.CODEC);
    public static final TaskType<OfItem> ITEM = register(NookQuests.id("item"), OfItem.CODEC);
    public static final TaskType<OfStat> STAT = register(NookQuests.id("stat"), OfStat.CODEC);
    public static final TaskType<Check> CHECK = register(NookQuests.id("check"), Check.CODEC);
    public static final TaskType<PlayTasks.Look> LOOK = register(NookQuests.id("look"), PlayTasks.Look.CODEC);
    public static final TaskType<PlayTasks.Use> USE = register(NookQuests.id("use"), PlayTasks.Use.CODEC);
    public static final TaskType<PlayTasks.Location> LOCATION = register(NookQuests.id("location"), PlayTasks.Location.CODEC);
    public static final TaskType<PlayTasks.Submit> SUBMIT = register(NookQuests.id("submit"), PlayTasks.Submit.CODEC);
    public static final TaskType<OfItems> ITEMS = register(NookQuests.id("items"), OfItems.CODEC);
    public static final TaskType<PlayTasks.Nearby> NEARBY = register(NookQuests.id("nearby"), PlayTasks.Nearby.CODEC);

    public static <T extends Task> TaskType<T> register(Identifier id, MapCodec<T> codec) {
        TaskType<T> type = new TaskType<>(id, codec);
        if (TYPES.putIfAbsent(id, type) != null) {
            throw new IllegalStateException("Task type registered twice: " + id);
        }
        return type;
    }

    /**
     * How many of {@code stack}'s item {@code task} wants, by its item or tag (not its component filter): an item, items
     * or hand-in task's count; 0 if it wants none (an item's tooltip says which quests want it).
     */
    public static int wants(Task task, ItemStack stack) {
        if (task instanceof OfItem item) {
            return item.item().test(stack) ? item.count() : 0;
        }
        if (task instanceof PlayTasks.Submit submit) {
            return submit.item().test(stack) ? submit.count() : 0;
        }
        if (task instanceof OfItems items) {
            for (Wanted one : items.items()) {
                if (one.item().test(stack)) {
                    return one.count();
                }
            }
        }
        return 0;
    }

    /** The kind of that name, or null: a bare name is one of the mod's own. */
    public static @Nullable TaskType<?> named(String name) {
        return typeNamed(name).result().orElse(null);
    }

    private static DataResult<TaskType<?>> typeNamed(String name) {
        Identifier id = name.indexOf(':') < 0 ? Identifier.tryBuild(NookQuests.MODID, name) : Identifier.tryParse(name);
        TaskType<?> type = id == null ? null : TYPES.get(id);
        return type == null ? DataResult.error(() -> "Unknown task type: " + name) : DataResult.success(type);
    }

    private static String nameOf(TaskType<?> type) {
        return type.id().getNamespace().equals(NookQuests.MODID) ? type.id().getPath() : type.id().toString();
    }

    /**
     * An advancement earned: any mod's, vanilla's, or one a pack adds for the quest (with no {@code display}, so it
     * shows nowhere but here). The game finds it done and keeps the record; every trigger advancements have is a task.
     */
    public record OfAdvancement(Common common, Identifier advancement) implements Task {
        public static final MapCodec<OfAdvancement> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.CODEC.forGetter(OfAdvancement::common),
                Identifier.CODEC.fieldOf("advancement").forGetter(OfAdvancement::advancement)
        ).apply(i, OfAdvancement::new));

        @Override
        public TaskType<?> type() {
            return ADVANCEMENT;
        }

        @Override
        public int goal() {
            return 1;
        }

        @Override
        public int measure(ServerPlayer player) {
            AdvancementHolder holder = player.level().getServer().getAdvancements().get(this.advancement);
            return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone() ? 1 : 0;
        }

        @Override
        public boolean kept() {
            return false;
        }

        @Override
        public Component line() {
            return Component.translatable("nookquests.task.advancement.plain");
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            if (this.common.sinceOpen()) {
                // the game keeps one record of an advancement, with no word of when it came before the quest opened
                return "an advancement task cannot count from the quest's opening (since_open)";
            }
            return server.getAdvancements().get(this.advancement) == null ? "advancement " + this.advancement + " is not loaded" : null;
        }

        /** With the advancement's own title in its line, when it has one and the quest gives no text. */
        @Override
        public Task resolved(MinecraftServer server) {
            AdvancementHolder holder = server.getAdvancements().get(this.advancement);
            if (this.common.text().isPresent() || holder == null || holder.value().display().isEmpty()) {
                return this;
            }
            Component title = holder.value().display().get().title();
            return new OfAdvancement(this.common.withText(Component.translatable("nookquests.task.advancement", title)), this.advancement);
        }
    }

    /**
     * So many of an item, or of any item of a tag, held at once: counted over the whole inventory, what was there before
     * the quest was too. Once held, it stays done.
     */
    public record OfItem(Common common, ItemMatch item, int count, ComponentFilter filter) implements Task {
        public static final MapCodec<OfItem> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.CODEC.forGetter(OfItem::common),
                ItemMatch.CODEC.fieldOf("item").forGetter(OfItem::item),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(OfItem::count),
                ComponentFilter.MAP_CODEC.forGetter(OfItem::filter)
        ).apply(i, OfItem::new));

        @Override
        public TaskType<?> type() {
            return ITEM;
        }

        @Override
        public int goal() {
            return this.count;
        }

        @Override
        public int measure(ServerPlayer player) {
            return held(player, this.item, this.filter, this.count);
        }

        @Override
        public boolean kept() {
            return true;
        }

        @Override
        public Component line() {
            return Component.translatable("nookquests.task.item", this.item.name()); // the book shows the count beside it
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

    /** How many of the item (with those components) {@code player} carries, counted up to {@code enough}. */
    static int held(ServerPlayer player, ItemMatch item, ComponentFilter filter, int enough) {
        Inventory inventory = player.getInventory();
        int held = 0;
        for (int slot = 0; slot < inventory.getContainerSize() && held < enough; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (item.test(stack) && filter.test(stack, player.level().registryAccess())) {
                held += stack.getCount();
            }
        }
        return Math.min(held, enough);
    }

    /** One of the things an {@code items} task wants carried. */
    public record Wanted(ItemMatch item, int count, ComponentFilter filter) {
        public static final Codec<Wanted> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemMatch.CODEC.fieldOf("item").forGetter(Wanted::item),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Wanted::count),
                ComponentFilter.MAP_CODEC.forGetter(Wanted::filter)
        ).apply(i, Wanted::new));
    }

    /**
     * Several things carried at the same time: a kit for a journey. Counts how many of them are carried in full now;
     * done (and kept) only when all are at once.
     */
    public record OfItems(Common common, List<Wanted> items) implements Task {
        public static final MapCodec<OfItems> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.CODEC.forGetter(OfItems::common),
                ExtraCodecs.nonEmptyList(Wanted.CODEC.listOf()).fieldOf("items").forGetter(OfItems::items)
        ).apply(i, OfItems::new));

        @Override
        public TaskType<?> type() {
            return ITEMS;
        }

        @Override
        public int goal() {
            return this.items.size();
        }

        @Override
        public int measure(ServerPlayer player) {
            int carried = 0;
            for (Wanted wanted : this.items) {
                if (held(player, wanted.item(), wanted.filter(), wanted.count()) >= wanted.count()) {
                    carried++;
                }
            }
            return carried;
        }

        @Override
        public boolean kept() {
            return true; // (only the goal is ever kept: a part carried today and another tomorrow are not "at once")
        }

        @Override
        public Component line() {
            Component list = null;
            for (Wanted wanted : this.items) {
                Component one = wanted.count() > 1 ? Component.translatable("nookquests.task.items.one", wanted.item().name(), wanted.count())
                        : wanted.item().name();
                list = list == null ? one : Component.translatable("nookquests.list.join", list, one);
            }
            return Component.translatable("nookquests.task.items", list);
        }

        @Override
        public ItemStack icon() {
            List<ItemStack> stacks = this.items.get(0).item().stacks();
            return stacks.isEmpty() ? ItemStack.EMPTY : stacks.get(0);
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            for (Wanted wanted : this.items) {
                ItemMatch item = wanted.item();
                if (!item.known()) {
                    return item.tag() ? "no item has the tag " + item : "item " + item + " is not registered";
                }
                String why = wanted.filter().missing(server.registryAccess());
                if (why != null) {
                    return why;
                }
            }
            return null;
        }
    }

    /**
     * One of the game's statistics at a figure: mobs killed, things crafted, mined, used... ({@code stat} a statistic
     * type as {@code minecraft:killed}, {@code of} what it counts - one id or several, their figures added). Counted
     * from the world's start, as the Statistics screen does.
     */
    public record OfStat(Common common, Identifier stat, List<Identifier> of, int count) implements Task {
        public static final MapCodec<OfStat> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.CODEC.forGetter(OfStat::common),
                Identifier.CODEC.fieldOf("stat").forGetter(OfStat::stat),
                ExtraCodecs.compactListCodec(Identifier.CODEC).fieldOf("of").forGetter(OfStat::of),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(OfStat::count)
        ).apply(i, OfStat::new));

        /** The statistic types the book has a sentence for; any other is shown as its things and the figure. */
        private static final List<String> WORDED = List.of("killed", "killed_by", "crafted", "mined", "used", "broken", "picked_up",
                "dropped", "custom");

        @Override
        public TaskType<?> type() {
            return STAT;
        }

        @Override
        public int goal() {
            return this.count;
        }

        @Override
        public int measure(ServerPlayer player) {
            return (int) Math.min(this.count, this.total(player));
        }

        @Override
        public boolean fromBase() {
            return true;
        }

        @Override
        public long total(ServerPlayer player) {
            StatType<?> type = BuiltInRegistries.STAT_TYPE.containsKey(this.stat) ? BuiltInRegistries.STAT_TYPE.getValue(this.stat) : null;
            return type == null ? 0 : this.sum(type, player);
        }

        private <T> int sum(StatType<T> type, ServerPlayer player) {
            Registry<T> registry = type.getRegistry();
            long total = 0;
            for (Identifier id : this.of) {
                if (registry.containsKey(id)) { // a defaulted registry answers an unknown id with its default
                    total += player.getStats().getValue(type.get(registry.getValue(id)));
                }
            }
            return (int) Math.min(total, Integer.MAX_VALUE);
        }

        @Override
        public boolean kept() {
            return true;
        }

        @Override
        public Component line() {
            boolean worded = this.stat.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && WORDED.contains(this.stat.getPath());
            Component things = null;
            for (Identifier id : this.of) {
                Component name = this.name(id);
                things = things == null ? name : Component.translatable("nookquests.list.join", things, name);
            }
            // the book shows the count beside the line, so no language has to fit a number into its sentence
            return Component.translatable("nookquests.task.stat." + (worded ? this.stat.getPath() : "other"),
                    things == null ? Component.empty() : things);
        }

        private Component name(Identifier id) {
            StatType<?> type = BuiltInRegistries.STAT_TYPE.containsKey(this.stat) ? BuiltInRegistries.STAT_TYPE.getValue(this.stat) : null;
            if (type == null || !type.getRegistry().containsKey(id)) {
                return Component.literal(id.toString());
            }
            Object thing = type.getRegistry().getValue(id);
            if (thing instanceof EntityType<?> entity) {
                return entity.getDescription();
            }
            if (thing instanceof Item item) {
                return new ItemStack(item).getItemName();
            }
            if (thing instanceof Block block) {
                return block.getName();
            }
            // a custom statistic's name, as the Statistics screen has it: stat.<namespace>.<path>
            return Component.translatableWithFallback("stat." + id.getNamespace() + "." + id.getPath(), id.toString());
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            if (!BuiltInRegistries.STAT_TYPE.containsKey(this.stat)) {
                return "statistic type " + this.stat + " is not registered";
            }
            Registry<?> registry = BuiltInRegistries.STAT_TYPE.getValue(this.stat).getRegistry();
            for (Identifier id : this.of) {
                if (!registry.containsKey(id)) {
                    return id + " is not registered (statistic " + this.stat + ")";
                }
            }
            return this.of.isEmpty() ? "statistic " + this.stat + " names nothing to count" : null;
        }
    }

    /** A box the player ticks in the book: for a quest that is something to read, or to do where no game event tells. */
    public record Check(Common common) implements Task {
        public static final MapCodec<Check> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.CODEC.forGetter(Check::common)
        ).apply(i, Check::new));

        @Override
        public TaskType<?> type() {
            return CHECK;
        }

        @Override
        public int goal() {
            return 1;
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

        @Override
        public int pressed(ServerPlayer player, int kept) {
            return 1;
        }

        @Override
        public Component line() {
            return Component.translatable("nookquests.task.check");
        }
    }
}
