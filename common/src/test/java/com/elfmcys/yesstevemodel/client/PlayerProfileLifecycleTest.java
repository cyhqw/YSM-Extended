package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.audio.AudioStreamCache;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.animation.molang.MolangEventDispatcher;
import com.elfmcys.yesstevemodel.client.animation.molang.struct.RoamingStruct;
import com.elfmcys.yesstevemodel.client.event.AnimationLockEvent;
import com.elfmcys.yesstevemodel.client.event.ClientPlayerCloneEvent;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.molang.runtime.Struct;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SCompleteFeedbackPacket;
import com.elfmcys.yesstevemodel.network.message.C2SRequestExecuteMolangPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.api.capability.CapabilityLifecycle;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real capabilities and animation storage; graphics/audio boundaries are replaced for headless execution. */
class PlayerProfileLifecycleTest {
    private static final String SCOPE = "server:example.org:25565";
    private static final String ALICE = "custom/alice";
    private static final String BOB = "custom/bob";

    @TempDir
    Path root;

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void savedSettingsWinAfterPlayerInitControllerResetAndReconnect(boolean serverMode) throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            if (serverMode) fixture.serverMode();
            fixture.store.open(SCOPE);
            fixture.store.saveModelSettings(fixture.store.contextKey(), ALICE,
                    Map.of("v.hat", 0.25f, "v.roaming.hair", 0.0f));
            fixture.store.setForceDisabled(true);
            fixture.store.setAnimationLocked(true);
            PlayerCapability player = fixture.player(ALICE);
            AnimationLockEvent.restoreLock();
            AnimationContext<?> firstFrame = fixture.frame(player);
            assertValue(firstFrame, "v.hat", 0.25f);
            assertValue(firstFrame, "v.roaming.hair", 0.0f);
            assertEquals(!serverMode, player.isForceDisabled());
            assertTrue(AnimationLockEvent.isLocked());

            ClientModelSettings.execute(player, "v.hat=0.75;v.roaming.hair=0.5;");
            fixture.frame(player);
            player.clearAnimationControllers();
            AnimationContext<?> resetFrame = fixture.frame(player);
            assertValue(resetFrame, "v.hat", 0.75f);
            assertValue(resetFrame, "v.roaming.hair", 0.5f);
            assertEquals(!serverMode, player.isForceDisabled());

            fixture.store.close();
            fixture.store.open(SCOPE);
            PlayerCapability reconnected = fixture.player(ALICE);
            AnimationLockEvent.restoreLock();
            AnimationContext<?> reconnectFrame = fixture.frame(reconnected);
            assertValue(reconnectFrame, "v.hat", 0.75f);
            assertValue(reconnectFrame, "v.roaming.hair", 0.5f);
            assertEquals(!serverMode, reconnected.isForceDisabled());
            assertTrue(AnimationLockEvent.isLocked());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void respawningAndSwitchingModelsRetainsOrdinaryAndRoamingControls(boolean serverMode) throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            if (serverMode) fixture.serverMode();
            fixture.store.open(SCOPE);
            PlayerCapability original = fixture.player(ALICE);
            fixture.frame(original);
            ClientModelSettings.execute(original, "v.hat=0.375;v.roaming.hair=0.625;");
            fixture.frame(original);
            original.setForceDisabled(true);

            PlayerCapability clone = fixture.freshPlayer();
            fixture.respawn(original, clone);
            AnimationContext<?> cloneFrame = fixture.frame(clone);
            assertValue(cloneFrame, "v.hat", 0.375f);
            assertValue(cloneFrame, "v.roaming.hair", 0.625f);
            assertTrue(clone.isForceDisabled());
            assertNull(original.getServerVarContainer());

