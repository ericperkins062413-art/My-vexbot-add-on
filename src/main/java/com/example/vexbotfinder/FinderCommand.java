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

/**
 * Commands (op level 2):
 *   /vexfinder <team>            -> opens the ore/block menu   (works even if VexBot owns /vexbot)
 *   /vexfinder <team> finder     -> same
 *   /vexfinder <team> autogear   -> bots gear themselves up
 *   /vexbot team <team> finder|autogear  -> same, in the original form
 */
public final class FinderCommand {
    private FinderCommand() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("vexfinder").then(teamNode()));
        dispatcher.register(CommandManager.literal("vexbot")
                .then(CommandManager.literal("team").then(teamNode())));
    }

    private static RequiredArgumentBuilder<ServerCommandSource, String> teamNode() {
        return CommandManager.argument("team", StringArgumentType.word())
                .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                .suggests((ctx, b) -> CommandSource.suggestMatching(
                        TeamBots.teamNames(ctx.getSource().getServer()), b))
                .executes(FinderCommand::openMenu)
                .then(CommandManager.literal("finder").executes(FinderCommand::openMenu))
                .then(CommandManager.literal("autogear").executes(FinderCommand::autoGear));
    }

    private static int openMenu(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        String team = StringArgumentType.getString(ctx, "team");
        List<ServerPlayerEntity> bots = TeamBots.botsOf(ctx.getSource().getServer(), team);
        if (bots.isEmpty()) {
            ctx.getSource().sendError(Text.literal("Team '" + team + "' has no online members. "
                    + "Make it with /team add " + team + " and /team join " + team + " <botName>."));
            return 0;
        }
        FinderMenu.open(player, team);
        return 1;
    }

    private static int autoGear(CommandContext<ServerCommandSource> ctx) {
        String team = StringArgumentType.getString(ctx, "team");
        List<ServerPlayerEntity> bots = TeamBots.botsOf(ctx.getSource().getServer(), team);
        if (bots.isEmpty()) {
            ctx.getSource().sendError(Text.literal("Team '" + team + "' has no online members."));
            return 0;
        }
        GearBrain.start(ctx.getSource().getServer(), team);
        ctx.getSource().sendFeedback(() -> Text.literal("Team " + team + " is gearing up on its own."), true);
        return bots.size();
    }
}
