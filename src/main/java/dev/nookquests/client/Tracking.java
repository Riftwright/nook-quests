package dev.nookquests.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import dev.nookquests.NookQuests;
import dev.nookquests.progress.QuestState;
import dev.nookquests.progress.QuestState.Status;
import dev.nookquests.quest.BookData;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * The quests followed while playing: a few lines at the screen's top left, each quest's name and what is left of it.
 * Followed from a quest's page, kept on this computer for each world ({@code nookquests/tracked/<world>.json} in the
 * game's folder). The player's setting {@link ClientConfig#TRACKER}.
 */
public final class Tracking {
    private Tracking() {}

    public static final Identifier LAYER = NookQuests.id("tracker");
    /** The most quests followed at once: the oldest is let go for a new one. */
    public static final int MOST = 3;
    private static final int WIDE = 150;
    /** A boss bar's width: the lines keep clear of it, at the top middle. */
    private static final int BOSS_BAR = 182;
    /** The most task lines a quest followed shows; more are counted on a line after them. */
    private static final int MOST_LINES = 4;
    /** Whether a boss bar was drawn this frame (the boss bars come before these lines: NookQuestsClient). */
    static boolean bossShown;

    private static final List<Identifier> FOLLOWED = new ArrayList<>();
    private static @Nullable String loadedFor;

    private static Path file(String world) {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("nookquests").resolve("tracked").resolve(world + ".json");
    }

    /** The quests followed in this world, read the first time. */
    private static List<Identifier> followed() {
        String world = ClientQuests.worldKey();
        if (!world.equals(loadedFor)) {
            loadedFor = world;
            FOLLOWED.clear();
            Path file = file(world);
            if (Files.exists(file)) {
                try {
                    JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonArray().forEach(element -> {
                        Identifier id = Identifier.tryParse(element.getAsString());
                        if (id != null && FOLLOWED.size() < MOST) {
                            FOLLOWED.add(id);
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    NookQuests.LOGGER.warn("The quests followed could not be read", e);
                }
            }
        }
        return FOLLOWED;
    }

    public static boolean follows(Identifier quest) {
        return followed().contains(quest);
    }

    /** Follows {@code quest}, or stops following it. */
    public static void toggle(Identifier quest) {
        List<Identifier> followed = followed();
        if (!ClientQuests.book().isEmpty()) {
            followed.removeIf(id -> ClientQuests.quest(id) == null); // (a quest gone from the book holds no place)
        }
        if (!followed.remove(quest)) {
            if (followed.size() >= MOST) {
                followed.removeFirst();
            }
            followed.add(quest);
        }
        JsonArray json = new JsonArray();
        followed.forEach(id -> json.add(id.toString()));
        try {
            Path file = file(loadedFor);
            Files.createDirectories(file.getParent());
            Files.writeString(file, json.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            NookQuests.LOGGER.warn("The quests followed could not be kept", e);
        }
    }

    /** The lines at the top left: drawn under any screen, not with the game's interface hidden (F1). */
    static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean boss = bossShown;
        bossShown = false;
        if (!ClientConfig.on(ClientConfig.TRACKER) || minecraft.gui.hud.isHidden() || minecraft.player == null || ClientQuests.book().isEmpty()
                || minecraft.getDebugOverlay().showDebugScreen() // (F3's lines are at the top left)
                || minecraft.gui.screen() instanceof QuestScreen || minecraft.gui.screen() instanceof NoteScreen
                || minecraft.gui.screen() instanceof QuestEditScreen) {
            return; // (the book says it all, and the lines would peek past its edge)
        }
        Font font = minecraft.font;
        int screen = minecraft.getWindow().getGuiScaledWidth();
        int wide = boss ? Math.clamp((screen - BOSS_BAR) / 2 - 14, 60, WIDE) : Math.min(WIDE, screen / 3);
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (Identifier id : followed()) {
            BookData.QuestEntry quest = ClientQuests.quest(id);
            if (quest == null || !ClientQuests.shown(quest)) {
                continue;
            }
            if (!lines.isEmpty()) {
                lines.add(FormattedCharSequence.EMPTY);
                colors.add(0);
            }
            add(lines, colors, font, quest.title(), Look.TITLE, wide);
            QuestState state = ClientQuests.state(quest);
            if (state.status() == Status.OPEN) {
                int limit = ClientQuests.limitIn(id);
                if (limit >= 0) {
                    add(lines, colors, font, Component.translatable("gui.nookquests.time_left", QuestScreen.time(limit)), Look.NEAR, wide);
                }
                int shown = 0;
                int more = 0;
                for (int i = 0; i < quest.tasks().size(); i++) {
                    int goal = quest.tasks().get(i).goal();
                    int value = state.values().get(i);
                    if (value >= goal) {
                        continue;
                    }
                    if (shown == MOST_LINES) {
                        more++;
                        continue;
                    }
                    shown++;
                    Component line = quest.tasks().get(i).shownLine();
                    if (goal > 1) {
                        line = Component.translatable("gui.nookquests.tracker.count", line, value, goal);
                    }
                    add(lines, colors, font, Component.translatable("gui.nookquests.tracker.task", line), Look.TEXT, wide);
                }
                if (more > 0) {
                    add(lines, colors, font, Component.translatable("gui.nookquests.tracker.more", more), Look.DIM, wide);
                }
            } else {
                add(lines, colors, font, Component.translatable("gui.nookquests.status." + state.status().name().toLowerCase(java.util.Locale.ROOT)),
                        state.status() == Status.COMPLETE ? Look.NEAR : Look.DIM, wide);
            }
        }
        if (lines.isEmpty()) {
            return;
        }
        int width = 0;
        for (FormattedCharSequence line : lines) {
            width = Math.max(width, font.width(line));
        }
        int x = 7;
        int y = 6;
        int bottom = y + lines.size() * 9 + 2;
        g.fill(x - 5, y - 4, x + width + 5, bottom, Look.HUD_BACK);
        g.fill(x - 5, y - 4, x - 3, bottom, Look.BRASS); // (a brass edge, as the book's)
        for (int i = 0; i < lines.size(); i++) {
            g.text(font, lines.get(i), x, y + i * 9, colors.get(i), false);
        }
    }

    private static void add(List<FormattedCharSequence> lines, List<Integer> colors, Font font, Component text, int color, int wide) {
        for (FormattedCharSequence line : Look.lines(font, text, wide)) {
            lines.add(line);
            colors.add(color);
        }
    }
}
