package com.elfmcys.yesstevemodel.client.command;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.model.ModelCatalogEntry;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.animation.molang.MolangWatchRegistry;
import com.elfmcys.yesstevemodel.client.entity.GeoEntity;
import com.elfmcys.yesstevemodel.client.renderer.AnimationDebugOverlay;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SRequestSwitchModelPacket;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SerializableCustomSuggestion;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/** Commands are registered only through each loader's client command event. */
public final class ClientCommands {
    private ClientCommands() {}

    public static <S extends PermissionSetSupplier> void register(CommandDispatcher<S> dispatcher, BiConsumer<S, Component> feedback,
                                    BiConsumer<S, Component> error) {
        new Commands<>(feedback, error).register(dispatcher);
    }

    private record LocalCommandPermission(String name) implements PermissionCheck {
        @Override
        public boolean check(PermissionSet permissions) {
            return !"ysm".equals(name) || !NetworkHandler.isClientConnected() || ClientOnlyMode.isActive();
        }

        @Override
        public MapCodec<LocalCommandPermission> codec() {
            // These requirements belong exclusively to the local client command tree.
            return MapCodec.unit(this);
        }
    }

    private static final class Commands<S extends PermissionSetSupplier> {
        private SuggestionProvider<S> localSuggestions(SuggestionProvider<S> suggestions) {
            return new SerializableCustomSuggestion() {
                private final SerializableCustomSuggestion.Type<SerializableCustomSuggestion> type =
                        SerializableCustomSuggestion.singletonType(this);

                @Override
                public SerializableCustomSuggestion.Type<SerializableCustomSuggestion> type() {
                    return type;
                }

                @Override
                @SuppressWarnings("unchecked")
                public CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> generate(
                        CommandContext<? extends SuggestionContext> context,
                        com.mojang.brigadier.suggestion.SuggestionsBuilder builder)
                        throws com.mojang.brigadier.exceptions.CommandSyntaxException {
                    return suggestions.getSuggestions((CommandContext<S>) context, builder);
                }
            }.toBrigadier();
        }

        private final BiConsumer<S, Component> feedback;
        private final BiConsumer<S, Component> error;

        private Commands(BiConsumer<S, Component> feedback, BiConsumer<S, Component> error) {
            this.feedback = feedback;
            this.error = error;
        }

        private void register(CommandDispatcher<S> dispatcher) {
            // Keep the original YSM root and expose local tools through the client alias.
            for (String name : List.of("ysm", "ysmclient")) {
                // A connected YSM server owns /ysm, including its administrator subcommands.
                LiteralArgumentBuilder<S> root = literal(name)
                        .requires(net.minecraft.commands.Commands.hasPermission(new LocalCommandPermission(name)))
                        .executes(this::help);
                root.then(literal("help").executes(this::help));
                root.then(literal("reload").executes(this::reload));
                root.then(literal("models").executes(this::listModels));
                root.then(modelCommands());
                root.then(literal("play").then(animationArgument())
                        .then(literal("@s").then(animationArgument())));
                root.then(molangCommands());
                root.then(watchCommands());
                root.then(literal("debug").executes(context -> debug(context, "self"))
                        .then(word("target").suggests(localSuggestions((context, builder) ->
                                SuggestionContext.suggest(List.of("self", "@s", "look", "off"), builder)))
                                .executes(context -> debug(context, StringArgumentType.getString(context, "target")))));
                root.then(literal("cache").then(literal("dump").executes(this::dumpCache)));
                dispatcher.register(root);
            }
        }

        private LiteralArgumentBuilder<S> modelCommands() {
            return literal("model")
                    .then(literal("reload").executes(this::reload))
                    .then(literal("list").executes(this::listModels))
                    .then(literal("set").then(modelArgument()).then(literal("@s").then(modelArgument())))
                    .then(literal("disable").then(disabledArgument())
                            .then(literal("@s").then(disabledArgument())));
        }

        private RequiredArgumentBuilder<S, String> modelArgument() {
            return string("model_id").suggests(localSuggestions(modelSuggestions()))
                    .executes(context -> selectModel(context, "-"))
                    .then(string("texture_id").suggests(localSuggestions((context, builder) -> {
                        List<String> names = new ArrayList<>(textures(StringArgumentType.getString(context, "model_id")));
                        names.add(0, "-");
                        return SuggestionContext.suggest(names.stream().map(StringArgumentType::escapeIfRequired), builder);
                    })).executes(context -> selectModel(context, StringArgumentType.getString(context, "texture_id"))));
        }

