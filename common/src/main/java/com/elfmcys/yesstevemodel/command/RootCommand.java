package com.elfmcys.yesstevemodel.command;

import com.elfmcys.yesstevemodel.command.subcommands.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

public class RootCommand {

    private static final String ROOT_NAME = "ysm";

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(ROOT_NAME);
        root.then(ModelCommand.register());
        root.then(AuthCommand.register());
        root.then(ExportCommand.register());
        root.then(PlayAnimationCommand.register());
        root.then(MoLangCommand.register());
        root.then(PingCommand.register());
        dispatcher.register(root);
    }
}
