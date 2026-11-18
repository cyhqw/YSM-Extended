package com.elfmcys.yesstevemodel.client.nativecpu;

import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.resource.BoneHierarchy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/** Immutable static geometry, built once at model assembly and borrowed at each extraction. */
public record NativeGeometry(ByteBuffer buffer, int bones, int vertices) {
    public static NativeGeometry from(List<GeoModel.BakedBone> bones) {
        int[] parents = bones.stream().mapToInt(bone -> bone.parentIdx).toArray();
        return from(bones, BoneHierarchy.calculationOrder(parents));
    }

    public static NativeGeometry from(List<GeoModel.BakedBone> bones, int[] order) {
        if (order.length != bones.size()) throw new IllegalArgumentException("Incomplete bone calculation order");
        int quads = 0;
        int[] quadCounts = new int[bones.size()];
        for (int i = 0; i < bones.size(); i++) {
            for (var cube : bones.get(i).cubes) quadCounts[i] = Math.addExact(quadCounts[i], cube.quads.size());
            quads = Math.addExact(quads, quadCounts[i]);
        }
        // Each bone owns a contiguous quad range, so a hidden bone or another part
        // can be skipped without reading any of its vertex data.
        ByteBuffer data = ByteBuffer.allocateDirect(Math.toIntExact(12L + bones.size() * 36L + quads * 96L)).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x59534d31).putInt(bones.size()).putInt(quads);
        int firstQuad = 0;
        for (int i = 0; i < bones.size(); i++) {
            var bone = bones.get(i);
            data.putInt(bone.parentIdx).putInt(bone.partMask).putInt(bone.glow ? 1 : 0);
            data.putFloat(bone.pivotX).putFloat(bone.pivotY).putFloat(bone.pivotZ);
            data.putInt(firstQuad).putInt(quadCounts[i]);
            firstQuad += quadCounts[i];
        }
        for (int index : order) data.putInt(index);
        for (int i = 0; i < bones.size(); i++) {
            for (var cube : bones.get(i).cubes) for (var quad : cube.quads) {
                data.putInt(cube.cullable ? 1 : 0);
                for (float normal : quad.normal) data.putFloat(normal);
                for (int v = 0; v < 4; v++) {
                    for (int c = 0; c < 3; c++) data.putFloat(quad.positions[v * 3 + c]);
                    data.putFloat(quad.uvs[v * 2]).putFloat(quad.uvs[v * 2 + 1]);
                }
            }
        }
        return new NativeGeometry(data.flip().asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN), bones.size(), Math.multiplyExact(quads, 4));
    }
}
