package dev.nookquests.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nookquests.net.Network;
import dev.nookquests.progress.QuestState;
import dev.nookquests.progress.QuestState.Status;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.Mark;
import dev.nookquests.quest.QuestNotes;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The book and where the player stands in it, as the server last said: what the screen, the inventory button and the
 * toasts read. Empty on a server without the mod, and between worlds.
 */
public final class ClientQuests {
    private ClientQuests() {}

    private static BookData book = BookData.EMPTY;
    private static Map<Identifier, BookData.QuestEntry> quests = Map.of();
    private static Map<Identifier, List<BookData.QuestEntry>> byChapter = Map.of();
    private static Map<Identifier, List<BookData.LinkEntry>> linksByChapter = Map.of();

    /** A place on a chapter's map: a quest of the chapter's own, or a link to one of another's. */
    public record Node(BookData.QuestEntry quest, float x, float y, Mark mark, BookData.@Nullable LinkEntry link) {}
    private static final Map<Identifier, QuestState> STATES = new HashMap<>();
    /** Of a quest that repeats, claimed and waiting, when it opens again by this client's clock (counted from when it was told). */
    private static final Map<Identifier, Long> AGAIN_AT = new HashMap<>();
    /** Counts the books received: what was worked out of an older one is worked out again. */
    private static int version;
    /** Which of the server's books this is: sent back with a press. */
    private static int generation;

    /** Of a quest on a clock, started, when its time runs out by this client's clock. */
    private static final Map<Identifier, Long> LIMIT_AT = new HashMap<>();

    /** The book as the server sent it: {@link #book} is it with the texts typed in the editor in the player's language. */
    private static BookData sent = BookData.EMPTY;
    private static boolean mayEdit;
    /** Whether this player sees the notes stuck on quests (the server's rule on, and they may edit), and the notes. */
    private static boolean notesOn;
    private static Map<Identifier, List<QuestNotes.Note>> notes = Map.of();
    /** The advancements no quest uses, as the server last said (null: not asked, or not answered yet). */
    private static @Nullable List<Network.Unused> unused;
    /** What the editor's form asked the names of ({@link #askNames}); the answer is of the same kind as {@link #unused}'s. */
    private static @Nullable List<Network.Unused> names;
    private static boolean namesAsked;

    static void bookArrived(Network.Book payload) {
        sent = payload.data();
        mayEdit = payload.editor();
        notesOn = payload.notes();
        CHECKED.clear();
        if (!notesOn) {
            notes = Map.of();
        }
        generation = payload.generation();
        relabel();
        STATES.clear();
        version++;
    }

    /**
     * Whether this player may edit the book: the pack switched the editor on, and the player may use commands (an
     * operator; alone, in a world with cheats on) - by the player's own rights as they are now (the server checks again).
     */
    public static boolean mayEdit() {
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        return mayEdit && player != null && player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    public static boolean notesOn() {
        return notesOn && mayEdit();
    }

    static void notesArrived(Network.Notes payload) {
        notes = Map.copyOf(payload.notes());
    }

    /** The notes stuck on {@code quest}, in the order they were stuck. */
    public static List<QuestNotes.Note> notes(Identifier quest) {
        return notesOn ? notes.getOrDefault(quest, List.of()) : List.of();
    }

    /** What the last press on a task found, by "quest#task", when it did not do it. */
    private static final Map<String, Component> CHECKED = new HashMap<>();

    /** What the server last said to each screen ({@link Network.Said}), and when (ms): shown there for a while. */
    private static final Map<Integer, Component> SAID = new HashMap<>();
    private static final Map<Integer, Long> SAID_AT = new HashMap<>();
    private static final long SAID_SHOWN_MS = 10_000;

    static void saidArrived(Network.Said payload) {
        SAID.put(payload.where(), payload.said());
        SAID_AT.put(payload.where(), net.minecraft.util.Util.getMillis());
    }

    /** What the server said lately to the screen {@code where} (Network.Said), or null. */
    public static @Nullable Component said(int where) {
        Long at = SAID_AT.get(where);
        return at != null && net.minecraft.util.Util.getMillis() - at < SAID_SHOWN_MS ? SAID.get(where) : null;
    }

    public static void forgetSaid(int where) {
        SAID.remove(where);
        SAID_AT.remove(where);
    }

    static void checkedArrived(Network.Checked payload) {
        CHECKED.put(payload.quest() + "#" + payload.task(), payload.said());
    }

    public static @Nullable Component checked(Identifier quest, int task) {
        return CHECKED.get(quest + "#" + task);
    }

    /** Asks the server for its advancements or structures ({@code action} of Network.Act): {@link #names} is null until it answers. */
    static void askNames(int action) {
        names = null;
        namesAsked = true;
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new Network.Act(action, dev.nookquests.NookQuests.id("book"), "", generation()));
    }

