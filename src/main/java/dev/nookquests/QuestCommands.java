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
import net.minecraft.commands.SharedSuggestionProvider;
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
    private static final SuggestionProvider<CommandSourceStack> QUESTS = (context, builder) ->
            SharedSuggestionProvider.suggestResource(QuestData.book(context.getSource().getServer()).questIds(), builder);

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(NookQuests.MODID).requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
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
