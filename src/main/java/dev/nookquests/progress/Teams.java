package dev.nookquests.progress;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookquests.NookQuests;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * The quest teams of a world: a player makes one in the book and invites others by name; one who accepts shares the
 * team's progress (the shared part of a {@link PlayerProgress}: a quest done by any member is done for all), and
 * claims their own rewards. Kept with the world ({@code data/nookquests_teams.dat}).
 *
 * <p>Invites are not kept: they last while the server runs. A player is in one team at most. The first member is the
 * leader (it only decides whose name the team goes by); when the leader leaves, the next member leads.
 */
public final class Teams extends SavedData {
    /** One team: its members in the order they joined, their names as last seen, and what they did together. */
    public static final class Team {
        static final Codec<Team> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(t -> t.id),
                UUIDUtil.STRING_CODEC.listOf().fieldOf("members").forGetter(t -> List.copyOf(t.members)),
                Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING).optionalFieldOf("names", Map.of()).forGetter(t -> t.names),
                PlayerProgress.CODEC.fieldOf("progress").forGetter(t -> t.progress)
        ).apply(i, Team::new));

        final UUID id;
        final List<UUID> members;
        final Map<UUID, String> names;
        final PlayerProgress progress;

        Team(UUID id, List<UUID> members, Map<UUID, String> names, PlayerProgress progress) {
            this.id = id;
            this.members = new ArrayList<>(members);
            this.names = new HashMap<>(names);
            this.progress = progress;
        }

        public UUID id() {
            return this.id;
        }

        public List<UUID> members() {
            return List.copyOf(this.members);
        }

        public UUID leader() {
            return this.members.getFirst();
        }

        public String name(UUID member) {
            return this.names.getOrDefault(member, "?");
        }

        public PlayerProgress progress() {
            return this.progress;
        }
    }

    public static final Codec<Teams> CODEC = Team.CODEC.listOf().fieldOf("teams").codec().xmap(Teams::new, teams -> List.copyOf(teams.byId.values()));
    static final SavedDataType<Teams> TYPE = new SavedDataType<>(NookQuests.id("teams"), Teams::new, CODEC);

    private final Map<UUID, Team> byId = new LinkedHashMap<>();
    private final Map<UUID, Team> byMember = new HashMap<>();
    /** Of each player invited, the teams that invited them, in the order they did. */
    private final Map<UUID, Set<UUID>> invites = new HashMap<>();
    /** The names of the players invited, as they were when invited (they may be away now). */
    private final Map<UUID, String> invitedNames = new HashMap<>();
    /** Of each player in a team, the quest they last moved on, while the server runs: their teammates' books show it. */
    private final Map<UUID, Identifier> working = new HashMap<>();

    /** Sets the quest {@code player} last moved on; whether that is news. */
    public boolean work(UUID player, Identifier quest) {
        return !quest.equals(this.working.put(player, quest));
    }

    public @Nullable Identifier working(UUID player) {
        return this.working.get(player);
    }

    /** The names of the players the team {@code team} has invited and who have not answered yet, in no order. */
    public List<String> invitedBy(UUID team) {
        List<String> names = new ArrayList<>();
        this.invites.forEach((player, teams) -> {
            if (teams.contains(team)) {
                names.add(this.invitedNames.getOrDefault(player, "?"));
            }
        });
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    Teams() {}

    private Teams(List<Team> teams) {
        for (Team team : teams) {
            if (team.members.isEmpty()) {
                continue;
            }
            this.byId.put(team.id, team);
            team.members.removeIf(member -> this.byMember.putIfAbsent(member, team) != null); // (in two teams by a hand-edited file: the first)
        }
    }

    public static Teams of(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    /** Saved at every save while there is a team: the shared progress in it changes as members play. */
    @Override
    public boolean isDirty() {
        return super.isDirty() || !this.byId.isEmpty();
    }

    public @Nullable Team teamOf(UUID player) {
        return this.byMember.get(player);
    }

    public @Nullable Team team(UUID id) {
        return this.byId.get(id);
    }

    /** The teams that have invited {@code player}, still there. */
    public List<Team> invitesOf(UUID player) {
        List<Team> teams = new ArrayList<>();
        for (UUID id : this.invites.getOrDefault(player, Set.of())) {
            Team team = this.byId.get(id);
            if (team != null) {
                teams.add(team);
            }
        }
        return teams;
    }

    /** Makes a team of {@code player} alone, with what they did so far; none if they are in one. */
    public @Nullable Team create(ServerPlayer player) {
        if (teamOf(player.getUUID()) != null) {
            return null;
        }
        PlayerProgress progress = Tracker.progress(player).sharedCopy();
        progress.renameBases(player.getUUID(), true); // (a statistic counted halfway keeps counting)
        Team team = new Team(UUID.randomUUID(), List.of(player.getUUID()), Map.of(player.getUUID(), player.getGameProfile().name()), progress);
        this.byId.put(team.id, team);
        this.byMember.put(player.getUUID(), team);
        this.invites.remove(player.getUUID());
        setDirty();
        return team;
    }

    /**
     * {@code from}'s team invites {@code to}; false if {@code from} has none, {@code to} is in it already, or the invite
     * stands already (a second press tells no one again).
     */
    public boolean invite(ServerPlayer from, ServerPlayer to) {
        Team team = teamOf(from.getUUID());
        if (team == null || team.members.contains(to.getUUID())) {
            return false;
        }
        if (!this.invites.computeIfAbsent(to.getUUID(), id -> new LinkedHashSet<>()).add(team.id)) {
            return false;
        }
        this.invitedNames.put(to.getUUID(), to.getGameProfile().name());
        return true;
    }

    /**
     * {@code player} joins the team that invited them, leaving their own if they are in one; what they did comes with
     * them. False if no such invite stands.
     */
    public boolean accept(ServerPlayer player, UUID teamId) {
        Team team = this.byId.get(teamId);
        Set<UUID> invited = this.invites.get(player.getUUID());
        if (team == null || invited == null || !invited.contains(teamId)) {
            return false;
        }
        leave(player);
        team.progress.takeIn(Tracker.progress(player), player.getUUID(), Tracker.joining(player.level().getServer()));
        team.members.add(player.getUUID());
        team.names.put(player.getUUID(), player.getGameProfile().name());
        this.byMember.put(player.getUUID(), team);
        this.invites.remove(player.getUUID());
        setDirty();
        return true;
    }

    public void decline(ServerPlayer player, UUID teamId) {
        Set<UUID> invited = this.invites.get(player.getUUID());
        if (invited != null) {
            invited.remove(teamId);
        }
    }

    /** {@code player} leaves their team, keeping where it stood as their own; the last to leave ends it. */
    public @Nullable Team leave(ServerPlayer player) {
        Team team = this.byMember.remove(player.getUUID());
        if (team == null) {
            return null;
        }
        Tracker.progress(player).setShared(team.progress);
        Tracker.progress(player).renameBases(player.getUUID(), false);
        team.members.remove(player.getUUID());
        team.names.remove(player.getUUID());
        if (team.members.isEmpty()) {
            this.byId.remove(team.id);
            this.invites.values().forEach(invited -> invited.remove(team.id));
        }
        setDirty();
        return team;
    }

    /** A member's name as last seen, kept up to date as they play (for the book's list of members while they are away). */
    public void seen(ServerPlayer player) {
        Team team = teamOf(player.getUUID());
        if (team != null) {
            team.names.put(player.getUUID(), player.getGameProfile().name());
        }
    }
}