    static @Nullable List<Network.Unused> names() {
        return names;
    }

    static void unusedArrived(Network.UnusedList payload) {
        if (namesAsked) {
            names = List.copyOf(payload.advancements());
        } else {
            unused = new ArrayList<>(payload.advancements());
        }
    }

    /** The advancements no quest uses, as last told; null while asked and not answered. */
    public static @Nullable List<Network.Unused> unused() {
        return unused;
    }

    /** The list asked for again: null until the server answers. */
    static void forgetUnused() {
        unused = null;
        namesAsked = false;
    }

    /**
     * A name for the world played, for what this computer keeps of it (pictures, quests followed): the folder of a world
     * played alone, else the server's address; made safe for a folder's name.
     */
    public static String worldKey() {
        Minecraft minecraft = Minecraft.getInstance();
        String key;
        if (minecraft.getSingleplayerServer() != null) {
            key = "world_" + minecraft.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize()
                    .getFileName();
        } else if (minecraft.getCurrentServer() != null) {
            key = "server_" + minecraft.getCurrentServer().ip;
        } else {
            key = "unknown";
        }
        // made safe for a folder's name, and told apart by a mark of the whole name: worlds named in Japanese (each
        // letter a "_") are not one folder
        String safe = key.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
        return safe + "_" + Integer.toHexString(key.hashCode());
    }

    /** A text typed in the editor, in the language the player plays in (else English, else any typed); others as they are. */
    private static Component local(Component text, String language) {
        if (text.getContents() instanceof TranslatableContents translatable && sent.texts().get(translatable.getKey()) instanceof Map<String, String> typed) {
            String chosen = typed.get(language);
            if (chosen == null) {
                chosen = typed.getOrDefault("en_us", typed.values().iterator().next());
            }
            return Component.literal(chosen);
        }
        return text;
    }

    /** Works out the book's typed texts for the language now chosen (again when the player changes it). */
    static void relabel() {
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        List<BookData.QuestEntry> labelled = new ArrayList<>();
        for (BookData.QuestEntry quest : sent.quests()) {
            labelled.add(quest.withTexts(local(quest.title(), language), local(quest.description(), language)));
        }
        List<BookData.ChapterEntry> chaptersLabelled = new ArrayList<>();
        for (BookData.ChapterEntry chapter : sent.chapters()) {
            chaptersLabelled.add(new BookData.ChapterEntry(chapter.id(), chapter.icon(), local(chapter.title(), language),
                    local(chapter.description(), language), chapter.group()));
        }
        book = new BookData(sent.groups(), List.copyOf(chaptersLabelled), List.copyOf(labelled), sent.links(), sent.texts());
        Map<Identifier, BookData.QuestEntry> all = new HashMap<>();
        Map<Identifier, List<BookData.QuestEntry>> chapters = new HashMap<>();
        for (BookData.QuestEntry quest : book.quests()) {
            all.put(quest.id(), quest);
            chapters.computeIfAbsent(quest.chapter(), chapter -> new ArrayList<>()).add(quest);
        }
        quests = all;
        byChapter = chapters;
        Map<Identifier, List<BookData.LinkEntry>> links = new HashMap<>();
        for (BookData.LinkEntry link : book.links()) {
            links.computeIfAbsent(link.chapter(), chapter -> new ArrayList<>()).add(link);
        }
        linksByChapter = links;
    }

