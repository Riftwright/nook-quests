package dev.nookquests.quest;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.TreeMap;

import dev.nookquests.NookQuests;
import dev.nookquests.ServerConfig;
import com.mojang.serialization.DataResult;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The book a server keeps: {@link BookData} worked out of the chapter and quest files its data packs hold, with what
 * the server needs to follow players through it.
 *
 * <p>Working it out: a quest whose chapter is missing, or with a task nobody can do here ({@link Task#missing}: an
 * advancement that was not loaded - as a mod's are when their part is switched off - an item not registered), is left
 * out; a quest that required it requires what it required in its place, so a line of quests goes on past the gap;
 * quests that require each other in a ring are left out the same way, with an error in the log; a reward that cannot
 * be given here ({@link Reward#missing}) is left out and its quest kept. Quests with no {@code pos} are laid out by
 * how deep they stand behind what they require.
 */
public final class ServerBook {
    public static final ServerBook EMPTY = new ServerBook(BookData.EMPTY, Map.of(), Map.of(), List.of());

    /** For the tests and for a server with no groups: the book of these chapters and quests. */
    public static ServerBook build(MinecraftServer server, Map<Identifier, Chapter> chapters, Map<Identifier, Quest> files,
            Map<Identifier, List<Identifier>> unread) {
        return build(server, Map.of(), chapters, files, unread, Map.of());
    }

    /** The place a link stands under in the layout, beside the quests (a name no quest file has: a path no file gives). */
    private static Identifier node(Identifier link) {
        return Identifier.fromNamespaceAndPath(link.getNamespace(), "nookquests.link/" + link.getPath());
    }

    private final BookData data;
    /** Every quest, each after those it requires. */
    private final Map<Identifier, BookData.QuestEntry> quests;
    /** The quests that look at each advancement. */
    private final Map<Identifier, List<Identifier>> watching;
    /** What was left out or passed over as the book was worked out, a line each, as the log has them. */
    private final List<String> remarks;

    private ServerBook(BookData data, Map<Identifier, BookData.QuestEntry> quests, Map<Identifier, List<Identifier>> watching,
            List<String> remarks) {
        this.data = data;
        this.quests = quests;
        this.watching = watching;
        this.remarks = remarks;
    }

    /** What was left out or passed over as the book was worked out, a line each, as the log has them. */
    public List<String> remarks() {
        return this.remarks;
    }

    public BookData data() {
        return this.data;
    }

    /** Whether {@code from} requires {@code to}, itself or through what it requires (or is it). */
    public boolean leadsTo(Identifier from, Identifier to) {
        Map<Identifier, BookData.QuestEntry> byId = new HashMap<>();
        this.data.quests().forEach(quest -> byId.put(quest.id(), quest));
        java.util.Deque<Identifier> look = new java.util.ArrayDeque<>(List.of(from));
        Set<Identifier> seen = new java.util.HashSet<>();
        while (!look.isEmpty()) {
            Identifier at = look.pop();
            if (at.equals(to)) {
                return true;
            }
            if (seen.add(at) && byId.get(at) != null) {
                look.addAll(byId.get(at).requires());
            }
        }
        return false;
    }

    /** Every quest, each after those it requires. */
    public Iterable<BookData.QuestEntry> inOrder() {
        return this.quests.values();
    }

    public BookData.QuestEntry quest(Identifier id) {
        return this.quests.get(id);
    }

    public Set<Identifier> questIds() {
        return this.quests.keySet();
    }

    public boolean watches(Identifier advancement) {
        return this.watching.containsKey(advancement);
    }

    /** Those of {@code advancements} that are tasks of {@code quest}, in order. */
    public List<Identifier> announcing(Identifier quest, Set<Identifier> advancements) {
        return advancements.stream().filter(advancement -> this.watching.getOrDefault(advancement, List.of()).contains(quest)).sorted().toList();
    }

    /** Whether {@code quest} has a task that is this advancement. */
    public boolean watches(Identifier quest, Set<Identifier> advancements) {
        for (Identifier advancement : advancements) {
            if (this.watching.getOrDefault(advancement, List.of()).contains(quest)) {
                return true;
            }
        }
        return false;
    }

    /** The rewards of {@code quest} that can be given here; a line in {@code remarks} for each left out. */
    private static List<Reward> givable(MinecraftServer server, Identifier quest, List<Reward> all, List<String> remarks) {
        List<Reward> rewards = new ArrayList<>();
        for (Reward reward : all) {
            String why = reward.missing(server);
            if (why == null) {
                rewards.add(reward);
            } else {
                remarks.add("A reward of quest " + quest + " is left out: " + why);
                NookQuests.LOGGER.warn(remarks.getLast());
            }
        }
        return List.copyOf(rewards);
    }

    /** {@code unread}: of each quest file found but not read (its conditions not met), what it required. */
    public static ServerBook build(MinecraftServer server, Map<Identifier, Group> groups, Map<Identifier, Chapter> chapters,
            Map<Identifier, Quest> files, Map<Identifier, List<Identifier>> unread, Map<Identifier, Link> linkFiles) {
        return build(server, groups, chapters, files, unread, linkFiles, (kind, id) -> null, List.of());
    }

    /** Of a thing edited in the book, the texts typed for it ({@link EditLayer#texts}), or null. */
    @FunctionalInterface
    public interface Typed {
        @Nullable JsonObject texts(String kind, Identifier id);
    }

    /** The key of a text typed in the editor: one no language file has, so the typed text is what shows. */
    public static String editedKey(String kind, Identifier id, String field) {
        return "nookquests.edited." + kind + "." + id.getNamespace() + "." + id.getPath().replace('/', '.') + "." + field;
    }

    /**
     * A name or description typed in the editor for {@code field}, else {@code otherwise}: its component is
     * {@link #editedKey} falling back to the text in English, else in the first language typed; every language's text
     * goes to {@code texts} for the players' books.
     */
    private static Component typed(Typed typed, String kind, Identifier id, String field, Supplier<Component> otherwise,
            Map<String, Map<String, String>> texts) {
        JsonObject all = typed.texts(kind, id);
        if (all != null && all.get(field) instanceof JsonObject byLanguage && !byLanguage.isEmpty()) {
            Map<String, String> languages = new TreeMap<>();
            byLanguage.entrySet().forEach(entry -> {
                if (entry.getValue().isJsonPrimitive()) {
                    languages.put(entry.getKey(), entry.getValue().getAsString());
                }
            });
            if (!languages.isEmpty()) {
                String key = editedKey(kind, id, field);
                texts.put(key, Map.copyOf(languages));
                String fallback = languages.getOrDefault("en_us", languages.values().iterator().next());
                return Component.translatableWithFallback(key, fallback);
            }
        }
        return otherwise.get();
    }

    public static ServerBook build(MinecraftServer server, Map<Identifier, Group> groups, Map<Identifier, Chapter> chapters,
            Map<Identifier, Quest> files, Map<Identifier, List<Identifier>> unread, Map<Identifier, Link> linkFiles, Typed typed,
            List<String> editRemarks) {
        List<String> remarks = new ArrayList<>(editRemarks);
        Map<String, Map<String, String>> texts = new TreeMap<>();
        ServerConfig.Features features = ServerConfig.features();
        // the quests that can be done here
        Map<Identifier, Quest> live = new TreeMap<>();
        Map<Identifier, Integer> branches = new TreeMap<>();
        for (Map.Entry<Identifier, Quest> file : new TreeMap<>(files).entrySet()) {
            Quest quest = withFeatures(file.getKey(), file.getValue(), features, remarks);
            if (!chapters.containsKey(quest.chapter())) {
                remarks.add("Quest " + file.getKey() + " is left out: no data pack has its chapter " + quest.chapter());
                NookQuests.LOGGER.warn(remarks.getLast());
                continue;
            }
            String why = null;
            Set<String> names = new HashSet<>();
            for (int index = 0; index < quest.tasks().size() && why == null; index++) {
                Task task = quest.tasks().get(index);
                why = task.missing(server);
                if (why == null && !names.add(task.common().id().orElse(Integer.toString(index)))) {
                    // (a task with no id is kept under its place in the list: an id of "1" beside a second task is the same name)
                    why = "two of its tasks are kept under the same name, \"" + task.common().id().orElse(Integer.toString(index)) + "\"";
                    NookQuests.LOGGER.error("Quest {} is left out: {}", file.getKey(), why);
                }
            }
            if (why == null && quest.repeat().isPresent() && quest.tasks().stream().anyMatch(task -> task instanceof Tasks.OfAdvancement)) {
                why = "it repeats, and an advancement task cannot be done again (an advancement is earned once)";
            }
            if (why == null && quest.rules().timeLimit().isPresent() && quest.tasks().stream().anyMatch(task -> task instanceof Tasks.OfAdvancement)) {
                why = "it has a time limit, and an advancement task cannot be timed (an advancement may have been earned long before)";
            }
            if (why == null && !features.nearby() && quest.tasks().stream().anyMatch(task -> task instanceof PlayTasks.Nearby)) {
                why = "it has a nearby task, and nearby tasks are switched off (nearbyTasks in config/nookquests-local.toml)";
            }
            if (why != null) {
                remarks.add("Quest " + file.getKey() + " is left out: " + why);
                NookQuests.LOGGER.info(remarks.getLast());
                continue;
            }
            for (Task task : quest.tasks()) {
                String waits = task.waits(server);
                if (waits != null) {
                    remarks.add("Quest " + file.getKey() + " is kept: " + waits);
                    NookQuests.LOGGER.info(remarks.getLast());
                }
            }
            if (quest.requires().contains(file.getKey())) {
                remarks.add("Quest " + file.getKey() + " requires itself: that is passed over");
                NookQuests.LOGGER.warn(remarks.getLast());
            }
            long named = quest.requires().stream().distinct().filter(id -> !id.equals(file.getKey())).count();
            if (quest.requiresCount().isPresent() && quest.requiresCount().get() > named) {
                remarks.add("Quest " + file.getKey() + " has a requires_count of " + quest.requiresCount().get() + " and requires " + named
                        + " quests: it waits on all of them");
                NookQuests.LOGGER.warn(remarks.getLast());
            }
            live.put(file.getKey(), quest);
            quest.rules().branch().ifPresent(branch -> branches.merge(branch, 1, Integer::sum));
        }
        branches.forEach((branch, count) -> {
            if (count == 1) {
                remarks.add("Branch " + branch + " has one quest: there is nothing to pick between, and it waits to be picked all the same");
                NookQuests.LOGGER.warn(remarks.getLast());
            }
        });
        // what each requires of those, and an order in which each comes after what it requires
        Set<String> said = new HashSet<>();
        Map<Identifier, List<Identifier>> requires;
        Map<Identifier, List<List<Identifier>>> needs;
        List<Identifier> order;
        while (true) {
            requires = new HashMap<>();
            needs = new HashMap<>();
            for (Map.Entry<Identifier, Quest> quest : live.entrySet()) {
                Set<Identifier> stand = new LinkedHashSet<>();
                List<List<Identifier>> each = new ArrayList<>();
                for (Identifier one : new LinkedHashSet<>(quest.getValue().requires())) {
                    if (one.equals(quest.getKey())) {
                        continue;
                    }
                    Set<Identifier> its = new LinkedHashSet<>();
                    standIns(quest.getKey(), List.of(one), files, unread, live.keySet(), new HashSet<>(), its, said);
                    its.remove(quest.getKey());
                    each.add(List.copyOf(its));
                    stand.addAll(its);
                }
                requires.put(quest.getKey(), List.copyOf(stand));
                needs.put(quest.getKey(), List.copyOf(each));
            }
            order = inOrder(live.keySet(), requires);
            if (order.size() == live.size()) {
                break;
            }
            // what could not be placed is in a ring or behind one: only the ring's own quests go, and what stood
            // behind them requires what they required outside the ring, as behind any quest left out
            Set<Identifier> unplaced = new LinkedHashSet<>(live.keySet());
            unplaced.removeAll(order);
            Set<Identifier> ring = onRings(unplaced, requires);
            for (Identifier id : ring.isEmpty() ? unplaced : ring) {
                remarks.add("Quest " + id + " is left out: it requires itself, through the quests it requires");
                NookQuests.LOGGER.error(remarks.getLast());
                live.remove(id);
            }
        }
        // the chapters that have quests, in their order: those of no group first, then each group's in the groups' order
        Set<Identifier> used = new HashSet<>();
        live.values().forEach(quest -> used.add(quest.chapter()));
        Map<Identifier, Optional<Identifier>> groupOf = new HashMap<>();
        for (Identifier id : used) {
            Optional<Identifier> group = chapters.get(id).group();
            if (group.isPresent() && !groups.containsKey(group.get())) {
                remarks.add("Chapter " + id + " names the group " + group.get() + ", which no data pack has: it is listed under no heading");
                NookQuests.LOGGER.warn(remarks.getLast());
                group = Optional.empty();
            }
            groupOf.put(id, group);
        }
        Comparator<Optional<Identifier>> byGroup = Comparator.comparing((Optional<Identifier> group) -> group.isPresent())
                .thenComparingInt(group -> group.map(id -> groups.get(id).order()).orElse(0))
                .thenComparing(group -> group.map(Identifier::toString).orElse(""));
        List<Identifier> chapterOrder = new ArrayList<>(used);
        chapterOrder.sort(Comparator.<Identifier, Optional<Identifier>>comparing(groupOf::get, byGroup)
                .thenComparingInt(id -> chapters.get(id).order()).thenComparing(Comparator.naturalOrder()));
        List<BookData.ChapterEntry> chapterEntries = new ArrayList<>();
        List<BookData.GroupEntry> groupEntries = new ArrayList<>();
        for (Identifier id : chapterOrder) {
            Chapter chapter = chapters.get(id);
            String key = "quest_chapter." + id.getNamespace() + "." + id.getPath().replace('/', '.');
            ItemStack chapterIcon = chapter.icon().map(icon -> shown(icon, "chapter " + id, remarks)).orElse(ItemStack.EMPTY);
            Optional<Identifier> group = groupOf.get(id);
            chapterEntries.add(new BookData.ChapterEntry(id, chapterIcon.isEmpty() ? new ItemStack(Items.BOOK) : chapterIcon,
                    typed(typed, "chapter", id, "title", () -> chapter.title().orElseGet(() -> Component.translatableWithFallback(key + ".title", plainName(id))), texts),
                    typed(typed, "chapter", id, "description",
                            () -> chapter.description().orElseGet(() -> Component.translatableWithFallback(key + ".desc", "")), texts), group));
            if (group.isPresent() && groupEntries.stream().noneMatch(entry -> entry.id().equals(group.get()))) {
                Identifier gid = group.get();
                String groupKey = "quest_group." + gid.getNamespace() + "." + gid.getPath().replace('/', '.') + ".title";
                groupEntries.add(new BookData.GroupEntry(gid, groups.get(gid).title().orElseGet(() -> Component.translatableWithFallback(groupKey, plainName(gid)))));
            }
        }
        // the links that stand for a quest in the book, in a chapter shown, other than its own
        Map<Identifier, Link> links = new TreeMap<>();
        for (Map.Entry<Identifier, Link> file : new TreeMap<>(linkFiles).entrySet()) {
            Link link = file.getValue();
            String why = !used.contains(link.chapter()) ? "its chapter " + link.chapter() + " shows no quest"
                    : !live.containsKey(link.quest()) ? "its quest " + link.quest() + " is not in the book"
                    : live.get(link.quest()).chapter().equals(link.chapter()) ? "its quest is in that chapter already" : null;
            if (why != null) {
                remarks.add("Link " + file.getKey() + " is left out: " + why);
                NookQuests.LOGGER.info(remarks.getLast());
            } else {
                links.put(file.getKey(), link);
            }
        }
        // the map of each chapter: its quests and its links, each requiring what stands on the same map for what its
        // quest requires (the quest itself, or a link to it there)
        Map<Identifier, Map<Identifier, Identifier>> shownIn = new HashMap<>(); // chapter -> quest -> what stands for it there
        live.forEach((id, quest) -> shownIn.computeIfAbsent(quest.chapter(), c -> new HashMap<>()).put(id, id));
        links.forEach((id, link) -> shownIn.computeIfAbsent(link.chapter(), c -> new HashMap<>()).putIfAbsent(link.quest(), node(id)));
        Map<Identifier, Quest> nodes = new TreeMap<>(live);
        Map<Identifier, List<Identifier>> nodeRequires = new HashMap<>();
        Map<Identifier, Identifier> questOf = new HashMap<>();
        live.keySet().forEach(id -> questOf.put(id, id));
        for (Map.Entry<Identifier, Link> entry : links.entrySet()) {
            Link link = entry.getValue();
            Quest its = live.get(link.quest());
            Mark mark = new Mark(its.mark().optional(), its.mark().hidden(), link.shape().orElse(its.mark().shape()),
                    link.size().orElse(its.mark().size()));
            nodes.put(node(entry.getKey()), new Quest(link.chapter(), Optional.empty(), link.pos(), List.of(), Optional.empty(), List.of(),
                    List.of(), Optional.empty(), Optional.empty(), mark, Optional.empty(), List.of(), Rules.NONE));
            questOf.put(node(entry.getKey()), link.quest());
        }
        for (Map.Entry<Identifier, Quest> entry : nodes.entrySet()) {
            Map<Identifier, Identifier> here = shownIn.getOrDefault(entry.getValue().chapter(), Map.of());
            List<Identifier> before = new ArrayList<>();
            for (Identifier required : requires.get(questOf.get(entry.getKey()))) {
                Identifier standing = here.get(required);
                if (standing != null && !standing.equals(entry.getKey())) {
                    before.add(standing);
                }
            }
            nodeRequires.put(entry.getKey(), before);
        }
        List<Identifier> nodeOrder = new ArrayList<>(inOrder(nodes.keySet(), nodeRequires));
        for (Identifier id : nodes.keySet()) {
            if (!nodeOrder.contains(id)) { // (behind a ring drawn through links: placed last, requiring nothing there)
                nodeOrder.add(id);
                nodeRequires.put(id, List.of());
            }
        }
        // each quest's place, and the quests themselves
        Map<Identifier, float[]> places = layout(nodes, nodeRequires, nodeOrder);
        Map<Identifier, BookData.QuestEntry> entries = new LinkedHashMap<>();
        Map<Identifier, List<Identifier>> watching = new HashMap<>();
        for (Identifier id : order) {
            Quest quest = live.get(id);
            List<Task> tasks = new ArrayList<>();
            for (Task task : quest.tasks()) {
                tasks.add(task.resolved(server));
                if (task instanceof Tasks.OfAdvancement of) {
                    watching.computeIfAbsent(of.advancement(), a -> new ArrayList<>()).add(id);
                }
            }
            List<Reward> rewards = givable(server, id, quest.rewards(), remarks);
            List<Reward> chooseOne = givable(server, id, quest.chooseOne(), remarks);
            String key = "quest." + id.getNamespace() + "." + id.getPath().replace('/', '.');
            float[] place = places.get(id);
            List<List<Identifier>> itsNeeds = needs.get(id);
            int need = Math.min(quest.requiresCount().orElse(itsNeeds.size()), itsNeeds.size());
            entries.put(id, new BookData.QuestEntry(id, quest.chapter(), icon(server, id, quest, remarks), place[0], place[1], requires.get(id),
                    itsNeeds, need, List.copyOf(tasks), rewards,
                    typed(typed, "quest", id, "title", () -> quest.title().orElseGet(() -> Component.translatableWithFallback(key + ".title", plainName(id))), texts),
                    typed(typed, "quest", id, "description",
                            () -> quest.description().orElseGet(() -> Component.translatableWithFallback(key + ".desc", "")), texts),
                    quest.mark(),
                    quest.repeat(), chooseOne, quest.rules()));
        }
        for (BookData.QuestEntry entry : entries.values()) {
            for (Identifier before : entry.requires()) {
                if (entries.get(before).mark().hidden() && !entry.mark().hidden()) {
                    remarks.add("Quest " + entry.id() + " requires the hidden quest " + before + ": it shows before that one does, with no line to it");
                    NookQuests.LOGGER.info(remarks.getLast());
                }
            }
        }
        List<BookData.QuestEntry> listed = new ArrayList<>(entries.values());
        listed.sort(Comparator.comparingInt(entry -> chapterOrder.indexOf(entry.chapter()))); // stable: each chapter's keep their order
        NookQuests.LOGGER.info("Quest book: {} quests in {} chapters ({} files left out)", entries.size(), chapterEntries.size(),
                files.size() - entries.size());
        List<BookData.LinkEntry> linkEntries = new ArrayList<>();
        for (Map.Entry<Identifier, Link> entry : links.entrySet()) {
            Identifier at = node(entry.getKey());
            float[] place = places.get(at);
            linkEntries.add(new BookData.LinkEntry(entry.getKey(), entry.getValue().chapter(), entry.getValue().quest(), place[0], place[1],
                    nodes.get(at).mark()));
        }
        return new ServerBook(new BookData(List.copyOf(groupEntries), List.copyOf(chapterEntries), List.copyOf(listed), List.copyOf(linkEntries),
                Map.copyOf(texts)),
                entries, watching, List.copyOf(remarks));
    }

    /**
     * {@code quest} as the rules switched on here have it: a field of a rule switched off is let go, with a line in
     * {@code remarks} (a nearby task is not: its quest is left out, by the caller).
     */
    private static Quest withFeatures(Identifier id, Quest quest, ServerConfig.Features on, List<String> remarks) {
        Rules rules = quest.rules();
        Optional<TimeLimit> limit = rules.timeLimit();
        Optional<Identifier> branch = rules.branch();
        Optional<PlayTasks.Place> appearsAt = rules.appearsAt();
        List<String> gone = new ArrayList<>();
        if (limit.isPresent() && !on.timeLimits()) {
            limit = Optional.empty();
            gone.add("time_limit (timeLimits)");
        }
        if (branch.isPresent() && !on.branches()) {
            branch = Optional.empty();
            gone.add("branch (branches)");
        }
        if (appearsAt.isPresent() && !on.appearsAt()) {
            appearsAt = Optional.empty();
            gone.add("appears_at (appearsAt)");
        }
        List<Task> tasks = quest.tasks();
        if (!on.spyglass() && tasks.stream().anyMatch(task -> task instanceof PlayTasks.Look look && look.spyglass())) {
            tasks = tasks.stream().map(task -> task instanceof PlayTasks.Look look && look.spyglass() ? (Task) look.withoutSpyglass() : task).toList();
            gone.add("a look task's spyglass (spyglass)");
        }
        if (gone.isEmpty()) {
            return quest;
        }
        remarks.add("Quest " + id + " is kept without " + String.join(", ", gone) + ": switched off in config/nookquests-local.toml");
        NookQuests.LOGGER.info(remarks.getLast());
        return new Quest(quest.chapter(), quest.icon(), quest.pos(), quest.requires(), quest.requiresCount(), tasks, quest.rewards(), quest.title(),
                quest.description(), quest.mark(), quest.repeat(), quest.chooseOne(), new Rules(limit, branch, appearsAt));
    }

    /** Those of {@code among} that come back to themselves going from quest to required quest without leaving {@code among}. */
    private static Set<Identifier> onRings(Set<Identifier> among, Map<Identifier, List<Identifier>> requires) {
        Set<Identifier> ring = new LinkedHashSet<>();
        for (Identifier start : among) {
            Set<Identifier> seen = new HashSet<>();
            List<Identifier> next = new ArrayList<>(requires.get(start));
            while (!next.isEmpty() && !ring.contains(start)) {
                Identifier id = next.remove(next.size() - 1);
                if (id.equals(start)) {
                    ring.add(start);
                } else if (among.contains(id) && seen.add(id)) {
                    next.addAll(requires.get(id));
                }
            }
        }
        return ring;
    }

    /**
     * The quests really there that stand for {@code required}: each itself if it is in the book; if its file is there
     * but it was left out (a task nobody can do here, a ring) or was not read (its conditions), what it required in
     * turn; if no data pack has it, nothing, with a warning.
     */
    private static void standIns(Identifier of, List<Identifier> required, Map<Identifier, Quest> files,
            Map<Identifier, List<Identifier>> unread, Set<Identifier> live, Set<Identifier> seen, Set<Identifier> into, Set<String> said) {
        // depth first, as a recursion would go, on a stack of its own: a long chain of quests left out cannot overflow it
        java.util.Deque<java.util.Iterator<Identifier>> stack = new java.util.ArrayDeque<>();
        stack.push(required.iterator());
        while (!stack.isEmpty()) {
            java.util.Iterator<Identifier> at = stack.peek();
            if (!at.hasNext()) {
                stack.pop();
                continue;
            }
            Identifier id = at.next();
            if (live.contains(id)) {
                into.add(id);
            } else if (!files.containsKey(id) && unread.containsKey(id)) {
                if (seen.add(id)) {
                    stack.push(unread.get(id).iterator());
                }
            } else if (!files.containsKey(id)) {
                if (said.add(of + ">" + id)) {
                    NookQuests.LOGGER.warn("Quest {} requires {}, which no data pack has: taken as done", of, id);
                }
            } else if (seen.add(id)) { // (seen: a ring of quests left out is gone round once)
                stack.push(files.get(id).requires().iterator());
            }
        }
    }

    /**
     * A name made of an id, for a thing whose words no language file has (the pack's resource pack not loaded):
     * {@code demo:trail/forest_road} is "Forest road", not a key nobody can tell from the next.
     */
    public static String plainName(Identifier id) {
        String path = id.getPath();
        String last = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ').strip();
        return last.isEmpty() ? id.toString() : Character.toUpperCase(last.charAt(0)) + last.substring(1);
    }

    /** {@code ids} with each after what it requires, as far as that can be done: what is in a ring is not in the list. */
    private static List<Identifier> inOrder(Set<Identifier> ids, Map<Identifier, List<Identifier>> requires) {
        List<Identifier> order = new ArrayList<>();
        Set<Identifier> placed = new HashSet<>();
        boolean moved = true;
        while (moved) {
            moved = false;
            for (Identifier id : ids) { // sorted: the same order every time
                if (!placed.contains(id) && placed.containsAll(requires.get(id))) {
                    placed.add(id);
                    order.add(id);
                    moved = true;
                }
            }
        }
        return order;
    }

    /**
     * Where each quest stands on its chapter's map: where its file says, or - laid out - as a tree drawn left to right.
     * A quest stands as many places across as the longest line of its own chapter's quests behind it; it hangs from the
     * deepest of those it requires, and the quests hanging from it stand to its right, the first beside it and the
     * rest below, each with all that hangs from it in rows of its own - so the lines of one quest never run into
     * another's. Quests that hang from nothing start a tree each, the ones with the most behind them first. Where a
     * chapter has both placed and laid-out quests, the laid-out ones start two rows under the placed ones.
     */
    private static Map<Identifier, float[]> layout(Map<Identifier, Quest> live, Map<Identifier, List<Identifier>> requires, List<Identifier> order) {
        Map<Identifier, float[]> places = new HashMap<>();
        Map<Identifier, Integer> depth = new HashMap<>();
        Map<Identifier, Float> lowestPlaced = new HashMap<>(); // by chapter
        Map<Identifier, List<Identifier>> hanging = new HashMap<>();
        List<Identifier> roots = new ArrayList<>();
        for (Identifier id : order) {
            Quest quest = live.get(id);
            int deep = 0;
            Identifier deepest = null;
            for (Identifier before : requires.get(id)) {
                if (!live.get(before).chapter().equals(quest.chapter())) {
                    continue;
                }
                deep = Math.max(deep, depth.get(before) + 1);
                if (live.get(before).pos().isEmpty() && (deepest == null || depth.get(before) > depth.get(deepest))) {
                    deepest = before;
                }
            }
            depth.put(id, deep);
            if (quest.pos().isPresent()) {
                places.put(id, new float[] {quest.pos().get().x(), quest.pos().get().y()});
                lowestPlaced.merge(quest.chapter(), quest.pos().get().y(), Math::max);
            } else if (deepest != null) {
                hanging.computeIfAbsent(deepest, quests -> new ArrayList<>()).add(id);
            } else {
                roots.add(id);
            }
        }
        // how many quests stand behind each, of its own chapter (one behind two is counted for both: a weight, no
        // more - and held under a ceiling, for where every quest requires the two before it the count doubles)
        Map<Identifier, Integer> behind = new HashMap<>();
        for (int i = order.size() - 1; i >= 0; i--) {
            Identifier id = order.get(i);
            for (Identifier before : requires.get(id)) {
                if (live.get(before).chapter().equals(live.get(id).chapter())) {
                    behind.merge(before, 1 + behind.getOrDefault(id, 0), (a, b) -> Math.min(HEAVIEST, a + b));
                }
            }
        }
        Comparator<Identifier> longestFirst = Comparator.<Identifier, Integer>comparing(id -> -behind.getOrDefault(id, 0))
                .thenComparing(Comparator.naturalOrder());
        roots.sort(longestFirst);
        hanging.values().forEach(quests -> quests.sort(longestFirst));
        // rows: each tree walked to its ends first (without recursion: a line of quests may be long), an end taking
        // the chapter's next free row, a quest with others hanging from it the row of the first of them
        Map<Identifier, Integer> nextRow = new HashMap<>(); // by chapter
        Map<Identifier, Float> row = new HashMap<>();
        for (Identifier root : roots) {
            List<Identifier> walk = new ArrayList<>(List.of(root));
            List<Integer> at = new ArrayList<>(List.of(0)); // which of each quest's hangers-on is next
            while (!walk.isEmpty()) {
                Identifier id = walk.get(walk.size() - 1);
                List<Identifier> below = hanging.getOrDefault(id, List.of());
                int next = at.get(at.size() - 1);
                if (next < below.size()) {
                    at.set(at.size() - 1, next + 1);
                    walk.add(below.get(next));
                    at.add(0);
                    continue;
                }
                // a big quest takes as many rows as it is places high, and stands in the middle of them
                Identifier chapter = live.get(id).chapter();
                int rows = (int) Math.ceil(live.get(id).mark().size() - 0.01F);
                float at0;
                if (below.isEmpty()) {
                    at0 = nextRow.merge(chapter, rows, Integer::sum) - rows + (rows - 1) / 2.0F;
                } else {
                    at0 = row.get(below.get(0));
                    nextRow.merge(chapter, (int) Math.ceil(at0 + rows / 2.0F), Math::max);
                }
                row.put(id, at0);
                walk.remove(walk.size() - 1);
                at.remove(at.size() - 1);
            }
        }
        // columns: as wide as the biggest quest laid out in each, so big quests do not run into their neighbors
        Map<Identifier, Map<Integer, Float>> widest = new HashMap<>();
        for (Identifier id : row.keySet()) {
            widest.computeIfAbsent(live.get(id).chapter(), c -> new HashMap<>()).merge(depth.get(id), live.get(id).mark().size(), Math::max);
        }
        for (Map.Entry<Identifier, Float> laid : row.entrySet()) {
            Identifier chapter = live.get(laid.getKey()).chapter();
            float top = lowestPlaced.containsKey(chapter) ? (float) Math.ceil(lowestPlaced.get(chapter)) + 2.0F : 0.0F;
            Map<Integer, Float> wide = widest.get(chapter);
            float across = 0.0F;
            for (int d = 0; d < depth.get(laid.getKey()); d++) {
                across += (wide.getOrDefault(d, 1.0F) + wide.getOrDefault(d + 1, 1.0F)) / 2.0F;
            }
            places.put(laid.getKey(), new float[] {across, top + laid.getValue()});
        }
        return places;
    }

    /** The ceiling of a quest's weight in the layout's ordering. */
    private static final int HEAVIEST = 1_000_000;

    /**
     * One of the item an icon names, as a stack - or nothing, where its parts do not go together: said in the log when
     * {@code whose} names whose it is. Made here and not by {@link ItemStackTemplate#create}, which makes nothing of a
     * count over the item's own stack size (64 ender pearls, two swords) - and a stack of nothing cannot be sent to a
     * client at all: every player would be thrown out as they joined.
     */
    private static ItemStack shown(ItemStackTemplate icon, String whose, List<String> remarks) {
        ItemStack stack = new ItemStack(icon.item(), 1, icon.components());
        Optional<DataResult.Error<ItemStack>> error = ItemStack.validateStrict(stack).error();
        if (error.isEmpty()) {
            return stack;
        }
        if (whose != null) {
            remarks.add("The icon of " + whose + " cannot be made (" + error.get().message() + "): it has the usual one instead");
            NookQuests.LOGGER.warn(remarks.getLast());
        }
        return ItemStack.EMPTY;
    }

    /** The quest's icon: its own, else that of the first of its tasks that has one (an advancement's own, an item asked for), else a book. */
    private static ItemStack icon(MinecraftServer server, Identifier id, Quest quest, List<String> remarks) {
        if (quest.icon().isPresent()) {
            ItemStack own = shown(quest.icon().get(), "quest " + id, remarks);
            if (!own.isEmpty()) {
                return own;
            }
        }
        for (Task task : quest.tasks()) {
            if (task instanceof Tasks.OfAdvancement of) {
                AdvancementHolder holder = server.getAdvancements().get(of.advancement());
                if (holder != null && holder.value().display().isPresent()) {
                    ItemStack its = shown(holder.value().display().get().icon(), null, remarks);
                    if (!its.isEmpty()) {
                        return its;
                    }
                }
            }
            ItemStack icon = task.icon();
            if (!icon.isEmpty()) {
                return icon;
            }
        }
        return new ItemStack(Items.BOOK);
    }
}
