package com.example.vexbotfinder;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;

/** /vexbot team <team> finder  -> opens the ore/block menu for that team. */
public final class FinderCommand {
    private FinderCommand() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("vexbot")
                .then(CommandManager.literal("team")
                        .then(CommandManager.argument("team", StringArgumentType.word())
                                .suggests((ctx, b) -> CommandSource.suggestMatching(
                                        TeamBots.teamNames(ctx.getSource().getServer()), b))
                                .then(CommandManager.literal("autogear")
                                        .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                                        .executes(ctx -> {
                                            String team = StringArgumentType.getString(ctx, "team");
                                            List<ServerPlayerEntity> bots = TeamBots.botsOf(ctx.getSource().getServer(), team);
                                            if (bots.isEmpty()) {
                                                ctx.getSource().sendError(Text.literal(
                                                        "Team '" + team + "' has no online bots."));
                                                return 0;
                                            }
                                            GearBrain.start(ctx.getSource().getServer(), team);
                                            ctx.getSource().sendFeedback(() -> Text.literal(
                                                    "Team " + team + " is gearing up on its own."), true);
                                            return bots.size();
                                        })
                                )
                                .then(CommandManager.literal("finder")
                                        .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                                        .executes(ctx -> {
                                            ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
                                            String team = StringArgumentType.getString(ctx, "team");
                                            List<ServerPlayerEntity> bots = TeamBots.botsOf(ctx.getSource().getServer(), team);
                                            if (bots.isEmpty()) {
                                                ctx.getSource().sendError(Text.literal(
                                                        "Team '" + team + "' has no online bots."));
                                                return 0;
                                            }
                                            FinderMenu.open(player, team);
                                            return 1;
                                        })
                                )
                        )
                )
        );
    }
}
