package com.elfmcys.yesstevemodel.geckolib3.core.controller;

import com.elfmcys.yesstevemodel.client.animation.IAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.StopAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionManager;
import com.elfmcys.yesstevemodel.client.animation.molang.functions.ctrl.HandRenderFunction;
import com.elfmcys.yesstevemodel.client.animation.molang.functions.ysm.SoundFunction;
import com.elfmcys.yesstevemodel.client.animation.predicate.InteractionHandAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.predicate.ItemHoldAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.predicate.MainHandHoldPredicate;
import com.elfmcys.yesstevemodel.client.animation.predicate.OffHandHoldPredicate;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.entity.LivingEntityFrameState;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.manager.AnimationData;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.AnimationProcessor;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.resource.YSMClientMapper;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeCompat;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.TouhouLittleMaidCompat;
import com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareCompat;
import com.elfmcys.yesstevemodel.compat.gun.tacz.TacCompat;
import com.elfmcys.yesstevemodel.compat.ironsspellbooks.SpellbooksCompat;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Runs the shipped 21_saint skeleton, locomotion/shield/weapon clips, post controllers and use script
 * through the production folder decoder, animation mapper, CompositeAnimationController and
 * AnimationProcessor. Only Minecraft inputs, optional mod bridges and the parser's environment
 * bindings are supplied by the fixture. Keyframes and controller transitions are not synthesized.
 * Textures, audio output, rendering, loader dispatch and unrelated locomotion priorities are out
 * of scope. A moving control fixture keeps holding the same shield without ever raising it.
 */
class SaintShieldAnimationRegressionTest {
    private static final String ROOT = "/assets/yes_steve_model/builtin/wine_fox/21_saint/";
    private static final Set<String> CLIPS = Set.of("walk", "run", "new_idle_empty", "attack_empty",
            "hold_offhand:shield", "hold_mainhand:shield", "use_offhand:shield", "use_mainhand:shield",
            "hold_mainhand:empty", "hold_mainhand:spear", "hold_mainhand$minecraft:mace",
            "swing:spear", "swing$minecraft:mace", "swing_hand");
    private static final List<String> LIMBS = List.of("LeftArm", "RightArm", "LeftLeg", "RightLeg");
    private static final float EPSILON = 5.0e-5f;
    private static Assets assets;

    @BeforeAll
    static void loadShippedModelWithoutStartingMinecraft() throws Exception {
        MinecraftTestBootstrap.initialize();
        assets = Assets.load();
        assertTrue(assets.model.bones.size() > 100, "Use the full shipped skeleton, not a one-bone fixture");
        assertEquals(CLIPS, assets.animations.keySet());
        assertTrue(assets.controllers.containsKey("player.post_main"));
        assertTrue(assets.controllers.containsKey("player.post_swing"));
        assertTrue(assets.animations.get("use_offhand:shield").boneAnimations.size() > 10,
                "The real shield pose overrides both arms and several body bones");
        assertTrue(assets.parseErrors.isEmpty(), () -> String.join("\n", assets.parseErrors));
    }

