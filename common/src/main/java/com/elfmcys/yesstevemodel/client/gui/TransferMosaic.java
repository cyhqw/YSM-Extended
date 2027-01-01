package com.elfmcys.yesstevemodel.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.elfmcys.yesstevemodel.client.ModelTransferProgress;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class TransferMosaic {
    private static final int WIDTH = 16;
    private static final int HEIGHT = 32;
    private static final long SETTLE_NANOS = 180_000_000L;
    private static final Layout WIDE = new Layout(4);
    private static final Layout SLIM = new Layout(3);
    private static final Skin STEVE = new Skin("wide/steve", WIDE);
    private static final Skin ALEX = new Skin("slim/alex", SLIM);
    private static final Skin[] SKINS = {STEVE, ALEX, new Skin("wide/sunny", WIDE), new Skin("slim/kai", SLIM)};

    private record Skin(ResourceLocation texture, Layout layout) {
        Skin(String path, Layout layout) {
            this(ResourceLocation.withDefaultNamespace("textures/entity/player/" + path + ".png"), layout);
        }
    }

    private record Face(int x, int y, int width, int height, int baseU, int baseV, int outerU, int outerV) {
        void drawRuns(GuiGraphics graphics, ResourceLocation texture, int mask, int row, int rows, int highlight) {
            for (int column = 0; column < width;) {
                if ((mask & (1 << column)) == 0) { column++; continue; }
                int start = column++;
                while (column < width && (mask & (1 << column)) != 0) column++;
                int span = column - start;
                if (highlight != 0) {
                    graphics.fill(x + start, y + row, x + column, y + row + rows, highlight);
                } else {
                    graphics.blit(texture, x + start, y + row,
                            baseU + start, baseV + row, span, rows, 64, 64);
                    graphics.blit(texture, x + start, y + row,
                            outerU + start, outerV + row, span, rows, 64, 64);
                }
            }
        }
    }

    private static final class Layout {
        final Face[] faces;
        final int[][] ranks = new int[HEIGHT][WIDTH];
        final int tileCount;

        Layout(int armWidth) {
            faces = new Face[]{
                    new Face(4, 0, 8, 8, 8, 8, 40, 8),
                    new Face(4, 8, 8, 12, 20, 20, 20, 36),
                    new Face(4 - armWidth, 8, armWidth, 12, 44, 20, 44, 36),
                    new Face(12, 8, armWidth, 12, 36, 52, 52, 52),
                    new Face(4, 20, 4, 12, 4, 20, 4, 36),
                    new Face(8, 20, 4, 12, 20, 52, 4, 52)
            };
            List<Integer> cells = new ArrayList<>();
            for (Face face : faces)
                for (int row = face.y; row < face.y + face.height; row++)
                    for (int column = face.x; column < face.x + face.width; column++) cells.add(row * WIDTH + column);
            cells.sort(Comparator.comparingInt(TransferMosaic::landingOrder));
            tileCount = cells.size();
            for (int index = 0; index < tileCount; index++) {
                int cell = cells.get(index);
                ranks[cell / WIDTH][cell % WIDTH] = index + 1;
            }
        }

        void drawRange(GuiGraphics graphics, ResourceLocation texture, int before, int through, int highlight) {
            for (Face face : faces) {
                int firstRow = 0, previousMask = 0;
                for (int row = 0; row <= face.height; row++) {
                    int mask = 0;
                    if (row < face.height) {
                        for (int column = 0; column < face.width; column++) {
                            int rank = ranks[face.y + row][face.x + column];
                            if (rank > before && rank <= through) mask |= 1 << column;
                        }
                    }
                    if (mask == previousMask) continue;
                    if (previousMask != 0) face.drawRuns(graphics, texture, previousMask, firstRow, row - firstRow, highlight);
                    firstRow = row;
                    previousMask = mask;
                }
            }
        }
    }

    private TransferMosaic() {}

    private static int landingOrder(int cell) {
        int column = cell % WIDTH, row = cell / WIDTH;
        return (HEIGHT - 1 - row) * 4 + column + (column / 2 * 11 + row / 2 * 7) % 17;
    }

    static void draw(GuiGraphics graphics, int x, int y, int width, int height,
                     ModelTransferProgress transfer, boolean motion) {
        if (width <= 0 || height <= 0 || transfer.totalBytes() <= 0) return;
        Skin skin = switch (transfer.modelId()) {
            case "misc/1_alex" -> ALEX;
            case "misc/2_steve" -> STEVE;
            default -> SKINS[Math.floorMod(transfer.modelId().hashCode(), SKINS.length)];
        };
        int placed = (int) ((long) skin.layout.tileCount * transfer.receivedBytes() / transfer.totalBytes());
        if (placed == 0) return;
        float scale = Math.min(width / (float) WIDTH, height / (float) HEIGHT);
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(x + (width - WIDTH * scale) / 2, y + (height - HEIGHT * scale) / 2, 0);
            pose.scale(scale, scale, 1);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            skin.layout.drawRange(graphics, skin.texture, 0, placed, 0);
            if (motion) {
                int alpha = Math.round(150 * Math.clamp(1f - (System.nanoTime() - transfer.arrivalNanos()) / (float) SETTLE_NANOS, 0f, 1f));
                int settled = (int) ((long) skin.layout.tileCount * transfer.chunkOffset() / transfer.totalBytes());
                if (alpha > 0 && settled < placed)
                    skin.layout.drawRange(graphics, skin.texture, settled, placed, (alpha << 24) | 0xF3FFFA);
            }
        } finally {
            RenderSystem.disableBlend();
            pose.popPose();
        }
    }
}