    static void stateArrived(Network.State payload) {
        if (payload.full()) {
            STATES.clear();
            AGAIN_AT.clear();
        }
        if (payload.full()) {
            LIMIT_AT.clear();
        }
        STATES.putAll(payload.states());
        long now = System.currentTimeMillis();
        payload.states().forEach((id, state) -> {
            if (state.againIn() >= 0) {
                AGAIN_AT.put(id, now + state.againIn() * 1000L);
            } else {
                AGAIN_AT.remove(id);
            }
            if (state.limitIn() >= 0) {
                LIMIT_AT.put(id, now + state.limitIn() * 1000L);
            } else {
                LIMIT_AT.remove(id);
            }
        });
        Minecraft minecraft = Minecraft.getInstance();
        if (payload.intro()) {
            minecraft.gui.toastManager().addToast(QuestToast.intro());
        }
        ClientConfig.Toasts when = ClientConfig.TOASTS.get();
        List<BookData.QuestEntry> told = new ArrayList<>();
        for (Network.Done done : payload.done()) {
            BookData.QuestEntry quest = quests.get(done.quest());
            if (quest != null && (when == ClientConfig.Toasts.ALWAYS || when == ClientConfig.Toasts.AUTO && !quiet(minecraft, quest, done))) {
                told.add(quest);
            }
        }
        List<BookData.QuestEntry> doneNow = new ArrayList<>();
        payload.done().forEach(done -> {
            BookData.QuestEntry quest = quests.get(done.quest());
            if (quest != null) {
                doneNow.add(quest);
            }
        });
        if (!doneNow.isEmpty()) {
            Photos.done(doneNow); // (before the toast comes over the picture)
        }
        if (!told.isEmpty()) {
            QuestToast shown = minecraft.gui.toastManager().getToast(QuestToast.class, QuestToast.DONE);
            if (shown != null) {
                shown.add(told);
            } else {
                minecraft.gui.toastManager().addToast(QuestToast.done(told));
            }
        }
        for (Network.Notice notice : payload.notices()) {
            BookData.QuestEntry quest = quests.get(notice.quest());
            if (quest != null) {
                minecraft.gui.toastManager().addToast(switch (notice.kind()) {
                    case Network.Notice.FOUND -> QuestToast.found(quest);
                    case Network.Notice.STARTED -> QuestToast.started(quest);
                    default -> QuestToast.timedOut(quest);
                });
            }
        }
    }

    /**
     * Whether the game's own toast, shown for an advancement of the quest at the same moment, already says it: it bears
     * the quest's title. An advancement this client does not know is taken to (as before titles were compared).
     */
    private static boolean quiet(Minecraft minecraft, BookData.QuestEntry quest, Network.Done done) {
        if (done.announcedBy().isEmpty()) {
            return false;
        }
        List<Component> titles = new ArrayList<>();
        for (Identifier id : done.announcedBy()) {
            AdvancementHolder holder = minecraft.getConnection() == null ? null : minecraft.getConnection().getAdvancements().get(id);
            if (holder == null || holder.value().display().isEmpty()) {
                return true;
            }
            titles.add(holder.value().display().get().title());
        }
        return Network.Done.quietBeside(quest.title(), titles);
    }

    static void clear() {
        team = Network.TeamView.NONE;
        sent = BookData.EMPTY;
        mayEdit = false;
        notesOn = false;
        notes = Map.of();
        unused = null;
        LIMIT_AT.clear();
        AGAIN_AT.clear();
        Photos.clear();
        book = BookData.EMPTY;
        quests = Map.of();
        byChapter = Map.of();
        linksByChapter = Map.of();
        STATES.clear();
        version++;
    }

    public static BookData book() {
        return book;
    }

    public static int version() {
        return version;
    }

    public static int generation() {
        return generation;
    }

    public static BookData.@Nullable QuestEntry quest(Identifier id) {
        return quests.get(id);
    }

    public static List<BookData.QuestEntry> questsOf(Identifier chapter) {
        return byChapter.getOrDefault(chapter, List.of());
    }

    /** Where the player stands with {@code quest}; before the server has said, not open, nothing counted. */
    public static QuestState state(BookData.QuestEntry quest) {
        QuestState state = STATES.get(quest.id());
        if (state != null && state.values().size() == quest.tasks().size()) {
            return state;
        }
        List<Integer> zeros = new ArrayList<>();
        quest.tasks().forEach(task -> zeros.add(0));
        return new QuestState(Status.LOCKED, zeros);
    }

    public static Status status(BookData.QuestEntry quest) {
        return state(quest).status();
    }

    /** The name of the group of that id, as the book has it. */
    public static Component groupTitle(Identifier id) {
        for (BookData.GroupEntry group : book.groups()) {
            if (group.id().equals(id)) {
                return group.title();
            }
        }
        return Component.literal(id.toString());
    }

    /** Whether the quest of that id is done, as the server last said. */
    public static boolean isDone(Identifier id) {
        BookData.QuestEntry quest = quests.get(id);
        return quest != null && status(quest).done();
    }

    /** The player's team and invites, as the server last said. */
    private static Network.TeamView team = Network.TeamView.NONE;

    static void teamArrived(Network.TeamView payload) {
        team = payload;
    }

    public static Network.TeamView team() {
        return team;
    }

    /** Seconds of play left of {@code quest}'s time, or -1: it is not on a clock now. */
    public static int limitIn(Identifier quest) {
        Long at = LIMIT_AT.get(quest);
        return at == null ? -1 : (int) Math.max(0, (at - System.currentTimeMillis() + 999) / 1000);
    }

    /**
     * Whether {@code quest} is nearly done: open, and three quarters of what it asks counted, or all its tasks but one
     * done (of two or more).
     */
    public static boolean near(BookData.QuestEntry quest) {
        return state(quest).near(quest.tasks());
    }

