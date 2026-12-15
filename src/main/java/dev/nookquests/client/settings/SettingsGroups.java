package dev.nookquests.client.settings;

import java.util.List;

import dev.nookquests.ServerConfig;
import dev.nookquests.client.ClientConfig;
import dev.nookquests.client.settings.SettingsModel.Group;
import dev.nookquests.client.settings.SettingsModel.Opt;
import dev.nookquests.client.settings.SettingsModel.Scope;
import dev.nookquests.client.settings.SettingsModel.Unit;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * What the mod's settings screen shows: every setting of its two configs, by who wants it - a player while playing, a
 * player in the book, whoever sets the rules of the book, whoever makes one. No client class here: a GameTest reads it.
 */
public final class SettingsGroups {
    private SettingsGroups() {}

    private static Opt mine(ModConfigSpec.ConfigValue<?> value) {
        return new Opt(value, ClientConfig.SPEC, Scope.CLIENT, null, Unit.PLAIN);
    }

    private static Opt rule(ModConfigSpec.ConfigValue<?> value) {
        return new Opt(value, ServerConfig.SPEC, Scope.WORLD, null, Unit.PLAIN);
    }

    public static List<Group> groups() {
        return List.of(
                new Group("playing", "minecraft:bell", List.of(mine(ClientConfig.TOASTS), mine(ClientConfig.INVENTORY_BUTTON), mine(ClientConfig.TRACKER),
                        mine(ClientConfig.ITEM_TOOLTIPS))),
                new Group("book", "minecraft:writable_book", List.of(mine(ClientConfig.SEARCH), mine(ClientConfig.NEARLY_DONE),
                        mine(ClientConfig.PHOTOS), mine(ClientConfig.TEAMMATES))),
                new Group("rules", "minecraft:compass", List.of(rule(ServerConfig.TIME_LIMITS), rule(ServerConfig.BRANCHES), rule(ServerConfig.APPEARS_AT),
                        rule(ServerConfig.NEARBY), rule(ServerConfig.SPYGLASS))),
                new Group("making", "minecraft:anvil", List.of(rule(ServerConfig.EDITOR), mine(ClientConfig.UNUSED_ADVANCEMENTS),
                        mine(ClientConfig.REWARD_TOTALS), rule(ServerConfig.NOTES))));
    }

    /** Whether {@code all} holds each word of {@code wanted}, parted by spaces of either width (a Japanese keyboard types the wide one). */
    public static boolean finds(String all, String wanted) {
        for (String word : wanted.split("[\\s\\u3000]+")) {
            if (!all.contains(word)) {
                return false;
            }
        }
        return true;
    }
}
