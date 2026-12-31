package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel.RawMolangVector;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

/** Shared only while reading one model. Clips keep the immutable values, never the lookup tables. */
final class AnimationValuePool {
    private final ObjectOpenHashSet<String> names = new ObjectOpenHashSet<>();
    private final ObjectOpenHashSet<RawMolangVector> vectors = new ObjectOpenHashSet<>();

    String text(String value) {
        return value == null ? null : names.addOrGet(value);
    }

    RawMolangVector vector(float x, float y, float z, String xExpr, String yExpr, String zExpr, int absent) {
        var value = new RawMolangVector(x, y, z, text(xExpr), text(yExpr), text(zExpr), absent);
        // Retain the authored bits of non-finite binary axes, including distinct NaN payloads.
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return value;
        return vectors.addOrGet(value);
    }
}