        private RequiredArgumentBuilder<S, Boolean> disabledArgument() {
            return RequiredArgumentBuilder.<S, Boolean>argument("disabled", BoolArgumentType.bool()).executes(context -> {
                PlayerCapability player = localModel(context);
                if (player == null) return 0;
                boolean disabled = BoolArgumentType.getBool(context, "disabled");
                player.setForceDisabled(disabled);
                say(context, disabled ? "已隐藏自己的模型。" : "已显示自己的模型。");
                return 1;
            });
        }

        private RequiredArgumentBuilder<S, String> animationArgument() {
            return string("animation").suggests(localSuggestions((context, builder) -> {
                List<String> names = new ArrayList<>();
                readyLocalModel().ifPresent(model -> names.addAll(model.getModelAssembly().getAnimationBundle().getMainAnimations().keySet()));
                names.add("stop");
                return SuggestionContext.suggest(names.stream().map(StringArgumentType::escapeIfRequired), builder);
            })).executes(context -> {
                PlayerCapability model = localModel(context);
                if (model == null) return 0;
                String animation = StringArgumentType.getString(context, "animation");
                if ("stop".equals(animation)) {
                    model.clearModelSwitch();
                    say(context, "已停止本地附加动画。");
                    return 1;
                }
                if (!model.isModelReady()) return fail(context, "当前模型仍在加载，请稍后重试。");
                if (model.getAnimation(animation) == null) return fail(context, "当前模型没有动画：" + animation);
                model.requestModelSwitch(animation);
                say(context, "正在播放本地动画：" + animation);
                return 1;
            });
        }

        private LiteralArgumentBuilder<S> molangCommands() {
            LiteralArgumentBuilder<S> watch = literal("watch");
            LiteralArgumentBuilder<S> add = literal("add");
            add.then(literal("pre").then(string("name").then(expression("expression")
                    .executes(context -> addWatch(context, StringArgumentType.getString(context, "name"),
                            MolangWatchRegistry.EvaluationPhase.PRE_ANIMATION)))));
            add.then(literal("post").then(string("name").then(expression("expression")
                    .executes(context -> addWatch(context, StringArgumentType.getString(context, "name"),
                            MolangWatchRegistry.EvaluationPhase.POST_ANIMATION)))));
            watch.then(add).then(literal("clear").executes(this::clearWatch))
                    .then(literal("remove").then(string("name").executes(context -> {
                        AnimationDebugOverlay.getMolangWatch().removeWatch(StringArgumentType.getString(context, "name"));
                        say(context, "已移除该 MoLang 监视项。");
                        return 1;
                    })));
            return literal("molang").then(watch).then(literal("execute").then(expression("expression").executes(this::executeMolang)));
        }

        private LiteralArgumentBuilder<S> watchCommands() {
            return literal("watch")
                    .then(literal("var").then(expression("expression").executes(context ->
                            addWatch(context, StringArgumentType.getString(context, "expression"),
                                    MolangWatchRegistry.EvaluationPhase.POST_ANIMATION))))
                    .then(literal("state").then(string("controller").suggests(localSuggestions((context, builder) ->
                            SuggestionContext.suggest(activeModel().stream().flatMap(model ->
                                    model.getAnimationData().getAnimationControllers().stream()).map(IAnimationController::getName)
                                    .map(StringArgumentType::escapeIfRequired), builder))).executes(context -> {
                        if (activeModel().isEmpty()) return fail(context, "当前没有可调试的模型。");
                        AnimationDebugOverlay.addDebugLine(StringArgumentType.getString(context, "controller"));
                        activateDebug();
                        say(context, "已添加动画控制器监视。");
                        return 1;
                    })))
                    .then(literal("clear").executes(this::clearWatch));
        }

        private int help(CommandContext<S> context) {
            say(context, "本地指令：/ysm model reload（或 /ysm reload）、/ysm model list、/ysm model set <模型> [贴图]、/ysm play <动画|stop>、/ysmclient debug [self|look|off|实体ID]、/ysmclient molang execute <表达式>、/ysmclient watch var <表达式>、/ysmclient cache dump。无需服务端模组或管理员权限。");
            return 1;
        }