            clone.initModelWithTexture(BOB, "skin");
            fixture.frame(clone);
            clone.getServerVarContainer().putProperty(StringPool.computeIfAbsent("hair"), 0.125f);
            clone.initModelWithTexture(ALICE, "skin");
            AnimationContext<?> switchedBack = fixture.frame(clone);
            assertValue(switchedBack, "v.hat", 0.375f);
            assertValue(switchedBack, "v.roaming.hair", 0.625f);
            assertEquals(0.125f, fixture.store.getModelSettings(BOB).get("v.roaming.hair"));
            assertEquals(0.625f, fixture.store.getModelSettings(ALICE).get("v.roaming.hair"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void respawningAfterDeadPlayerStateWasEvictedRestoresSettings(boolean modelAlreadyLoaded) throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            fixture.store.open(SCOPE);
            PlayerCapability original = fixture.player(ALICE);
            fixture.frame(original);
            ClientModelSettings.execute(original, "v.hat=0.375;v.roaming.hair=0.625;");
            fixture.frame(original);
            original.setForceDisabled(true);

            // The death screen can outlive the tick that releases the removed player's capability.
            when(original.getEntity().isRemoved()).thenReturn(true);
            fixture.states.retainLevel(fixture.level);
            assertTrue(fixture.states.get(original.getEntity(), PlayerCapability.class,
                    () -> fail("A dead player must not recreate its discarded state")).isEmpty());

            PlayerCapability clone = fixture.freshPlayer();
            if (modelAlreadyLoaded) {
                clone.initModelWithTexture(ALICE, "skin");
                fixture.frame(clone);
            }
            fixture.respawn(original, clone);
            if (!modelAlreadyLoaded) clone.initModelWithTexture(ALICE, "skin");

            AnimationContext<?> respawnFrame = fixture.frame(clone);
            assertValue(respawnFrame, "v.hat", 0.375f);
            assertValue(respawnFrame, "v.roaming.hair", 0.625f);
            assertTrue(clone.isForceDisabled());

            // The replacement player must keep recording edits, including direct roaming changes.
            ClientModelSettings.execute(clone, "v.hat=0.75;");
            fixture.frame(clone);
            clone.getServerVarContainer().putProperty(StringPool.computeIfAbsent("hair"), 0.25f);
            fixture.store.close();
            fixture.store.open(SCOPE);
            AnimationContext<?> reconnectFrame = fixture.frame(fixture.player(ALICE));
            assertValue(reconnectFrame, "v.hat", 0.75f);
            assertValue(reconnectFrame, "v.roaming.hair", 0.25f);
        }
    }

    @Test
    void oldPlayerCallbacksCannotOverwriteTheSameServersNewConnection() throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            fixture.store.open(SCOPE);
            PlayerCapability oldPlayer = fixture.player(ALICE);
            fixture.frame(oldPlayer);
            Struct oldRoaming = oldPlayer.getServerVarContainer();
            oldRoaming.putProperty(StringPool.computeIfAbsent("hair"), 0.375f);
            oldPlayer.setForceDisabled(true);
            ClientModelSettings.execute(oldPlayer, "v.hat=0.875;");
            fixture.store.close();
            fixture.store.open(SCOPE);
            PlayerCapability newPlayer = fixture.player(ALICE);
            fixture.frame(newPlayer);

            oldRoaming.putProperty(StringPool.computeIfAbsent("hair"), 0.875f);
            oldPlayer.setForceDisabled(false);
            fixture.frame(oldPlayer);

