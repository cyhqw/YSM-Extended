package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.mixin.client.WheelFovAccessor;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.function.Consumer;

public final class WheelCamera {
    public record Pose(Vec3 position, float yaw, float pitch, boolean detached) {}
    private static LocalPlayer owner;
    private static long started, previous;
    private static boolean opening;
    private static volatile boolean detached;
    private static double from, clearance;
    private record Subject(float facing, float pitch, WheelPortrait.Size size) {}
    private static Subject portrait, pressed;
    private static LocalPlayer heldPlayer;
    private static long heldSince;

    private WheelCamera() {}
    static void press(PlayerCapability player) {
        var client = Minecraft.getInstance();
        heldPlayer = client.player;
        heldSince = System.nanoTime();
        pressed = new Subject(heldPlayer.getYRot(), heldPlayer.getXRot(), WheelPortrait.measure(player));
    }
    static void release() { heldPlayer = null; }
    public static Consumer<EntityModelData> heldLook(Entity entity, float partial) {
        if (heldPlayer == null || entity != heldPlayer) return null;
        var client = Minecraft.getInstance();
        var camera = client.gameRenderer.getMainCamera();
        if (!client.options.getCameraType().isFirstPerson() || client.player != heldPlayer
                || camera.getEntity() != entity || !camera.isDetached() || client.gameRenderer.isPanoramicMode()
                || RealCameraCompat.isActive()) return null;
        Vec3 eyes = entity.getPosition(partial).add(0, pressed.size.eyes() * heldPlayer.getScale(), 0);
        Vec3 toLens = camera.getPosition().subtract(eyes);
        float blend = (float)ease((System.nanoTime() - heldSince) / 140_000_000d);
        return data -> WheelPortrait.faceLens(data, toLens, blend);
    }
    static void open() {
        var client = Minecraft.getInstance();
        if (!isEnabled() || !client.options.getCameraType().isFirstPerson()
                || client.player != client.getCameraEntity() || RealCameraCompat.isActive()) {
            clear();
            return;
        }
        long now = System.nanoTime();
        from = owner == client.player ? weight(now) : 0;
        owner = client.player;
        portrait = pressed;
        opening = true; started = previous = now; clearance = 1;
    }
    private static boolean isEnabled() {
        return !GeneralConfig.DISABLE_WHEEL_CHANGE_CAMERA.get();
    }
    static void close() {
        if (owner == null || !opening) return;
        long now = System.nanoTime(); from = weight(now); started = now; opening = false;
    }
    static void clear() { owner = null; portrait = null; detached = false; }
    static void checkOwner(Minecraft client) {
        if (owner != null && (owner != client.player || client.level != owner.level() || !owner.isAlive())) clear();
    }
    public static CameraType effective(CameraType original) {
        return detached && original.isFirstPerson() ? CameraType.THIRD_PERSON_FRONT : original;
    }
    public static boolean showingBody() { return detached; }
    static double ease(double time) { double unit = Math.clamp(time,0,1); return unit*unit*(3-2*unit); }
    private static double weight(long now) {
        double duration = opening ? 260_000_000d : 200_000_000d;
        return Mth.lerp(ease((now-started)/duration), from, opening ? 1d : 0d);
    }
    static double damp(double previous, double limit, double seconds) {
        return limit <= previous ? limit : limit + (previous-limit)*Math.exp(-12*seconds);
    }
    public static Pose sample(Camera camera, float partial) {
        if (owner == null) return null;
        var client = Minecraft.getInstance();
        if (camera != client.gameRenderer.getMainCamera()) return null;
        if (!isEnabled() || !client.options.getCameraType().isFirstPerson()
                || camera.getEntity() != owner || client.player != owner || !owner.isAlive()
                || client.gameRenderer.isPanoramicMode() || RealCameraCompat.isActive()
                || (opening ? !RouletteSessionController.owns(client.screen) : client.screen != null)) {
            clear();
            return null;
        }
        long now = System.nanoTime(); double blend=weight(now);
        if (!opening && blend<=0) { clear(); return null; }
        double seconds=Math.clamp((now-previous)*1e-9,0,.1); previous=now;
        WheelPortrait.Size scaled = portrait.size.scale(owner.getScale());
        Vec3 eyes = owner.getEyePosition(partial);
        Vec3 pivotOffset = owner.getPosition(partial).add(0, scaled.center(), 0).subtract(eyes);
        Vec3 pivot = eyes.add(pivotOffset.scale(clip(owner, eyes, pivotOffset)));
        double aspect=(double)client.getWindow().getWidth()/Math.max(1,client.getWindow().getHeight());
        double fov = ((WheelFovAccessor) client.gameRenderer).ysm$getFov(camera, partial, true);
        var shot = WheelPortrait.frame(scaled, portrait.facing, portrait.pitch, fov, aspect);
        float yaw = Mth.rotLerp((float)blend, camera.getYRot(), shot.yaw());
        float pitch = Mth.lerp((float)blend, camera.getXRot(), shot.pitch());
        double tangent=Math.tan(Math.toRadians(Math.clamp(fov,10,150))*.5);
        Vec3 ray = orbit(camera.getPosition().subtract(pivot), shot.offset(), blend, camera.getYRot());
        Vec3 viewRight=Vec3.directionFromRotation(0,yaw+90), viewUp=viewRight.cross(Vec3.directionFromRotation(pitch,yaw)).normalize();
        double halfY=Math.max(.055,.055*tangent), halfX=halfY*Math.max(1,aspect);
        double limit=clip(owner,pivot,ray);
        for (int horizontal : SIGNS) for (int vertical : SIGNS) {
            Vec3 corner=viewRight.scale(horizontal*halfX).add(viewUp.scale(vertical*halfY));
            limit=Math.min(limit,clip(owner,pivot.add(corner),ray));
        }
        clearance=damp(clearance,limit,seconds);
        Vec3 result=pivot.add(ray.scale(clearance));
        detached=camera.isDetached() || result.distanceTo(eyes)>.38*owner.getScale();
        return new Pose(result,yaw,pitch,detached);
    }
    private static final int[] SIGNS = {-1,1};
    private static Vec3 orbit(Vec3 from,Vec3 to,double blend,float initialYaw) {
        double azimuth=from.horizontalDistance()<.001 ? Math.toRadians(initialYaw-90) : Math.atan2(from.z,from.x);
        double end=Math.atan2(to.z,to.x);
        double angle=azimuth+Math.IEEEremainder(end-azimuth,Math.TAU)*blend;
        double radius=Mth.lerp(blend,from.horizontalDistance(),to.horizontalDistance());
        return new Vec3(Math.cos(angle)*radius,Mth.lerp(blend,from.y,to.y),Math.sin(angle)*radius);
    }
    private static double clip(LocalPlayer player, Vec3 start, Vec3 delta) {
        double length=delta.length(); if (length<1e-6) return 1;
        var hit=player.level().clip(new ClipContext(start,start.add(delta),ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,player));
        return hit.getType()==HitResult.Type.MISS ? 1 : Math.clamp((hit.getLocation().distanceTo(start)-.055)/length,0,1);
    }
}
