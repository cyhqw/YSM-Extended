package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import rip.ysm.imagestream.webp.WebpDecoder;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/** Opt-in real-model differential check, separate from timed model construction. */
public final class TextureDecodeComparison {
    public static void verify(RawYsmModel raw) throws Exception {
        var textures = new ArrayList<RawYsmModel.RawTexture>(raw.mainEntity.textures.values());
        raw.projectiles.forEach(sub -> textures.addAll(sub.textures.values()));
        raw.vehicles.forEach(sub -> textures.addAll(sub.textures.values()));
        for (var texture : textures) {
            if (texture.imageFormat == 4) verify(texture.name, texture.data);
            for (var sub : texture.subTextures) if (sub.imageFormat == 4) verify(texture.name + "/pbr", sub.data);
        }
    }

    private static void verify(String name, byte[] bytes) throws Exception {
        long start = System.nanoTime();
        BufferedImage original = new WebpDecoder().read(bytes);
        long referenceDone = System.nanoTime();
        BufferedImage optimized = WebpLosslessDecoder.tryDecode(bytes);
        long optimizedDone = System.nanoTime();
        if (optimized == null) {
            original.flush();
            System.out.println("[YSM Decode] " + name + ": delegated to original codec");
            return;
        }
        try {
            if (original.getWidth() != optimized.getWidth() || original.getHeight() != optimized.getHeight())
                throw new AssertionError("Texture dimensions changed: " + name);
            int width = original.getWidth();
            int[] expected = new int[width], actual = new int[width];
            for (int y = 0; y < original.getHeight(); y++) {
                original.getRGB(0, y, width, 1, expected, 0, width);
                optimized.getRGB(0, y, width, 1, actual, 0, width);
                if (!Arrays.equals(expected, actual)) throw new AssertionError("Texture pixels changed: " + name + " row " + y);
            }
            System.out.printf(Locale.ROOT, "[YSM Decode] %s %dx%d original=%.3fms optimized=%.3fms exactRGBA=true%n",
                    name, width, original.getHeight(), (referenceDone - start) / 1e6, (optimizedDone - referenceDone) / 1e6);
        } finally {
            original.flush();
            optimized.flush();
        }
    }
}
