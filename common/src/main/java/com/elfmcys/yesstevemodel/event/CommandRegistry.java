package com.elfmcys.yesstevemodel.event;

import com.elfmcys.yesstevemodel.command.RootCommand;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;

import java.util.ArrayList;
import java.util.HashSet;

/** Server command suggestions must not depend on a client renderer or active local model. */
public final class CommandRegistry {
    private CommandRegistry() {}

    public static final SuggestionProvider<CommandSourceStack> MODEL_IDS = SuggestionProviders.serverOnly(
            (server, context, builder) -> SuggestionContext.suggest(ServerModelManager.getServerModelInfo().keySet()
                    .stream().map(StringArgumentType::escapeIfRequired), builder));

    public static final SuggestionProvider<CommandSourceStack> TEXTURE_IDS = SuggestionProviders.serverOnly(
            (server, context, builder) -> {
                var textures = new ArrayList<String>();
                textures.add("-");
                ServerModelManager.getModelDefinition(context.getArgument("model_id", String.class))
                        .ifPresent(model -> textures.addAll(model.getModelInfo().getTextures()));
                return SuggestionContext.suggest(textures.stream().map(StringArgumentType::escapeIfRequired), builder);
            });

    public static final SuggestionProvider<CommandSourceStack> ANIMATION_NAMES = SuggestionProviders.serverOnly(
            (server, context, builder) -> {
                var names = new HashSet<String>();
                names.add("stop");
                ServerModelManager.getServerModelInfo().values().forEach(model -> model.getModelInfo().getAnimations().values().forEach(names::addAll));
                return SuggestionContext.suggest(names.stream().map(StringArgumentType::escapeIfRequired), builder);
            });

    public static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher, registry, selection) -> {
            RootCommand.registerCommands(dispatcher);
        });
    }
}
