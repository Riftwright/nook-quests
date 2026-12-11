package dev.nookquests.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;

import dev.nookquests.NookQuests;
import dev.nookquests.quest.BookData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * A picture of the moment each quest is done, taken by the player's own game and kept on this computer only
 * ({@code nookquests/photos/<world>/<namespace>/<path>.png} in the game's folder, a {@code .json} beside it saying the
 * day, the place and who was near): shown on the quest's page. The player's setting {@link ClientConfig#PHOTOS}.
 *
 * <p>Taken from the last frame drawn, before the book's toast comes over it. With a screen open (the book, as a box is
 * ticked in it) it waits until the screen is closed and a frame of the world has been drawn; the first picture of a
 * quest is kept (a quest done again is not taken again).
 */
public final class Photos {
    private Photos() {}

    /** About this wide, in pixels: a page shows it smaller still. */
    private static final int WIDE = 320;
    /** How long a picture waits for a screen to close before it is given up, in ticks. */
    private static final int PATIENCE = 20 * 60;

    /** The quests whose picture waits for the screen to close, and for how many more ticks. */
    private static final Set<Identifier> PENDING = new LinkedHashSet<>();
    private static int patience;
    /** Ticks in a row with no screen open: a picture is taken at the second (a frame of the world drawn by then). */
    private static int clear;

    /** What a page shows: the picture's texture, its size, and its caption. */
    public record Shown(Identifier texture, int width, int height, Component caption) {}

    private static final Map<Identifier, Shown> LOADED = new HashMap<>();
    /** The textures on the card, closed as they are let go (26.4: the texture manager only lends them out). */
    private static final Map<Identifier, TextureResources> TEXTURES = new HashMap<>();
    private static final Set<Identifier> MISSING = new java.util.HashSet<>();

