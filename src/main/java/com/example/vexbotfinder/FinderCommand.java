package com.example.vexbotfinder;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.Predicate;

/**
 * Commands. In single player anyone can use them (no cheats or op needed); on a multiplayer
 * server they need op level 2.
 *   /vexfinder                    -> menu for ALL bots (every other player in the world)
 *   /vexfinder all autogear       -> all bots gear themselves up
 *   /vexfinder <team>             -> menu for one scoreboard team
 *   /vexfinder <team> autogear    -> that team gears up
 *   /vexbot team <team> finder|autogear  -> original form, same thing
 */
public final class FinderCommand {
    private FinderCommand() {}

    private static final Predicate<ServerCommandSource> OP =
            CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK);

    private static boolean allowed(ServerCommandSource src) {
        return src.getServer().isSingleplayer() || OP.test(src);
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("vexfinder")
                .requires(FinderCommand::allowed)
                .executes(ctx -> openMenu(ctx, TeamBots.ALL))
                .then(teamNode()));
        dispatcher.register(CommandManager.literal("vexbot")
                .then(CommandManager.literal("team")
                        .requires(FinderCommand::allowed)
                        .then(teamNode())));
    }

    private static RequiredArgumentBuilder<ServerCommandSource, String> teamNode() {
        return CommandManager.argument("team", StringArgumentType.word())
                .requires(FinderCommand::allowed)
                .suggests((ctx, b) -> CommandSource.suggestMatching(
                        TeamBots.teamNames(ctx.getSource().getServer()), b))
                .executes(ctx -> openMenu(ctx, StringArgumentType.getString(ctx, "team")))
                .then(CommandManager.literal("finder")
                        .executes(ctx -> openMenu(ctx, StringArgumentType.getString(ctx, "team"))))
                .then(CommandManager.literal("autogear")
                        .executes(ctx -> autoGear(ctx, StringArgumentType.getString(ctx, "team"))));
    }

    private static int openMenu(CommandContext<ServerCommandSource> ctx, String team) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        TeamBots.markHuman(player); // you are never one of your own bots
        List<ServerPlayerEntity> bots = TeamBots.botsOf(ctx.getSource().getServer(), team);
        if (bots.isEmpty()) {
            ctx.getSource().sendError(Text.literal(TeamBots.ALL.equalsIgnoreCase(team)
                    ? "No bots found. Spawn some with /vexbot spawn first."
                    : "Team '" + team + "' has no online members. Make it with /team add " + team
                      + " and /team join " + team + " <botName>."));
            return 0;
        }
        FinderMenu.open(player, team);
        return 1;
    }

    private static int autoGear(CommandContext<ServerCommandSource> ctx, String team) {
        TeamBots.markHuman(ctx.getSource().getPlayer());
        List<ServerPlayerEntity> bots = TeamBots.botsOf(ctx.getSource().getServer(), team);
        if (bots.isEmpty()) {
            ctx.getSource().sendError(Text.literal("No bots found for '" + team + "'."));
            return 0;
        }
        GearBrain.start(ctx.getSource().getServer(), team);
        ctx.getSource().sendFeedback(() -> Text.literal(bots.size() + " bot(s) are gearing up on their own."), true);
        return bots.size();
    }
}
