package dev.nookquests.client;

import java.util.List;

import dev.nookquests.NookQuests;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import org.jspecify.annotations.Nullable;

/**
 * Whether a line is worded in the player's own language, not only in English beneath it: the game falls back to
 * English for a line a language lacks, and the names of the common {@code c:} tags are English alone ("Chests" on a
 * Japanese page). The player's language is read alone, again after each change of language or resource packs.
 * {@link dev.nookquests.quest.Things#worded}.
 */
final class OwnLanguage {
    private OwnLanguage() {}

    /** The game's language this was read for: a new one is made at each reload. */
    private static @Nullable Language readFor;
    /** The player's language without English beneath it; null if it has no lines of its own. */
    private static @Nullable Language own;

    static synchronized boolean has(String key) {
        Language language = Language.getInstance();
        if (!language.has(key)) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        String code = minecraft.getLanguageManager().getSelected();
        if (code.startsWith("en_")) {
            return true; // (English beneath English is English)
        }
        if (language != readFor) {
            readFor = language;
            try {
                own = ClientLanguage.loadFrom(minecraft.getResourceManager(), List.of(code), false);
            } catch (RuntimeException e) {
                NookQuests.LOGGER.debug("The language {} has no lines of its own", code, e);
                own = null;
            }
        }
        return own != null && own.has(key);
    }
}
