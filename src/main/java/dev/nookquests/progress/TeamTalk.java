package dev.nookquests.progress;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.nookquests.net.Network;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jspecify.annotations.Nullable;

/**
 * What a player asks of teams from the book ({@link Network.TeamAsk}), and what each player is shown of theirs
 * ({@link Network.TeamView}): sent at joining, and to everyone a change touches.
 */
public final class TeamTalk {
    private TeamTalk() {}

    public static final int CREATE = 0;
    public static final int INVITE = 1;
    public static final int ACCEPT = 2;
    public static final int DECLINE = 3;
    public static final int LEAVE = 4;

    /** Does what {@code player} asked; returns whether anything changed. */
    public static boolean ask(ServerPlayer player, int action, String name, Optional<UUID> teamId) {
        MinecraftServer server = player.level().getServer();
        Teams teams = Teams.of(server);
        Set<UUID> touched = new LinkedHashSet<>();
        touched.add(player.getUUID());
        switch (action) {
            case CREATE -> {
                if (teams.create(player) == null) {
                    return false;
                }
            }
            case INVITE -> {
                Teams.Team team = teams.teamOf(player.getUUID());
                ServerPlayer invited = server.getPlayerList().getPlayerByName(name.trim());
                if (team == null) {
                    return false;
                }
                if (invited == null || invited == player) {
                    Network.tell(player, Network.Said.TEAM, Component.translatable("nookquests.team.no_player", name.trim()));
                    return false;
                }
                if (!teams.invite(player, invited)) {
                    return false;
                }
                player.sendSystemMessage(Component.translatable("nookquests.team.invite_sent", invited.getDisplayName()));
                invited.sendSystemMessage(Component.translatable("nookquests.team.invited", player.getDisplayName()));
                touched.add(invited.getUUID());
                touched.addAll(team.members()); // (their panels say whom the team has invited)
            }
            case ACCEPT -> {
                Teams.Team before = teams.teamOf(player.getUUID());
                if (teamId.isEmpty() || !teams.accept(player, teamId.get())) {
                    return false;
                }
                if (before != null) {
                    touched.addAll(before.members());
                }
                Teams.Team team = teams.teamOf(player.getUUID());
                touched.addAll(team.members());
                for (UUID member : team.members()) {
                    ServerPlayer other = server.getPlayerList().getPlayer(member);
                    if (other != null && other != player) {
                        other.sendSystemMessage(Component.translatable("nookquests.team.joined", player.getDisplayName()));
                    }
                }
            }
            case DECLINE -> {
                if (teamId.isEmpty()) {
                    return false;
                }
                teams.decline(player, teamId.get());
                Teams.Team declined = teams.team(teamId.get());
                if (declined != null) {
                    touched.addAll(declined.members());
                }
            }
            case LEAVE -> {
                Teams.Team team = teams.leave(player);
                if (team == null) {
                    return false;
                }
                touched.addAll(team.members());
                for (UUID member : team.members()) {
                    ServerPlayer other = server.getPlayerList().getPlayer(member);
                    if (other != null) {
                        other.sendSystemMessage(Component.translatable("nookquests.team.left", player.getDisplayName()));
                    }
                }
            }
            default -> {
                return false;
            }
        }
        for (UUID id : touched) {
            ServerPlayer other = server.getPlayerList().getPlayer(id);
            if (other != null) {
                show(other);
                if (action != INVITE && action != DECLINE) {
                    Tracker.retell(other); // their progress is another record now: all of it again, with no toasts for it
                }
            }
        }
        return true;
    }

    /** What {@code player} is shown of their team and their invites. */
    public static Network.TeamView view(ServerPlayer player) {
        return view(player, null);
    }

    /** The same, with {@code leaving} already away: the game has a player who quits on its list a moment longer. */
    private static Network.TeamView view(ServerPlayer player, @Nullable UUID leaving) {
        MinecraftServer server = player.level().getServer();
        Teams teams = Teams.of(server);
        Teams.Team team = teams.teamOf(player.getUUID());
        List<Network.Member> members = new ArrayList<>();
        if (team != null) {
            for (UUID member : team.members()) {
                ServerPlayer online = server.getPlayerList().getPlayer(member);
                members.add(new Network.Member(member, online != null ? online.getGameProfile().name() : team.name(member), online != null && !member.equals(leaving),
                        Optional.ofNullable(teams.working(member))));
            }
        }
        List<Network.Invite> invites = new ArrayList<>();
        for (Teams.Team inviting : teams.invitesOf(player.getUUID())) {
            invites.add(new Network.Invite(inviting.id(), inviting.name(inviting.leader())));
        }
        return new Network.TeamView(Optional.ofNullable(team).map(Teams.Team::id), members, invites,
                team == null ? List.of() : teams.invitedBy(team.id()));
    }

    public static void show(ServerPlayer player) {
        Network.send(player, view(player));
    }

    /** A player came or went: their team's members see who is about. */
    public static void onLogIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Teams.of(player.level().getServer()).seen(player);
            showTeam(player, true);
        }
    }

    public static void onLogOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            showTeam(player, false);
        }
    }

    /** {@code player} and their team's members online are shown the team as it is now. */
    public static void showTeam(ServerPlayer player) {
        showTeam(player, true);
    }

    private static void showTeam(ServerPlayer player, boolean self) {
        MinecraftServer server = player.level().getServer();
        Teams.Team team = Teams.of(server).teamOf(player.getUUID());
        if (self) {
            show(player);
        }
        if (team == null) {
            return;
        }
        for (UUID member : team.members()) {
            ServerPlayer other = server.getPlayerList().getPlayer(member);
            if (other != null && other != player) {
                Network.send(other, view(other, self ? null : player.getUUID()));
            }
        }
    }
}
