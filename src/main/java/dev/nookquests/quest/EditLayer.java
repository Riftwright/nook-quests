package dev.nookquests.quest;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;

import dev.nookquests.NookQuests;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * The book's edits: what the in-game editor changed, kept apart from the files a pack or a script wrote, and laid
 * over them as the book is worked out. A file of its own for each thing edited, in the game's folder (the server's on
 * a server): {@code nookquests/edits/<kind>/<namespace>/<path>.json}, kind {@code quest}, {@code chapter},
 * {@code link} or {@code group}.
 *
 * <p>An edit holds only the fields changed, each a whole field as the thing's file writes it ({@code "pos"},
 * {@code "tasks"}, {@code "rewards"}): a field it holds replaces the file's; every other is still the file's, so a
 * pack's script can go on changing the rest. {@code "removed": true} takes the thing out. An edit of a thing no file
 * has is a new one, and holds all its fields. {@code "texts"} holds what was typed for its name and description, by
 * language: {@code {"title": {"ja_jp": "..."}, "description": {...}}}; a language with none shows another's.
 */
public final class EditLayer {
    public static final List<String> KINDS = List.of("quest", "chapter", "link", "group");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int UNDOS = 100;

    /** By kind, then id. */
    private final Map<String, Map<Identifier, JsonObject>> edits;
    private final Path root;
    /** The edits before each change, the latest first: (kind, id, the edit then, or null for none). */
    private final Deque<Undo> undos = new ArrayDeque<>();

    private record Undo(String kind, Identifier id, @Nullable JsonObject before, int group) {}

    /** The changes made for one ask are undone together. */
    private int group;

    /** The changes from now on are undone together, apart from those before. */
    public synchronized void beginGroup() {
        this.group++;
    }

    private EditLayer(Path root, Map<String, Map<Identifier, JsonObject>> edits) {
        this.root = root;
        this.edits = edits;
    }

    public static Path root(MinecraftServer server) {
        return server.getServerDirectory().resolve("nookquests").resolve("edits");
    }

    private static @Nullable EditLayer current;

    /** The edits of {@code server}, read from its folder the first time and after each {@link #forget}. */
    public static synchronized EditLayer of(MinecraftServer server) {
        Path root = root(server);
        if (current == null || !current.root.equals(root)) {
            current = read(root);
        }
        return current;
    }

    /** Read again at the next ask (a reload: the files may have been changed by hand). The undos are let go. */
    public static synchronized void forget() {
        current = null;
    }

    /** The edits kept in {@code root}, apart from the server's (for a test). */
    public static EditLayer at(Path root) {
        return read(root);
    }

