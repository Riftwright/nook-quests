package dev.nookquests.progress;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookquests.NookQuests;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jspecify.annotations.Nullable;

/**
 * What the mod itself keeps of a way through the book, saved with the player and kept through death - or with a team
 * ({@link Teams}), which keeps one of these for all its members.
 *
 * <p>Two parts. <b>Shared</b>, the team's when the player is in one: the values of the tasks whose record no one else
 * keeps (items once held, a box ticked; an advancement's is the game's own), the figures since_open tasks count from,
 * the quests an operator set done, of quests that repeat, which round each is in and when the next opens, of quests on
 * a clock when each was started and how often it ran out, the quest picked of each branch, the quests found.
 * <b>Own</b>, always the player's: which quests' rewards they claimed (and in which round), what they chose, and
 * whether they have been told of the book. A player's own record holds both parts; a team's uses the shared one.
 *
 * <p>Saved under snake_case keys, every one optional: a field added later reads older saves, and a save with fields
 * this version does not know keeps loading. {@code task_values} is a number a task, not a flag, and {@code claims} a
 * count a quest. A 1.1.0 save has no {@code claimed_round}: a quest it claimed was claimed in round 0, its only one.
 */
public final class PlayerProgress {
    public static final MapCodec<PlayerProgress> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("task_values", Map.of()).forGetter(p -> p.values),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("claims", Map.of()).forGetter(p -> p.claims),
            Identifier.CODEC.listOf().optionalFieldOf("forced", List.of()).forGetter(p -> List.copyOf(p.forced)),
            Codec.BOOL.optionalFieldOf("intro_seen", false).forGetter(p -> p.introSeen),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("task_bases", Map.of()).forGetter(p -> p.bases),
            Codec.unboundedMap(Identifier.CODEC, Codec.LONG).optionalFieldOf("again_at", Map.of()).forGetter(p -> p.againAt),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("rounds", Map.of()).forGetter(p -> p.rounds),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("claimed_round", Map.of()).forGetter(p -> p.claimedRound),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("chosen", Map.of()).forGetter(p -> p.chosen),
            Codec.unboundedMap(Identifier.CODEC, Codec.LONG).optionalFieldOf("started_at", Map.of()).forGetter(p -> p.startedAt),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("failures", Map.of()).forGetter(p -> p.failures),
            Codec.unboundedMap(Identifier.CODEC, Identifier.CODEC).optionalFieldOf("branches", Map.of()).forGetter(p -> p.branches),
            Identifier.CODEC.listOf().optionalFieldOf("found", List.of()).forGetter(p -> List.copyOf(p.found)),
            Identifier.CODEC.listOf().optionalFieldOf("done", List.of()).forGetter(p -> List.copyOf(p.done)),
            Identifier.CODEC.listOf().optionalFieldOf("again_on_game_clock", List.of()).forGetter(p -> List.copyOf(p.againOnGameClock))
    ).apply(i, PlayerProgress::new));

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, NookQuests.MODID);
    public static final Supplier<AttachmentType<PlayerProgress>> TYPE = ATTACHMENT_TYPES.register("progress",
            () -> AttachmentType.builder(PlayerProgress::new).serialize(CODEC).copyOnDeath().build());

    // ---- shared
    /** By {@code <quest id>#<the task's id, or its place in the list>}. */
    private final Map<String, Integer> values;
    /** By the same names as {@link #values} (and the player's id after them, in a team): a statistic's figure when its quest opened. */
    private final Map<String, Long> bases;
    private final Set<Identifier> forced;
    /** Of a quest that repeats, claimed this round, when the next round opens (on its repeat's clock: Repeat.now). */
    private final Map<Identifier, Long> againAt;
    /** Of a quest that repeats, which round it is in: 0, the first, unless it has opened again. */
    private final Map<Identifier, Integer> rounds;
    /** Of a quest with a time limit, started, when (on the overworld's clock: TimeLimit.now). */
    private final Map<Identifier, Long> startedAt;
    /** Of a quest with a time limit, how many times it ran out. */
    private final Map<Identifier, Integer> failures;
    /** Of each branch, the quest picked. */
    private final Map<Identifier, Identifier> branches;
    /** The quests with a place to appear at that have been found. */
    private final Set<Identifier> found;
    /**
     * The quests done (this round): they stay done whatever rule is switched on, or field added, after (a time limit,
     * a branch, a place to appear at), so a chain already walked does not stop again.
     */
    private final Set<Identifier> done;
    /**
     * Of the {@link #againAt} times, those on the world's clock (ticks) rather than real time (milliseconds): a repeat
     * changed from one clock to the other while it waits is set again, not read on the wrong clock.
     */
    private final Set<Identifier> againOnGameClock;

    // ---- own
    private final Map<Identifier, Integer> claims;
    /** Of each quest claimed, the round it was last claimed in. */
    private final Map<Identifier, Integer> claimedRound;
    /** Of a quest with rewards to choose from, the place in that list of the one last chosen. */
    private final Map<Identifier, Integer> chosen;
    private boolean introSeen;

    public PlayerProgress() {
        this(Map.of(), Map.of(), List.of(), false, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), List.of(),
                List.of());
    }

    private PlayerProgress(Map<String, Integer> values, Map<Identifier, Integer> claims, List<Identifier> forced, boolean introSeen,
            Map<String, Long> bases, Map<Identifier, Long> againAt, Map<Identifier, Integer> rounds, Map<Identifier, Integer> claimedRound,
            Map<Identifier, Integer> chosen, Map<Identifier, Long> startedAt, Map<Identifier, Integer> failures,
            Map<Identifier, Identifier> branches, List<Identifier> found, List<Identifier> done, List<Identifier> againOnGameClock) {
        this.done = new HashSet<>(done);
        this.againOnGameClock = new HashSet<>(againOnGameClock);
        this.startedAt = new HashMap<>(startedAt);
        this.failures = new HashMap<>(failures);
        this.branches = new HashMap<>(branches);
        this.found = new HashSet<>(found);
        this.values = new HashMap<>(values);
        this.claims = new HashMap<>(claims);
        this.forced = new HashSet<>(forced);
        this.introSeen = introSeen;
        this.bases = new HashMap<>(bases);
        this.againAt = new HashMap<>(againAt);
        this.rounds = new HashMap<>(rounds);
        this.claimedRound = new HashMap<>(claimedRound);
        this.chosen = new HashMap<>(chosen);
    }

    // ---- shared

    /** The figure a task counts from, set the first time it is asked for with {@code now}. */
    public long base(String task, long now) {
        return this.bases.computeIfAbsent(task, key -> now);
    }

    public int value(String task) {
        return this.values.getOrDefault(task, 0);
    }

    public void setValue(String task, int value) {
        this.values.put(task, value);
    }

    public boolean forced(Identifier quest) {
        return this.forced.contains(quest);
    }

    public void force(Identifier quest) {
        this.forced.add(quest);
    }

    public int round(Identifier quest) {
        return this.rounds.getOrDefault(quest, 0);
    }

    /** Sets the round {@code quest} is in (a team's reset starts it over a round on: Tracker.reset). */
    public void setRound(Identifier quest, int round) {
        this.rounds.put(quest, round);
    }

    public @Nullable Long againAt(Identifier quest) {
        return this.againAt.get(quest);
    }

    /** Sets when {@code quest} opens again: {@code at} on the world's clock ({@code onGameClock}) or in real time. */
    public void setAgainAt(Identifier quest, long at, boolean onGameClock) {
        this.againAt.put(quest, at);
        if (onGameClock) {
            this.againOnGameClock.add(quest);
        } else {
            this.againOnGameClock.remove(quest);
        }
    }

    /** Whether the time {@code quest} opens again at is on the world's clock. */
    public boolean againOnGameClock(Identifier quest) {
        return this.againOnGameClock.contains(quest);
    }

    /** Opens the next round of {@code quest}: what its tasks kept is forgotten, and claims so far were last round's. */
    public void again(Identifier quest) {
        forgetTasks(quest);
        this.forced.remove(quest);
        this.againAt.remove(quest);
        this.againOnGameClock.remove(quest);
        this.startedAt.remove(quest);
        this.done.remove(quest);
        this.rounds.merge(quest, 1, Integer::sum);
    }

    /** Whether {@code quest} was found done (this round). */
    public boolean wasDone(Identifier quest) {
        return this.done.contains(quest);
    }

    public void markDone(Identifier quest) {
        this.done.add(quest);
    }

    public @Nullable Long startedAt(Identifier quest) {
        return this.startedAt.get(quest);
    }

    public void start(Identifier quest, long at) {
        this.startedAt.put(quest, at);
    }

    /** Forgets that {@code quest} was started: its time limit is no longer on (switched off, or taken out of its file). */
    public void unstart(Identifier quest) {
        this.startedAt.remove(quest);
    }

    /** {@code quest}'s time ran out: what its tasks counted is forgotten, and it waits to be started again. */
    public void fail(Identifier quest) {
        forgetTasks(quest);
        this.startedAt.remove(quest);
        this.failures.merge(quest, 1, Integer::sum);
    }

    public int failures(Identifier quest) {
        return this.failures.getOrDefault(quest, 0);
    }

    /** The quest picked of {@code branch}, or null: none yet. */
    public @Nullable Identifier picked(Identifier branch) {
        return this.branches.get(branch);
    }

    public void pick(Identifier branch, Identifier quest) {
        this.branches.putIfAbsent(branch, quest);
    }

    /** Forgets which quest of {@code branch} was picked: that one is no longer in the book. */
    public void unpick(Identifier branch) {
        this.branches.remove(branch);
    }

    public boolean found(Identifier quest) {
        return this.found.contains(quest);
    }

    public void find(Identifier quest) {
        this.found.add(quest);
    }

    private void forgetTasks(Identifier quest) {
        String prefix = quest + "#";
        this.values.keySet().removeIf(key -> key.startsWith(prefix));
        this.bases.keySet().removeIf(key -> key.startsWith(prefix));
    }

    /** What a team knows of its quests that a joiner's record is taken in by ({@link #takeIn}). */
    public interface Joining {
        /** The branch {@code quest} is a road of, or null. */
        @Nullable Identifier branchOf(Identifier quest);

        /** Whether a try at {@code quest} started at {@code startedAt} has run out of time. */
        boolean expired(Identifier quest, long startedAt);

        /** Whether {@code quest} may be done again: only then is a later round further on (else a reset made it). */
        default boolean repeats(Identifier quest) {
            return true;
        }
    }

    /**
     * Takes in {@code other}'s shared part, as {@code joiner} joining a team brings what they did: each task's value the
     * larger, a quest set done if either is. Only what belongs where the team stands comes in: of a quest the team is
     * in a later round of, nothing (it is another round's); of one the joiner is further on in, the team moves on to
     * their round, forgetting its own; of a road the team did not take, nothing (it is closed for the team); of a try
     * on a clock that has run out, nothing. The figures since_open tasks count from become the joiner's own in the team.
     */
    public void takeIn(PlayerProgress other, UUID joiner, Joining rules) {
        other.branches.forEach((branch, road) -> {
            Identifier taken = this.branches.get(branch); // (a branch the team picked stays the team's pick, unless that road is gone from the book)
            if (taken == null || !branch.equals(rules.branchOf(taken)) && branch.equals(rules.branchOf(road))) {
                this.branches.put(branch, road);
            }
        });
        this.found.addAll(other.found);
        other.failures.forEach((quest, count) -> this.failures.merge(quest, count, Math::max));
        Set<Identifier> quests = new HashSet<>();
        other.values.keySet().forEach(key -> quests.add(questOf(key)));
        other.bases.keySet().forEach(key -> quests.add(questOf(key)));
        quests.addAll(other.forced);
        quests.addAll(other.startedAt.keySet());
        quests.addAll(other.done);
        quests.addAll(other.rounds.keySet());
        quests.remove(null);
        for (Identifier quest : quests) {
            int theirs = other.round(quest);
            int ours = round(quest);
            if (theirs != ours && !rules.repeats(quest)) {
                // a round of a quest that is done once only says it was reset in a team: the same quest all the same,
                // and whoever has had its reward has had it
                if (other.claimed(quest, theirs)) {
                    other.claimedRound.put(quest, ours);
                }
                theirs = ours;
            }
            if (theirs < ours) {
                continue;
            }
            if (theirs > ours) {
                forgetTasks(quest);
                this.forced.remove(quest);
                this.startedAt.remove(quest);
                this.done.remove(quest);
                this.rounds.put(quest, theirs);
                Long at = other.againAt.get(quest);
                if (at != null) {
                    setAgainAt(quest, at, other.againOnGameClock.contains(quest));
                } else {
                    this.againAt.remove(quest);
                    this.againOnGameClock.remove(quest);
                }
            }
            Identifier branch = rules.branchOf(quest);
            Identifier picked = branch == null ? null : this.branches.get(branch);
            if (picked != null && !picked.equals(quest) && branch.equals(rules.branchOf(picked))) {
                continue;
            }
            Long started = other.startedAt.get(quest);
            if (started != null && rules.expired(quest, started)) {
                continue;
            }
            String prefix = quest + "#";
            other.values.forEach((key, value) -> {
                if (key.startsWith(prefix)) {
                    this.values.merge(key, value, Math::max);
                }
            });
            String mine = "@" + joiner;
            other.bases.forEach((key, base) -> {
                if (key.startsWith(prefix)) {
                    int at = key.lastIndexOf('@');
                    if (at < 0) {
                        this.bases.putIfAbsent(key + mine, base);
                    } else if (key.endsWith(mine)) {
                        this.bases.putIfAbsent(key, base);
                    }
                }
            });
            if (other.forced.contains(quest)) {
                this.forced.add(quest);
            }
            if (started != null) {
                this.startedAt.putIfAbsent(quest, started);
            }
            if (other.done.contains(quest)) {
                this.done.add(quest);
            }
        }
    }

    /** The quest a task's saved name ({@code <quest>#<task>}) is of; null for a name of no quest. */
    private static @Nullable Identifier questOf(String key) {
        int hash = key.indexOf('#');
        return hash < 0 ? null : Identifier.tryParse(key.substring(0, hash));
    }

    /**
     * Renames the figures since_open tasks count from for {@code player} going into a team ({@code inTeam}: each
     * member's own, {@code <task>@<uuid>}) or out of one (their own names again; the other members' are let go):
     * a statistic counted halfway keeps counting where it stood.
     */
    public void renameBases(UUID player, boolean inTeam) {
        String mine = "@" + player;
        Map<String, Long> renamed = new HashMap<>();
        this.bases.forEach((key, base) -> {
            int at = key.lastIndexOf('@');
            if (inTeam) {
                if (at < 0) {
                    renamed.put(key + mine, base);
                } else if (key.endsWith(mine)) {
                    renamed.put(key, base);
                }
            } else if (at < 0) {
                renamed.put(key, base);
            } else if (key.endsWith(mine)) {
                renamed.put(key.substring(0, at), base);
            }
        });
        this.bases.clear();
        this.bases.putAll(renamed);
    }

    /** A copy of the shared part alone, for a player leaving a team: they keep where the team stood. */
    public PlayerProgress sharedCopy() {
        PlayerProgress copy = new PlayerProgress();
        copy.setShared(this);
        return copy;
    }

    /** Puts {@code shared}'s shared part in place of this one's (this one's own part stays). */
    public void setShared(PlayerProgress shared) {
        this.values.clear();
        this.bases.clear();
        this.forced.clear();
        this.againAt.clear();
        this.rounds.clear();
        this.startedAt.clear();
        this.failures.clear();
        this.branches.clear();
        this.found.clear();
        this.done.clear();
        this.values.putAll(shared.values);
        this.bases.putAll(shared.bases);
        this.forced.addAll(shared.forced);
        this.againAt.putAll(shared.againAt);
        this.againOnGameClock.clear();
        this.againOnGameClock.addAll(shared.againOnGameClock);
        this.rounds.putAll(shared.rounds);
        this.startedAt.putAll(shared.startedAt);
        this.failures.putAll(shared.failures);
        this.branches.putAll(shared.branches);
        this.found.addAll(shared.found);
        this.done.addAll(shared.done);
    }

    // ---- own

    /** Whether {@code quest}'s reward was claimed in {@code round}. */
    public boolean claimed(Identifier quest, int round) {
        return this.claims.getOrDefault(quest, 0) > 0 && this.claimedRound.getOrDefault(quest, 0) == round;
    }

    public void claim(Identifier quest, int round) {
        this.claims.merge(quest, 1, Integer::sum);
        this.claimedRound.put(quest, round);
    }

    /** How many times {@code quest} has been claimed, all rounds. */
    public int times(Identifier quest) {
        return this.claims.getOrDefault(quest, 0);
    }

    public void choose(Identifier quest, int index) {
        this.chosen.put(quest, index);
    }

    public int chosen(Identifier quest) {
        return this.chosen.getOrDefault(quest, -1);
    }

    public boolean introSeen() {
        return this.introSeen;
    }

    public void sawIntro() {
        this.introSeen = true;
    }

    // ---- both

    /** Forgets everything kept of {@code quest}: of the shared part ({@code shared}) or the own. */
    public void reset(Identifier quest, boolean shared) {
        if (shared) {
            forgetTasks(quest);
            this.forced.remove(quest);
            this.againAt.remove(quest);
            this.againOnGameClock.remove(quest);
            this.rounds.remove(quest);
            this.startedAt.remove(quest);
            this.failures.remove(quest);
            this.branches.values().removeIf(quest::equals); // its branch may be picked again
            this.found.remove(quest);
            this.done.remove(quest);
        } else {
            this.claims.remove(quest);
            this.claimedRound.remove(quest);
            this.chosen.remove(quest);
        }
    }

    /** Forgets everything kept of every quest, of the shared part or the own (the first-look hint stays seen). */
    public void resetAll(boolean shared) {
        if (shared) {
            this.values.clear();
            this.bases.clear();
            this.forced.clear();
            this.againAt.clear();
            this.againOnGameClock.clear();
            this.rounds.clear();
            this.startedAt.clear();
            this.failures.clear();
            this.branches.clear();
            this.found.clear();
            this.done.clear();
        } else {
            this.claims.clear();
            this.claimedRound.clear();
            this.chosen.clear();
        }
    }
}