    @ParameterizedTest(name = "{0}, frame step {1} tick, shield held {2} ticks")
    @CsvSource({"OFF_HAND, 1.0, 1200", "OFF_HAND, 0.25, 240", "MAIN_HAND, 1.0, 1200", "MAIN_HAND, 0.25, 240"})
    void releasingShieldRestoresBothSidesAcrossLongHoldsAndRepeatedTaps(
            InteractionHand hand, float step, int holdTicks) {
        // Optional integrations are disabled in this port. The headless common source has no
        // Architectury transformer, so provide that same boundary for item classification.
        try (MockedStatic<SlashBladeCompat> slashBlade = mockStatic(SlashBladeCompat.class);
             MockedStatic<TouhouLittleMaidCompat> maid = mockStatic(TouhouLittleMaidCompat.class)) {
            assets.evaluationErrors.clear();
            Fixture subject = new Fixture(hand);
            Fixture runningControl = new Fixture(hand);
            float tick = 0;
            for (; tick < 40; tick += step) framePair(subject, runningControl, tick, false, false, 0);
            for (; tick < 80; tick += step) framePair(subject, runningControl, tick, true, false, 0);

            for (int duration : new int[]{holdTicks, 1, 7, 35}) {
                float start = tick;
                boolean changedPose = false;
                for (; tick < start + duration; tick += step) {
                    framePair(subject, runningControl, tick, true, true, start);
                    if (tick >= start + 1) {
                        assertTrue(subject.useContributionCount() > 0, "Real use layer must actually be active");
                        changedPose |= maxDifference(subject.pose(), runningControl.pose()) > 0.05f;
                    }
                    assertFinite(subject.pose());
                }
                if (duration > 1) assertTrue(changedPose, "Raising the shield must change the real running pose");

                float release = tick;
                Map<String, List<float[]>> limbSamples = new LinkedHashMap<>();
                LIMBS.forEach(name -> limbSamples.put(name, new ArrayList<>()));
                for (; tick < release + 120; tick += step) {
                    framePair(subject, runningControl, tick, true, false, 0);
                    assertFinite(subject.pose());
                    if (tick >= release + 10) {
                        assertEquals(0, subject.useContributionCount(),
                                "Shield layer must stop contributing after release at tick " + tick);
                        assertArrayEquals(runningControl.pose(), subject.pose(), EPSILON,
                                "All bones must return to the running control, including both body halves; tick " + tick);
                        for (String limb : LIMBS) limbSamples.get(limb).add(subject.rotation(limb));
                    }
                }
                for (String limb : LIMBS) {
                    List<float[]> samples = limbSamples.get(limb);
                    float[] first = samples.getFirst();
                    assertTrue(samples.stream().anyMatch(sample -> maxDifference(first, sample) > 0.01f),
                            limb + " must keep moving after releasing the shield, not merely settle on a frozen pose");
                }
            }
            assertTrue(assets.evaluationErrors.isEmpty(), () -> String.join("\n", assets.evaluationErrors));
        }
    }

    private static void framePair(Fixture subject, Fixture control, float tick, boolean running,
            boolean using, float useStart) {
        subject.frame(tick, running, using, useStart);
        control.frame(tick, running, false, 0);
    }

    @Test
    void tridentToMaceSwingReleasesTheArmAndRestoresItemHiding() {
        try (MockedStatic<SlashBladeCompat> slashBlade = mockStatic(SlashBladeCompat.class);
             MockedStatic<TouhouLittleMaidCompat> maid = mockStatic(TouhouLittleMaidCompat.class);
             MockedStatic<TacCompat> tac = mockStatic(TacCompat.class);
             MockedStatic<SWarfareCompat> swarfare = mockStatic(SWarfareCompat.class);
             MockedStatic<SpellbooksCompat> spells = mockStatic(SpellbooksCompat.class)) {
            assets.evaluationErrors.clear();
            Fixture subject = new Fixture(InteractionHand.MAIN_HAND, true);
            Fixture control = new Fixture(InteractionHand.MAIN_HAND, true);
            control.swingsEnabled = false;
            float[] firstRunningArm = null;
            boolean armMoved = false;
            for (int tick = 0; tick <= 140; tick++) {
                if (tick == 41) {
                    subject.mainHand = new ItemStack(Items.MACE);
                    control.mainHand = new ItemStack(Items.MACE);
                } else if (tick == 90) {
                    subject.mainHand = new ItemStack(Items.TRIDENT);
                    control.mainHand = new ItemStack(Items.TRIDENT);
                } else if (tick == 110) {
                    subject.mainHand = ItemStack.EMPTY;
                    control.mainHand = ItemStack.EMPTY;
                }
                // Switch during the original swing, then attempt another swing before it ends.
                boolean swinging = tick >= 40 && tick < 49;
                int swingTime = tick >= 43 ? tick - 43 : tick - 40;
                subject.swing(swinging, swingTime);
                control.swing(swinging, swingTime);
                framePair(subject, control, tick, true, false, 0);
                if (tick == 40) {
                    assertTrue(subject.swing.getCurrentAnimation().endsWith("swing:spear"));
                    assertEquals(0, subject.bones.get("RightHandLocator").getScaleX(), EPSILON);
                } else if (tick == 41 || tick == 43) {
                    assertTrue(subject.swing.getCurrentAnimation().endsWith("swing$minecraft:mace"));
                    assertTrue(subject.swingContributionCount() > 0);
                }
                if (tick >= 82) {
                    assertEquals(0, subject.swingContributionCount(), "Finished swings must release their bones");
                    assertArrayEquals(control.pose(), subject.pose(), EPSILON);
                }
                if (tick >= 90 && tick < 110) {
                    assertEquals(0, subject.bones.get("RightHandLocator").getScaleX(), EPSILON,
                            "Returning to the custom trident must hide the vanilla item again");
                }
                if (tick >= 120) {
                    float[] arm = subject.rotation("RightArm");
                    if (firstRunningArm == null) firstRunningArm = arm;
                    else armMoved |= maxDifference(firstRunningArm, arm) > 0.01f;
                }
            }
            assertTrue(armMoved, "The right arm must follow running after putting the weapon away");
            assertEquals(ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME,
                    assets.animations.get("swing$minecraft:mace").loop,
                    "Do not mutate the shared animation or the loop policy of other controllers");
            assertEquals(ILoopType.EDefaultLoopTypes.LOOP, assets.animations.get("hold_mainhand$minecraft:mace").loop);
            assertTrue(assets.evaluationErrors.isEmpty(), () -> String.join("\n", assets.evaluationErrors));
        }
    }

