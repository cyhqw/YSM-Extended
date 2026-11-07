package com.elfmcys.yesstevemodel.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClientProfileStoreTest {
    private static final String WORLD = "world:/saves/My World";
    private static final String SERVER = "server:example.org:25565";
    private static final String MODEL = "custom/alice";

    @TempDir
    Path root;

    @Test
    void selectionWheelValuesAndFlagsSurviveClosingAndRestarting() {
        ClientProfileStore original = new ClientProfileStore(root);
        original.open(WORLD);
        original.saveSelection(MODEL, "winter.png");
        Map<String, Float> settings = Map.of(
                "v.hat", 0.0f,
                "v.body_size", 0.375f,
                "v.roaming.hair", -1.75f);
        original.saveModelSettings(original.contextKey(), MODEL, settings);
        original.setForceDisabled(true);
        original.setAnimationLocked(true);
        original.close();

        assertNull(original.contextKey());
        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(WORLD);
        assertEquals(MODEL, restarted.getModelId());
        assertEquals("winter.png", restarted.getTextureId());
        assertEquals(settings, restarted.getModelSettings(MODEL));
        assertTrue(restarted.isForceDisabled());
        assertTrue(restarted.isAnimationLocked());
    }

    @Test
    void openingAnotherWorldFlushesTheOldOneAndKeepsServerProfilesSeparate() {
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(WORLD);
        store.saveSelection(MODEL, "world.png");
        store.saveModelSettings(store.contextKey(), MODEL, Map.of("v.hat", 0.25f));
        store.setForceDisabled(true);

        store.open(SERVER);
        assertEmptyProfile(store);
        store.saveSelection(MODEL, "server.png");
        store.saveModelSettings(store.contextKey(), MODEL, Map.of("v.hat", 0.75f));
        store.setAnimationLocked(true);

        store.open("world:/saves/Another World");
        assertEmptyProfile(store);
        store.open(WORLD);
        assertEquals("world.png", store.getTextureId());
        assertEquals(Map.of("v.hat", 0.25f), store.getModelSettings(MODEL));
        assertTrue(store.isForceDisabled());
        assertFalse(store.isAnimationLocked());

        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(SERVER);
        assertEquals("server.png", restarted.getTextureId());
        assertEquals(Map.of("v.hat", 0.75f), restarted.getModelSettings(MODEL));
        assertFalse(restarted.isForceDisabled());
        assertTrue(restarted.isAnimationLocked());
    }

    @Test
    void switchingModelsPreservesEachModelsWheelConfiguration() {
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(WORLD);
        store.saveSelection(MODEL, "default.png");
        store.saveModelSettings(store.contextKey(), MODEL, Map.of("v.hat", 0.0f));
        store.saveSelection("custom/bob", "blue.png");
        store.saveModelSettings(store.contextKey(), "custom/bob", Map.of("v.hat", 1.0f));
        store.close();

        store = new ClientProfileStore(root);
        store.open(WORLD);
        assertEquals("custom/bob", store.getModelId());
        assertEquals(Map.of("v.hat", 0.0f), store.getModelSettings(MODEL));
        assertEquals(Map.of("v.hat", 1.0f), store.getModelSettings("custom/bob"));
        assertTrue(store.getModelSettings("custom/unseen").isEmpty());
    }

    @Test
    void callbacksFromAnotherWorldOrAnEarlierConnectionCannotChangeTheCurrentProfile() {
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(WORLD);
        String oldWorldContext = store.contextKey();
        store.open(SERVER);
        String oldServerContext = store.contextKey();
        assertNotEquals(oldWorldContext, oldServerContext);
        store.saveModelSettings(oldWorldContext, MODEL, Map.of("v.hat", 10.0f));
        assertTrue(store.getModelSettings(MODEL).isEmpty());

        store.saveModelSettings(oldServerContext, MODEL, Map.of("v.hat", 0.5f));
        store.close();
        store.open(SERVER);
        assertNotEquals(oldServerContext, store.contextKey(), "Rejoining the same server starts a new callback lifetime");
        store.saveModelSettings(oldServerContext, MODEL, Map.of("v.hat", 20.0f));
        store.saveModelSettings(null, MODEL, Map.of("v.hat", 30.0f));
        store.flush();

        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(SERVER);
        assertEquals(Map.of("v.hat", 0.5f), restarted.getModelSettings(MODEL));
    }

    @Test
    void partialWheelUpdatesMergeWithoutDroppingOtherValuesOrAnExplicitZero() {
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(WORLD);
        store.saveModelSettings(store.contextKey(), MODEL,
                Map.of("v.hat", 1.0f, "v.roaming.hat", 0.25f, "v.scale", 0.625f));
        store.saveModelSettings(store.contextKey(), MODEL,
                Map.of("v.hat", 0.0f, "v.roaming.hat", -0.5f));
        store.close();

        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(WORLD);
        assertEquals(Map.of("v.hat", 0.0f, "v.roaming.hat", -0.5f, "v.scale", 0.625f),
                restarted.getModelSettings(MODEL));
    }

    @Test
    void nonfiniteValuesCannotOverwriteValidValuesOrMakeTheFileUnreadable() {
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(WORLD);
        store.saveModelSettings(store.contextKey(), MODEL, Map.of("v.hat", 0.25f));
        store.saveModelSettings(store.contextKey(), MODEL, Map.of(
                "v.hat", Float.NaN,
                "v.invalid_positive", Float.POSITIVE_INFINITY,
                "v.invalid_negative", Float.NEGATIVE_INFINITY,
                "v.valid", 0.75f));
        assertDoesNotThrow(store::close);

        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(WORLD);
        assertEquals(Map.of("v.hat", 0.25f, "v.valid", 0.75f), restarted.getModelSettings(MODEL));
    }

    @Test
    void theLegacyGlobalSelectionSeedsNewScopesWithoutBeingOverwritten() throws Exception {
        Path legacyFile = root.resolve("client_selection.json");
        String legacy = """
                {"model_id":"custom/legacy","texture_id":"old.png","force_disabled":true,"animation_locked":true}
                """;
        Files.writeString(legacyFile, legacy);
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(WORLD);
        assertEquals("custom/legacy", store.getModelId());
        assertEquals("old.png", store.getTextureId());
        assertFalse(store.isForceDisabled());
        assertFalse(store.isAnimationLocked());
        assertTrue(store.getModelSettings("custom/legacy").isEmpty());
        store.saveSelection(MODEL, "new.png");
        store.saveModelSettings(store.contextKey(), MODEL, Map.of("v.hat", 0.5f));
        store.setForceDisabled(true);
        store.setAnimationLocked(true);
        store.close();

        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(SERVER);
        assertEquals("custom/legacy", restarted.getModelId());
        assertEquals("old.png", restarted.getTextureId());
        assertFalse(restarted.isForceDisabled());
        assertFalse(restarted.isAnimationLocked());
        assertTrue(restarted.getModelSettings(MODEL).isEmpty());
        restarted.close();
        restarted.open(WORLD);
        assertEquals(MODEL, restarted.getModelId());
        assertEquals("new.png", restarted.getTextureId());
        assertEquals(legacy, Files.readString(legacyFile));
    }

    @Test
    void inactiveSessionsAndDelayedDisconnectCallbacksDoNotWriteProfiles() throws Exception {
        ClientProfileStore store = new ClientProfileStore(root);
        assertNull(store.contextKey());
        store.saveSelection(MODEL, "inactive.png");
        store.saveModelSettings(null, MODEL, Map.of("v.hat", 1.0f));
        store.setForceDisabled(true);
        store.setAnimationLocked(true);
        store.flush();
        store.tick();
        store.close();
        store.open(null);
        assertEmptyProfile(store);
        assertTrue(regularFiles().isEmpty());

        store.open(WORLD);
        String context = store.contextKey();
        store.saveSelection(MODEL, "saved.png");
        store.close();
        List<Path> files = regularFiles();
        assertEquals(1, files.size());
        String saved = Files.readString(files.getFirst());
        store.saveSelection(MODEL, "disconnected.png");
        store.saveModelSettings(context, MODEL, Map.of("v.hat", 2.0f));
        store.setForceDisabled(true);
        store.setAnimationLocked(true);
        store.flush();
        store.tick();
        assertEquals(files, regularFiles());
        assertEquals(saved, Files.readString(files.getFirst()));
    }

    @Test
    void corruptProfilesDefaultSafelyAndKeepTheDamagedDataWhenReplaced() throws Exception {
        ClientProfileStore store = new ClientProfileStore(root);
        store.open(WORLD);
        store.saveSelection(MODEL, "old.png");
        store.close();
        List<Path> files = regularFiles();
        assertEquals(1, files.size());
        String corrupt = "{broken profile json";
        Files.writeString(files.getFirst(), corrupt);

        ClientProfileStore restarted = new ClientProfileStore(root);
        assertDoesNotThrow(() -> restarted.open(WORLD));
        assertEmptyProfile(restarted);
        restarted.saveSelection(MODEL, "repaired.png");
        assertDoesNotThrow(restarted::close);
        boolean preservedCorruptData = false;
        for (Path file : regularFiles()) {
            preservedCorruptData |= corrupt.equals(Files.readString(file));
        }
        assertTrue(preservedCorruptData, "A corrupt profile must be preserved before new settings replace it");

        ClientProfileStore repaired = new ClientProfileStore(root);
        repaired.open(WORLD);
        assertEquals(MODEL, repaired.getModelId());
        assertEquals("repaired.png", repaired.getTextureId());
    }

    @Test
    void corruptLegacySelectionDoesNotPreventCreatingAnIndependentProfile() throws Exception {
        String corrupt = "{broken legacy json";
        Path legacyFile = root.resolve("client_selection.json");
        Files.writeString(legacyFile, corrupt);
        ClientProfileStore store = new ClientProfileStore(root);
        assertDoesNotThrow(() -> store.open(WORLD));
        assertEmptyProfile(store);
        store.saveSelection(MODEL, "new.png");
        store.close();

        ClientProfileStore restarted = new ClientProfileStore(root);
        restarted.open(WORLD);
        assertEquals(MODEL, restarted.getModelId());
        assertEquals("new.png", restarted.getTextureId());
        assertEquals(corrupt, Files.readString(legacyFile));
    }

    private static void assertEmptyProfile(ClientProfileStore store) {
        assertNull(store.getModelId());
        assertNull(store.getTextureId());
        assertTrue(store.getModelSettings(MODEL).isEmpty());
        assertFalse(store.isForceDisabled());
        assertFalse(store.isAnimationLocked());
    }

    private List<Path> regularFiles() throws Exception {
        try (var files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).sorted().toList();
        }
    }
}
