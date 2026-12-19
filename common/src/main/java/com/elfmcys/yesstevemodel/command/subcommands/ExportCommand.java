package com.elfmcys.yesstevemodel.command.subcommands;

import com.elfmcys.yesstevemodel.model.ServerModelManager;
import com.elfmcys.yesstevemodel.event.CommandRegistry;
import com.elfmcys.yesstevemodel.util.YSMMessageFormatter;
import com.mojang.brigadier.Command;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public class ExportCommand {

    private static final String EXPORT_NAME = "export";

    private static final String MODEL_ID_NAME = "model_id";

    private static final String EXTRA_NAME = "extra";

    public static LiteralArgumentBuilder<CommandSourceStack> register() {
        LiteralArgumentBuilder<CommandSourceStack> export = Commands.literal(EXPORT_NAME)
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)));
        RequiredArgumentBuilder<CommandSourceStack, String> modelId = Commands.argument(MODEL_ID_NAME, StringArgument.string()).suggests(CommandRegistry.MODEL_IDS);
        RequiredArgumentBuilder<CommandSourceStack, String> extra = Commands.argument(EXTRA_NAME, StringArgument.greedyString());
        export.then(modelId.executes(ExportCommand::executeExport));
        export.then(modelId.then(extra.executes(ExportCommand::executeExportWithExtra)));
        return export;
    }

    private static int executeExport(CommandContext<CommandSourceStack> context) {
        handleExport(context.getSource(), StringArgument.getString(context, MODEL_ID_NAME), null);
        return Command.SINGLE_SUCCESS;
    }

    private static int executeExportWithExtra(CommandContext<CommandSourceStack> context) {
        handleExport(context.getSource(), StringArgument.getString(context, MODEL_ID_NAME), StringArgument.getString(context, EXTRA_NAME));
        return Command.SINGLE_SUCCESS;
    }

    private static void handleExport(CommandSourceStack sourceStack, String str, @Nullable String str2) {
        ServerModelManager.exportModel(str, str2, exportResult -> {
            if (exportResult.getMessage() != null) {
                YSMMessageFormatter.sendServerMessage(sourceStack, YSMMessageFormatter.withPrefix(exportResult.getMessage()), false);
            }
            if (exportResult.isSuccess()) {
                YSMMessageFormatter.sendServerMessage(sourceStack, Component.translatable("commands.yes_steve_model.export.success", exportResult.getFilePath()), false);
            }
        });
    }
}
