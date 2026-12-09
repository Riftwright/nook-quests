package dev.nookquests;

import java.util.Collection;
import java.util.Optional;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import dev.nookquests.progress.Tracker;
import dev.nookquests.quest.QuestData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * For operators: {@code /nookquests reset <players> [quest]} forgets what the mod kept (a quest's ticked boxes, items
 * once held, its claimed reward - so it can be claimed again) and takes back the advancements made for quests;
 * {@code /nookquests complete <players> <quest>} sets a quest done whatever its tasks say.
 */
public final class QuestCommands {
    private QuestCommands() {}

    private static final DynamicCommandExceptionType NO_SUCH_QUEST =
            new DynamicCommandExceptionType(quest -> Component.translatable("commands.nookquests.no_such_quest", String.valueOf(quest)));
    // 26.4: a suggestion the command tree takes must be one of its own kinds (a raw lambda is refused, and the server
    // stops as it starts): asked of the server, as vanilla's own lists of ids are
    private static final SuggestionProvider<CommandSourceStack> QUESTS = net.minecraft.commands.suggestions.SuggestionProviders.serverOnly(
            (server, context, builder) -> SuggestionContext.suggestResource(QuestData.book(server).questIds(), builder));

    public static void register(RegisterCommandsEvent event) {
        tree(event.getDispatcher());
    }

    /** The command's tree, on any dispatcher (a GameTest builds a {@code Commands} of its own from it). */
    public static void tree(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(NookQuests.MODID).requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("reset").then(Commands.argument("players", EntityArgument.players())
                        .executes(c -> reset(c.getSource(), EntityArgument.getPlayers(c, "players"), Optional.empty()))
                        .then(Commands.argument("quest", IdentifierArgument.id()).suggests(QUESTS)
                                .executes(c -> reset(c.getSource(), EntityArgument.getPlayers(c, "players"),
                                        Optional.of(IdentifierArgument.getId(c, "quest")))))))
                .then(Commands.literal("complete").then(Commands.argument("players", EntityArgument.players())
                        .then(Commands.argument("quest", IdentifierArgument.id()).suggests(QUESTS)
                                .executes(c -> complete(c.getSource(), EntityArgument.getPlayers(c, "players"),
                                        IdentifierArgument.getId(c, "quest")))))));
    }

    private static int reset(CommandSourceStack source, Collection<ServerPlayer> players, Optional<Identifier> quest) throws CommandSyntaxException {
        if (quest.isPresent() && QuestData.book(source.getServer()).quest(quest.get()) == null) {
            throw NO_SUCH_QUEST.create(quest.get());
        }
        players.forEach(player -> Tracker.reset(player, quest));
        source.sendSuccess(() -> quest.isPresent()
                ? Component.translatable("commands.nookquests.reset.one", quest.get().toString(), players.size())
                : Component.translatable("commands.nookquests.reset.all", players.size()), true);
        return players.size();
    }

    private static int complete(CommandSourceStack source, Collection<ServerPlayer> players, Identifier quest) throws CommandSyntaxException {
        if (QuestData.book(source.getServer()).quest(quest) == null) {
            throw NO_SUCH_QUEST.create(quest);
        }
        players.forEach(player -> Tracker.complete(player, quest));
        source.sendSuccess(() -> Component.translatable("commands.nookquests.complete", quest.toString(), players.size()), true);
        return players.size();
    }
}
