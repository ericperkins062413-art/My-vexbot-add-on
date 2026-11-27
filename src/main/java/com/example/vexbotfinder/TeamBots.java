package com.example.vexbotfinder;

import net.minecraft.scoreboard.Team;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Bridge between this addon and VexBot's team system.
 *
 * VexBot's internal team API isn't published, so by default a "team" is a vanilla scoreboard team
 * and a "bot" is a team member that is a ServerPlayerEntity. If VexBot keeps its own team registry,
 * replace the two methods below with calls into it (they are the only integration points).
 */
public final class TeamBots {
    private TeamBots() {}

    public static Collection<String> teamNames(MinecraftServer server) {
        return server.getScoreboard().getTeamNames();
    }

    public static List<ServerPlayerEntity> botsOf(MinecraftServer server, String teamName) {
        List<ServerPlayerEntity> out = new ArrayList<>();
        Team team = server.getScoreboard().getTeam(teamName);
        if (team == null) return out;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (p.getScoreboardTeam() == team && isBot(p)) out.add(p);
        }
        return out;
    }

    /** Bots are fake players: no real network connection. Swap for VexBot's own check if it has one. */
    public static boolean isBot(ServerPlayerEntity p) {
        return p.networkHandler == null
                || p.networkHandler.getConnection() == null
                || !p.networkHandler.getConnection().isOpen()
                || p.networkHandler.getConnection().getAddress() == null
                || p.networkHandler.getClass() != net.minecraft.server.network.ServerPlayNetworkHandler.class;
    }
}
