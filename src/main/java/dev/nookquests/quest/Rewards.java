package dev.nookquests.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookquests.NookQuests;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/**
 * The kinds of reward, by name. The mod's own three are here; another mod adds its kind with {@link #register} while
 * it is being constructed, and quests name it {@code "type": "<its namespace>:<its name>"}.
 */
public final class Rewards {
    private Rewards() {}

    private static final Map<Identifier, RewardType<?>> TYPES = new ConcurrentHashMap<>();

    public static final Codec<RewardType<?>> TYPE_CODEC = Codec.STRING.comapFlatMap(Rewards::typeNamed, Rewards::nameOf);
    public static final Codec<Reward> CODEC = TYPE_CODEC.dispatch("type", Reward::type, RewardType::codec);
    /**
     * A quest's rewards, as its file lists them: one that cannot be read (its item is of a mod not installed, its kind
     * of a newer version) is left out with a line in the log, and the quest keeps the rest.
     */
    public static final Codec<List<Reward>> LIST_CODEC = new Codec<>() {
        @Override
        public <D> DataResult<Pair<List<Reward>, D>> decode(DynamicOps<D> ops, D input) {
            return ops.getList(input).map(each -> {
                List<Reward> rewards = new ArrayList<>();
                Consumer<D> one = element -> CODEC.parse(ops, element)
                        .ifError(error -> NookQuests.LOGGER.warn("A quest reward is left out: {}", error.message()))
                        .result().ifPresent(rewards::add);
                each.accept(one);
                return Pair.of(List.copyOf(rewards), ops.empty());
            });
        }

        @Override
        public <D> DataResult<D> encode(List<Reward> input, DynamicOps<D> ops, D prefix) {
            return CODEC.listOf().encode(input, ops, prefix);
        }
    };

    public static final RewardType<OfItem> ITEM = register(NookQuests.id("item"), OfItem.CODEC);
    public static final RewardType<Experience> XP = register(NookQuests.id("xp"), Experience.CODEC);
    public static final RewardType<Loot> LOOT = register(NookQuests.id("loot"), Loot.CODEC);
    public static final RewardType<Command> COMMAND = register(NookQuests.id("command"), Command.CODEC);

    public static <T extends Reward> RewardType<T> register(Identifier id, MapCodec<T> codec) {
        RewardType<T> type = new RewardType<>(id, codec);
        if (TYPES.putIfAbsent(id, type) != null) {
            throw new IllegalStateException("Reward type registered twice: " + id);
        }
        return type;
    }

    /** The kind of that name, or null: a bare name is one of the mod's own. */
    public static @Nullable RewardType<?> named(String name) {
        return typeNamed(name).result().orElse(null);
    }

    private static DataResult<RewardType<?>> typeNamed(String name) {
        Identifier id = name.indexOf(':') < 0 ? Identifier.tryBuild(NookQuests.MODID, name) : Identifier.tryParse(name);
        RewardType<?> type = id == null ? null : TYPES.get(id);
        return type == null ? DataResult.error(() -> "Unknown reward type: " + name) : DataResult.success(type);
    }

    private static String nameOf(RewardType<?> type) {
        return type.id().getNamespace().equals(NookQuests.MODID) ? type.id().getPath() : type.id().toString();
    }

