package dev.nookquests.progress;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.nookquests.Editing;
import dev.nookquests.NookQuests;
import dev.nookquests.ServerConfig;
import dev.nookquests.net.Network;
import dev.nookquests.progress.QuestState.Status;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.PlayTasks;
import dev.nookquests.quest.QuestData;
import dev.nookquests.quest.QuestNotes;
import dev.nookquests.quest.Repeat;
import dev.nookquests.quest.Rules;
import dev.nookquests.quest.TimeLimit;
import dev.nookquests.quest.Reward;
import dev.nookquests.quest.ServerBook;
import dev.nookquests.quest.Task;
import dev.nookquests.quest.Tasks;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Follows each player through the book, on the server: works out where they stand ({@link #states}), keeps what the
 * mod has to keep, tells the player what changed ({@link #look}), and answers their claims and ticks.
 *
 * <p>A player is looked at once a second, and at the end of the tick in which an advancement a quest watches moved
 * (so its quest is done in the same moment). Looking is cheap: every task reads something the game already has.
 */
public final class Tracker {
    private Tracker() {}

    /** What each player was last told; none for one who has not been told the whole of it since joining or a reload. */
    private static final Map<UUID, Map<Identifier, QuestState>> TOLD = new HashMap<>();
    /** The watched advancements that announced themselves with their own toast since the player was last looked at. */
    private static final Map<UUID, Set<Identifier>> ANNOUNCED = new HashMap<>();
    /** The players to look at when this tick ends. */
    private static final Set<UUID> DUE = new HashSet<>();
    /** How many claims and presses each player has sent this tick. */
    private static final Map<UUID, Integer> ASKED = new HashMap<>();
    public static final int ASKS_A_TICK = 20;

    /** The name a task's kept value is saved under. */
    public static String key(Identifier quest, Task task, int index) {
        return quest + "#" + task.common().id().orElse(Integer.toString(index));
    }

    /** Where a quest with no tasks keeps that its page was read (it has no task whose key this could be). */
    public static String readKey(Identifier quest) {
        return quest + "#:read";
    }

    /** {@code player}'s own record: their claims, and (out of a team) all they did. */
    public static PlayerProgress progress(ServerPlayer player) {
        return player.getData(PlayerProgress.TYPE);
    }

    /** Where the tasks {@code player} works on are kept: their team's record, or their own out of a team. */
    public static PlayerProgress shared(ServerPlayer player) {
        Teams.Team team = Teams.of(player.level().getServer()).teamOf(player.getUUID());
        return team != null ? team.progress() : progress(player);
    }

    /** What a player joining a team is taken in by: the book's branches, and its quests' clocks ({@link PlayerProgress#takeIn}). */
    public static PlayerProgress.Joining joining(MinecraftServer server) {
        ServerBook book = QuestData.book(server);
        return new PlayerProgress.Joining() {
            @Override
            public @Nullable Identifier branchOf(Identifier quest) {
                BookData.QuestEntry entry = book.quest(quest);
                return entry == null ? null : entry.rules().branch().orElse(null);
            }

            @Override
            public boolean expired(Identifier quest, long startedAt) {
                BookData.QuestEntry entry = book.quest(quest);
                return entry != null && entry.rules().timeLimit().isPresent() && entry.rules().timeLimit().get().over(server, startedAt);
            }

            @Override
            public boolean repeats(Identifier quest) {
                BookData.QuestEntry entry = book.quest(quest);
                return entry == null || entry.repeat().isPresent();
            }
        };
    }

    /** The road taken of {@code branch}, or null: none yet, or one no longer in the book (taken out, or of another branch now). */
    private static @Nullable Identifier taken(ServerBook book, PlayerProgress progress, Identifier branch) {
        Identifier picked = progress.picked(branch);
        BookData.QuestEntry road = picked == null ? null : book.quest(picked);
        return road != null && road.rules().branch().filter(branch::equals).isPresent() ? picked : null;
    }

    private static void pick(ServerBook book, PlayerProgress progress, Identifier branch, Identifier quest) {
        if (taken(book, progress, branch) == null) {
            progress.unpick(branch);
        }
        progress.pick(branch, quest);
    }

    /** The name a since_open task's figure is kept under: in a team, each member's own (each has their own statistics). */
    private static String baseKey(ServerPlayer player, String key, boolean inTeam) {
        return inTeam ? key + "@" + player.getUUID() : key;
    }

    /**
     * Where {@code player} stands with every quest, each after those it requires. A kept task that has reached its goal
     * is written down here, so it stays reached; tasks count whether their quest is open yet or not, so what was done
     * early is done.
     */
    public static Map<Identifier, QuestState> states(ServerPlayer player) {
        ServerBook book = QuestData.book(player.level().getServer());
        PlayerProgress own = progress(player);
        PlayerProgress progress = shared(player);
        boolean inTeam = progress != own;
        Map<Identifier, QuestState> states = new LinkedHashMap<>();
        Set<Identifier> openNow = new HashSet<>();
        Set<Identifier> failedNow = new LinkedHashSet<>();
        List<Watched> looks = new ArrayList<>();
        MinecraftServer server = player.level().getServer();
        Set<Identifier> foundNow = new HashSet<>();
        for (BookData.QuestEntry quest : book.inOrder()) {
            Rules rules = quest.rules();
            int round = progress.round(quest.id());
            // done before (this round): no rule switched on or field added since makes it wait, hide or close again (its
            // tasks are looked at as they were before the rule: a task fallen back still opens it again, as ever)
            boolean settled = progress.wasDone(quest.id()) || own.claimed(quest.id(), round);
            boolean unfound = false;
            if (rules.appearsAt().isPresent() && !settled && !progress.found(quest.id())) {
                if (rules.appearsAt().get().holds(player)) {
                    progress.find(quest.id());
                    foundNow.add(quest.id());
                } else {
                    unfound = true;
                }
            }
            Optional<Repeat> repeat = quest.repeat();
            boolean teammatesToClaim = false;
            if (repeat.isPresent()) {
                Long at = progress.againAt(quest.id());
                if (at != null && progress.againOnGameClock(quest.id()) != repeat.get().onGameClock()) {
                    at = null; // (made to repeat on the other clock while it waited: read on this one, it would be years off)
                }
                if (at == null && own.claimed(quest.id(), progress.round(quest.id()))) {
                    at = repeat.get().next(server); // (claimed before the quest was made to repeat, or on the other clock)
                    progress.setAgainAt(quest.id(), at, repeat.get().onGameClock());
                }
                teammatesToClaim = at != null && inTeam && repeat.get().equals(Repeat.AT_ONCE) && quest.hasRewards()
                        && !teammatesClaimed(player, quest.id(), progress.round(quest.id()));
                if (at != null && repeat.get().secondsUntil(server, at) == 0 && !teammatesToClaim) {
                    progress.again(quest.id());
                }
            }
            round = progress.round(quest.id()); // (a new round may have opened just now)
            settled = progress.wasDone(quest.id()) || own.claimed(quest.id(), round);
            // a quest done this round stays open whatever became of what it requires since (a repeat's next round)
            boolean open = settled || quest.opens(before -> states.get(before) != null && states.get(before).status().done());
            // closed for good: another of its branch picked, or what it needs can no longer all be done
            Identifier picked = rules.branch().map(branch -> taken(book, progress, branch)).orElse(null);
            if (settled && picked == null && rules.branch().isPresent()) {
                pick(book, progress, rules.branch().get(), quest.id()); // a road walked before branches came is the road taken
                picked = quest.id();
            }
            boolean closed = !settled && (picked != null && !picked.equals(quest.id()) || !quest.mayOpen(before -> states.get(before) != null
                    && states.get(before).status() == Status.CLOSED));
            if (rules.timeLimit().isEmpty() && progress.startedAt(quest.id()) != null) {
                progress.unstart(quest.id()); // (its time limit is off now: a clock left from before would run out at once later)
            }
            Long startedAt = rules.timeLimit().isPresent() ? progress.startedAt(quest.id()) : null;
            // waiting to be picked or started: its tasks are not looked at yet
            boolean waiting = !settled && (rules.branch().isPresent() && picked == null || rules.timeLimit().isPresent() && startedAt == null);
            // a round after the first counts from its opening, as since_open does; a quest on a clock, or a road, from its
            // start or its taking
            boolean again = round > 0 || !settled && (rules.timeLimit().isPresent() || rules.branch().isPresent());
            boolean looked = open && !waiting && !closed && !unfound;
            List<Integer> values = new ArrayList<>(quest.tasks().size());
            boolean all = true;
            for (int index = 0; index < quest.tasks().size(); index++) {
                Task task = quest.tasks().get(index);
                int goal = task.goal();
                int value;
                if (!task.common().sinceOpen() && !again && !waiting) {
                    value = task.measure(player);
                } else if (!looked) {
                    value = 0; // not looked at yet: what is done before the quest opens does not count
                } else if (task.fromBase()) {
                    long now = task.total(player);
                    value = (int) Math.clamp(now - progress.base(baseKey(player, key(quest.id(), task, index), inTeam), now), 0, goal);
                } else {
                    value = task.measure(player);
                }
                // in a team every task reached is written down, so the others have it too (an advancement is one player's)
                // - and is read out of a team too: who leaves one keeps what the others' advancements did
                String key = key(quest.id(), task, index);
                int kept = progress.value(key);
                if ((task.kept() || inTeam) && value >= goal && kept < goal) {
                    progress.setValue(key, goal);
                }
                value = Math.max(value, kept);
                value = Math.clamp(value, 0, goal);
                values.add(value);
                all &= value >= goal;
            }
            if (quest.tasks().isEmpty() && quest.hasRewards() && !settled && progress.value(readKey(quest.id())) <= 0) {
                all = false; // a page with a reward and nothing to do: done once it is read (opened in the book), not before
            }
            if (startedAt != null && !all && !settled && !progress.forced(quest.id()) && rules.timeLimit().get().over(server, startedAt)) {
                // the time ran out: what was counted is forgotten, and it waits to be started again
                progress.fail(quest.id());
                failedNow.add(quest.id());
                startedAt = null;
                waiting = true;
                for (int index = 0; index < values.size(); index++) {
                    values.set(index, 0);
                }
                all = values.isEmpty();
            }
            Status status;
            if (progress.forced(quest.id())) {
                status = !quest.hasRewards() || own.claimed(quest.id(), round) ? Status.CLAIMED : Status.COMPLETE;
            } else if (unfound) {
                status = Status.UNFOUND;
            } else if (closed) {
                status = Status.CLOSED;
            } else if (open && waiting) {
                status = Status.WAITING;
            } else if (open && all) {
                status = !quest.hasRewards() || own.claimed(quest.id(), round) ? Status.CLAIMED : Status.COMPLETE;
            } else {
                status = open ? Status.OPEN : Status.LOCKED;
            }
            if (status == Status.CLAIMED && repeat.isPresent() && !quest.hasRewards() && progress.againAt(quest.id()) == null) {
                // nothing to claim: the wait starts (one set done by a command too)
                progress.setAgainAt(quest.id(), repeat.get().next(server), repeat.get().onGameClock());
            }
            if (status.done() && !progress.wasDone(quest.id())) {
                progress.markDone(quest.id());
            }
            int againIn = -1;
            if (repeat.isPresent() && status == Status.CLAIMED && teammatesToClaim) {
                againIn = QuestState.AFTER_TEAMMATES;
            } else if (repeat.isPresent() && status == Status.CLAIMED && progress.againAt(quest.id()) != null) {
                againIn = repeat.get().secondsUntil(server, progress.againAt(quest.id()));
            }
            int limitIn = status == Status.OPEN && startedAt != null ? rules.timeLimit().get().secondsLeft(server, startedAt) : -1;
            states.put(quest.id(), new QuestState(status, List.copyOf(values), againIn, repeat.isPresent() ? own.times(quest.id()) : 0, limitIn,
                    rules.timeLimit().isPresent() ? progress.failures(quest.id()) : 0));
            if (status == Status.OPEN) {
                openNow.add(quest.id());
                for (int index = 0; index < quest.tasks().size(); index++) {
                    if (quest.tasks().get(index) instanceof PlayTasks.Look && values.get(index) < quest.tasks().get(index).goal()) {
                        looks.add(new Watched(quest.id(), index));
                    }
                }
            }
        }
        OPEN.put(player.getUUID(), Set.copyOf(openNow));
        if (!foundNow.isEmpty() || !failedNow.isEmpty()) {
            // told to everyone it is news to: in a team, every member about (what was found or ran out is the team's)
            Teams.Team team = inTeam ? Teams.of(server).teamOf(player.getUUID()) : null;
            for (UUID member : team == null ? List.of(player.getUUID()) : team.members()) {
                if (member.equals(player.getUUID()) || server.getPlayerList().getPlayer(member) != null) {
                    List<Network.Notice> notices = NOTICES.computeIfAbsent(member, id -> new ArrayList<>());
                    foundNow.forEach(id -> notices.add(new Network.Notice(id, Network.Notice.FOUND)));
                    failedNow.forEach(id -> notices.add(new Network.Notice(id, Network.Notice.TIMED_OUT)));
                    DUE.add(member);
                }
            }
        }
        if (looks.isEmpty()) {
            LOOKS.remove(player.getUUID());
        } else {
            LOOKS.put(player.getUUID(), List.copyOf(looks));
        }
        return states;
    }

    /**
     * Whether every member of {@code player}'s team who is here has claimed {@code quest} in {@code round}: a quest that
     * repeats at once opens again for a team only then, so that each has had the reward (one away misses it, as a
     * round of a quest that waits is missed).
     */
    private static boolean teammatesClaimed(ServerPlayer player, Identifier quest, int round) {
        MinecraftServer server = player.level().getServer();
        Teams.Team team = Teams.of(server).teamOf(player.getUUID());
        if (team == null) {
            return true;
        }
        for (UUID member : team.members()) {
            ServerPlayer other = server.getPlayerList().getPlayer(member);
            if (other != null && !progress(other).claimed(quest, round)) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code quest}'s try on a clock has run out: nothing done after counts toward it. */
    private static boolean ranOut(ServerPlayer player, Identifier quest) {
        MinecraftServer server = player.level().getServer();
        BookData.QuestEntry entry = QuestData.book(server).quest(quest);
        Long started = shared(player).startedAt(quest);
        return entry != null && started != null && entry.rules().timeLimit().isPresent() && entry.rules().timeLimit().get().over(server, started);
    }

    /** A task of an open quest, by the quest and its place in the list. */
    private record Watched(Identifier quest, int index) {}

    /** When each player last pressed a nearby task, in the server's ticks. */
    private static final Map<UUID, Long> LOOKED_AROUND = new HashMap<>();

    /** What each player is to be told beside their states: quests found, quests whose time ran out. */
    private static final Map<UUID, List<Network.Notice>> NOTICES = new HashMap<>();

    /** Of each player, the quests open when they were last looked at: what a click or a look counts toward. */
    private static final Map<UUID, Set<Identifier>> OPEN = new HashMap<>();
    /** Of each player, the {@code look} tasks of open quests not done yet: the players to follow the eyes of, each tick. */
    private static final Map<UUID, List<Watched>> LOOKS = new HashMap<>();
    /** How many ticks in a row each player has looked at each such task's thing, by the task's saved name. */
    private static final Map<UUID, Map<String, Integer>> GAZE = new HashMap<>();

    /** Adds one to the kept count of {@code task} of an open quest, up to its goal; looks at the player at the tick's end. */
    private static void count(ServerPlayer player, Identifier quest, Task task, int index, int by) {
        if (ranOut(player, quest)) {
            DUE.add(player.getUUID()); // (it fails as it is looked at; what came after the time is not counted)
            return;
        }
        String key = key(quest, task, index);
        PlayerProgress progress = shared(player);
        int kept = progress.value(key);
        if (kept < task.goal()) {
            progress.setValue(key, Math.min(task.goal(), kept + by));
            DUE.add(player.getUUID());
        }
    }

    /** The open quests of {@code player}'s with a task of this kind, each task passed to {@code then} with its quest and place. */
    private static <T extends Task> void eachOpen(ServerPlayer player, Class<T> kind, TaskAt<T> then) {
        Set<Identifier> open = OPEN.get(player.getUUID());
        if (open == null) {
            states(player);
            open = OPEN.getOrDefault(player.getUUID(), Set.of());
        }
        ServerBook book = QuestData.book(player.level().getServer());
        for (Identifier id : open) {
            BookData.QuestEntry quest = book.quest(id);
            if (quest == null) {
                continue;
            }
            for (int index = 0; index < quest.tasks().size(); index++) {
                if (kind.isInstance(quest.tasks().get(index))) {
                    then.accept(id, kind.cast(quest.tasks().get(index)), index);
                }
            }
        }
    }

    @FunctionalInterface
    private interface TaskAt<T> {
        void accept(Identifier quest, T task, int index);
    }

    /** A right-click on a block, counted once a click (the main hand's turn: the game asks each hand). */
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        BlockState state = player.level().getBlockState(event.getPos());
        ItemStack held = player.getMainHandItem();
        eachOpen(player, PlayTasks.Use.class, (quest, task, index) -> {
            if (task.target().block(state) && (task.holding(held) || task.holding(player.getOffhandItem())) && task.place().holds(player)) {
                count(player, quest, task, index, 1);
            }
        });
    }

    /** A right-click on a creature. */
    public static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Entity target = event.getTarget();
        eachOpen(player, PlayTasks.Use.class, (quest, task, index) -> {
            if (task.target().entity(target) && (task.holding(player.getMainHandItem()) || task.holding(player.getOffhandItem()))
                    && task.place().holds(player)) {
                count(player, quest, task, index, 1);
            }
        });
    }

    /** The eyes of the players with a {@code look} task open: what each looks at, and for how long. */
    public static void followEyes(MinecraftServer server) {
        if (LOOKS.isEmpty()) {
            GAZE.clear();
            return;
        }
        ServerBook book = QuestData.book(server);
        for (Map.Entry<UUID, List<Watched>> entry : List.copyOf(LOOKS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            Map<String, Integer> gaze = GAZE.computeIfAbsent(entry.getKey(), id -> new HashMap<>());
            Set<String> held = new HashSet<>();
            for (Watched watched : entry.getValue()) {
                BookData.QuestEntry quest = book.quest(watched.quest());
                if (quest == null || watched.index() >= quest.tasks().size() || !(quest.tasks().get(watched.index()) instanceof PlayTasks.Look look)) {
                    continue;
                }
                String key = key(watched.quest(), look, watched.index());
                if (!look.place().holds(player) || look.spyglass() && !player.isScoping() || !sees(player, look)) {
                    continue;
                }
                held.add(key);
                int ticks = gaze.merge(key, 1, Integer::sum);
                if (ticks >= look.ticks()) {
                    count(player, watched.quest(), look, watched.index(), 1);
                }
            }
            gaze.keySet().retainAll(held); // a look away starts it again
        }
    }

    /** Whether {@code player} looks at the task's thing: the first block or creature on their line of sight, near enough. */
    public static boolean sees(ServerPlayer player, PlayTasks.Look look) {
        double reach = look.distance();
        HitResult block = player.pick(reach, 1.0F, false);
        double blockDistance = block.getType() == HitResult.Type.MISS ? reach : block.getLocation().distanceTo(player.getEyePosition());
        if (look.target().block().isPresent()) {
            return block instanceof BlockHitResult hit && block.getType() == HitResult.Type.BLOCK
                    && look.target().block(player.level().getBlockState(hit.getBlockPos()));
        }
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(reach));
        AABB around = player.getBoundingBox().expandTowards(player.getViewVector(1.0F).scale(reach)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, around, entity -> !entity.isSpectator() && entity.isPickable(),
                blockDistance * blockDistance);
        return hit != null && look.target().entity(hit.getEntity());
    }

    /** A player gone to another dimension is looked at on the next tick (a place task may be done there). */
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DUE.add(player.getUUID());
        }
    }

    /** Works out where {@code player} stands and tells them what changed since they were last told. */
    public static Map<Identifier, QuestState> look(ServerPlayer player) {
        Map<Identifier, QuestState> now = states(player);
        UUID id = player.getUUID();
        Set<Identifier> announced = ANNOUNCED.remove(id);
        List<Network.Notice> notices = NOTICES.remove(id);
        Map<Identifier, QuestState> before = TOLD.get(id);
        if (before != null) {
            working(player, before, now);
        }
        if (!Network.reaches(player)) {
            return now;
        }
        TOLD.put(id, now);
        if (before == null) {
            PlayerProgress progress = progress(player);
            boolean intro = !progress.introSeen() && !now.isEmpty();
            if (intro) {
                progress.sawIntro();
            }
            Network.send(player, new Network.State(true, intro, now, List.of(), notices == null ? List.of() : notices));
            return now;
        }
        Network.State news = news(QuestData.book(player.level().getServer()), before, now, announced == null ? Set.of() : announced);
        if (notices != null) {
            news = new Network.State(false, false, news.states(), news.done(), notices);
        }
        if (!news.states().isEmpty() || !news.notices().isEmpty()) {
            Network.send(player, news);
        }
        return now;
    }

    /**
     * What to tell a player who was told {@code before} and now stands at {@code now}: the quests whose state changed,
     * and those done since, each with those of its own advancements among {@code announced}: the ones that showed the
     * game's own toast in the same moment.
     */
    public static Network.State news(ServerBook book, Map<Identifier, QuestState> before, Map<Identifier, QuestState> now,
            Set<Identifier> announced) {
        Map<Identifier, QuestState> changed = new LinkedHashMap<>();
        List<Network.Done> done = new ArrayList<>();
        for (Map.Entry<Identifier, QuestState> entry : now.entrySet()) {
            QuestState was = before.get(entry.getKey());
            if (entry.getValue().equals(was)) {
                continue;
            }
            changed.put(entry.getKey(), entry.getValue());
            if (entry.getValue().status().done() && (was == null || !was.status().done())) {
                done.add(new Network.Done(entry.getKey(), book.announcing(entry.getKey(), announced)));
            }
        }
        return new Network.State(false, false, changed, done, List.of());
    }

    /**
     * In a team, the quest {@code player} last moved on (a task of it counted further): their teammates' books show
     * their face on it. Told to the team when it changes.
     */
    private static void working(ServerPlayer player, Map<Identifier, QuestState> before, Map<Identifier, QuestState> now) {
        Teams teams = Teams.of(player.level().getServer());
        if (teams.teamOf(player.getUUID()) == null) {
            return;
        }
        Identifier moved = movedOn(before, now);
        if (moved != null && teams.work(player.getUUID(), moved)) {
            TeamTalk.showTeam(player);
        }
    }

    /**
     * Of the quests whose tasks counted further between {@code before} and {@code now}, the one the player is on: an
     * open one if any (a thing picked up may count for quests not open yet too), else the first; null if none moved.
     */
    public static @Nullable Identifier movedOn(Map<Identifier, QuestState> before, Map<Identifier, QuestState> now) {
        Identifier first = null;
        for (Map.Entry<Identifier, QuestState> entry : now.entrySet()) {
            QuestState was = before.get(entry.getKey());
            if (was == null || was.values().size() != entry.getValue().values().size()) {
                continue;
            }
            int then = was.values().stream().mapToInt(Integer::intValue).sum();
            int after = entry.getValue().values().stream().mapToInt(Integer::intValue).sum();
            if (after > then) {
                if (entry.getValue().status() == Status.OPEN || entry.getValue().status().done() && !was.status().done()) {
                    return entry.getKey();
                }
                if (first == null) {
                    first = entry.getKey();
                }
            }
        }
        return first;
    }

    /**
     * {@code player} pressed the button of a quest that waits for them ({@link Status#WAITING}): its branch is picked
     * (the others of it close), its clock starts. Only of a quest that waits, as the server has it.
     */
    public static boolean start(ServerPlayer player, Identifier quest, int generation) {
        if (generation != QuestData.generation() || !player.isAlive()) {
            return false;
        }
        MinecraftServer server = player.level().getServer();
        BookData.QuestEntry entry = QuestData.book(server).quest(quest);
        QuestState state = states(player).get(quest);
        if (entry == null || state == null || state.status() != Status.WAITING) {
            return false;
        }
        PlayerProgress progress = shared(player);
        entry.rules().branch().ifPresent(branch -> pick(QuestData.book(player.level().getServer()), progress, branch, quest));
        if (entry.rules().timeLimit().isPresent() && progress.startedAt(quest) == null) {
            progress.start(quest, TimeLimit.now(server));
        }
        // a team's members are all looked at (the branch is the team's), and told of a clock started for them all
        Teams.Team team = Teams.of(server).teamOf(player.getUUID());
        if (team != null) {
            for (UUID member : team.members()) {
                DUE.add(member);
                if (!member.equals(player.getUUID()) && entry.rules().timeLimit().isPresent() && server.getPlayerList().getPlayer(member) != null) {
                    NOTICES.computeIfAbsent(member, id -> new ArrayList<>()).add(new Network.Notice(quest, Network.Notice.STARTED));
                }
            }
        }
        look(player);
        return true;
    }

    /**
     * Gives {@code player} the reward of {@code quest}, or of every quest whose reward waits: only of a quest that is
     * done and not claimed yet, as the server has it. The claim is written down before anything is given.
     * Returns how many quests were claimed.
     */
    public static int claim(ServerPlayer player, Optional<Identifier> quest) {
        return claim(player, quest, -1);
    }

    /**
     * As {@link #claim(ServerPlayer, Optional)}; {@code choice}: of a quest with rewards to choose from, the place of the
     * one chosen in that list. Such a quest is claimed only so, never by a claim of every reward waiting.
     */
    public static int claim(ServerPlayer player, Optional<Identifier> quest, int choice) {
        if (!player.isAlive()) {
            return 0; // (what a dead player is given is lost: the claim waits for them)
        }
        ServerBook book = QuestData.book(player.level().getServer());
        PlayerProgress progress = progress(player);
        PlayerProgress shared = shared(player);
        if (quest.isPresent() && (book.quest(quest.get()) == null || progress.claimed(quest.get(), shared.round(quest.get())))) {
            return 0; // before the whole book is gone through
        }
        Map<Identifier, QuestState> states = states(player);
        int claimed = 0;
        for (Identifier id : quest.map(List::of).orElseGet(() -> List.copyOf(states.keySet()))) {
            QuestState state = states.get(id);
            if (state == null || state.status() != Status.COMPLETE) {
                continue;
            }
            BookData.QuestEntry entry = book.quest(id);
            List<Reward> given = new ArrayList<>(entry.rewards());
            if (!entry.chooseOne().isEmpty()) {
                if (quest.isEmpty() || choice < 0 || choice >= entry.chooseOne().size()) {
                    continue; // one is to be chosen, on the quest's page
                }
                given.add(entry.chooseOne().get(choice));
                progress.choose(id, choice);
            }
            progress.claim(id, shared.round(id));
            if (entry.repeat().isPresent() && shared.againAt(id) == null) {
                // the first of a team to claim starts the wait: the next round opens for all at once
                shared.setAgainAt(id, entry.repeat().get().next(player.level().getServer()), entry.repeat().get().onGameClock());
            }
            for (Reward reward : given) {
                try {
                    reward.grant(player);
                } catch (RuntimeException e) {
                    NookQuests.LOGGER.error("A reward of quest {} could not be given to {}", id, player.getGameProfile().name(), e);
                }
            }
            claimed++;
        }
        if (claimed > 0) {
            look(player);
        }
        return claimed;
    }

    /**
     * The player pressed the line of task {@code index} of {@code quest} in the book: ticks it if it is a box (or does
     * whatever that kind of task does at a press), if the quest is open and the task not done yet.
     */
    /**
     * A press from a player's book: let go if the server has made a new book since (a reload), where the task at that
     * place may be another one.
     */
    public static boolean press(ServerPlayer player, Identifier quest, int index, int generation) {
        return generation == QuestData.generation() && press(player, quest, index);
    }

    public static boolean press(ServerPlayer player, Identifier quest, int index) {
        if (!player.isAlive()) {
            return false;
        }
        ServerBook book = QuestData.book(player.level().getServer());
        BookData.QuestEntry entry = book.quest(quest);
        if (entry != null && index == Network.Press.READ && entry.tasks().isEmpty()) {
            // its page was opened: a quest of nothing to do is done
            QuestState state = states(player).get(quest);
            if (state == null || state.status() != Status.OPEN || shared(player).value(readKey(quest)) > 0) {
                return false;
            }
            shared(player).setValue(readKey(quest), 1);
            look(player);
            return true;
        }
        if (entry == null || index < 0 || index >= entry.tasks().size() || !entry.tasks().get(index).byHand()) {
            return false;
        }
        QuestState state = states(player).get(quest);
        Task task = entry.tasks().get(index);
        if (state == null || state.status() != Status.OPEN || state.values().get(index) >= task.goal()) {
            return false;
        }
        if (ranOut(player, quest)) {
            look(player); // (nothing handed in or ticked after the time counts: it fails)
            return false;
        }
        String key = key(quest, task, index);
        int value;
        if (task instanceof PlayTasks.Nearby nearby) {
            // a look around, a few thousand blocks: once a half second, whatever a client sends
            long now = player.level().getServer().getTickCount();
            Long last = LOOKED_AROUND.get(player.getUUID());
            if (last != null && now - last < 10) {
                return false;
            }
            LOOKED_AROUND.put(player.getUUID(), now);
            int[] found = nearby.count(player);
            if (!nearby.all(found)) {
                // what was found, under the task's line in the book (the chat lies under the book)
                Network.send(player, new Network.Checked(quest, index, nearby.report(found)));
                return false;
            }
            value = nearby.goal();
        } else {
            value = task.pressed(player, shared(player).value(key));
        }
        if (value < 0) {
            return false;
        }
        shared(player).setValue(key, value);
        look(player);
        return true;
    }

    /**
     * Forgets what the mod kept of {@code quest} for {@code player} (of every quest, with none named), and takes back
     * the advancements made for quests ({@link #madeForAQuest}); a mod's own advancements stay, and the game's.
     */
    public static void reset(ServerPlayer player, Optional<Identifier> quest) {
        MinecraftServer server = player.level().getServer();
        ServerBook book = QuestData.book(server);
        PlayerProgress progress = progress(player);
        PlayerProgress shared = shared(player);
        // in a team the quest starts over for all: a round on from the one claimed, so that every member - those away
        // too - may claim it again once it is done, and none claims twice the round they had
        boolean inTeam = shared != progress;
        List<Identifier> ids = quest.map(List::of).orElseGet(() -> List.copyOf(book.questIds()));
        Map<Identifier, Integer> nextRounds = new HashMap<>();
        if (inTeam) {
            for (Identifier id : ids) {
                if (shared.wasDone(id) || shared.forced(id) || shared.round(id) > 0) {
                    nextRounds.put(id, shared.round(id) + 1);
                }
            }
        }
        if (quest.isEmpty()) {
            progress.resetAll(false);
            shared.resetAll(true); // (a team's: the reset of one member is the team's)
        }
        for (Identifier id : ids) {
            progress.reset(id, false);
            shared.reset(id, true);
            if (nextRounds.containsKey(id)) {
                shared.setRound(id, nextRounds.get(id));
            }
            BookData.QuestEntry entry = book.quest(id);
            if (entry == null) {
                continue;
            }
            for (Task task : entry.tasks()) {
                if (!(task instanceof Tasks.OfAdvancement of)) {
                    continue;
                }
                AdvancementHolder holder = server.getAdvancements().get(of.advancement());
                if (holder == null || !madeForAQuest(holder)) {
                    continue;
                }
                AdvancementProgress earned = player.getAdvancements().getOrStartProgress(holder);
                List<String> criteria = new ArrayList<>();
                earned.getCompletedCriteria().forEach(criteria::add);
                criteria.forEach(criterion -> player.getAdvancements().revoke(holder, criterion));
            }
        }
        look(player);
    }

    /**
     * Whether an advancement is one made for a quest, which a reset may take back: no display, and under
     * {@code quest/} in its namespace (WRITING_QUESTS.md's place for them). Having no display is not enough: the
     * game's recipe advancements have none, nor have the flags other mods keep as advancements.
     */
    public static boolean madeForAQuest(AdvancementHolder advancement) {
        return advancement.value().display().isEmpty() && advancement.id().getPath().startsWith("quest/");
    }

    /** The watched advancements that announced themselves since {@code player} was last looked at. */
    public static Set<Identifier> announced(ServerPlayer player) {
        return Set.copyOf(ANNOUNCED.getOrDefault(player.getUUID(), Set.of()));
    }

    /**
     * Whether the server listens to another ask of {@code player}'s this tick: {@link #ASKS_A_TICK} of them, more than
     * a hand can send, so a client made to flood the server has the book gone through that many times a tick and no more.
     */
    public static boolean mayAsk(ServerPlayer player) {
        return ASKED.merge(player.getUUID(), 1, Integer::sum) <= ASKS_A_TICK;
    }

    /** Sets {@code quest} done for {@code player}, whatever its tasks say (an operator's doing). */
    public static boolean complete(ServerPlayer player, Identifier quest) {
        if (QuestData.book(player.level().getServer()).quest(quest) == null) {
            return false;
        }
        PlayerProgress shared = shared(player);
        shared.force(quest);
        // a road set done is the road taken: the others of its branch close
        ServerBook book = QuestData.book(player.level().getServer());
        book.quest(quest).rules().branch().ifPresent(branch -> pick(book, shared, branch, quest));
        look(player);
        return true;
    }

    /** The server's data went out to a player joining, or to everyone after a reload: the book goes with it. */
    public static void onSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) {
            QuestData.changed(); // a reload is through: the server has its new advancements
            QuestData.book(event.getPlayerList().getServer()); // worked out now, its log lines with the reload's, players or none
        }
        event.getRelevantPlayers().forEach(player -> {
            TOLD.remove(player.getUUID());
            sendBook(player);
            DUE.add(player.getUUID());
        });
    }

    public static void onAdvancement(AdvancementEvent.AdvancementProgressEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().getServer() == null) {
            return;
        }
        AdvancementHolder advancement = event.getAdvancement();
        if (!QuestData.book(player.level().getServer()).watches(advancement.id())) {
            return;
        }
        DUE.add(player.getUUID());
        if (event.getProgressType() == AdvancementEvent.AdvancementProgressEvent.ProgressType.GRANT && event.getAdvancementProgress().isDone()
                && advancement.value().display().map(display -> display.showToast()).orElse(false)) {
            ANNOUNCED.computeIfAbsent(player.getUUID(), id -> new HashSet<>()).add(advancement.id());
        }
    }

    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ASKED.clear();
        followEyes(server);
        boolean everyone = server.getTickCount() % 20 == 0;
        if (!everyone && DUE.isEmpty()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (everyone || DUE.contains(player.getUUID())) {
                look(player);
            }
        }
        DUE.clear();
    }

    /** An item picked up is looked at on the next tick, not only at the next second: it may be thrown again at once. */
    public static void onPickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer player) {
            DUE.add(player.getUUID());
        }
    }

    /** So is an item crafted. */
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DUE.add(player.getUUID());
        }
    }

    private static void sendBook(ServerPlayer player) {
        ServerConfig.Features on = ServerConfig.features();
        Network.send(player, new Network.Book(QuestData.book(player.level().getServer()).data(), QuestData.generation(), on.editor(),
                on.editor() && on.notes()));
        QuestNotes.send(player);
    }

    /** A player's rank changed (made an operator, or no longer): the book again, with the notes they may see now. */
    public static void onPermissionsChanged(net.neoforged.neoforge.event.entity.player.PermissionsChangedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.level().getServer().execute(() -> sendBook(player)); // (after the change: the event comes before it)
        }
    }

    /** The book changed without a reload (the editor): every player is sent it again, and looked at. */
    public static void resendBook(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendBook(player);
            retell(player); // (a new book drops what the player's book knew of where they stand)
        }
    }

    /** {@code player} is told all of where they stand on the next tick, as at joining (no toasts for what it brings). */
    public static void retell(ServerPlayer player) {
        TOLD.remove(player.getUUID());
        DUE.add(player.getUUID());
    }

    /** Whether {@code player} is looked at on the next tick. */
    public static boolean due(UUID player) {
        return DUE.contains(player);
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    public static void forget(UUID player) {
        OPEN.remove(player);
        NOTICES.remove(player);
        LOOKED_AROUND.remove(player);
        LOOKS.remove(player);
        GAZE.remove(player);
        TOLD.remove(player);
        ANNOUNCED.remove(player);
        DUE.remove(player);
        ASKED.remove(player);
    }

    public static void clear() {
        OPEN.clear();
        NOTICES.clear();
        LOOKED_AROUND.clear();
        LOOKS.clear();
        GAZE.clear();
        TOLD.clear();
        ANNOUNCED.clear();
        DUE.clear();
        ASKED.clear();
    }
}
