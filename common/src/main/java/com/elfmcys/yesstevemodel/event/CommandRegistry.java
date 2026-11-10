package com.elfmcys.yesstevemodel.event;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.command.RootCommand;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.synchronization.SuggestionProviders;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashSet;

/** Server command suggestions must not depend on a client renderer or active local model. */
public final class CommandRegistry {
    private CommandRegistry() {}

    public static final SuggestionProvider<CommandSourceStack> MODEL_IDS = SuggestionProviders.register(
            ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "models"),
            (context, builder) -> SharedSuggestionProvider.suggest(ServerModelManager.getServerModelInfo().keySet()
                    .stream().map(StringArgumentType::escapeIfRequired), builder));

    public static final SuggestionProvider<CommandSourceStack> TEXTURE_IDS = SuggestionProviders.register(
            ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "textures"), (context, builder) -> {
                var textures = new ArrayList<String>();
                textures.add("-");
                ServerModelManager.getModelDefinition(context.getArgument("model_id", String.class))
                        .ifPresent(model -> textures.addAll(model.getModelInfo().getTextures()));
                return SharedSuggestionProvider.suggest(textures.stream().map(StringArgumentType::escapeIfRequired), builder);
            });

    public static final SuggestionProvider<CommandSourceStack> ANIMATION_NAMES = SuggestionProviders.register(
            ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "animations"), (context, builder) -> {
                var names = new HashSet<String>();
                names.add("stop");
                ServerModelManager.getServerModelInfo().values().forEach(model -> model.getModelInfo().getAnimations().values().forEach(names::addAll));
                return SharedSuggestionProvider.suggest(names.stream().map(StringArgumentType::escapeIfRequired), builder);
            });

    public static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher, registry, selection) -> {
            RootCommand.registerCommands(dispatcher);
        });
    }
}
