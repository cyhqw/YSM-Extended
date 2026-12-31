package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.api.client.HudOverlay;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.ProjectileCapability;
import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.animation.molang.MolangWatchRegistry;
import com.elfmcys.yesstevemodel.client.entity.GeoEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.Optional;

public class AnimationDebugOverlay {

    private static final MolangWatchRegistry MOLANG_WATCH = new MolangWatchRegistry();
    private static final ReferenceArrayList<String> DEBUG_LINES = new ReferenceArrayList<>();
    private static WeakReference<GeoEntity<?>> activeModel = null;

    public static HudOverlay createOverlay() {
        return (guiGraphics, font, partialTick, screenWidth, screenHeight) -> renderOverlay(font, guiGraphics, screenWidth, screenHeight);
    }

    public static MolangWatchRegistry getMolangWatch() {
        return MOLANG_WATCH;
    }

    public static boolean isDebugActive() {
        return getActiveModel() != null;
    }

    public static boolean tryUpdateFromHitResult() {
        HitResult hitResult = Minecraft.getInstance().hitResult;
        if (hitResult instanceof EntityHitResult entityHit) {
            return tryUpdateFromEntity(entityHit.getEntity());
        }
        return tryUpdateFromLocalPlayer();
    }

    public static boolean tryUpdateFromLocalPlayer() {
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer != null) {
            PlayerCapability.get(localPlayer).ifPresent(cap -> setActiveModel(cap));
            return true;
        }
        clearActiveModel();
        return false;
    }

    public static boolean tryUpdateFromEntity(Entity entity) {
        Optional<? extends GeoEntity<?>> capability;
        if (entity instanceof Player) {
            capability = PlayerCapability.get(entity);
        } else if (entity instanceof Projectile) {
            capability = ProjectileCapability.find(entity);
        } else {
            capability = VehicleCapability.find(entity);
        }
        if (capability.isPresent()) {
            setActiveModel(capability.get());
            return true;
        }
        clearActiveModel();
        return false;
    }

    public static void setActiveModel(GeoEntity<?> geoEntity) {
        clearActiveModel();
        activeModel = new WeakReference<>(geoEntity);
        geoEntity.setBoneLookup(MOLANG_WATCH);
        Entity entity = geoEntity.getEntity();
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer != null) {
            MutableComponent message = Component.translatable("message.yes_steve_model.model.debug_animation.true").append(" -> ");
            Component customName = entity.getCustomName();
            localPlayer.sendSystemMessage(message.append(Objects.requireNonNullElseGet(customName, entity::getDisplayName)));
        }
    }

    public static void clearActiveModel() {
        if (activeModel != null) {
            GeoEntity<?> geoEntity = activeModel.get();
            if (geoEntity != null) {
                geoEntity.setBoneLookup(null);
            }
            activeModel = null;
            LocalPlayer localPlayer = Minecraft.getInstance().player;
            if (localPlayer != null) {
                localPlayer.sendSystemMessage(Component.translatable("message.yes_steve_model.model.debug_animation.false"));
            }
        }
    }

    public static void addDebugLine(String line) {
        DEBUG_LINES.add(0, line);
    }

    public static void clearDebugLines() {
        DEBUG_LINES.clear();
    }

    @Nullable
    public static GeoEntity<?> getActiveModel() {
        if (activeModel != null) {
            GeoEntity<?> geoEntity = activeModel.get();
            if (geoEntity != null && geoEntity.isDebugMode()) {
                return geoEntity;
            }
            clearActiveModel();
            return null;
        }
        return null;
    }

    public static void renderOverlay(Font font, GuiGraphicsExtractor guiGraphics, int screenWidth, int screenHeight) {
        GeoEntity<?> geoEntity = getActiveModel();
        if (geoEntity == null) {
            return;
        }
        int[] currentY = {5};
        if (WhiteRoundedUi.active()) {
            int[] watchCount = {0};
            MOLANG_WATCH.forEachEntry((key, value) -> watchCount[0]++);
            int totalRows = DEBUG_LINES.size() + watchCount[0];
            if (totalRows > 0) {
                int cardW = debugCardWidth(screenWidth);
                int cardH = totalRows * 11 + 10;
                WhiteRoundedUi.drawCard(guiGraphics, 6, 4, cardW, cardH, 8.0f, 2, WhiteRoundedUi.frosted(-1), WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
                currentY[0] = 9;
            }
        }
        MOLANG_WATCH.forEachEntry((molangKey, molangValue) -> {
            renderDebugOverlay(font, guiGraphics, currentY, molangKey, molangValue, screenWidth, screenHeight);
        });
        DEBUG_LINES.forEach(line -> {
            IAnimationController controller = geoEntity.getAnimationData().getAnimationControllerByName(line);
            renderDebugOverlay(font, guiGraphics, currentY, line, controller != null ? controller.getCurrentAnimation() : "(N/A)", screenWidth, screenHeight);
        });
    }

    public static void renderDebugOverlay(Font font, GuiGraphicsExtractor guiGraphics, int[] currentY, String key, String value, int screenWidth, int screenHeight) {
        if (WhiteRoundedUi.active()) {
            int cardW = debugCardWidth(screenWidth);
            int rowIndex = (currentY[0] - 9) / 11;
            if ((rowIndex & 1) == 1) {
                RoundedRect.fill(guiGraphics, 10.0f, currentY[0] - 1, cardW - 8, 10.0f, 3.0f, WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER));
            }
            guiGraphics.text(font, key, 14, currentY[0], WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY), false);
            guiGraphics.text(font, value, Math.max(14 + font.width(key) + 12, cardW / 2), currentY[0], WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), false);
            currentY[0] += 11;
        } else {
            if ((currentY[0] - 5) % 20 == 0) {
                guiGraphics.fill(2, currentY[0] - 1, screenWidth, currentY[0] + 9, 0xC0505050);
            } else {
                guiGraphics.fill(2, currentY[0] - 1, screenWidth, currentY[0] + 9, 0xC0506050);
            }
            guiGraphics.text(font, key, 5, currentY[0], 0xFFFFFFFF);
            guiGraphics.text(font, value, screenWidth / 2, currentY[0], 0xFFFFFFFF);
            currentY[0] += 10;
        }
    }

    private static int debugCardWidth(int screenWidth) {
        return Math.min(screenWidth - 12, Math.max(260, screenWidth - 20));
    }
}
