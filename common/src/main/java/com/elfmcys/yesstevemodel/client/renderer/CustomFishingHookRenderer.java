package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.api.item.ToolActionBridge;

public final class CustomFishingHookRenderer {
    private CustomFishingHookRenderer() {}

    public static @Nullable LayerSnapshot extractLine(FishingHook hook, float partialTick) {
        Player owner = hook.getPlayerOwner();
        if (owner == null) return null;
        Minecraft minecraft = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        HumanoidArm arm = ToolActionBridge.canFishingRodCast(owner.getMainHandItem())
                ? owner.getMainArm() : owner.getMainArm().getOpposite();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float swing = Mth.sin(Mth.sqrt(owner.getSwingAnimation(partialTick)) * (float) Math.PI);
        Vec3 hand;
        if (!dispatcher.options.getCameraType().isFirstPerson() || owner != minecraft.player) {
            float yaw = Mth.lerp(partialTick, owner.yBodyRotO, owner.yBodyRot) * (float) Math.PI / 180;
            double sin = Mth.sin(yaw), cos = Mth.cos(yaw);
            float scale = owner.getScale();
            double right = side * .35 * scale, forward = .8 * scale;
            float crouch = owner.isCrouching() ? -.1875f : 0;
            hand = owner.getEyePosition(partialTick).add(-cos * right - sin * forward,
                    crouch - .45 * scale, -sin * right + cos * forward);
        } else {
            float fov = dispatcher.options.fov().get();
            Vec3 view = dispatcher.camera.getNearPlane(fov).getPointOnPlane(side * .525f, -.1f)
                    .scale(960.0 / fov).yRot(swing * .5f).xRot(-swing * .7f);
            hand = owner.getEyePosition(partialTick).add(view);
        }
        Vec3 delta = hand.subtract(hook.getPosition(partialTick).add(0, .25, 0));
        float x = (float) delta.x, y = (float) delta.y, z = (float) delta.z;
        float width = minecraft.gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
        // Deferred geometry owns scalars only, never the hook, its owner, or camera.
        return (pose, nodes, light, outline) -> nodes.submitCustomGeometry(pose, RenderTypes.lines(), (last, vertices) -> {
            for (int i = 0; i < 16; i++) {
                stringVertex(x, y, z, vertices, last, i / 16f, (i + 1) / 16f, width);
                stringVertex(x, y, z, vertices, last, (i + 1) / 16f, i / 16f, width);
            }
        });
    }

    private static void stringVertex(float x, float y, float z, VertexConsumer vertices, PoseStack.Pose pose,
                                     float t, float next, float width) {
        float vx = x * t, vy = y * (t * t + t) * .5f + .25f, vz = z * t;
        float nx = x * next - vx, ny = y * (next * next + next) * .5f + .25f - vy, nz = z * next - vz;
        float length = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (length == 0) return;
        vertices.addVertex(pose, vx, vy, vz).setColor(0xff000000)
                .setNormal(pose, nx / length, ny / length, nz / length).setLineWidth(width);
    }
}