    /**
     * Into the inventory, as an advancement's reward goes, a full stack at a time: what finds no room lies at the
     * player's feet, theirs alone.
     */
    public static void give(ServerPlayer player, ItemStack all) {
        ServerLevel level = player.level();
        boolean taken = false;
        while (!all.isEmpty()) {
            ItemStack stack = all.split(Math.min(all.getCount(), all.getMaxStackSize()));
            if (player.addItem(stack)) {
                taken = true;
            }
            if (!stack.isEmpty()) { // none of it fitted, or only some
                ItemEntity drop = player.drop(stack, false, Prediction.SERVER_ONLY);
                if (drop != null) {
                    drop.setNoPickUpDelay();
                    drop.setTarget(player.getUUID());
                }
            }
        }
        if (taken) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F,
                    ((player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.7F + 1.0F) * 2.0F);
            player.containerMenu.broadcastChanges();
        }
    }

    /**
     * An item, written as a stack is anywhere: {@code "id"}, {@code "count"} and, when wanted, {@code "components"}.
     * Kept as a template (see {@link Quest#ICON_CODEC}); the stack is made when it is given or shown.
     *
     * <p>The count may be more than the item stacks to (forty ender pearls, two swords): {@link #give} hands it over a
     * full stack at a time. So the stack is made here and not by {@link ItemStackTemplate#create}, which makes nothing
     * at all of such a count.
     */
    public record OfItem(ItemStackTemplate item) implements Reward {
        public static final MapCodec<OfItem> CODEC = ItemStackTemplate.MAP_CODEC.xmap(OfItem::new, OfItem::item);

        @Override
        public RewardType<?> type() {
            return ITEM;
        }

        private ItemStack stack(int count) {
            return new ItemStack(this.item.item(), count, this.item.components());
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            return ItemStack.validateStrict(stack(1)).error().map(error -> "its item cannot be made (" + error.message() + ")").orElse(null);
        }

        @Override
        public void grant(ServerPlayer player) {
            give(player, stack(this.item.count()));
        }

        @Override
        public ItemStack icon() {
            return stack(this.item.count());
        }

        @Override
        public Component label() {
            return stack(1).getHoverName();
        }

        @Override
        public String countText() {
            return this.item.count() > 1 ? Integer.toString(this.item.count()) : "";
        }
    }

    /** Experience: {@code "points"}, {@code "levels"} or both. */
    public record Experience(int points, int levels) implements Reward {
        public static final MapCodec<Experience> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("points", 0).forGetter(Experience::points),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("levels", 0).forGetter(Experience::levels)
        ).apply(i, Experience::new));

        @Override
        public RewardType<?> type() {
            return XP;
        }

        @Override
        public void grant(ServerPlayer player) {
            if (this.points > 0) {
                player.giveExperiencePoints(this.points);
            }
            if (this.levels > 0) {
                player.giveExperienceLevels(this.levels);
            }
        }

        @Override
        public ItemStack icon() {
            return new ItemStack(Items.EXPERIENCE_BOTTLE);
        }

        @Override
        public Component label() {
            if (this.levels > 0 && this.points > 0) {
                return Component.translatable("nookquests.reward.xp.both", this.levels, this.points);
            }
            return this.levels > 0 ? Component.translatable("nookquests.reward.xp.levels", this.levels)
                    : Component.translatable("nookquests.reward.xp.points", this.points);
        }

        @Override
        public String countText() {
            return this.levels > 0 ? this.levels + "L" : Integer.toString(this.points);
        }
    }

    /**
     * A command, run as the player claims it: as the player ({@code @s}), where they stand, at the level of an
     * advancement's reward function (a game master's), its output kept out of the chat. Only a data pack writes one.
     * {@code icon} and {@code text} are what the book shows for it (without them, a command block and "A surprise"; with an icon alone, its name).
     */
    public record Command(String command, Optional<ItemStackTemplate> shown, Optional<Component> text) implements Reward {
        public static final MapCodec<Command> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("command").forGetter(Command::command),
                Quest.ICON_CODEC.optionalFieldOf("icon", Optional.empty()).forGetter(Command::shown),
                ComponentSerialization.CODEC.optionalFieldOf("text").forGetter(Command::text)
        ).apply(i, Command::new));

        @Override
        public RewardType<?> type() {
            return COMMAND;
        }

        private String line() {
            return this.command.startsWith("/") ? this.command.substring(1) : this.command;
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            ParseResults<CommandSourceStack> parse = server.getCommands().getDispatcher().parse(line(), source(server.createCommandSourceStack()));
            CommandSyntaxException error = Commands.getParseException(parse);
            return error != null ? "its command cannot be read (" + error.getMessage() + ")" : null;
        }

        private static CommandSourceStack source(CommandSourceStack from) {
            return from.withSuppressedOutput().withPermission(LevelBasedPermissionSet.GAMEMASTER);
        }

        @Override
        public void grant(ServerPlayer player) {
            player.level().getServer().getCommands().performPrefixedCommand(source(player.createCommandSourceStack()), line());
        }

        @Override
        public ItemStack icon() {
            return this.shown.map(icon -> new ItemStack(icon.item(), icon.count(), icon.components())).orElseGet(() -> new ItemStack(Items.COMMAND_BLOCK));
        }

        @Override
        public Component label() {
            return this.text.orElseGet(() -> this.shown.isPresent() ? icon().getHoverName() : Component.translatable("nookquests.reward.loot"));
        }
    }

    /** What a loot table gives, rolled as the player claims it. */
    public record Loot(ResourceKey<LootTable> table) implements Reward {
        public static final MapCodec<Loot> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceKey.codec(Registries.LOOT_TABLE).fieldOf("table").forGetter(Loot::table)
        ).apply(i, Loot::new));

        @Override
        public RewardType<?> type() {
            return LOOT;
        }

        @Override
        public @Nullable String missing(MinecraftServer server) {
            // (what the game hands out for a table it has not got is this very object)
            return server.reloadableRegistries().getLootTable(this.table) == LootTable.EMPTY
                    ? "no data pack has its loot table " + this.table.identifier() : null;
        }

        @Override
        public void grant(ServerPlayer player) {
            ServerLevel level = player.level();
            LootTable loot = level.getServer().reloadableRegistries().getLootTable(this.table);
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, player)
                    .withParameter(LootContextParams.ORIGIN, player.position())
                    .withLuck(player.getLuck())
                    .create(LootContextParamSets.ADVANCEMENT_REWARD);
            for (ItemStack stack : loot.getRandomItems(params)) {
                give(player, stack);
            }
        }

        @Override
        public ItemStack icon() {
            return new ItemStack(Items.CHEST);
        }

        @Override
        public Component label() {
            return Component.translatable("nookquests.reward.loot");
        }

        @Override
        public String countText() {
            return "?";
        }
    }
}