    @Test
    void switchingItemsCancelsAnUnfinishedSwingWithoutAnotherAttack() {
        try (MockedStatic<SlashBladeCompat> slashBlade = mockStatic(SlashBladeCompat.class);
             MockedStatic<TouhouLittleMaidCompat> maid = mockStatic(TouhouLittleMaidCompat.class);
             MockedStatic<TacCompat> tac = mockStatic(TacCompat.class);
             MockedStatic<SWarfareCompat> swarfare = mockStatic(SWarfareCompat.class);
             MockedStatic<SpellbooksCompat> spells = mockStatic(SpellbooksCompat.class)) {
            assets.evaluationErrors.clear();
            Fixture subject = new Fixture(InteractionHand.MAIN_HAND, true);
            for (int tick = 0; tick <= 68; tick++) {
                if (tick == 48) subject.mainHand = new ItemStack(Items.MACE);
                if (tick == 67) subject.mainHand = new ItemStack(Items.TRIDENT);
                boolean swinging = (tick >= 40 && tick < 46) || (tick >= 60 && tick < 66);
                subject.swing(swinging, tick >= 60 ? tick - 60 : tick - 40);
                subject.frame(tick, true, false, 0);
                if (tick == 47 || tick == 66) assertTrue(subject.swingContributionCount() > 0);
                if (tick == 48 || tick == 67) assertEquals(0, subject.swingContributionCount(),
                        "Switching items must cancel the old clip immediately, not wait for its ending pose");
                if (tick == 67) assertEquals(0, subject.bones.get("RightHandLocator").getScaleX(), EPSILON);
            }
            assertTrue(assets.evaluationErrors.isEmpty(), () -> String.join("\n", assets.evaluationErrors));
        }
    }

    private static float maxDifference(float[] left, float[] right) {
        float result = 0;
        for (int i = 0; i < left.length; i++) result = Math.max(result, Math.abs(left[i] - right[i]));
        return result;
    }

    private static void assertFinite(float[] values) {
        for (float value : values) assertTrue(Float.isFinite(value), "Animation must not produce NaN or infinity");
    }

