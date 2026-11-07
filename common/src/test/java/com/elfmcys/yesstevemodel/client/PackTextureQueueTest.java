package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import net.minecraft.client.Minecraft;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PackTextureQueueTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void iconsUseTheBudgetedQueueAndObsoleteCatalogsCannotUploadIntoANewSession() throws Exception {
        Minecraft client = mock(Minecraft.class);
        var tasks = new ArrayDeque<Runnable>();
        doAnswer(invocation -> { tasks.add(invocation.getArgument(0)); return null; })
                .when(client).execute(any(Runnable.class));
        var field = ClientModelManager.class.getDeclaredField("modelPackMap");
        field.setAccessible(true);
        Object original = field.get(null);
        var publish = ClientModelManager.class.getDeclaredMethod("onModelPacksReceived", ModelPackData[].class);
        publish.setAccessible(true);
        OuterFileTexture icon = mock(OuterFileTexture.class);
        var pack = new ModelPackData("queue-fixture", "Fixture", "", icon, Map.of());
        var location = FileTypeUtil.getPackIconLocation(pack.getPath());
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class);
             MockedStatic<UploadManager> uploads = mockStatic(UploadManager.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            field.set(null, Map.of());
            publish.invoke(null, (Object) new ModelPackData[]{pack});
            assertTrue(ClientModelManager.getModelPackMap().isEmpty(), "Publish only on the client thread");
            uploads.verifyNoInteractions();
            tasks.remove().run();
            uploads.verify(() -> UploadManager.enqueueNamedTexture(location, icon));
            assertSame(pack, ClientModelManager.getModelPackMap().get(pack.getPath()));

            // Keeping a pack while removing its icon must release the old named texture too.
            publish.invoke(null, (Object) new ModelPackData[]{new ModelPackData(pack.getPath(), "Fixture", "", null, Map.of())});
            tasks.remove().run();
            uploads.verify(() -> UploadManager.releaseNamedTexture(location));
            uploads.clearInvocations();

            publish.invoke(null, (Object) new ModelPackData[]{pack});
            ClientModelManager.invalidateCatalogSession();
            tasks.remove().run();
            uploads.verifyNoInteractions();
            verify(icon).discardPreparedImage();
            assertNull(ClientModelManager.getModelPackMap().get(pack.getPath()).getTexture());
            verify(client, never()).getTextureManager();
        } finally {
            field.set(null, original);
        }
    }
}
