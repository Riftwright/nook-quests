package dev.nookquests.quest;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;

import dev.nookquests.NookQuests;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import org.jspecify.annotations.Nullable;

/**
 * The chapter and quest files of the server's data packs, read with every (re)load of its data:
 * {@code data/<namespace>/nookquests/chapter/<name>.json} and {@code data/<namespace>/nookquests/quest/<path>.json}.
 * Files with {@code neoforge:conditions} not met are skipped by the loader itself, as any data file is; a file of the
 * same name in a later pack replaces an earlier one. What a quest file that was not read required is still read
 * ({@link #unreadRequires}): a quest that required it requires that instead, as behind any quest left out. The book is worked out of them ({@link ServerBook}) when first
 * asked for after a load, by which time the server has the advancements of that load.
 *
 * <p>A field nobody reads - a name misspelled, {@code "cout"} for {@code "count"} - is not an error to the game's
 * readers: the file loads with the default in its place. Here each such field is named in the log as the file is
 * read ({@link #notes}), since a count of one where eight was meant looks like a working quest.
 */
public final class QuestData {
    private QuestData() {}

    private static volatile Map<Identifier, Chapter> chapters = Map.of();
    private static volatile Map<Identifier, Group> groups = Map.of();
    private static volatile Map<Identifier, Link> links = Map.of();
    private static volatile List<String> linkNotes = List.of();
    private static volatile List<String> groupNotes = List.of();
    private static volatile Map<Identifier, Quest> quests = Map.of();
    private static volatile List<String> chapterNotes = List.of();
    private static volatile List<String> questNotes = List.of();
    /** Of each quest file found but not read (its conditions not met, or broken), the quests it names in {@code requires}. */
    private static volatile Map<Identifier, List<Identifier>> unreadRequires = Map.of();
    /**
     * Counts the times the server said its data changed ({@link #changed}): a server starting, a reload gone through.
     * Not counted as the files are read: in a reload that is before the server has that reload's advancements and
     * tags, and a book worked out in between would leave out quests whose advancements came with the reload.
     */
    private static volatile int generation;

    private static @Nullable ServerBook built;
    private static int builtGeneration = -1;
    private static @Nullable MinecraftServer builtFor;

    public static void listen(AddServerReloadListenersEvent event) {
        event.addListener(NookQuests.id("links"), new Loader<>(Link.CODEC, "nookquests/link", QuestData::linkFields, (read, notes, unread, raw) -> {
            links = Map.copyOf(read);
            rawLinks = Map.copyOf(raw);
            linkNotes = List.copyOf(notes);
        }));
        event.addListener(NookQuests.id("groups"), new Loader<>(Group.CODEC, "nookquests/group", QuestData::groupFields, (read, notes, unread, raw) -> {
            groups = Map.copyOf(read);
            rawGroups = Map.copyOf(raw);
            groupNotes = List.copyOf(notes);
        }));
        event.addListener(NookQuests.id("chapters"), new Loader<>(Chapter.CODEC, "nookquests/chapter", QuestData::chapterFields, (read, notes, unread, raw) -> {
            chapters = Map.copyOf(read);
            rawChapters = Map.copyOf(raw);
            chapterNotes = List.copyOf(notes);
        }));
        event.addListener(NookQuests.id("quests"), new Loader<>(Quest.CODEC, "nookquests/quest", QuestData::questFields, (read, notes, unread, raw) -> {
            quests = Map.copyOf(read);
            rawQuests = Map.copyOf(raw);
            questNotes = List.copyOf(notes);
            unreadRequires = Map.copyOf(unread);
        }));
    }

    /** Which of the server's books is the current one: the presses made in an older one are let go. */
    public static int generation() {
        return generation;
    }

    /** The server's data has changed (a reload is through, a server has started): the book is worked out again. */
    public static void changed() {
        generation++;
        EditLayer.forget(); // (read again: a reload may be for edit files changed by hand)
        QuestNotes.forget(); // (and notes answered by hand)
    }

    /** The editor changed the book: worked out again, the edits as they are now (not read again from their files). */
    public static void edited() {
        generation++;
    }

    public static synchronized void forget() {
        built = null;
        builtFor = null;
    }