    private static final class Fixture {
        private final LivingEntity entity = mock(LivingEntity.class);
        @SuppressWarnings("unchecked")
        private final LivingAnimatable<LivingEntity> animatable = mock(LivingAnimatable.class);
        private final LivingEntityFrameState<LivingEntity> tracker = new LivingEntityFrameState<>(entity);
        private final AnimatedGeoModel model = new AnimatedGeoModel(assets.model);
        private final AnimationData manager = new AnimationData();
        private final AnimationProcessor<LivingEntity> processor = new AnimationProcessor<>(animatable);
        private final CompositeAnimationController<LivingAnimatable<?>> use;
        private final CompositeAnimationController<LivingAnimatable<?>> swing;
        private final Map<String, IBone> bones = new LinkedHashMap<>();
        private ItemStack mainHand;
        private ItemStack offHand;
        private boolean swingsEnabled = true;
        private boolean running;
        private boolean using;
        private float tick;
        private int useTicks;
        private int previousTick = -1;

        Fixture(InteractionHand hand) {
            this(hand, false);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        Fixture(InteractionHand hand, boolean weapons) {
            ItemStack shield = new ItemStack(Items.SHIELD);
            mainHand = weapons ? new ItemStack(Items.TRIDENT) : hand == InteractionHand.MAIN_HAND ? shield : ItemStack.EMPTY;
            offHand = !weapons && hand == InteractionHand.OFF_HAND ? shield : ItemStack.EMPTY;
            when(entity.getItemInHand(InteractionHand.MAIN_HAND)).thenAnswer(call -> mainHand);
            when(entity.getItemInHand(InteractionHand.OFF_HAND)).thenAnswer(call -> offHand);
            when(entity.getMainHandItem()).thenAnswer(call -> mainHand);
            when(entity.getOffhandItem()).thenAnswer(call -> offHand);
            // Vanilla getItemBySlot never returns null; mirror the hand stacks so use-script
            // functions that resolve items by equipment slot (ctrl.use) see the real hands.
            when(entity.getItemBySlot(any())).thenAnswer(call -> switch ((EquipmentSlot) call.getArgument(0)) {
                case MAINHAND -> mainHand;
                case OFFHAND -> offHand;
                default -> ItemStack.EMPTY;
            });
            when(entity.isUsingItem()).thenAnswer(call -> using);
            when(entity.isSprinting()).thenAnswer(call -> running);
            when(entity.getUsedItemHand()).thenReturn(hand);
            when(entity.getTicksUsingItem()).thenAnswer(call -> useTicks);
            when(entity.onGround()).thenReturn(true);
            when(animatable.getEntity()).thenReturn(entity);
            when(animatable.getAnimationData()).thenReturn(manager);
            when(animatable.getPositionTracker()).thenReturn(tracker);
            when(animatable.getSeekTime()).thenAnswer(call -> tick);
            when(animatable.getAnimation(anyString())).thenAnswer(call -> assets.animations.get(call.getArgument(0)));
            when(animatable.getAnimationEntries(anyString())).thenAnswer(call -> assets.controllers.get(call.getArgument(0)));
            ModelAssembly assembly = mock(ModelAssembly.class);
            ServerModelInfo info = mock(ServerModelInfo.class);
            when(info.getFormatVersion()).thenReturn(65535);
            when(assembly.getModelData()).thenReturn(info);
            when(animatable.getModelAssembly()).thenReturn(assembly);
            ConditionManager conditions = new ConditionManager();
            assets.animations.keySet().forEach(conditions::addTest);
            when(animatable.getModelConfig()).thenReturn(conditions);

            manager.addAnimationController(new CompositeAnimationController<>(animatable, "player.main", 0.1f,
                    (event, evaluator) -> IAnimationPredicate.playLoopAnimation(event, entity.isSprinting() ? "run" : "walk")));
            manager.addAnimationController(new CompositeAnimationController<>(animatable, "player.post_main", 0,
                    new StopAnimationPredicate()));
            manager.addAnimationController(new CompositeAnimationController<>(animatable, "player.hold_offhand", 0.1f,
                    new OffHandHoldPredicate()));
            ItemHoldAnimationPredicate swingPredicate = new ItemHoldAnimationPredicate();
            swing = new CompositeAnimationController<>(animatable, "player.swing", 0,
                    (event, evaluator) -> swingsEnabled ? swingPredicate.predicate(event, evaluator) : PlayState.STOP);
            if (weapons) {
                manager.addAnimationController(new CompositeAnimationController<>(animatable, "player.hold_mainhand", 0.1f,
                        new MainHandHoldPredicate()));
                manager.addAnimationController(swing);
            }
            manager.addAnimationController(new CompositeAnimationController<>(animatable, "player.post_swing", 0,
                    new StopAnimationPredicate()));
            use = new CompositeAnimationController<>(animatable, "player.use", 0.1f,
                    new InteractionHandAnimationPredicate());
            manager.addAnimationController(use);
            processor.initBones(model, assets.events);
            model.bones().values().forEach(bone -> bones.put(bone.getName(), bone));
        }

        void frame(float tick, boolean running, boolean using, float useStart) {
            this.tick = tick;
            this.running = running;
            this.using = using;
            this.useTicks = using ? (int) (tick - useStart) + 1 : 0;
            if ((int) tick != previousTick) {
                tracker.onTickUpdate((int) tick, previousTick);
                previousTick = (int) tick;
            }
            EntityModelData data = new EntityModelData();
            AnimationEvent<AnimatableEntity<LivingEntity>> event = new AnimationEvent<>(animatable,
                    tick, running ? 1.0f : 0.5f, (int) tick, tick % 1, tick % 1, true, false, data);
            event.currentTick = tick;
            processor.tickAnimation(event, new AnimationContext<>(entity, animatable, event, data), true, false);
        }

        int useContributionCount() {
            int[] count = {0};
            use.forEachTransform(provider -> count[0]++);
            return count[0];
        }

        void swing(boolean swinging, int time) {
            entity.swinging = swinging;
            entity.swingingArm = InteractionHand.MAIN_HAND;
            entity.swingTime = swinging ? time : 0;
        }

        int swingContributionCount() {
            int[] count = {0};
            swing.forEachTransform(provider -> count[0]++);
            return count[0];
        }

        float[] pose() { return model.getMatrixData(); }

        float[] rotation(String name) {
            IBone bone = bones.get(name);
            assertNotNull(bone, "Missing real model limb " + name);
            return new float[]{bone.getRotationX(), bone.getRotationY(), bone.getRotationZ()};
        }
    }