        private int reload(CommandContext<S> context) {
            if (Minecraft.getInstance().player == null) return fail(context, "请先进入世界再重载模型。");
            if (!ClientOnlyMode.isActive()) return fail(context, "当前由服务端同步模型。服务端管理员可使用 /ysm model reload 重载服务端目录。");
            boolean started = ClientModelManager.reloadLocalModels(result -> {
                if (result.success()) {
                    say(context, "已重载 " + result.modelCount() + " 个本地模型（" + result.elapsedMillis() + " ms）。");
                    if (result.error() != null) error.accept(context.getSource(), prefix(result.error()));
                } else {
                    error.accept(context.getSource(), prefix(Component.literal("本地模型重载失败：")
                            .append(result.error() == null ? Component.literal("请查看日志。") : result.error())));
                }
            });
            if (!started) return fail(context, "本地模型正在加载或重载，请稍后再试。");
            say(context, "正在重新扫描本地模型目录并刷新缓存……");
            return 1;
        }

        private int listModels(CommandContext<S> context) {
            List<String> names = ClientModelManager.getEnabledCatalogIds();
            say(context, "可用模型（" + names.size() + "）：" + String.join(", ", names));
            return names.isEmpty() ? 0 : 1;
        }

        private int selectModel(CommandContext<S> context, String texture) {
            String id = StringArgumentType.getString(context, "model_id");
            if (Minecraft.getInstance().player == null) return fail(context, "请先进入世界。");
            if (ClientModelBlacklist.isDisabled(id)) return fail(context, "模型已禁用：" + id);
            var assembly = ClientModelManager.getModelAssemblyMap().get(id);
            if ((!ClientModelManager.hasCatalogEntry(id) && assembly == null)
                    || ClientModelManager.modelState(id) == ModelCatalogEntry.State.FAILED) {
                return fail(context, "没有可用模型：" + id);
            }
            if (assembly == null) {
                ClientModelManager.selectModel(id, "-".equals(texture) ? null : texture);
                say(context, "已请求切换模型：" + id);
                return 1;
            }
            List<String> textures = textures(id);
            if (textures.isEmpty()) return fail(context, "模型没有可用贴图：" + id);
            if ("-".equals(texture)) {
                texture = assembly.getModelData().getModelProperties().getDefaultTexture();
                if (!textures.contains(texture)) texture = textures.get(0);
            }
            if (!textures.contains(texture)) return fail(context, "该模型没有贴图：" + texture);
            if (NetworkHandler.isClientConnected() && !ClientOnlyMode.isActive()) {
                NetworkHandler.sendToServer(new C2SRequestSwitchModelPacket(id, texture));
                say(context, "已向服务端请求切换模型：" + id + " / " + texture);
                return 1;
            }
            ClientOnlySelection.save(id, texture);
            ClientModelManager.applyClientOnlySelection();
            say(context, "已切换本地模型：" + id + " / " + texture);
            return 1;
        }

        private int executeMolang(CommandContext<S> context) {
            Optional<GeoEntity<?>> model = activeModel();
            if (model.isEmpty()) return fail(context, "当前没有可执行表达式的模型。");
            try {
                IValue value = GeckoLibCache.parseSimpleExpression(StringArgumentType.getString(context, "expression"));
                model.get().executeExpression(value, true, false, result -> Minecraft.getInstance().execute(() -> say(context, "MoLang 结果：" + result)));
                return 1;
            } catch (Exception e) {
                return fail(context, "MoLang 表达式错误：" + e.getMessage());
            }
        }

        private int addWatch(CommandContext<S> context, String label, MolangWatchRegistry.EvaluationPhase phase) {
            if (activeModel().isEmpty()) return fail(context, "当前没有可监视的模型。");
            try {
                IValue value = GeckoLibCache.parseSimpleExpression(StringArgumentType.getString(context, "expression"));
                AnimationDebugOverlay.getMolangWatch().removeWatch(label);
                AnimationDebugOverlay.getMolangWatch().addWatch(phase, label, value);
                activateDebug();
                say(context, "已添加 MoLang 监视：" + label);
                return 1;
            } catch (Exception e) {
                return fail(context, "MoLang 表达式错误：" + e.getMessage());
            }
        }

        private int clearWatch(CommandContext<S> context) {
            AnimationDebugOverlay.getMolangWatch().clearAll();
            AnimationDebugOverlay.clearDebugLines();
            say(context, "已清除 MoLang 和控制器监视。");
            return 1;
        }

