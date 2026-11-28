package com.example.vexbotfinder;

import net.minecraft.scoreboard.Team;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bridge between this addon and VexBot's bots.
 *
 * "all" is a built-in group: every online player except the humans who have used the command
 * (in single player that is just your bots). Any other name is a vanilla scoreboard team.
 * If VexBot keeps its own team registry, replace teamNames() and botsOf() (the only integration points).
 */
public final class TeamBots {
    private TeamBots() {}

    public static final String ALL = "all";

    /** Humans (people who ran the command) are never treated as bots. */
    private static final Set<UUID> HUMANS = ConcurrentHashMap.newKeySet();

    public static void markHuman(ServerPlayerEntity p) {
        if (p != null) HUMANS.add(p.getUuid());
    }

    public static Collection<String> teamNames(MinecraftServer server) {
        List<String> names = new ArrayList<>(server.getScoreboard().getTeamNames());
        names.add(ALL);
        return names;
    }

    public static List<ServerPlayerEntity> botsOf(MinecraftServer server, String teamName) {
        List<ServerPlayerEntity> out = new ArrayList<>();
        if (ALL.equalsIgnoreCase(teamName)) {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (!HUMANS.contains(p.getUuid())) out.add(p);
            }
            return out;
        }
        Team team = server.getScoreboard().getTeam(teamName);
        if (team == null) return out;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (p.getScoreboardTeam() == team && !HUMANS.contains(p.getUuid())) out.add(p);
        }
        return out;
    }
}
