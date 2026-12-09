package dev.nookquests;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;

import dev.nookquests.net.Network;
import dev.nookquests.progress.Tracker;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.Chapter;
import dev.nookquests.quest.ServerBook;
import dev.nookquests.quest.EditLayer;
import dev.nookquests.quest.Group;
import dev.nookquests.quest.Link;
import dev.nookquests.quest.Quest;
import dev.nookquests.quest.QuestData;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * The in-game editor's server side: who may edit (an operator; in a world of one's own, its owner, cheats or not),
 * what is sent to edit ({@link Network.EditJson}: a thing as its file has it with its edit over it), and the changes
 * that come back, written to the {@link EditLayer} and the book worked out again for everyone at once.
 */
public final class Editing {
    private Editing() {}

    public static final int CHANGE = 0;
    public static final int REMOVE = 1;
    public static final int RESTORE = 2;
    public static final int UNDO = 3;
    /** Changes of several things at once ({@code {"quest": {"<id>": {changes}}}}), undone together. */
    public static final int MANY = 4;
    /** The quest {@code id} requires the quest named in {@code json}, or no longer does if it did. */
    public static final int TOGGLE_REQUIRE = 5;
    /**
     * A quest or a link ({@code kind}) moved on its map to {@code {"x": .., "y": ..}}. In a chapter laid out by the mod,
     * every quest and link of it is first set where it stands: one placed among laid-out ones would push them down.
     */
    public static final int MOVE = 6;

