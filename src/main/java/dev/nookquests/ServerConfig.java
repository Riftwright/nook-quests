package dev.nookquests;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jspecify.annotations.Nullable;

/**
 * The book's rules that a pack turns on (config/nookquests-local.toml, shipped with the pack; the server's own on a
 * server): each off until the pack says otherwise. A quest file may use a field of one that is off: the field is let
 * go as the book is worked out (a line in the log says so), and the quest is kept as if it had none - but for a nearby
 * task, which nothing else stands in for: its quest is left out.
 */
public final class ServerConfig {
    private ServerConfig() {}

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue TIME_LIMITS = BUILDER
            .comment("Quests with a time_limit: started from the book, failed when the time runs out.")
            .translation("nookquests.configuration.timeLimits").define("timeLimits", false);
    public static final ModConfigSpec.BooleanValue BRANCHES = BUILDER
            .comment("Quests of one branch: the player picks one, and the others close for good.")
            .translation("nookquests.configuration.branches").define("branches", false);
    public static final ModConfigSpec.BooleanValue APPEARS_AT = BUILDER
            .comment("Quests with appears_at: shown only once the player has been to that place.")
            .translation("nookquests.configuration.appearsAt").define("appearsAt", false);
    public static final ModConfigSpec.BooleanValue NEARBY = BUILDER
            .comment("Nearby tasks: blocks counted around the player at a press in the book (a base's beds, furnaces...).")
            .translation("nookquests.configuration.nearbyTasks").define("nearbyTasks", false);
    public static final ModConfigSpec.BooleanValue SPYGLASS = BUILDER
            .comment("Look tasks with spyglass: true count only through a spyglass, and may reach further.")
            .translation("nookquests.configuration.spyglass").define("spyglass", false);
    public static final ModConfigSpec.BooleanValue EDITOR = BUILDER
            .comment("The editor in the book, for those who may use commands (an operator; alone, a world with cheats on).",
                    "Edits are kept in nookquests/edits in the game's folder. Off in a pack as players have it.")
            .translation("nookquests.configuration.editor").define("editor", false);
    public static final ModConfigSpec.BooleanValue NOTES = BUILDER
            .comment("Notes: those who may edit the book stick notes on quests as they play (nookquests/notes in the game's folder).")
            .translation("nookquests.configuration.notes").define("notes", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** Which of the rules are on, as the book is worked out. */
    public record Features(boolean timeLimits, boolean branches, boolean appearsAt, boolean nearby, boolean spyglass, boolean notes,
            boolean editor) {
        public static final Features ALL = new Features(true, true, true, true, true, true, true);
        public static final Features NONE = new Features(false, false, false, false, false, false, false);
    }

    /** Set by the GameTests (every rule on), so a test does not hang on a file; null in play. */
    private static volatile @Nullable Features override;

    public static void override(@Nullable Features features) {
        override = features;
    }

    /** The rules as they are now: the config's, once it is loaded (none before). */
    public static Features features() {
        Features forced = override;
        if (forced != null) {
            return forced;
        }
        if (!SPEC.isLoaded()) {
            return Features.NONE;
        }
        return new Features(TIME_LIMITS.get(), BRANCHES.get(), APPEARS_AT.get(), NEARBY.get(), SPYGLASS.get(), NOTES.get(), EDITOR.get());
    }
}