    static EditLayer read(Path root) {
        Map<String, Map<Identifier, JsonObject>> edits = new HashMap<>();
        for (String kind : KINDS) {
            Map<Identifier, JsonObject> ofKind = new TreeMap<>();
            Path folder = root.resolve(kind);
            if (Files.isDirectory(folder)) {
                try (Stream<Path> files = Files.walk(folder)) {
                    for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                        Path relative = folder.relativize(file);
                        if (relative.getNameCount() < 2) {
                            continue;
                        }
                        String namespace = relative.getName(0).toString();
                        String path = relative.subpath(1, relative.getNameCount()).toString().replace('\\', '/');
                        Identifier id = Identifier.tryBuild(namespace, path.substring(0, path.length() - ".json".length()));
                        if (id == null) {
                            NookQuests.LOGGER.warn("Book edit {} is left out: its name is not an id", file);
                            continue;
                        }
                        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                            JsonElement json = JsonParser.parseReader(reader);
                            if (json.isJsonObject()) {
                                ofKind.put(id, json.getAsJsonObject());
                            } else {
                                NookQuests.LOGGER.warn("Book edit {} is left out: not a JSON object", file);
                            }
                        } catch (IOException | RuntimeException e) {
                            NookQuests.LOGGER.warn("Book edit {} cannot be read: {}", file, e.toString());
                        }
                    }
                } catch (IOException e) {
                    NookQuests.LOGGER.warn("Book edits in {} cannot be read: {}", folder, e.toString());
                }
            }
            edits.put(kind, ofKind);
        }
        return new EditLayer(root, edits);
    }

    public Map<Identifier, JsonObject> edits(String kind) {
        return this.edits.getOrDefault(kind, Map.of());
    }

    public @Nullable JsonObject edit(String kind, Identifier id) {
        JsonObject edit = edits(kind).get(id);
        return edit == null ? null : edit.deepCopy();
    }

    /**
     * Lays the edits of {@code kind} over {@code read} (what the files gave, decoded) and {@code raw} (the same files as
     * written). An edit that cannot be read with what it changes keeps the thing as its file has it, with a line in
     * {@code remarks}. {@code ops} knows the server's registries, as the files' own reader does: an enchanted reward is
     * not read without them.
     */
    public <T> Map<Identifier, T> apply(String kind, Map<Identifier, T> read, Map<Identifier, JsonObject> raw, Codec<T> codec,
            DynamicOps<JsonElement> ops, Consumer<String> remarks) {
        Map<Identifier, T> out = new HashMap<>(read);
        for (Map.Entry<Identifier, JsonObject> entry : edits(kind).entrySet()) {
            Identifier id = entry.getKey();
            JsonObject edit = entry.getValue();
            if (edit.has("removed") && edit.get("removed").isJsonPrimitive() && edit.get("removed").getAsBoolean()) {
                out.remove(id);
                continue;
            }
            JsonObject base = raw.get(id);
            if (base == null && read.containsKey(id)) {
                continue; // (read, but not as JSON the layer has: left as it is)
            }
            JsonObject merged = merged(base, edit);
            DataResult<T> decoded = codec.parse(ops, merged);
            if (decoded.isSuccess()) {
                out.put(id, decoded.getOrThrow());
            } else {
                String why = decoded.error().map(DataResult.Error::message).orElse("unreadable");
                remarks.accept("The edit of " + kind + " " + id + " cannot be read, and is passed over: " + why);
            }
        }
        return out;
    }

    /** {@code base} (a copy; none for a new thing) with every field of {@code edit} in place of its own. */
    public static JsonObject merged(@Nullable JsonObject base, JsonObject edit) {
        JsonObject merged = base == null ? new JsonObject() : base.deepCopy();
        for (Map.Entry<String, JsonElement> field : edit.entrySet()) {
            if (!field.getKey().equals("removed") && !field.getKey().equals("texts")) {
                merged.add(field.getKey(), field.getValue().deepCopy());
            }
        }
        return merged;
    }

    /** The typed texts of a thing: {@code "title"} and {@code "description"}, each by language; none if none were typed. */
    public @Nullable JsonObject texts(String kind, Identifier id) {
        JsonObject edit = edits(kind).get(id);
        return edit != null && edit.get("texts") instanceof JsonObject texts ? texts : null;
    }

    /**
     * Sets the fields of {@code changes} in the edit of a thing (a field set to JSON null is taken back out of the
     * edit: the file's own again), and writes it. Texts are merged by language. Keeps what was before for undo.
     */
    public synchronized void change(String kind, Identifier id, JsonObject changes) throws IOException {
        JsonObject before = edit(kind, id);
        JsonObject edit = applied(before, changes);
        write(kind, id, edit.size() == 0 ? null : edit, before);
    }

    /**
     * The edit {@code before} (none: a new one) with {@code changes} made to it, as {@link #change} writes it: a field
     * set to JSON null taken back out (the file's own again), texts merged by language.
     */
    public static JsonObject applied(@Nullable JsonObject before, JsonObject changes) {
        JsonObject edit = before == null ? new JsonObject() : before.deepCopy();
        for (Map.Entry<String, JsonElement> field : changes.entrySet()) {
            if (field.getKey().equals("texts") && field.getValue() instanceof JsonObject texts) {
                JsonObject kept = edit.get("texts") instanceof JsonObject old ? old : new JsonObject();
                for (Map.Entry<String, JsonElement> text : texts.entrySet()) {
                    JsonObject byLanguage = kept.get(text.getKey()) instanceof JsonObject old ? old : new JsonObject();
                    if (text.getValue() instanceof JsonObject languages) {
                        languages.entrySet().forEach(language -> byLanguage.add(language.getKey(), language.getValue().deepCopy()));
                    }
                    kept.add(text.getKey(), byLanguage);
                }
                edit.add("texts", kept);
            } else if (field.getValue().isJsonNull()) {
                edit.remove(field.getKey());
            } else {
                edit.add(field.getKey(), field.getValue().deepCopy());
            }
        }
        return edit;
    }

    /** Takes the edit of a thing away: as its file has it again (a thing made in the editor is gone). */
    public synchronized void restore(String kind, Identifier id) throws IOException {
        JsonObject before = edit(kind, id);
        if (before != null) {
            write(kind, id, null, before);
        }
    }

    /** Puts back the edit as it was before the last change; false if there is none to undo. */
    public synchronized boolean undo() throws IOException {
        Undo last = this.undos.peekFirst();
        if (last == null) {
            return false;
        }
        while (!this.undos.isEmpty() && this.undos.peekFirst().group() == last.group()) {
            Undo one = this.undos.pollFirst();
            save(one.kind(), one.id(), one.before());
        }
        return true;
    }

    /** Takes back what the ask begun last ({@link #beginGroup}) has written so far: it failed halfway. */
    public synchronized void rollBack() throws IOException {
        while (!this.undos.isEmpty() && this.undos.peekFirst().group() == this.group) {
            Undo one = this.undos.pollFirst();
            save(one.kind(), one.id(), one.before());
        }
    }

    private void write(String kind, Identifier id, @Nullable JsonObject edit, @Nullable JsonObject before) throws IOException {
        save(kind, id, edit);
        this.undos.addFirst(new Undo(kind, id, before, this.group));
        // the oldest asks are let go whole, never the one now: a move that sets a big chapter's quests undoes in one
        while (this.undos.size() > UNDOS && this.undos.peekLast().group() != this.group) {
            int oldest = this.undos.peekLast().group();
            while (!this.undos.isEmpty() && this.undos.peekLast().group() == oldest) {
                this.undos.removeLast();
            }
        }
    }

    private void save(String kind, Identifier id, @Nullable JsonObject edit) throws IOException {
        Path file = this.root.resolve(kind).resolve(id.getNamespace()).resolve(id.getPath() + ".json");
        if (!file.normalize().startsWith(this.root.normalize())) {
            throw new IOException("Not a place for an edit: " + id);
        }
        Map<Identifier, JsonObject> ofKind = this.edits.computeIfAbsent(kind, k -> new TreeMap<>());
        if (!ofKind.containsKey(id)) {
            KeptFile.setAside(file); // (a file there that gave no edit: it could not be read)
        }
        if (edit == null) {
            Files.deleteIfExists(file);
            ofKind.remove(id);
        } else {
            KeptFile.write(file, GSON.toJson(edit) + "\n");
            ofKind.put(id, edit.deepCopy());
        }
    }
}
