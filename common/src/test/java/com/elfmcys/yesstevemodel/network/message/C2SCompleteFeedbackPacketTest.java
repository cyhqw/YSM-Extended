package com.elfmcys.yesstevemodel.network.message;

import com.elfmcys.yesstevemodel.capability.ModelInfoCapability;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import dev.architectury.platform.Platform;
import it.unimi.dsi.fastutil.objects.Object2FloatArrayMap;
import net.minecraft.network.Connection;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.elfmcys.yesstevemodel.api.network.PacketContext;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.TouhouMaidCompat;

import java.util.Optional;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.*;

class C2SCompleteFeedbackPacketTest {
    @TempDir static Path config;

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
        try (var platform = mockStatic(Platform.class)) {
            platform.when(Platform::getConfigFolder).thenReturn(config);
            assertNotNull(ServerModelManager.FOLDER);
        }
    }

    @Test
    void anotherPlayersFeedbackCannotBeChanged() {
        ServerPlayer sender = mock(ServerPlayer.class);
        ServerPlayer target = mock(ServerPlayer.class);
        ServerLevel level = mock(ServerLevel.class);
        when(sender.level()).thenReturn(level);
        when(level.getEntity(20)).thenReturn(target);
        try (var capabilities = mockStatic(ModelInfoCapability.class)) {
            C2SCompleteFeedbackPacket.handle(packet(11, 20), new Context(sender));
            capabilities.verifyNoInteractions();
        }
    }

    @Test
    void feedbackForOldModelIsIgnored() {
        verifyOwnModelFeedback(12, false);
    }

    @Test
    void currentOwnModelAcceptsFeedback() {
        verifyOwnModelFeedback(11, true);
    }

    private void verifyOwnModelFeedback(int hash, boolean allowed) {
        ServerPlayer sender = mock(ServerPlayer.class);
        ServerLevel level = mock(ServerLevel.class);
        when(sender.level()).thenReturn(level);
        when(level.getEntity(20)).thenReturn(sender);
        ModelInfoCapability capability = mock(ModelInfoCapability.class);
        when(capability.getModelId()).thenReturn("selected");
        ServerModelData model = mock(ServerModelData.class);
        ServerModelInfo info = mock(ServerModelInfo.class);
        when(model.getLoadedModelData()).thenReturn(info);
        when(info.getHashId()).thenReturn(11);
        C2SCompleteFeedbackPacket packet = packet(hash, 20);
        try (var capabilities = mockStatic(ModelInfoCapability.class);
             var models = mockStatic(ServerModelManager.class);
             var maids = mockStatic(TouhouMaidCompat.class)) {
            capabilities.when(() -> ModelInfoCapability.get(sender)).thenReturn(Optional.of(capability));
            models.when(() -> ServerModelManager.getModelDefinition("selected")).thenReturn(Optional.of(model));
            C2SCompleteFeedbackPacket.handle(packet, new Context(sender));
            verify(capability, allowed ? times(1) : never()).applyFeedback(sender, packet.feedbackData());
        }
    }

    private static C2SCompleteFeedbackPacket packet(int modelHash, int entityId) {
        Object2FloatArrayMap<String> values = new Object2FloatArrayMap<>();
        values.put("variable.example", 1.0f);
        return new C2SCompleteFeedbackPacket(new FeedbackData(modelHash, values, null, entityId));
    }

    private record Context(ServerPlayer sender) implements PacketContext {
        @Override public boolean isClientSide() { return false; }
        @Override public ServerPlayer getSender() { return sender; }
        @Override public Connection getConnection() { return null; }
        @Override public void enqueueWork(Runnable task) { task.run(); }
    }
}