    private record Assets(GeoModel model, Map<String, Animation> animations,
            Map<String, AnimationController> controllers, Object2ReferenceOpenHashMap<String, List<IValue>> events,
            List<String> parseErrors, List<String> evaluationErrors) {
        @SuppressWarnings("unchecked")
        static Assets load() throws Exception {
            Map<String, byte[]> files = new LinkedHashMap<>();
            files.put("ysm.json", resource("ysm.json"));
            JsonObject player = JsonParser.parseString(new String(files.get("ysm.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("files").getAsJsonObject("player");
            player.getAsJsonObject("model").entrySet().forEach(entry -> putResource(files, entry.getValue().getAsString()));
            player.getAsJsonObject("animation").entrySet().forEach(entry -> putResource(files, entry.getValue().getAsString()));
            player.getAsJsonArray("animation_controllers").forEach(entry -> putResource(files, entry.getAsString()));
            String useScript = "functions/ArrowShoot@player_ctrl_use.molang";
            putResource(files, useScript);
            RawYsmModel raw;
            try (YSMFolderDeserializer decoder = new YSMFolderDeserializer(new LinkedHashMap<>(files))) {
                raw = decoder.deserialize();
            }

            List<String> parseErrors = new ArrayList<>();
            List<String> evaluationErrors = new ArrayList<>();
            ContextBinding ysm = new ContextBinding();
            ysm.livingEntityVar("has_mainhand", context -> !context.entity().getMainHandItem().isEmpty());
            ysm.var("head_pitch", context -> context.data().headPitch);
            ysm.var("head_yaw", context -> context.data().netHeadYaw);
            ysm.function("play_sound", new SoundFunction.PlaySoundFunction());
            ContextBinding ctrl = new ContextBinding();
            ctrl.constValue("idle", false);
            ctrl.constValue("playing_extra_animation", false);
            ctrl.constValue("state_continue", 2);
            ctrl.function("use", HandRenderFunction.createWhenUsing());
            MolangParser parser = new MolangParser(Map.of("ysm", ysm, "ctrl", ctrl)) {
                @Override public IValue parseExpression(String text, boolean script) {
                    try {
                        IValue compiled = parseExpressionUnsafe(text, script);
                        return new IValue() {
                            @Override public Object evalUnsafe(ExpressionEvaluator<?> evaluator) {
                                return compiled.evalUnsafe(evaluator);
                            }
                            @Override public Object evalSafe(ExpressionEvaluator<?> evaluator) {
                                try { return compiled.evalUnsafe(evaluator); }
                                catch (Throwable error) {
                                    evaluationErrors.add(text + ": " + error);
                                    return null;
                                }
                            }
                        };
                    } catch (Exception error) {
                        parseErrors.add(text + ": " + error);
                        throw new AssertionError(error);
                    }
                }
            };
            try (MockedStatic<GeckoLibCache> cache = mockStatic(GeckoLibCache.class)) {
                cache.when(GeckoLibCache::getMolangParser).thenReturn(parser);
                Method buildMesh = YSMClientMapper.class.getDeclaredMethod("buildMesh", RawYsmModel.RawGeometry.class,
                        GeometryDescription.class, int.class, YSMClientMapper.TranslucencyScanner.class, boolean.class);
                buildMesh.setAccessible(true);
                GeoModel model = (GeoModel) buildMesh.invoke(null, raw.mainEntity.mainModel,
                        YSMClientMapper.buildContext(raw.mainEntity.mainModel), 1, null, false);
                Method buildAnimations = YSMClientMapper.class.getDeclaredMethod("buildAnimations",
                        RawYsmModel.RawAnimationFile.class, boolean.class);
                buildAnimations.setAccessible(true);
                Map<String, Animation> animations = new LinkedHashMap<>();
                for (RawYsmModel.RawAnimationFile source : raw.mainEntity.animationFiles.values()) {
                    RawYsmModel.RawAnimationFile selected = new RawYsmModel.RawAnimationFile();
                    source.animations.forEach((name, animation) -> {
                        if (CLIPS.contains(name)) selected.animations.put(name, animation);
                    });
                    animations.putAll((Map<String, Animation>) buildAnimations.invoke(null, selected, raw.properties.mergeMultilineExpr));
                }
                Method buildControllers = YSMClientMapper.class.getDeclaredMethod("buildControllers", Map.class, boolean.class);
                buildControllers.setAccessible(true);
                Map<String, AnimationController> controllers = new LinkedHashMap<>();
                for (RawYsmModel.RawAnimationControllerFile file : raw.mainEntity.animationControllerFiles) {
                    controllers.putAll((Map<String, AnimationController>) buildControllers.invoke(null, file.controllers,
                            raw.properties.mergeMultilineExpr));
                }
                Object2ReferenceOpenHashMap<String, List<IValue>> events = new Object2ReferenceOpenHashMap<>();
                events.put("player_ctrl_use", List.of(parser.parseExpression(new String(files.get(useScript), StandardCharsets.UTF_8), false)));
                return new Assets(model, animations, controllers, events, parseErrors, evaluationErrors);
            }
        }

        private static void putResource(Map<String, byte[]> files, String path) {
            try { files.put(path, resource(path)); }
            catch (IOException error) { throw new AssertionError("Missing shipped fixture " + path, error); }
        }

        private static byte[] resource(String path) throws IOException {
            try (InputStream stream = SaintShieldAnimationRegressionTest.class.getResourceAsStream(ROOT + path)) {
                if (stream == null) throw new IOException(ROOT + path);
                return stream.readAllBytes();
            }
        }
    }
}
