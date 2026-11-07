package com.elfmcys.yesstevemodel.capability;

import com.elfmcys.yesstevemodel.model.ServerModelManager;
import dev.architectury.platform.Platform;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ServerModelStateTest {
    @TempDir static Path config;

    @BeforeAll
    static void initialize() {
        MinecraftTestBootstrap.initialize();
        try (var platform = mockStatic(Platform.class)) {
            platform.when(Platform::getConfigFolder).thenReturn(config);
            assertNotNull(ServerModelManager.FOLDER);
        }
    }

    @Test
    void playerModelGrantsAndFavoritesSurviveAnEntitySaveAndReload() {
        try (var models = mockStatic(ServerModelManager.class)) {
            models.when(ServerModelManager::getDefaultModelConfig).thenReturn(Pair.of("default", "default"));
            ServerPlayer original = player();
            ModelInfoCapability model = EntityModelState.get(original, ModelInfoCapability.class, ModelInfoCapability::new).orElseThrow();
            model.setModelAndTexture("custom/test", "blue");
            model.setMandatory(true);
            model.setDisabled(true);
            EntityModelState.get(original, AuthModelsCapability.class, AuthModelsCapability::new).orElseThrow().addModel("custom/test");
            EntityModelState.get(original, StarModelsCapability.class, () -> new StarModelsCapability(false)).orElseThrow().addModel("custom/test");
            CompoundTag saved = ((EntityModelStateAccess) original).ysm$getModelState().save();

            ServerPlayer reloaded = player();
            ((EntityModelStateAccess) reloaded).ysm$getModelState().load(reloaded, saved);
            ModelInfoCapability restored = EntityModelState.get(reloaded, ModelInfoCapability.class, ModelInfoCapability::new).orElseThrow();
            assertEquals("custom/test", restored.getModelId());
            assertEquals("blue", restored.getSelectTexture());
            assertTrue(restored.isMandatory());
            assertTrue(restored.isDisabled());
            assertEquals(Set.of("custom/test"), EntityModelState.get(reloaded, AuthModelsCapability.class, AuthModelsCapability::new).orElseThrow().getAuthModels());
            assertEquals(Set.of("custom/test"), EntityModelState.get(reloaded, StarModelsCapability.class, () -> new StarModelsCapability(false)).orElseThrow().getStarModels());
            restored.setModelAndTexture("other", "red");
            assertEquals("custom/test", model.getModelId(), "Loaded entities must own independent state");
        }
    }

    @Test
    void respawnCopiesFavoritesAndGrantsWithoutSharingTheMutableCollections() {
        AuthModelsCapability oldAuth = new AuthModelsCapability();
        oldAuth.addModel("first");
        AuthModelsCapability newAuth = new AuthModelsCapability();
        newAuth.copyFrom(oldAuth);
        newAuth.removeModel("first");
        assertTrue(oldAuth.containsModel("first"));
        StarModelsCapability oldStars = new StarModelsCapability(false);
        oldStars.addModel("favorite");
        StarModelsCapability newStars = new StarModelsCapability(false);
        newStars.copyFrom(oldStars);
        newStars.clear();
        assertTrue(oldStars.containsModel("favorite"));
    }

    @Test
    void missingModelFieldsRetainConfiguredDefaultsAndReadNestedMolangValues() {
        try (var models = mockStatic(ServerModelManager.class)) {
            models.when(ServerModelManager::getDefaultModelConfig).thenReturn(Pair.of("configured", "blue"));
            ModelInfoCapability model = new ModelInfoCapability();
            CompoundTag data = new CompoundTag();
            CompoundTag storage = new CompoundTag();
            CompoundTag values = new CompoundTag();
            values.putFloat("v.saved", 2.5F);
            storage.put("23", values);
            storage.put("invalid", new CompoundTag());
            data.put("molang_storage", storage);
            model.deserializeNBT(data);
            assertEquals("configured", model.getModelId());
            assertEquals("blue", model.getSelectTexture());
            assertFalse(model.isMandatory());
            assertFalse(model.isDisabled());
            CompoundTag restored = model.serializeNBT().getCompoundOrEmpty("molang_storage");
            assertEquals(Set.of("23"), restored.keySet());
            assertEquals(2.5F, restored.getCompoundOrEmpty("23").getFloatOr("v.saved", 0.0F));
        }
    }

    @Test
    void projectileAndVehicleStateKeepNbtShapeAndIndependentMolangValues() {
        Object2FloatOpenHashMap<String> values = new Object2FloatOpenHashMap<>();
        values.put("v.saved", 3.5F);
        ProjectileModelCapability projectile = new ProjectileModelCapability();
        projectile.setModel("custom/projectile", values);
        ProjectileModelCapability restoredProjectile = new ProjectileModelCapability();
        restoredProjectile.deserializeNBT(projectile.serializeNBT());
        assertEquals("custom/projectile", restoredProjectile.getOwnerModelId());
        assertTrue(restoredProjectile.isInitialized());
        assertEquals(3.5F, restoredProjectile.getMolangVars().getFloat("v.saved"));
        restoredProjectile.getMolangVars().put("v.saved", 8.0F);
        assertEquals(3.5F, projectile.getMolangVars().getFloat("v.saved"));

        VehicleModelCapability vehicle = new VehicleModelCapability();
        vehicle.setModel("custom/vehicle", values);
        VehicleModelCapability restoredVehicle = new VehicleModelCapability();
        restoredVehicle.deserializeNBT(vehicle.serializeNBT());
        assertEquals("custom/vehicle", restoredVehicle.getOwnerModelId());
        assertTrue(restoredVehicle.isInitialized());
        assertEquals(3.5F, restoredVehicle.getMolangVars().getFloat("v.saved"));
        restoredVehicle.getMolangVars().clear();
        assertEquals(3.5F, vehicle.getMolangVars().getFloat("v.saved"));
    }

    @Test
    void missingProjectileAndVehicleFieldsUseLegacyEmptyDefaults() {
        ProjectileModelCapability projectile = new ProjectileModelCapability();
        projectile.deserializeNBT(new CompoundTag());
        assertEquals("", projectile.getOwnerModelId());
        assertFalse(projectile.isInitialized());
        assertTrue(projectile.getMolangVars().isEmpty());
        VehicleModelCapability vehicle = new VehicleModelCapability();
        vehicle.deserializeNBT(new CompoundTag());
        assertEquals("", vehicle.getOwnerModelId());
        assertFalse(vehicle.isInitialized());
        assertTrue(vehicle.getMolangVars().isEmpty());
    }

    @Test
    void typedStringListsDoNotTurnOtherTagsIntoModelIds() {
        ListTag data = new ListTag();
        data.add(StringTag.valueOf("custom/test"));
        data.add(IntTag.valueOf(42));
        AuthModelsCapability auth = new AuthModelsCapability();
        auth.deserializeNBT(data);
        assertEquals(Set.of("custom/test"), auth.getAuthModels());
        StarModelsCapability stars = new StarModelsCapability(false);
        stars.deserializeNBT(data);
        assertEquals(Set.of("custom/test"), stars.getStarModels());
    }

    @Test
    void wrongTopLevelTypesAreIgnoredAndClientEntitiesDoNotCreateServerState() {
        ServerPlayer player = player();
        CompoundTag data = new CompoundTag();
        data.putString("model", "not a compound");
        data.putString("auth", "not a list");
        data.putString("stars", "not a list");
        data.putString("vehicle", "not a compound");
        EntityModelState state = ((EntityModelStateAccess) player).ysm$getModelState();
        state.load(player, data);
        assertTrue(state.save().isEmpty());
        when(player.level().isClientSide()).thenReturn(true);
        assertTrue(EntityModelState.get(player, AuthModelsCapability.class, AuthModelsCapability::new).isEmpty());
    }

    private static ServerPlayer player() {
        ServerLevel level = mock(ServerLevel.class);
        ServerPlayer player = mock(ServerPlayer.class, withSettings().extraInterfaces(EntityModelStateAccess.class));
        when(player.level()).thenReturn(level);
        when(((EntityModelStateAccess) player).ysm$getModelState()).thenReturn(new EntityModelState());
        return player;
    }
}