            assertEquals(0.375f, fixture.store.getModelSettings(ALICE).get("v.roaming.hair"));
            assertFalse(fixture.store.getModelSettings(ALICE).containsKey("v.hat"));
            assertTrue(fixture.store.isForceDisabled());
            newPlayer.getServerVarContainer().putProperty(StringPool.computeIfAbsent("hair"), 0.125f);
            assertEquals(0.125f, fixture.store.getModelSettings(ALICE).get("v.roaming.hair"));
        }
    }

    @Test
    void quittingDuringInitializationDoesNotSaveDefaultsOverExistingPreferences() throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            fixture.store.open(SCOPE);
            fixture.store.saveModelSettings(fixture.store.contextKey(), ALICE, Map.of("v.roaming.hair", 0.25f));
            PlayerCapability player = fixture.player(ALICE);
            // Defaults can run on an animation worker while the client thread begins disconnecting.
            player.getServerVarContainer().putProperty(StringPool.computeIfAbsent("hair"), 1.0f);
            fixture.store.close();
            fixture.store.open(SCOPE);
            assertEquals(0.25f, fixture.store.getModelSettings(ALICE).get("v.roaming.hair"));
            PlayerCapability reconnected = fixture.player(ALICE);
            fixture.frame(reconnected);
            reconnected.getServerVarContainer().putProperty(StringPool.computeIfAbsent("hair"), 0.5f);
            assertEquals(0.5f, fixture.store.getModelSettings(ALICE).get("v.roaming.hair"));
        }
    }

    @Test
    void zeroAndVariablesBeyondTheNetworkLimitStillPersistLocally() {
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(SCOPE);
        String context = store.contextKey();
        RoamingStruct roaming = new RoamingStruct(123, new Int2FloatOpenHashMap(),
                (name, value) -> store.saveModelSettings(context, ALICE,
                        Map.of("v.roaming." + StringPool.getString(name), value)));
        roaming.putProperty(StringPool.computeIfAbsent("initial_zero"), 0.0f);
        for (int index = 0; index <= RoamingStruct.MAX_VARS; index++) {
            roaming.putProperty(StringPool.computeIfAbsent("setting_" + index), index + 0.25f);
        }
        store.close();

        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(SCOPE);
        assertEquals(RoamingStruct.MAX_VARS + 2, restarted.getModelSettings(ALICE).size());
        assertEquals(0.0f, restarted.getModelSettings(ALICE).get("v.roaming.initial_zero"));
        assertEquals(RoamingStruct.MAX_VARS + 0.25f,
                restarted.getModelSettings(ALICE).get("v.roaming.setting_" + RoamingStruct.MAX_VARS));
    }

    @Test
    void serverFullResetsRestoreAndResendPreferencesWithoutChangingServerVisibility() throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            fixture.store.open(SCOPE);
            fixture.store.saveModelSettings(fixture.store.contextKey(), ALICE, Map.of("v.roaming.hair", 0.25f));
            fixture.store.setForceDisabled(true);
            PlayerCapability player = fixture.player(ALICE);
            fixture.frame(player);
            fixture.serverMode();
            player.resetServerState();
            Int2FloatOpenHashMap serverValues = new Int2FloatOpenHashMap();
            int hair = StringPool.computeIfAbsent("hair");
            serverValues.put(hair, 0.75f);
            player.updateMolangVars(101, serverValues);
            player.onModelLoaded(fixture.models.get(ALICE));
            assertEquals(0.75f, ((Number) player.getServerVarContainer().getProperty(hair)).floatValue());
            player.setForceDisabled(false);
            assertValue(fixture.frame(player), "v.roaming.hair", 0.25f);
            player.tickAnimations();
            C2SCompleteFeedbackPacket feedback = fixture.sent.stream().filter(C2SCompleteFeedbackPacket.class::isInstance)
                    .map(C2SCompleteFeedbackPacket.class::cast).findFirst().orElseThrow();
            assertEquals(101, feedback.feedbackData().entityId());
            assertEquals(0.25f, feedback.feedbackData().stringValues().getFloat("hair"));
            // Even an empty full state received again must be accepted, restored, and sent back.
            fixture.sent.clear();
            player.updateMolangVars(101, new Int2FloatOpenHashMap());
            assertValue(fixture.frame(player), "v.roaming.hair", 0.25f);
            player.tickAnimations();
            assertTrue(fixture.sent.stream().anyMatch(C2SCompleteFeedbackPacket.class::isInstance));
            player.getServerVarContainer().putProperty(hair, 0.5f);
            assertFalse(player.isForceDisabled());
            assertTrue(fixture.store.isForceDisabled());
            assertEquals(0.5f, fixture.store.getModelSettings(ALICE).get("v.roaming.hair"));
        }
    }

    @Test
    void serverExpressionsAndDeltasRestoreSavedValuesWithoutFeedbackLoops() throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            fixture.serverMode();
            fixture.store.open(SCOPE);
            PlayerCapability player = fixture.player(ALICE);
            fixture.frame(player);
            ClientModelSettings.execute(player, "v.hat=0.375;v.roaming.hair=0.625;");
            fixture.frame(player);
            player.tickAnimations();
            fixture.sent.clear();

            ClientModelSettings.executeFromServer(player, GeckoLibCache.parseSimpleExpression("v.hat=1;v.roaming.hair=1;v.server_event=42;"));
            AnimationContext<?> frame = fixture.frame(player);
            assertValue(frame, "v.hat", 0.375f);
            assertValue(frame, "v.roaming.hair", 0.625f);
            assertValue(frame, "v.server_event", 42.0f);
            assertEquals(0.625f, fixture.store.getModelSettings(ALICE).get("v.roaming.hair"));
            player.tickAnimations();
            C2SRequestExecuteMolangPacket ordinary = fixture.sent.stream().filter(C2SRequestExecuteMolangPacket.class::isInstance)
                    .map(C2SRequestExecuteMolangPacket.class::cast).findFirst().orElseThrow();
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            String restored;
            try {
                C2SRequestExecuteMolangPacket.encode(ordinary, buffer);
                restored = buffer.readUtf();
                assertEquals("v.hat=0.375;", restored);
                assertEquals(player.getEntity().getId(), buffer.readVarInt());
            } finally {
                buffer.release();
            }

            Int2FloatOpenHashMap delta = new Int2FloatOpenHashMap();
            delta.put(StringPool.computeIfAbsent("hair"), 0.0f);
            player.enqueueMolangDelta(101, delta);
            assertValue(fixture.frame(player), "v.roaming.hair", 0.625f);
            player.tickAnimations();
            fixture.sent.clear();
            ClientModelSettings.executeFromServer(player, GeckoLibCache.parseSimpleExpression(restored));
            delta.put(StringPool.computeIfAbsent("hair"), 0.625f);
            player.enqueueMolangDelta(101, delta);
            fixture.frame(player);
            player.tickAnimations();
            assertTrue(fixture.sent.isEmpty(), "Echoes of restored values must not trigger another reply");
        }
    }

    @Test
    void firstServerStateSurvivesInitializationAndLateRestoresUseTheLatestEdit() throws Exception {
        try (Fixture fixture = new Fixture(root)) {
            fixture.serverMode();
            fixture.store.open(SCOPE);
            PlayerCapability player = fixture.freshPlayer();
            Int2FloatOpenHashMap serverValues = new Int2FloatOpenHashMap();
            serverValues.put(StringPool.computeIfAbsent("hair"), 0.75f);
            player.updateMolangVars(101, serverValues);
            player.initModelWithTexture(ALICE, "skin");
            assertValue(fixture.frame(player), "v.roaming.hair", 0.75f);
            ClientModelSettings.execute(player, "v.hat=0.25;v.roaming.hair=0.5;");
            ClientModelSettings.restore(player);
            AnimationContext<?> frame = fixture.frame(player);
            assertValue(frame, "v.hat", 0.25f);
            assertValue(frame, "v.roaming.hair", 0.5f);
        }
    }

    private static void assertValue(AnimationContext<?> context, String expression, float expected) throws Exception {
        Object actual = new MolangParser(Map.of()).parseExpressionUnsafe(expression, false)
                .evalUnsafe(ExpressionEvaluator.evaluator(context));
        assertInstanceOf(Number.class, actual);
        assertEquals(expected, ((Number) actual).floatValue(), expression);
    }

    private static final class Fixture implements AutoCloseable {
        final ClientProfileStore store;
        final ClientEntityStateStore states = new ClientEntityStateStore();
        final ClientLevel level = mock(ClientLevel.class);
        final Map<String, ModelAssembly> models = new HashMap<>();
        final MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class);
        final MockedStatic<ClientOnlySelection> selection = mockStatic(ClientOnlySelection.class);
        final MockedStatic<ClientOnlyMode> mode = mockStatic(ClientOnlyMode.class);
        final MockedStatic<ClientModelManager> manager = mockStatic(ClientModelManager.class);
        final MockedStatic<UploadManager> uploads = mockStatic(UploadManager.class);
        final MockedStatic<AudioStreamCache> audio = mockStatic(AudioStreamCache.class);
        final MockedStatic<GeckoLibCache> parser = mockStatic(GeckoLibCache.class);
        final MockedStatic<NetworkHandler> network = mockStatic(NetworkHandler.class);
        final List<Object> sent = new ArrayList<>();
        final Minecraft client = mock(Minecraft.class);

        Fixture(Path root) throws Exception {
            store = new ClientProfileStore(root);
            mode.when(ClientOnlyMode::isActive).thenReturn(true);
            when(level.isClientSide()).thenReturn(true);
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            doAnswer(call -> { call.<Runnable>getArgument(0).run(); return null; }).when(client).execute(any(Runnable.class));
            network.when(() -> NetworkHandler.sendToServer(any())).thenAnswer(call -> { sent.add(call.getArgument(0)); return null; });
            selection.when(ClientOnlySelection::contextKey).thenAnswer(ignored -> store.contextKey());
            selection.when(() -> ClientOnlySelection.getModelSettings(anyString()))
                    .thenAnswer(call -> store.getModelSettings(call.getArgument(0)));
            selection.when(() -> ClientOnlySelection.saveModelSettings(any(), any(), anyMap()))
                    .thenAnswer(call -> { store.saveModelSettings(call.getArgument(0), call.getArgument(1), call.getArgument(2)); return null; });
            selection.when(ClientOnlySelection::isForceDisabled).thenAnswer(ignored -> store.isForceDisabled());
            selection.when(() -> ClientOnlySelection.setForceDisabled(anyBoolean()))
                    .thenAnswer(call -> { store.setForceDisabled(call.getArgument(0)); return null; });
            selection.when(ClientOnlySelection::isAnimationLocked).thenAnswer(ignored -> store.isAnimationLocked());
            selection.when(() -> ClientOnlySelection.setAnimationLocked(anyBoolean()))
                    .thenAnswer(call -> { store.setAnimationLocked(call.getArgument(0)); return null; });
            manager.when(() -> ClientModelManager.getModelContext(anyString()))
                    .thenAnswer(call -> Optional.ofNullable(models.get(call.getArgument(0))));
            IResourceLocatable texture = () -> Optional.of(Identifier.fromNamespaceAndPath("test", "skin"));
            uploads.when(() -> UploadManager.getOrCreateLocatableWithSize(any(), anyBoolean(), anyInt())).thenReturn(texture);
            uploads.when(() -> UploadManager.getOrCreateLocatable(any(), anyBoolean())).thenReturn(texture);
            parser.when(() -> GeckoLibCache.parseSimpleExpression(anyString()))
                    .thenAnswer(call -> new MolangParser(Map.of()).parseExpressionUnsafe(call.getArgument(0), true));
            models.put(ALICE, assembly(101));
            // Identical model-file copies can have separate IDs while sharing their runtime hash.
            models.put(BOB, assembly(101));
        }

        PlayerCapability player(String model) {
            PlayerCapability player = freshPlayer();
            player.loadClientProfile();
            player.initModelWithTexture(model, "skin");
            if (NetworkHandler.isClientConnected()) player.updateMolangVars(101, new Int2FloatOpenHashMap());
            return player;
        }

        void serverMode() {
            mode.when(ClientOnlyMode::isActive).thenReturn(false);
            network.when(NetworkHandler::isClientConnected).thenReturn(true);
        }

        PlayerCapability freshPlayer() {
            LocalPlayer entity = mock(LocalPlayer.class);
            when(entity.level()).thenReturn(level);
            client.player = entity;
            return states.get(entity, PlayerCapability.class, () -> new PlayerCapability(entity)).orElseThrow();
        }

        void respawn(PlayerCapability oldPlayer, PlayerCapability newPlayer) throws Exception {
            try (MockedStatic<PlayerCapability> capabilities = mockStatic(PlayerCapability.class);
                 MockedStatic<CapabilityLifecycle> lifecycle = mockStatic(CapabilityLifecycle.class)) {
                capabilities.when(() -> PlayerCapability.get(any(Player.class))).thenAnswer(call -> {
                    Player entity = call.getArgument(0);
                    return states.get(entity, PlayerCapability.class, () -> new PlayerCapability(entity));
                });
                // Both loaders' lifecycle hooks are no-ops; exercise the shared event with the real state store.
                var respawn = ClientPlayerCloneEvent.class.getDeclaredMethod("onClientPlayerRespawn", LocalPlayer.class, LocalPlayer.class);
                respawn.setAccessible(true);
                respawn.invoke(null, oldPlayer.getEntity(), newPlayer.getEntity());
            }
        }

        AnimationContext<?> frame(PlayerCapability player) {
            EntityModelData data = new EntityModelData();
            AnimationEvent<AnimatableEntity<Player>> event = new AnimationEvent<>(player, 0, 0, 1, 0, 0, false, false, data);
            AnimationContext<?> context = new AnimationContext<>(player.getEntity(), player, event, data);
            player.setupAnim(1.0f, false);
            player.getEvaluationContext().tickAnimation(event, context, true, false);
            return context;
        }

        ModelAssembly assembly(int hash) throws Exception {
            String[][] groups = new String[35][0];
            GeoModel geometry = new GeoModel(new GeoBone[0], groups, new boolean[3],
                    new GeometryDescription("geometry.test", 16, 16, 1, 2, new double[3]), new boolean[0]);
            PlayerModelBundle bundle = mock(PlayerModelBundle.class);
            when(bundle.getMainModel()).thenReturn(geometry);
            when(bundle.getPlayerControllerInstaller()).thenReturn(player -> { });
            AbstractTexture texture = mock(AbstractTexture.class);
            doReturn(new OrderedStringMap<>(new String[]{"skin"}, new AbstractTexture[]{texture})).when(bundle).getTextures();
            when(bundle.getDefaultTexture()).thenReturn(texture);
            Object2ReferenceOpenHashMap<String, List<IValue>> events = new Object2ReferenceOpenHashMap<>();
            events.put(MolangEventDispatcher.PLAYER_INIT, List.of(new MolangParser(Map.of())
                    .parseExpressionUnsafe("v.hat=1;v.roaming.hair=1;", true)));
            ModelResourceBundle resources = new ModelResourceBundle(Map.of(), new Object2ReferenceOpenHashMap<>(), events, Map.of());
            ServerModelInfo info = mock(ServerModelInfo.class);
            when(info.getHashId()).thenReturn(hash);
            return new ModelAssembly(bundle, Map.of(), Map.of(), resources, info, null, List.of());
        }

        @Override
        public void close() {
            store.close();
            AnimationLockEvent.restoreLock();
            parser.close();
            network.close();
            audio.close();
            uploads.close();
            manager.close();
            selection.close();
            mode.close();
            minecraft.close();
        }
    }
}
