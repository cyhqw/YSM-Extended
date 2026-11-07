package com.elfmcys.yesstevemodel.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.elfmcys.yesstevemodel.client.gui.ExtraPlayerConfigScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.neoforged.fml.config.IConfigSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RendererEngineConfigTest {
    @TempDir
    Path directory;

    private final Map<Field, Object> originalValues = new LinkedHashMap<>();

    @BeforeEach
    void rememberConfigValues() throws IllegalAccessException {
        for (Class<?> type : new Class<?>[]{GeneralConfig.class, ExtraPlayerRenderConfig.class, LoadingStateConfig.class}) {
            for (Field field : type.getFields()) {
                if (Modifier.isStatic(field.getModifiers()) && !Modifier.isFinal(field.getModifiers())) {
                    originalValues.put(field, field.get(null));
                }
            }
        }
    }

    @AfterEach
    void restoreConfigValues() throws IllegalAccessException {
        for (Map.Entry<Field, Object> entry : originalValues.entrySet()) {
            entry.getKey().set(null, entry.getValue());
        }
    }

    @Test
    void newConfigsDoNotExposeGpuOrEngineChoices() throws Exception {
        Path path = directory.resolve("client.toml");
        try (ConfigFile loaded = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(loaded);
            assertFalse(loaded.config().contains("general.UseGpuRenderer"));
            assertFalse(loaded.config().contains("general.RendererEngine"));
            assertFalse(Files.readString(path).contains("UseGpuRenderer"));
            assertFalse(Files.readString(path).contains("Sparkle"));
        }
    }

    @Test
    void legacyGpuSettingsAreRemovedWithoutResettingOtherPreferences() throws Exception {
        Path path = directory.resolve("client.toml");
        Files.writeString(path, """
                [general]
                RendererEngine = "SPARKLE"
                UseSparkleGpuRenderer = true
                UseSparkleVectorRenderer = true
                UseGpuRenderer = true
                SoundVolume = 37.5
                [extra_player_render]
                SparklePaperDoll = true
                SparkleHeadMode = "FOLLOW"
                DisablePlayerRenderThirdPerson = true
                PlayerPosX = 37
                """);
        try (ConfigFile loaded = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(loaded);
            assertFalse(loaded.config().contains("general.UseGpuRenderer"));
            assertEquals(37.5, GeneralConfig.SOUND_VOLUME.get());
            assertTrue(ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER_THIRD_PERSON.get());
            assertEquals(37, ExtraPlayerRenderConfig.PLAYER_POS_X.get());
            String persisted = Files.readString(path);
            assertFalse(persisted.contains("UseGpuRenderer"));
            assertFalse(persisted.contains("RendererEngine"));
            assertFalse(persisted.contains("Sparkle"));
        }
        try (ConfigFile reloaded = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(reloaded);
            assertFalse(reloaded.config().contains("general.UseGpuRenderer"));
            assertEquals(37.5, GeneralConfig.SOUND_VOLUME.get());
            assertEquals(37, ExtraPlayerRenderConfig.PLAYER_POS_X.get());
        }
    }

    @Test
    void oldClientOnlyPlaceholderDoesNotDisableAutomaticServerDetection() throws Exception {
        Path path = directory.resolve("legacy-local.toml");
        Files.writeString(path, "[general]\nForceClientMode = true\nSoundVolume = 37.5\n");
        try (ConfigFile loaded = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(loaded);
            assertFalse(GeneralConfig.FORCE_CLIENT_MODE.get());
            assertEquals(37.5, GeneralConfig.SOUND_VOLUME.get());
            assertFalse(loaded.config().contains("general.ForceClientMode"));
        }
    }

    @Test
    void explicitForceLocalOverrideSurvivesReload() throws Exception {
        Path path = directory.resolve("forced-local.toml");
        Files.writeString(path, "[general]\nForceLocalMode = true\n");
        try (ConfigFile loaded = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(loaded);
            assertTrue(GeneralConfig.FORCE_CLIENT_MODE.get());
        }
        try (ConfigFile reloaded = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(reloaded);
            assertTrue(GeneralConfig.FORCE_CLIENT_MODE.get());
        }
    }

    @Test
    void extraPlayerSettingSurvivesEscAndLayoutRebuild() throws Exception {
        MinecraftTestBootstrap.initialize();
        Path path = directory.resolve("extra-player.toml");
        try (ConfigFile loaded = new ConfigFile(path);
             var minecraft = mockStatic(Minecraft.class)) {
            GeneralConfig.buildSpec().acceptConfig(loaded);
            Minecraft client = client();
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            ConfigScreen screen = new ConfigScreen();
            screen.layout();
            screen.toggleExtraPlayer();
            screen.layout(); // Minecraft rebuilds the same screen after a window/GUI scale change.
            doAnswer(call -> { screen.removed(); return null; }).when(client.gui).setScreen(null);
            screen.onClose(); // Escape, without clicking Apply or Save first.
            assertTrue(ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get());
        }
        try (ConfigFile restarted = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(restarted);
            assertTrue(ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get());
        }
    }

    @Test
    void extraPlayerSettingSurvivesScreenReplacement() throws Exception {
        MinecraftTestBootstrap.initialize();
        Path path = directory.resolve("extra-player-replaced.toml");
        try (ConfigFile loaded = new ConfigFile(path);
             var minecraft = mockStatic(Minecraft.class)) {
            GeneralConfig.buildSpec().acceptConfig(loaded);
            Minecraft client = client();
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            ConfigScreen screen = new ConfigScreen();
            screen.layout();
            screen.toggleExtraPlayer();
            screen.removed(); // Disconnecting does not call Screen.onClose.
        }
        try (ConfigFile restarted = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(restarted);
            assertTrue(ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get());
        }
    }

    @Test
    void extraPlayerCancelKeepsThePreviouslySavedPreference() throws Exception {
        MinecraftTestBootstrap.initialize();
        Path path = directory.resolve("extra-player-cancel.toml");
        try (ConfigFile loaded = new ConfigFile(path);
             var minecraft = mockStatic(Minecraft.class)) {
            GeneralConfig.buildSpec().acceptConfig(loaded);
            ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.set(true);
            ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.save();
            Minecraft client = client();
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            ConfigScreen screen = new ConfigScreen();
            screen.layout();
            screen.toggleExtraPlayer();
            doAnswer(call -> { screen.removed(); return null; }).when(client.gui).setScreen(null);
            screen.cancelEdits();
        }
        try (ConfigFile restarted = new ConfigFile(path)) {
            GeneralConfig.buildSpec().acceptConfig(restarted);
            assertTrue(ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get());
        }
    }

    private static Minecraft client() throws ReflectiveOperationException {
        Minecraft client = mock(Minecraft.class);
        // Screen now captures these final dependencies in its constructor.
        Field font = Minecraft.class.getField("font");
        font.setAccessible(true);
        font.set(client, mock(Font.class));
        Field gui = Minecraft.class.getField("gui");
        gui.setAccessible(true);
        gui.set(client, mock(Gui.class));
        return client;
    }

    private static final class ConfigScreen extends ExtraPlayerConfigScreen {
        private ConfigScreen() { super(null); }

        private void layout() {
            width = 800;
            height = 600;
            clearWidgets();
            init();
        }

        private void toggleExtraPlayer() {
            var rendering = groups.stream().filter(group -> group.getTranslationKey().equals("rendering")).findFirst().orElseThrow();
            selectGroup(rendering);
            var row = rendering.getRows().getFirst();
            row.onClick(new MouseButtonEvent(row.getX() + row.getWidth() - 8,
                    row.getY() + row.getHeight() / 2.0, new MouseButtonInfo(0, 0)), false);
        }

        private void cancelEdits() { onCancel(); }
    }

    private static final class ConfigFile implements IConfigSpec.ILoadedConfig, AutoCloseable {
        private final CommentedFileConfig file;
        private int saves;

        private ConfigFile(Path path) {
            file = CommentedFileConfig.builder(path).sync().build();
            file.load();
        }

        @Override
        public CommentedFileConfig config() {
            return file;
        }

        @Override
        public void save() {
            file.save();
            saves++;
        }

        @Override
        public void close() {
            file.close();
        }
    }
}