    public static synchronized ServerBook book(MinecraftServer server) {
        if (built == null || builtGeneration != generation || builtFor != server) {
            int now = generation;
            built = bookWith(server, EditLayer.of(server));
            builtGeneration = now;
            builtFor = server;
        }
        return built;
    }

    /** The book of the files read, with {@code edits} laid over them; not kept. */
    public static ServerBook bookWith(MinecraftServer server, EditLayer edits) {
        List<String> remarks = new ArrayList<>();
        Consumer<String> remark = line -> {
            remarks.add(line);
            NookQuests.LOGGER.warn(line);
        };
        var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        return ServerBook.build(server, edits.apply("group", groups, rawGroups, Group.CODEC, ops, remark),
                edits.apply("chapter", chapters, rawChapters, Chapter.CODEC, ops, remark),
                edits.apply("quest", quests, rawQuests, Quest.CODEC, ops, remark), unreadRequires,
                edits.apply("link", links, rawLinks, Link.CODEC, ops, remark), edits::texts, remarks);
    }

    /** What the last load found odd in the files it read: a line each, as the log has them. */
    public static List<String> notes() {
        List<String> notes = new ArrayList<>(groupNotes);
        notes.addAll(chapterNotes);
        notes.addAll(linkNotes);
        notes.addAll(questNotes);
        return notes;
    }

    private static void linkFields(String file, JsonObject json, Consumer<String> notes) {
        unread(file, "", json, fields(Link.MAP_CODEC), notes);
    }

    private static void groupFields(String file, JsonObject json, Consumer<String> notes) {
        unread(file, "", json, fields(Group.MAP_CODEC), notes);
    }

    private static void chapterFields(String file, JsonObject json, Consumer<String> notes) {
        unread(file, "", json, fields(Chapter.MAP_CODEC), notes);
    }

    private static void questFields(String file, JsonObject json, Consumer<String> notes) {
        unread(file, "", json, fields(Quest.MAP_CODEC), notes);
        each(json, "tasks", (index, task) -> {
            TaskType<?> type = task.has("type") && task.get("type").isJsonPrimitive() ? Tasks.named(task.get("type").getAsString()) : null;
            if (type != null) {
                unread(file, " in task " + (index + 1), task, fields(type.codec()), notes);
            }
        });
        each(json, "rewards", (index, reward) -> {
            RewardType<?> type = reward.has("type") && reward.get("type").isJsonPrimitive() ? Rewards.named(reward.get("type").getAsString()) : null;
            if (type != null) {
                unread(file, " in reward " + (index + 1), reward, fields(type.codec()), notes);
            }
        });
    }

    private static void each(JsonObject json, String list, BiConsumer<Integer, JsonObject> then) {
        if (json.has(list) && json.get(list).isJsonArray()) {
            int index = 0;
            for (JsonElement element : json.getAsJsonArray(list)) {
                if (element.isJsonObject()) {
                    then.accept(index, element.getAsJsonObject());
                }
                index++;
            }
        }
    }

    /** The fields a reader reads, by name. */
    private static Set<String> fields(MapCodec<?> codec) {
        return codec.keys(JsonOps.INSTANCE).filter(JsonElement::isJsonPrimitive).map(JsonElement::getAsString).collect(Collectors.toCollection(TreeSet::new));
    }

    private static void unread(String file, String where, JsonObject json, Set<String> read, Consumer<String> notes) {
        for (String field : json.keySet()) {
            if (!read.contains(field) && !field.equals("type") && !field.equals("neoforge:conditions")) {
                notes.accept(file + ": nothing reads the field \"" + field + "\"" + where + " (it reads: " + String.join(", ", read) + ")");
            }
        }
    }

    @FunctionalInterface
    private interface Into<T> {
        void accept(Map<Identifier, T> read, List<String> notes, Map<Identifier, List<Identifier>> unreadRequires, Map<Identifier, JsonObject> raw);
    }

    /** The files as written, of what was read: what the editor's edits are laid over ({@link EditLayer}). */
    private static volatile Map<Identifier, JsonObject> rawQuests = Map.of();
    private static volatile Map<Identifier, JsonObject> rawChapters = Map.of();
    private static volatile Map<Identifier, JsonObject> rawLinks = Map.of();
    private static volatile Map<Identifier, JsonObject> rawGroups = Map.of();

