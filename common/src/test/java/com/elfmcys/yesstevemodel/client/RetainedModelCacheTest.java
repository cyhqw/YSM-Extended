package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class RetainedModelCacheTest {
    @Test
    void unchangedResourcesTransferToTheNewWorldButChangedResourcesAreReleased() {
        List<ModelAssembly> released = new ArrayList<>();
        RetainedModelCache cache = new RetainedModelCache(3, 100, released::add);
        ModelAssembly original = mock(ModelAssembly.class);
        cache.put("player", "hash-1", original, 40);
        assertSame(original, cache.take("player", "hash-1"));
        cache.clear();
        assertTrue(released.isEmpty(), "Ownership was transferred; clearing idle entries must not release an active model");
        cache.put("player", "hash-1", original, 40);
        assertNull(cache.take("player", "hash-2"));
        assertEquals(List.of(original), released);
        ModelAssembly deleted = mock(ModelAssembly.class);
        cache.put("removed", "hash-1", deleted, 40);
        cache.retainIds(Set.of("player"));
        assertEquals(List.of(original, deleted), released);
        assertNull(cache.take("removed", "hash-1"));
    }

    @Test
    void retentionIsBoundedByBothCountAndEstimatedMemoryAndNeverAdmitsAnOversizedModel() {
        List<ModelAssembly> released = new ArrayList<>();
        RetainedModelCache cache = new RetainedModelCache(2, 100, released::add);
        ModelAssembly a = mock(ModelAssembly.class), b = mock(ModelAssembly.class), c = mock(ModelAssembly.class);
        cache.put("a", "1", a, 40);
        cache.put("b", "1", b, 40);
        cache.put("c", "1", c, 70);
        assertEquals(List.of(a, b), released);
        ModelAssembly oversized = mock(ModelAssembly.class);
        cache.put("large", "1", oversized, 101);
        assertNull(cache.take("large", "1"));
        assertSame(c, cache.take("c", "1"));
        cache.put("a", "1", a, 1);
        cache.put("b", "1", b, 1);
        cache.put("c", "1", c, 1);
        assertNull(cache.take("a", "1"), "The count bound applies even to small models");
        cache.clear();
        assertNull(cache.take("b", "1"));
        assertNull(cache.take("c", "1"));
    }

    @Test
    void compressedLargeTexturesStillConsumeTheRetentionBudget() {
        RawYsmModel raw = new RawYsmModel();
        RawYsmModel.RawTexture texture = new RawYsmModel.RawTexture();
        texture.width = 4096;
        texture.height = 4096;
        raw.mainEntity.textures.put("skin", texture);
        assertTrue(ClientModelManager.estimateRetainedBytes(raw, 1024) >= 128L * 1024 * 1024);
    }
}
