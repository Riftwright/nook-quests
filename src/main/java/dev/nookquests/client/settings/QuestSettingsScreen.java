package dev.nookquests.client.settings;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModContainer;
import org.jspecify.annotations.Nullable;

/** Mods > Nook Quests > Config, and the gear in the book: the series' settings screen with this mod's settings. */
public final class QuestSettingsScreen extends SettingsScreen {
    public QuestSettingsScreen(ModContainer mod, @Nullable Screen parent) {
        super(mod, parent, Component.translatable("nookquests.settings.title"), "nookquests.settings.", SettingsGroups.groups());
    }
}