    /** A quest (a chapter, a link, a group) as its file has it, without the editor's edit; null for a thing made in the editor. */
    public static @Nullable JsonObject file(String kind, Identifier id) {
        Map<Identifier, JsonObject> raw = switch (kind) {
            case "quest" -> rawQuests;
            case "chapter" -> rawChapters;
            case "link" -> rawLinks;
            case "group" -> rawGroups;
            default -> Map.of();
        };
        JsonObject base = raw.get(id);
        return base == null ? null : base.deepCopy();
    }

    /** A quest (a chapter, a link, a group) as its file has it with its edit over it: what the editor starts from. */
    public static @Nullable JsonObject written(MinecraftServer server, String kind, Identifier id) {
        Map<Identifier, JsonObject> raw = switch (kind) {
            case "quest" -> rawQuests;
            case "chapter" -> rawChapters;
            case "link" -> rawLinks;
            case "group" -> rawGroups;
            default -> Map.of();
        };
        JsonObject edit = EditLayer.of(server).edit(kind, id);
        JsonObject base = raw.get(id);
        if (base == null && edit == null) {
            return null;
        }
        return edit == null ? base.deepCopy() : EditLayer.merged(base, edit);
    }

    @FunctionalInterface
    private interface FieldCheck {
        void check(String file, JsonObject json, Consumer<String> notes);
    }

    private static final class Loader<T> extends SimpleJsonResourceReloadListener<T> {
        private final FieldCheck fields;
        private final Into<T> into;
        private final FileToIdConverter files;
        private final List<String> notes = new ArrayList<>();
        private final Map<Identifier, List<Identifier>> unread = new HashMap<>();
        private final Map<Identifier, JsonObject> raw = new HashMap<>();

        Loader(Codec<T> codec, String folder, FieldCheck fields, Into<T> into) {
            super(codec, FileToIdConverter.json(folder));
            this.fields = fields;
            this.into = into;
            this.files = FileToIdConverter.json(folder);
        }

        /** The files as the game reads them, then a second look at each one read, for fields nothing reads. */
        @Override
        protected Map<Identifier, T> prepare(ResourceManager manager, ProfilerFiller profiler) {
            Map<Identifier, T> read = super.prepare(manager, profiler);
            this.notes.clear();
            this.raw.clear();
            for (Identifier id : new TreeSet<>(read.keySet())) {
                manager.getResource(this.getPreparedPath(id)).ifPresent(resource -> {
                    try (Reader reader = resource.openAsReader()) {
                        JsonElement json = StrictJsonParser.parse(reader);
                        if (json.isJsonObject()) {
                            this.fields.check(id.toString(), json.getAsJsonObject(), this.notes::add);
                            JsonObject kept = json.getAsJsonObject().deepCopy();
                            kept.remove("neoforge:conditions"); // (met, or the file would not have been read)
                            this.raw.put(id, kept);
                        }
                    } catch (IOException | JsonParseException e) {
                        // the game's own reader has said so already
                    }
                });
            }
            this.notes.forEach(note -> NookQuests.LOGGER.warn("Quest file {}", note));
            // the files found but not read: what each required, so that what required it is not let past them
            this.unread.clear();
            this.files.listMatchingResources(manager).forEach((path, resource) -> {
                Identifier id = this.files.fileToId(path);
                if (read.containsKey(id)) {
                    return;
                }
                List<Identifier> required = new ArrayList<>();
                try (Reader reader = resource.openAsReader()) {
                    JsonElement json = StrictJsonParser.parse(reader);
                    if (json.isJsonObject() && json.getAsJsonObject().get("requires") instanceof JsonArray list) {
                        for (JsonElement element : list) {
                            Identifier before = element.isJsonPrimitive() ? Identifier.tryParse(element.getAsString()) : null;
                            if (before != null) {
                                required.add(before);
                            }
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    // a file that cannot be read at all passes nothing on (the game's own reader has said why)
                }
                this.unread.put(id, List.copyOf(required));
            });
            return read;
        }

        @Override
        protected void apply(Map<Identifier, T> read, ResourceManager manager, ProfilerFiller profiler) {
            this.into.accept(read, this.notes, Map.copyOf(this.unread), Map.copyOf(this.raw));
        }
    }
}
