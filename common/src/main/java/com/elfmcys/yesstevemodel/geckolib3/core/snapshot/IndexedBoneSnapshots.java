package com.elfmcys.yesstevemodel.geckolib3.core.snapshot;

import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractList;
import java.util.List;
import java.util.RandomAccess;

public final class IndexedBoneSnapshots extends AbstractList<BoneTopLevelSnapshot> implements RandomAccess {
    public static final IndexedBoneSnapshots EMPTY = new IndexedBoneSnapshots(List.of());

    private final BoneTopLevelSnapshot[] ordered;
    private final @Nullable AnimatedGeoModel model;
    private final @Nullable Int2ReferenceOpenHashMap<BoneTopLevelSnapshot> supplied;

    private IndexedBoneSnapshots(AnimatedGeoModel model) {
        this.model = model;
        this.ordered = new BoneTopLevelSnapshot[model.getGeoModel().boneIndex.size()];
        this.supplied = null;
    }

    private IndexedBoneSnapshots(List<BoneTopLevelSnapshot> snapshots) {
        this.model = null;
        this.ordered = snapshots.toArray(BoneTopLevelSnapshot[]::new);
        this.supplied = new Int2ReferenceOpenHashMap<>(ordered.length);
        for (BoneTopLevelSnapshot snapshot : ordered) {
            supplied.put(snapshot.boneId, snapshot);
        }
    }

    public static IndexedBoneSnapshots forModel(AnimatedGeoModel model) {
        return model.getGeoModel().boneIndex.size() == 0 ? EMPTY : new IndexedBoneSnapshots(model);
    }

    public static IndexedBoneSnapshots of(List<BoneTopLevelSnapshot> snapshots) {
        if (snapshots instanceof IndexedBoneSnapshots indexed) return indexed;
        return snapshots.isEmpty() ? EMPTY : new IndexedBoneSnapshots(snapshots);
    }

    @Nullable
    public BoneTopLevelSnapshot byId(int boneId) {
        if (supplied != null) return supplied.get(boneId);
        int slot = model.getGeoModel().boneIndex.slot(boneId);
        return slot < 0 ? null : get(slot);
    }

    /** A MoLang bone lookup needs the live transform only. */
    public @Nullable IBone bone(int id) {
        if (model != null) return model.boneById(id);
        BoneTopLevelSnapshot snapshot = supplied.get(id);
        return snapshot == null ? null : snapshot.bone;
    }

    @Override
    public BoneTopLevelSnapshot get(int index) {
        BoneTopLevelSnapshot snapshot = ordered[index];
        if (snapshot == null) {
            snapshot = new BoneTopLevelSnapshot(model.boneAt(index), model.getGeoModel().boneIndex.definition(index));
            ordered[index] = snapshot;
        }
        return snapshot;
    }

    @Override
    public int size() {
        return ordered.length;
    }
}
