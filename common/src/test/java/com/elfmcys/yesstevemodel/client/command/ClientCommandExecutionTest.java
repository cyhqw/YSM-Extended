package com.elfmcys.yesstevemodel.client.command;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ClientCommandExecutionTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void reloadReportsCompletionOnlyWhenTheAsynchronousLoaderCompletes() throws Exception {
        try (Fixture fixture = new Fixture()) {
            AtomicReference<Consumer<ClientModelManager.LocalReloadResult>> completion = fixture.acceptReload();
            assertEquals(1, fixture.execute("ysm model reload"));
            assertEquals(1, fixture.messages.size());
            assertTrue(fixture.messages.getFirst().contains("正在重新扫描"));
            assertTrue(fixture.errors.isEmpty());

            completion.get().accept(new ClientModelManager.LocalReloadResult(true, 7, 43, null));
            assertTrue(fixture.messages.getLast().contains("已重载 7 个本地模型（43 ms）"));
            fixture.models.verify(() -> ClientModelManager.reloadLocalModels(any()), times(1));
        }
    }

    @Test
    void reloadFailureIsShownAsAnErrorWithoutSuccessFeedback() throws Exception {
        try (Fixture fixture = new Fixture()) {
            var completion = fixture.acceptReload();
            fixture.execute("openysm reload");
            completion.get().accept(new ClientModelManager.LocalReloadResult(false, 0, 10, Component.literal("bad custom model")));
            assertEquals(1, fixture.errors.size());
            assertTrue(fixture.errors.getFirst().contains("bad custom model"));
            assertTrue(fixture.messages.stream().noneMatch(message -> message.contains("已重载")));
        }
    }

    @Test
    void aBusyLoaderDoesNotPretendToStartAnotherReload() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.models.when(() -> ClientModelManager.reloadLocalModels(any())).thenReturn(false);
            assertEquals(0, fixture.execute("ysm reload"));
            assertTrue(fixture.messages.isEmpty());
            assertTrue(fixture.errors.getFirst().contains("正在加载或重载"));
        }
    }

    @Test
    void reloadOutsideAWorldDoesNotScheduleWork() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.client.player = null;
            assertEquals(0, fixture.execute("ysm reload"));
            fixture.models.verify(() -> ClientModelManager.reloadLocalModels(any()), never());
            assertFalse(fixture.errors.isEmpty());
        }
    }

    @Test
    void playExecutesTheRequestedLocalAnimationWithItsFullIdentifier() throws Exception {
        try (Fixture fixture = new Fixture()) {
            String animation = "animation.weapon/sword:attack";
            when(fixture.capability.isModelReady()).thenReturn(true);
            when(fixture.capability.getAnimation(animation)).thenReturn(mock(Animation.class));
            assertEquals(1, fixture.execute("ysm play @s " + animation));
            verify(fixture.capability).requestModelSwitch(animation);
            assertTrue(fixture.errors.isEmpty());
        }
    }

    @Test
    void stopAndDisableCommandsChangeTheLocalPlayerState() throws Exception {
        try (Fixture fixture = new Fixture()) {
            assertEquals(1, fixture.execute("ysm play stop"));
            assertEquals(1, fixture.execute("ysm model disable @s true"));
            verify(fixture.capability).clearModelSwitch();
            verify(fixture.capability).setForceDisabled(true);
        }
    }

    @Test
    void anUnknownAnimationFailsWithoutChangingTheCurrentAnimation() throws Exception {
        try (Fixture fixture = new Fixture()) {
            when(fixture.capability.isModelReady()).thenReturn(true);
            assertEquals(0, fixture.execute("ysm play missing/animation"));
            verify(fixture.capability, never()).requestModelSwitch(anyString());
            assertTrue(fixture.errors.getFirst().contains("没有动画"));
        }
    }

    @Test
    void connectedServerOwnsYsmCommandsWhileClientAliasRemainsAvailable() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.mode.when(ClientOnlyMode::isActive).thenReturn(false);
            fixture.network.when(NetworkHandler::isClientConnected).thenReturn(true);
            CommandSyntaxException unknown = assertThrows(CommandSyntaxException.class, () -> fixture.execute("ysm model reload"));
            assertSame(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand(), unknown.getType(),
                    "Both loaders pass unknown client commands through to the server");
            assertEquals(1, fixture.execute("ysmclient help"));
            assertEquals(0, fixture.execute("ysmclient reload"));
            fixture.models.verify(() -> ClientModelManager.reloadLocalModels(any()), never());
        }
    }

    private static final class Fixture implements AutoCloseable {
        final Minecraft client = mock(Minecraft.class);
        final LocalPlayer player = mock(LocalPlayer.class);
        final PlayerCapability capability = mock(PlayerCapability.class);
        final MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class);
        final MockedStatic<ClientModelManager> models = mockStatic(ClientModelManager.class);
        final MockedStatic<PlayerCapability> capabilities = mockStatic(PlayerCapability.class);
        final MockedStatic<ClientOnlyMode> mode = mockStatic(ClientOnlyMode.class);
        final MockedStatic<NetworkHandler> network = mockStatic(NetworkHandler.class);
        final CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        final List<String> messages = new ArrayList<>();
        final List<String> errors = new ArrayList<>();

        Fixture() {
            mode.when(ClientOnlyMode::isActive).thenReturn(true);
            client.player = player;
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            capabilities.when(() -> PlayerCapability.get(player)).thenReturn(Optional.of(capability));
            ClientCommands.register(dispatcher, (source, message) -> messages.add(message.getString()),
                    (source, message) -> errors.add(message.getString()));
        }

        AtomicReference<Consumer<ClientModelManager.LocalReloadResult>> acceptReload() {
            AtomicReference<Consumer<ClientModelManager.LocalReloadResult>> completion = new AtomicReference<>();
            models.when(() -> ClientModelManager.reloadLocalModels(any())).thenAnswer(invocation -> {
                completion.set(invocation.getArgument(0));
                return true;
            });
            return completion;
        }

        int execute(String command) throws Exception { return dispatcher.execute(command, new Object()); }

        @Override
        public void close() {
            network.close();
            mode.close();
            capabilities.close();
            models.close();
            minecraft.close();
        }
    }
}
