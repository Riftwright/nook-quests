package dev.nookquests.quest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookquests.Editing;
import dev.nookquests.NookQuests;
import dev.nookquests.ServerConfig;
import dev.nookquests.net.Network;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Notes stuck on quests by those who may edit the book, as they play ("the reward is small", "this never ends"): a
 * file a quest in the game's folder (the server's on a server), {@code nookquests/notes/<namespace>/<path>.json}, for
 * whoever keeps the pack's book to read and answer. A note is marked done in the book, or in its file with an answer
 * ({@code "done": true, "answer": "..."}), read again at each reload. A rule a pack turns on ({@link ServerConfig#NOTES}).
 */
public final class QuestNotes {
    private QuestNotes() {}

    /** The longest note, in characters. */
    public static final int LONGEST = 2000;
    /** The most notes on one quest. */
    public static final int MOST = 50;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** A note: what it says, who wrote it, the day, whether it is dealt with, and what the book's keeper answered. */
    public record Note(String text, String by, String at, boolean done, String answer) {
        public static final Codec<Note> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("text").forGetter(Note::text),
                Codec.STRING.optionalFieldOf("by", "").forGetter(Note::by),
                Codec.STRING.optionalFieldOf("at", "").forGetter(Note::at),
                Codec.BOOL.optionalFieldOf("done", false).forGetter(Note::done),
                Codec.STRING.optionalFieldOf("answer", "").forGetter(Note::answer)
        ).apply(i, Note::new));
        private static final Codec<List<Note>> FILE = CODEC.listOf().fieldOf("notes").codec();
        public static final StreamCodec<ByteBuf, Note> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(LONGEST), Note::text, ByteBufCodecs.stringUtf8(64), Note::by, ByteBufCodecs.stringUtf8(32), Note::at,
                ByteBufCodecs.BOOL, Note::done, ByteBufCodecs.stringUtf8(LONGEST), Note::answer, Note::new);

        Note withDone(boolean done) {
            return new Note(this.text, this.by, this.at, done, this.answer);
        }

        /** The note held to what goes over the wire (a file edited by hand may hold more): one too long is cut. */
        Note fitted() {
            return new Note(cut(this.text, LONGEST), cut(this.by, 64), cut(this.at, 32), this.done, cut(this.answer, LONGEST));
        }

        private static String cut(String text, int most) {
            return text.length() <= most ? text : text.substring(0, most);
        }

        /** What a press in the book names a note by: its place, and a mark of its words (so a place since taken by another note misses). */
        public static String named(int index, Note note) {
            return index + ":" + Integer.toHexString(note.text().hashCode());
        }
    }

    private static @Nullable Map<Identifier, List<Note>> notes;
    private static @Nullable Path readFrom;
    /** The quests whose notes' file could not be read, or not whole: set aside before it is written again. */
    private static final java.util.Set<Identifier> BROKEN = new java.util.HashSet<>();

    public static Path root(MinecraftServer server) {
        return server.getServerDirectory().resolve("nookquests").resolve("notes");
    }

    /** Read again when next asked for: a reload (the files may have been answered by hand). */
    public static synchronized void forget() {
        notes = null;
        readFrom = null;
    }

    /** Every quest's notes, read from {@code root} the first time. */
    public static synchronized Map<Identifier, List<Note>> all(Path root) {
        if (notes == null || !root.equals(readFrom)) {
            notes = read(root);
            readFrom = root;
        }
        return notes;
    }

    private static Map<Identifier, List<Note>> read(Path root) {
        Map<Identifier, List<Note>> read = new TreeMap<>();
        BROKEN.clear();
        if (!Files.isDirectory(root)) {
            return read;
        }
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                Path relative = root.relativize(file);
                if (relative.getNameCount() < 2) {
                    continue;
                }
                String namespace = relative.getName(0).toString();
                String path = relative.subpath(1, relative.getNameCount()).toString().replace('\\', '/');
                Identifier id = Identifier.tryBuild(namespace, path.substring(0, path.length() - ".json".length()));
                if (id == null) {
                    NookQuests.LOGGER.warn("A note file is not named as a quest is: {}", file);
                    continue;
                }
                try {
                    JsonElement json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                    Note.FILE.parse(JsonOps.INSTANCE, json).resultOrPartial(error -> {
                        NookQuests.LOGGER.warn("Notes of {} could not be read: {}", id, error);
                        BROKEN.add(id);
                    }).ifPresent(list -> read.put(id, new ArrayList<>(list)));
                } catch (IOException | RuntimeException e) {
                    NookQuests.LOGGER.warn("Notes of {} could not be read", id, e);
                    BROKEN.add(id);
                }
            }
        } catch (IOException e) {
            NookQuests.LOGGER.warn("The notes folder could not be read", e);
        }
        return read;
    }

    /** The file of {@code quest}'s notes, or null if its name would lead out of {@code root} (a path of {@code ..}). */
    static @Nullable Path file(Path root, Identifier quest) {
        Path file = root.resolve(quest.getNamespace()).resolve(quest.getPath() + ".json").normalize();
        return file.startsWith(root.normalize()) && !quest.getPath().contains("..") ? file : null;
    }

    private static void write(Path root, Identifier quest, List<Note> list) throws IOException {
        Path file = file(root, quest);
        if (file == null) {
            throw new IOException("Not a place for notes: " + quest);
        }
        if (BROKEN.contains(quest)) {
            KeptFile.setAside(file);
            BROKEN.remove(quest);
        }
        if (list.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        JsonElement json = Note.FILE.encodeStart(JsonOps.INSTANCE, list).getOrThrow();
        KeptFile.write(file, GSON.toJson(json) + "\n");
    }

    /** Whether {@code player} sees and sticks notes: the rule on, and they may edit the book. */
    public static boolean shownTo(ServerPlayer player) {
        return ServerConfig.features().notes() && Editing.mayEdit(player);
    }

    /**
     * A note added to {@code quest} ({@link Network.Act#NOTE_ADD}, {@code text} the note), or the note at the place
     * {@code text} says taken off ({@link Network.Act#NOTE_REMOVE}) or marked done or not ({@link Network.Act#NOTE_DONE}).
     */
    public static boolean ask(ServerPlayer player, int action, Identifier quest, String text) {
        if (!shownTo(player) || QuestData.book(player.level().getServer()).quest(quest) == null) {
            return false; // (notes are for the book's quests: a name of no quest is no place for a file)
        }
        return change(root(player.level().getServer()), player.getGameProfile().name(), action, quest, text) && tellAll(player.level().getServer());
    }

    /** The change itself, in {@code root} (a test's own folder, or the server's); whether there was one. */
    public static synchronized boolean change(Path root, String by, int action, Identifier quest, String text) {
        if (file(root, quest) == null) {
            return false;
        }
        Map<Identifier, List<Note>> all = all(root);
        List<Note> list = new ArrayList<>(all.getOrDefault(quest, List.of()));
        switch (action) {
            case Network.Act.NOTE_ADD -> {
                String note = text.strip();
                if (note.isEmpty() || note.length() > LONGEST || list.size() >= MOST) {
                    return false;
                }
                list.add(new Note(note, by, LocalDate.now().toString(), false, ""));
            }
            case Network.Act.NOTE_REMOVE, Network.Act.NOTE_DONE -> {
                int index;
                try {
                    index = Integer.parseInt(text.substring(0, Math.max(0, text.indexOf(':'))));
                } catch (NumberFormatException e) {
                    return false;
                }
                // the note pressed, still at that place: a second press of a note gone (a double click) takes no other
                if (index < 0 || index >= list.size() || !Note.named(index, list.get(index).fitted()).equals(text)) {
                    return false;
                }
                if (action == Network.Act.NOTE_REMOVE) {
                    list.remove(index);
                } else {
                    list.set(index, list.get(index).withDone(!list.get(index).done()));
                }
            }
            default -> {
                return false;
            }
        }
        try {
            write(root, quest, list);
        } catch (IOException e) {
            NookQuests.LOGGER.error("Notes of {} could not be written", quest, e);
            return false;
        }
        if (list.isEmpty()) {
            all.remove(quest);
        } else {
            all.put(quest, list);
        }
        return true;
    }

    /** Every player who sees notes is sent them as they are now. */
    private static boolean tellAll(MinecraftServer server) {
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            send(other);
        }
        return true;
    }

    /** {@code player} is sent the notes, if they see them. */
    public static void send(ServerPlayer player) {
        if (shownTo(player)) {
            Map<Identifier, List<Note>> sent = new HashMap<>();
            all(root(player.level().getServer())).forEach((quest, list) -> sent.put(quest, list.stream().map(Note::fitted).toList()));
            Network.send(player, new Network.Notes(sent)); // (cut to what goes over the wire here only: the files keep the whole)
        }
    }
}
