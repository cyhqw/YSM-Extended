package com.elfmcys.yesstevemodel.geckolib3.geo.render.built;

import it.unimi.dsi.fastutil.ints.Int2IntMaps;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;

import java.util.List;

/** The controller order is shared by every animated instance of this geometry. */
public final class BoneIndex {
    private final Int2IntOpenHashMap slots;
    private final GeoBone[] ordered;

    BoneIndex(List<GeoBone> bones) {
        slots = new Int2IntOpenHashMap(bones.size());
        slots.defaultReturnValue(-1);
        for (int i = 0; i < bones.size(); i++) slots.put(bones.get(i).getBoneId(), i);
        ordered = new GeoBone[slots.size()];
        if (bones.isEmpty()) return;

        // Keep the first ID at slot zero for vehicle rotation. As in the original ID map,
        // duplicate names select the last definition, and the remaining IDs follow map order.
        int firstId = bones.getFirst().getBoneId();
        int next = 1;
        for (var entry : Int2IntMaps.fastIterable(slots)) {
            int slot = entry.getIntKey() == firstId ? 0 : next++;
            ordered[slot] = bones.get(entry.getIntValue());
            entry.setValue(slot);
        }
    }

    public int size() { return ordered.length; }
    public int slot(int boneId) { return slots.get(boneId); }
    public GeoBone definition(int slot) { return ordered[slot]; }
}