        private int debug(CommandContext<S> context, String target) {
            Minecraft client = Minecraft.getInstance();
            if (client.player == null || client.level == null) return fail(context, "请先进入世界。");
            if ("off".equals(target)) {
                AnimationDebugOverlay.clearActiveModel();
                return 1;
            }
            if ("look".equals(target)) {
                return AnimationDebugOverlay.tryUpdateFromHitResult() ? 1 : fail(context, "准星目标没有可调试的模型。");
            }
            Entity entity = null;
            if ("self".equals(target) || "@s".equals(target)) entity = client.player;
            if (entity == null) {
                try { entity = client.level.getEntity(Integer.parseInt(target)); }
                catch (NumberFormatException ignored) {}
            }
            if (entity == null) {
                entity = client.level.players().stream().filter(player -> player.getGameProfile().name().equals(target)
                        || player.getUUID().toString().equals(target)).findFirst().orElse(null);
            }
            if (entity == null) return fail(context, "未找到客户端实体：" + target + "。可用 self、look、实体数字 ID 或玩家名。");
            return AnimationDebugOverlay.tryUpdateFromEntity(entity) ? 1 : fail(context, "该实体没有可调试的模型。");
        }

        private int dumpCache(CommandContext<S> context) {
            say(context, "正在导出本地缓存模型……");
            ClientModelManager.exportAllCachedModels(null, result -> {
                if (result.isSuccess()) {
                    say(context, (result.getMessage() == null ? "本地缓存已导出" : result.getMessage().getString()) + "：" + result.getFilePath());
                } else {
                    error.accept(context.getSource(), prefix(result.getMessage() == null ? Component.literal("本地缓存导出失败。") : result.getMessage()));
                }
            });
            return 1;
        }

        private PlayerCapability localModel(CommandContext<S> context) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) { fail(context, "请先进入世界。"); return null; }
            PlayerCapability model = PlayerCapability.get(player).orElse(null);
            if (model == null) fail(context, "当前玩家模型尚未就绪。");
            return model;
        }

        private SuggestionProvider<S> modelSuggestions() {
            return (context, builder) -> SuggestionContext.suggest(ClientModelManager.getEnabledCatalogIds().stream()
                    .map(StringArgumentType::escapeIfRequired), builder);
        }

        private RequiredArgumentBuilder<S, String> expression(String name) {
            return RequiredArgumentBuilder.<S, String>argument(name, StringArgumentType.greedyString()).suggests(localSuggestions((context, builder) -> {
                List<String> properties = new ArrayList<>();
                activeModel().ifPresent(model -> model.getEvaluationContext().forEachPropertyName(property -> properties.add("v." + property)));
                return SuggestionContext.suggest(properties, builder);
            }));
        }

        private LiteralArgumentBuilder<S> literal(String name) { return LiteralArgumentBuilder.literal(name); }
        private RequiredArgumentBuilder<S, String> string(String name) { return RequiredArgumentBuilder.argument(name, LocalIdArgument.id()); }
        private RequiredArgumentBuilder<S, String> word(String name) { return RequiredArgumentBuilder.argument(name, StringArgumentType.word()); }
        private void say(CommandContext<S> context, String message) { feedback.accept(context.getSource(), prefix(Component.literal(message))); }
        private int fail(CommandContext<S> context, String message) { error.accept(context.getSource(), prefix(Component.literal(message))); return 0; }
    }

    private static List<String> textures(String modelId) {
        if (ClientModelBlacklist.isDisabled(modelId)) return List.of();
        if (!ClientOnlyMode.isActive()) {
            return ClientModelManager.getModelContext(modelId)
                    .map(model -> model.getAnimationBundle().getTextures().getKeys()).orElse(List.of());
        }
        return LocalModelRepository.getModelDefinition(modelId).map(model -> model.getModelInfo().getTextures())
                .orElseGet(() -> ClientModelManager.getModelContext(modelId)
                        .map(model -> model.getAnimationBundle().getTextures().getKeys()).orElse(List.of()));
    }

    private static Optional<PlayerCapability> readyLocalModel() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? Optional.empty() : PlayerCapability.get(player).filter(PlayerCapability::isModelReady);
    }

    private static Optional<GeoEntity<?>> activeModel() {
        GeoEntity<?> selected = AnimationDebugOverlay.getActiveModel();
        if (selected != null && selected.isModelReady()) return Optional.of(selected);
        return readyLocalModel().map(model -> model);
    }

    private static void activateDebug() {
        if (!AnimationDebugOverlay.isDebugActive()) AnimationDebugOverlay.tryUpdateFromLocalPlayer();
    }

    private static Component prefix(Component message) { return Component.literal("[YSM] ").append(message); }
}
