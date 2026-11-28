package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.resource.BoneHierarchy;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

final class WheelPortrait {
    record Size(double height, double width, double eyes) {
        Size scale(double factor) { return new Size(height * factor, width * factor, eyes * factor); }
        double center() { return height * .52; }
    }

    record Shot(Vec3 offset, float yaw, float pitch) {}
    record HeadBounds(double top, double width) {}
    private static final Map<GeoModel, HeadBounds> HEAD_BOUNDS = new WeakHashMap<>();

    private WheelPortrait() {}

    static Size measure(PlayerCapability player) {
        var model = player.getCurrentModel();
        double entityScale = player.getEntity().getScale();
        double vanillaHeight = player.getEntity().getBbHeight() / entityScale;
        double vanillaWidth = player.getEntity().getBbWidth() / entityScale;
        double vanillaEyes = player.getEntity().getEyeHeight() / entityScale;
        double view = 0, neck = 0, span = 0;
        HeadBounds headBounds = null;
        if (model != null) {
            if (model.viewLocatorBone() != null) view = model.viewLocatorBone().getPivotY() / 16d;
            var head = last(model.headBones());
            if (head != null) {
                neck = head.getPivotY() / 16d;
                double neckHeight = neck;
                if (sane(neck)) headBounds = HEAD_BOUNDS.computeIfAbsent(model.getGeoModel(), geometry ->
                        measureHead(geometry.bakedBones, head.getName(), neckHeight));
            }
            span = Math.max(span(model.leftShoulderBones(), model.rightShoulderBones()), span(model.leftHandBones(), model.rightHandBones()));
            var bounds = model.getGeoModel().getProperties();
            if (!sane(view) && !sane(neck) && sane(bounds.getVisibleBoundsHeight())) {
                vanillaHeight = bounds.getVisibleBoundsHeight();
                vanillaEyes = vanillaHeight * .85;
            }
            if (!sane(span) && sane(bounds.getVisibleBoundsWidth())) vanillaWidth = bounds.getVisibleBoundsWidth();
        }
        double vertical = player.getWidthScale(), horizontal = player.getHeightScale();
        Size estimate = dimensions(view, neck, span, vanillaHeight, vanillaWidth, vanillaEyes, vertical, horizontal);
        if (headBounds == null) return estimate;
        return new Size(Math.max(estimate.height, headBounds.top * axisScale(vertical) * 1.04),
                Math.max(estimate.width, headBounds.width * axisScale(horizontal)), estimate.eyes);
    }

    static HeadBounds measureHead(List<GeoModel.BakedBone> bones, String headName, double neck) {
        if (bones == null || bones.isEmpty()) return new HeadBounds(0, 0);
        int[] parents = bones.stream().mapToInt(bone -> bone.parentIdx).toArray();
        boolean[] inHead = new boolean[bones.size()];
        double top = 0, halfWidth = 0;
        for (int index : BoneHierarchy.calculationOrder(parents)) {
            var bone = bones.get(index);
            inHead[index] = headName.equals(bone.name) || parents[index] >= 0 && inHead[parents[index]];
            if (!inHead[index]) continue;
            for (var cube : bone.cubes) for (var quad : cube.quads) {
                for (int vertex = 0; vertex < quad.positions.length; vertex += 3) {
                    double height = quad.positions[vertex + 1], side = Math.abs(quad.positions[vertex]);
                    if (height >= neck * .55 && height <= neck * 2.5 && side <= neck * 1.5) {
                        top = Math.max(top, height);
                        halfWidth = Math.max(halfWidth, side);
                    }
                }
            }
        }
        return new HeadBounds(top, 2 * halfWidth);
    }

    private static IBone last(List<IBone> bones) { return bones.isEmpty() ? null : bones.getLast(); }

    private static double span(List<IBone> left, List<IBone> right) {
        IBone first = last(left), second = last(right);
        return first == null || second == null ? 0 : Math.abs(first.getPivotX() - second.getPivotX()) / 16d;
    }

    static Size dimensions(double view, double neck, double span, double vanillaHeight, double vanillaWidth,
                           double vanillaEyes, double verticalScale, double horizontalScale) {
        double eyes = sane(view) ? view : sane(neck) ? neck * 1.13 : vanillaEyes;
        double height = sane(view) || sane(neck) ? Math.max(eyes * 1.15, sane(neck) ? neck * 1.32 : 0) : vanillaHeight;
        double width = Math.max(sane(span) ? span * 1.45 : vanillaWidth, height * .38);
        double vertical = axisScale(verticalScale), horizontal = axisScale(horizontalScale);
        return new Size(height * vertical, width * horizontal, eyes * vertical);
    }

    private static boolean sane(double value) { return Double.isFinite(value) && value > .001 && value <= 128; }
    private static double axisScale(double value) { return sane(Math.abs(value)) ? Math.abs(value) : 1; }

    static Shot frame(Size size, float facing, float lookPitch, double verticalFov, double aspect) {
        double tangent = Math.tan(Math.toRadians(Math.clamp(verticalFov, 10, 150)) * .5);
        double horizontalTangent = tangent * aspect;
        double bias = Math.min(.40 * horizontalTangent, 1.15);
        double distance = Math.max(size.height / (1.40 * tangent), size.width / (.76 * horizontalTangent));
        distance = Math.max(.2, distance * Math.hypot(1, bias) + size.width * .18);
        double rise = size.eyes - size.center() - distance * Math.tan(Math.toRadians(Math.clamp(lookPitch, -15, 15)));
        Vec3 offset = Vec3.directionFromRotation(0, facing).scale(distance).add(0, rise, 0);
        double pan = Math.asin(Math.min(.94, bias * Math.hypot(1, rise / distance) / Math.hypot(1, bias)));
        float yaw = facing + 180 + (float)Math.toDegrees(pan);
        float pitch = (float)Math.toDegrees(Math.atan2(rise, distance * Math.cos(pan)));
        return new Shot(offset, yaw, pitch);
    }

    static void faceLens(EntityModelData data, Vec3 toLens, float blend) {
        double horizontal = toLens.horizontalDistance();
        if (horizontal < .001 || blend <= 0) return;
        float yaw = (float)Math.toDegrees(Math.atan2(-toLens.x, toLens.z));
        float pitch = (float)Math.toDegrees(-Math.atan2(toLens.y, horizontal));
        data.lerpBodyRot = Mth.rotLerp(blend, data.lerpBodyRot, yaw);
        data.rawNetHeadYaw = Mth.wrapDegrees(data.rawNetHeadYaw) * (1 - blend);
        data.netHeadYaw = -Math.clamp(data.rawNetHeadYaw, -85, 85);
        data.rawHeadPitch = Mth.lerp(blend, data.rawHeadPitch, Math.clamp(pitch, -70, 70));
        data.headPitch = -data.rawHeadPitch;
    }
}