    static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("nookquests").resolve("photos").resolve(ClientQuests.worldKey());
    }

    /**
     * Where {@code quest}'s picture is kept, or null: a quest's name comes from the server, and one that would lead out
     * of the pictures' folder ({@code ..}) gets none.
     */
    private static @Nullable Path file(Identifier quest, String extension) {
        Path folder = folder().normalize();
        Path file = folder.resolve(quest.getNamespace()).resolve(quest.getPath() + extension).normalize();
        return file.startsWith(folder) && !quest.getPath().contains("..") ? file : null;
    }

    /** Quests just done: their pictures, now or once the screen is closed. */
    static void done(List<BookData.QuestEntry> quests) {
        if (!ClientConfig.on(ClientConfig.PHOTOS)) {
            return;
        }
        List<Identifier> wanted = new ArrayList<>();
        for (BookData.QuestEntry quest : quests) {
            Path png = file(quest.id(), ".png");
            if (png != null && !Files.exists(png)) {
                wanted.add(quest.id());
            }
        }
        if (wanted.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui.screen() == null && clear >= 2) {
            take(wanted);
        } else {
            PENDING.addAll(wanted);
            patience = PATIENCE;
        }
    }

    /** Whether a picture waits to be taken: a toast let in now would come over it. */
    static boolean waiting() {
        return !PENDING.isEmpty();
    }

    /** Each tick: a picture waiting is taken once the screen has been closed a moment. */
    static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        clear = minecraft.gui.screen() == null && minecraft.player != null ? clear + 1 : 0;
        if (PENDING.isEmpty()) {
            return;
        }
        if (--patience <= 0) {
            PENDING.clear();
            return;
        }
        if (clear >= 2) {
            List<Identifier> quests = List.copyOf(PENDING);
            PENDING.clear();
            take(quests);
        }
    }

    private static void take(List<Identifier> quests) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        JsonObject about = about(minecraft);
        // where each goes, worked out now (the world may be left before the picture is ready)
        Map<Path, Path> files = new java.util.LinkedHashMap<>();
        for (Identifier quest : quests) {
            Path png = file(quest, ".png");
            Path json = file(quest, ".json");
            if (png != null && json != null) {
                files.put(png, json);
            }
        }
        var target = minecraft.gameRenderer.mainRenderTarget();
        int scale = 1;
        for (int candidate = Math.max(1, target.width / WIDE); candidate > 1; candidate--) {
            if (target.width % candidate == 0 && target.height % candidate == 0) {
                scale = candidate;
                break;
            }
        }
        try {
            Screenshot.takeScreenshot(target, scale, image -> Util.ioPool().execute(() -> {
                try (image) {
                    for (Map.Entry<Path, Path> file : files.entrySet()) {
                        Files.createDirectories(file.getKey().getParent());
                        image.writeToFile(file.getKey());
                        Files.writeString(file.getValue(), about.toString(), StandardCharsets.UTF_8);
                    }
                } catch (IOException e) {
                    NookQuests.LOGGER.warn("A quest's picture could not be kept", e);
                }
                minecraft.execute(() -> quests.forEach(MISSING::remove));
            }));
        } catch (RuntimeException e) {
            NookQuests.LOGGER.warn("A quest's picture could not be taken", e);
        }
    }

    /** The day of the world, the biome the player stands in, the players near, and today's date. */
    private static JsonObject about(Minecraft minecraft) {
        JsonObject about = new JsonObject();
        about.addProperty("day", minecraft.level.getOverworldClockTime() / 24000L + 1);
        BlockPos at = minecraft.player.blockPosition();
        minecraft.level.getBiome(at).unwrapKey().ifPresent(key -> about.addProperty("biome", key.identifier().toString()));
        JsonArray with = new JsonArray();
        for (AbstractClientPlayer other : minecraft.level.players()) {
            if (other != minecraft.player && other.distanceTo(minecraft.player) <= 32) {
                with.add(other.getGameProfile().name());
            }
        }
        about.add("with", with);
        about.addProperty("date", LocalDate.now().toString());
        return about;
    }

    /** The picture of {@code quest}, loaded the first time it is asked for; null if there is none. */
    public static @Nullable Shown of(Identifier quest) {
        if (!ClientConfig.on(ClientConfig.PHOTOS)) {
            return null;
        }
        Shown shown = LOADED.get(quest);
        if (shown != null || MISSING.contains(quest)) {
            return shown;
        }
        Path png = file(quest, ".png");
        if (png == null || !Files.exists(png)) {
            MISSING.add(quest);
            return null;
        }
        try (var in = Files.newInputStream(png)) {
            NativeImage image = NativeImage.read(in);
            int width = image.getWidth();
            int height = image.getHeight();
            Identifier id = NookQuests.id("photo/" + Integer.toHexString(quest.hashCode()) + "_" + LOADED.size());
            TextureResources texture = TextureResources.from2dImage(() -> "Nook Quests picture of " + quest, image);
            image.close();
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
            TEXTURES.put(id, texture);
            shown = new Shown(id, width, height, caption(quest));
            LOADED.put(quest, shown);
            return shown;
        } catch (IOException | RuntimeException e) {
            NookQuests.LOGGER.warn("The picture of {} could not be read", quest, e);
            MISSING.add(quest);
            return null;
        }
    }

    /** "Day 12, Plains, with Alex", from what was kept beside the picture. */
    private static Component caption(Identifier quest) {
        try {
            Path json = file(quest, ".json");
            if (json == null) {
                return Component.empty();
            }
            JsonObject about = JsonParser.parseString(Files.readString(json, StandardCharsets.UTF_8)).getAsJsonObject();
            Component said = Component.translatable("gui.nookquests.photo.day", about.has("day") ? about.get("day").getAsLong() : 1);
            if (about.has("biome")) {
                Identifier biome = Identifier.tryParse(about.get("biome").getAsString());
                if (biome != null) {
                    said = Component.translatable("gui.nookquests.photo.join", said,
                            Component.translatableWithFallback("biome." + biome.getNamespace() + "." + biome.getPath(), biome.toString()));
                }
            }
            if (about.has("with") && !about.getAsJsonArray("with").isEmpty()) {
                List<String> names = new ArrayList<>();
                about.getAsJsonArray("with").forEach(name -> names.add(name.getAsString()));
                said = Component.translatable("gui.nookquests.photo.join", said, Component.translatable("gui.nookquests.photo.with", String.join(", ", names)));
            }
            return said;
        } catch (IOException | RuntimeException e) {
            return Component.empty();
        }
    }

    /** The pictures loaded are let go (another world, or the setting switched off). */
    static void clear() {
        Minecraft minecraft = Minecraft.getInstance();
        LOADED.values().forEach(shown -> minecraft.getTextureManager().release(shown.texture()));
        TEXTURES.values().forEach(TextureResources::close);
        TEXTURES.clear();
        LOADED.clear();
        MISSING.clear();
        PENDING.clear();
    }
}