    /** How many quests of {@code chapter} are nearly done. */
    public static int nearIn(Identifier chapter) {
        int near = 0;
        for (BookData.QuestEntry quest : questsOf(chapter)) {
            if (shown(quest) && near(quest)) {
                near++;
            }
        }
        return near;
    }

    /** Seconds until {@code quest} opens again, or -1: it is not waiting to. */
    public static int againIn(Identifier quest) {
        Long at = AGAIN_AT.get(quest);
        if (at == null) {
            QuestState state = STATES.get(quest);
            return state != null && state.againIn() == QuestState.AFTER_TEAMMATES ? QuestState.AFTER_TEAMMATES : -1; // (no clock: teammates to claim)
        }
        return (int) Math.max(0, (at - System.currentTimeMillis() + 999) / 1000);
    }

    /** How many quests' rewards a claim of everything takes: those waiting, but for those with a reward to choose. */
    public static int claimable() {
        int claimable = 0;
        for (BookData.QuestEntry quest : book.quests()) {
            if (status(quest) == Status.COMPLETE && quest.chooseOne().isEmpty()) {
                claimable++;
            }
        }
        return claimable;
    }

    /** How many quests' rewards wait to be claimed: in {@code chapter}, or in the whole book with none named. */
    public static int waiting(@Nullable Identifier chapter) {
        int waiting = 0;
        for (BookData.QuestEntry quest : chapter == null ? book.quests() : questsOf(chapter)) {
            if (status(quest) == Status.COMPLETE) {
                waiting++;
            }
        }
        return waiting;
    }

    /** How many quests are done: in {@code chapter}, or in the whole book with none named. Those {@link #counted} only. */
    public static int done(@Nullable Identifier chapter) {
        int done = 0;
        for (BookData.QuestEntry quest : chapter == null ? book.quests() : questsOf(chapter)) {
            if (counted(quest) && status(quest).done()) {
                done++;
            }
        }
        return done;
    }

    /** How many quests there are to do: in {@code chapter}, or in the whole book; those {@link #counted} only. */
    public static int total(@Nullable Identifier chapter) {
        int total = 0;
        for (BookData.QuestEntry quest : chapter == null ? book.quests() : questsOf(chapter)) {
            if (counted(quest)) {
                total++;
            }
        }
        return total;
    }

    /**
     * Whether the player sees {@code quest} on its map: not before it is found (a place it appears at), nor while it is
     * hidden and has never opened (closed before it opened, it stays out of sight).
     */
    public static boolean shown(BookData.QuestEntry quest) {
        Status status = status(quest);
        return status != Status.UNFOUND && (!quest.mark().hidden() || status != Status.LOCKED && status != Status.CLOSED);
    }

    /** Whether {@code quest} is in the counts of what is done: shown, not optional, not closed for good. */
    public static boolean counted(BookData.QuestEntry quest) {
        return shown(quest) && !quest.mark().optional() && status(quest) != Status.CLOSED;
    }

    /** The other quests of {@code quest}'s branch, those in the book (none: it has no branch). */
    public static List<BookData.QuestEntry> branchOf(BookData.QuestEntry quest) {
        List<BookData.QuestEntry> others = new ArrayList<>();
        if (quest.rules().branch().isPresent()) {
            for (BookData.QuestEntry other : book.quests()) {
                if (other != quest && quest.rules().branch().equals(other.rules().branch())) {
                    others.add(other);
                }
            }
        }
        return others;
    }

    /**
     * What the player sees on {@code chapter}'s map: its quests, then the links to other chapters' quests; {@code all}
     * (the edit mode): those not found or hidden too, so that whoever keeps the book can still open them in the editor.
     */
    public static List<Node> nodesIn(Identifier chapter, boolean all) {
        List<Node> nodes = new ArrayList<>();
        for (BookData.QuestEntry quest : questsOf(chapter)) {
            if (all || shown(quest)) {
                nodes.add(new Node(quest, quest.x(), quest.y(), quest.mark(), null));
            }
        }
        for (BookData.LinkEntry link : linksByChapter.getOrDefault(chapter, List.of())) {
            BookData.QuestEntry quest = quests.get(link.quest());
            if (quest != null && (all || shown(quest))) {
                nodes.add(new Node(quest, link.x(), link.y(), link.mark(), link));
            }
        }
        return nodes;
    }

    /** The quests of {@code chapter} the player sees on its map. */
    public static List<BookData.QuestEntry> shownIn(Identifier chapter) {
        return questsOf(chapter).stream().filter(ClientQuests::shown).toList();
    }
}