    /**
     * Sends {@code player} the advancements no quest of the book uses: those with a display (the game shows them), not
     * the recipes' or a quest's own, sorted by id - to make quests of in the editor.
     */
    public static void unused(ServerPlayer player) {
        if (!mayEdit(player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        ServerBook book = QuestData.book(server);
        List<Network.Unused> unused = new ArrayList<>();
        for (net.minecraft.advancements.AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
            if (holder.value().display().isEmpty() || book.watches(holder.id())) {
                continue;
            }
            net.minecraft.advancements.DisplayInfo display = holder.value().display().get();
            unused.add(new Network.Unused(holder.id(), display.title(), display.icon().create()));
        }
        unused.sort(java.util.Comparator.comparing(entry -> entry.id().toString()));
        Network.send(player, new Network.UnusedList(List.copyOf(unused)));
    }

    public static boolean mayEdit(ServerPlayer player) {
        // the editor switched on by the pack, and the player may use commands: an operator, or alone in a world with
        // cheats on (the game makes the owner of a world played alone an operator only then)
        return ServerConfig.features().editor() && Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    private static @Nullable Codec<?> codec(String kind) {
        return switch (kind) {
            case "quest" -> Quest.CODEC;
            case "chapter" -> Chapter.CODEC;
            case "link" -> Link.CODEC;
            case "group" -> Group.CODEC;
            default -> null;
        };
    }

    /** Sends {@code player} the thing to edit, as its file has it with its edit over it (an empty object for a new one). */
    public static void open(ServerPlayer player, String kind, Identifier id) {
        if (!mayEdit(player) || codec(kind) == null) {
            return;
        }
        JsonObject written = QuestData.written(player.level().getServer(), kind, id);
        Network.send(player, new Network.EditJson(kind, id, written == null ? "{}" : written.toString(), written != null));
    }

    /**
     * Does what {@code player} asked of the edit of a thing: {@link #CHANGE} its fields to those of {@code json}
     * ({@code null} for a field: the file's own again), {@link #REMOVE} it, {@link #RESTORE} it as its file has it, or
     * {@link #UNDO} the last change of anyone's. A change that leaves the thing unreadable is not written: the player is
     * told why. Returns whether the book changed.
     */
    public static boolean ask(ServerPlayer player, int action, String kind, Identifier id, String json) {
        if (!mayEdit(player)) {
            return false;
        }
        MinecraftServer server = player.level().getServer();
        EditLayer edits = EditLayer.of(server);
        edits.beginGroup();
        try {
            switch (action) {
                case CHANGE -> {
                    if (!(JsonParser.parseString(json) instanceof JsonObject changes) || !change(player, edits, kind, id, changes)) {
                        return false;
                    }
                }
                case MANY -> {
                    if (!(JsonParser.parseString(json) instanceof JsonObject all)) {
                        return false;
                    }
                    for (var ofKind : all.entrySet()) {
                        if (!(ofKind.getValue() instanceof JsonObject things)) {
                            continue;
                        }
                        for (var thing : things.entrySet()) {
                            Identifier one = Identifier.tryParse(thing.getKey());
                            if (one != null && thing.getValue() instanceof JsonObject changes && !change(player, edits, ofKind.getKey(), one, changes)) {
                                edits.rollBack(); // (all of them or none: what was written of the ask before is taken back)
                                return false;
                            }
                        }
                    }
                }
                case MOVE -> {
                    if (!(JsonParser.parseString(json) instanceof JsonObject to) || !to.has("x") || !to.has("y")) {
                        return false;
                    }
                    ServerBook book = QuestData.book(server);
                    Identifier chapter = null;
                    for (BookData.QuestEntry quest : book.data().quests()) {
                        if (kind.equals("quest") && quest.id().equals(id)) {
                            chapter = quest.chapter();
                        }
                    }
                    for (BookData.LinkEntry link : book.data().links()) {
                        if (kind.equals("link") && link.id().equals(id)) {
                            chapter = link.chapter();
                        }
                    }
                    if (chapter == null) {
                        return false;
                    }
                    List<Object[]> here = new ArrayList<>(); // kind, id, x, y
                    for (BookData.QuestEntry quest : book.data().quests()) {
                        if (quest.chapter().equals(chapter)) {
                            here.add(new Object[] {"quest", quest.id(), quest.x(), quest.y()});
                        }
                    }
                    for (BookData.LinkEntry link : book.data().links()) {
                        if (link.chapter().equals(chapter)) {
                            here.add(new Object[] {"link", link.id(), link.x(), link.y()});
                        }
                    }
                    boolean laidOut = here.stream().anyMatch(one -> {
                        JsonObject written = QuestData.written(server, (String) one[0], (Identifier) one[1]);
                        return written == null || !written.has("pos");
                    });
                    for (Object[] one : here) {
                        boolean moved = one[0].equals(kind) && one[1].equals(id);
                        JsonObject written = QuestData.written(server, (String) one[0], (Identifier) one[1]);
                        if (moved || laidOut && (written == null || !written.has("pos"))) {
                            JsonArray pos = new JsonArray();
                            pos.add(moved ? to.get("x").getAsFloat() : (float) one[2]);
                            pos.add(moved ? to.get("y").getAsFloat() : (float) one[3]);
                            JsonObject changes = new JsonObject();
                            changes.add("pos", pos);
                            change(player, edits, (String) one[0], (Identifier) one[1], changes);
                        }
                    }
                }
                case TOGGLE_REQUIRE -> {
                    Identifier before = Identifier.tryParse(json);
                    JsonObject quest = QuestData.written(server, "quest", id);
                    if (before == null || quest == null || before.equals(id)) {
                        return false;
                    }
                    JsonArray requires = quest.get("requires") instanceof JsonArray list ? list.deepCopy() : new JsonArray();
                    JsonPrimitive named = new JsonPrimitive(before.toString());
                    if (!requires.remove(named)) {
                        requires.add(named);
                    }
                    JsonObject changes = new JsonObject();
                    changes.add("requires", requires);
                    if (!change(player, edits, "quest", id, changes)) {
                        return false;
                    }
                }
                case REMOVE -> {
                    JsonObject removed = new JsonObject();
                    removed.addProperty("removed", true);
                    edits.change(kind, id, removed);
                }
                case RESTORE -> edits.restore(kind, id);
                case UNDO -> {
                    if (!edits.undo()) {
                        Network.tell(player, Network.Said.EDITOR, Component.translatable("nookquests.edit.nothing_to_undo"));
                        return false;
                    }
                }
                default -> {
                    return false;
                }
            }
        } catch (IOException | RuntimeException e) {
            NookQuests.LOGGER.error("The book's edit of {} {} could not be written", kind, id, e);
            Network.tell(player, Network.Said.EDITOR, Component.translatable("nookquests.edit.not_written", e.toString()));
            // what this ask wrote before it failed is taken back, and the book is told again of what the files hold
            try {
                edits.rollBack();
            } catch (IOException | RuntimeException again) {
                NookQuests.LOGGER.error("The book's edits could not be taken back after a failed write", again);
            }
            QuestData.edited();
            Tracker.resendBook(server);
            return false;
        }
        QuestData.edited();
        Tracker.resendBook(server);
        if (action == CHANGE || action == RESTORE) {
            open(player, kind, id);
        }
        return true;
    }

    /** Writes {@code changes} into the edit of a thing, if the thing can still be read with them; else tells the player why. */
    private static boolean change(ServerPlayer player, EditLayer edits, String kind, Identifier id, JsonObject changes) throws IOException {
        Optional<String> why = unreadable(edits, kind, id, changes);
        if (why.isPresent()) {
            Network.tell(player, Network.Said.EDITOR, Component.translatable("nookquests.edit.unreadable", why.get()));
            return false;
        }
        edits.change(kind, id, changes);
        return true;
    }

    /**
     * Why a thing could not be read with {@code changes} made to its edit, read as it will be saved: the edit with them
     * (a field set to null back to the file's own) laid over the file. Empty if it can.
     */
    public static Optional<String> unreadable(EditLayer edits, String kind, Identifier id, JsonObject changes) {
        Codec<?> codec = codec(kind);
        if (codec == null) {
            return Optional.of("no such kind of thing: " + kind);
        }
        JsonObject after = EditLayer.merged(QuestData.file(kind, id), EditLayer.applied(edits.edit(kind, id), changes));
        return codec.parse(JsonOps.INSTANCE, after).error().map(DataResult.Error::message);
    }
}
