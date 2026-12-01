package com.elfmcys.yesstevemodel.geckolib3.core.snapshot;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractList;
import java.util.List;
import java.util.RandomAccess;

public final class IndexedBoneSnapshots extends AbstractList<BoneTopLevelSnapshot> implements RandomAccess {
    public static final IndexedBoneSnapshots EMPTY = new IndexedBoneSnapshots(List.of());

    private final List<BoneTopLevelSnapshot> ordered;
    private final Int2ReferenceOpenHashMap<BoneTopLevelSnapshot> byId;

    private IndexedBoneSnapshots(List<BoneTopLevelSnapshot> snapshots) {
        this.ordered = List.copyOf(snapshots);
        this.byId = new Int2ReferenceOpenHashMap<>(ordered.size());
        for (BoneTopLevelSnapshot snapshot : ordered) {
            byId.put(snapshot.boneId, snapshot);
        }
    }

    public static IndexedBoneSnapshots of(List<BoneTopLevelSnapshot> snapshots) {
        if (snapshots instanceof IndexedBoneSnapshots indexed) return indexed;
        return snapshots.isEmpty() ? EMPTY : new IndexedBoneSnapshots(snapshots);
    }

    @Nullable
    public BoneTopLevelSnapshot byId(int boneId) {
        return byId.get(boneId);
    }

    @Override
    public BoneTopLevelSnapshot get(int index) {
        return ordered.get(index);
    }

    @Override
    public int size() {
        return ordered.size();
    }
}
