package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.ScreenRenderHelper;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InputStream;
import java.util.StringTokenizer;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

public enum UiIcon {
    GRID, STAR, STAR_FILLED, SHIELD_CHECK, FOLDER, FOLDER_OPEN, SETTINGS, BACK,
    INFO, PALETTE, REFRESH, BAN, SEARCH, CHECK, SQUARE, SELECT_ALL, CLEAR, CLOSE,
    CHEVRON_DOWN, CHEVRON_UP, CHEVRON_LEFT, CHEVRON_RIGHT, COPY, OPEN,
    ARCHIVE, MONITOR, SERVER, SLIDERS, PLAY, UP, DOWN, PLUS, MINUS, SMILE;

    private static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/ui_icons.svg");
    private static final int COLUMNS = 7;
    private static final int ROWS = Math.ceilDiv(values().length, COLUMNS);
    private static int cachedSize;

    public void draw(GuiGraphics g, int x, int y, int size, int tint) {
        var client = Minecraft.getInstance();
        int cell = 16 * Math.clamp(Math.round(client.getWindow().getGuiScale()), 1, 8);
        if (cell != cachedSize) {
            // Replacing the provider releases the old texture. Reloads reuse the current scale.
            client.getTextureManager().register(ATLAS, new Atlas(cell));
            cachedSize = cell;
        }
        ScreenRenderHelper.blit(g, ATLAS, x, y, size, size, ordinal() % COLUMNS * cell, ordinal() / COLUMNS * cell,
                cell, cell, COLUMNS * cell, ROWS * cell, tint);
    }

    private static final class Atlas extends AbstractTexture {
        private final int cell;

        Atlas(int cell) {
            this.cell = cell;
        }

        @Override
        public void load(ResourceManager resources) throws IOException {
            BufferedImage raster;
            try (var stream = resources.open(ATLAS)) {
                raster = rasterize(stream, cell);
            }
            int[] pixels = ((DataBufferInt) raster.getRaster().getDataBuffer()).getData();
            int width = raster.getWidth(), height = raster.getHeight();
            try (NativeImage image = new NativeImage(width, height, false)) {
                // Keep transparent texels white too, so filtering interpolates only the alpha channel.
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        image.setPixelRGBA(x, y, pixels[y * width + x] | 0xFFFFFF);
                    }
                }
                TextureUtil.prepareImage(getId(), width, height);
                image.upload(0, 0, 0, 0, 0, width, height, true, true, false, false);
            }
        }
    }

    static BufferedImage rasterize(InputStream stream, int cell) throws IOException {
        var image = new BufferedImage(COLUMNS * cell, ROWS * cell, BufferedImage.TYPE_INT_ARGB);
        try {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var svg = factory.newDocumentBuilder().parse(stream);
            var paths = svg.getElementsByTagName("path");
            for (int i = 0; i < paths.getLength(); i++) {
                var element = (Element) paths.item(i);
                int index = valueOf(element.getAttribute("id")).ordinal();
                var path = parsePath(element.getAttribute("d"));
                float width = element.hasAttribute("stroke-width") ? Float.parseFloat(element.getAttribute("stroke-width")) : 2;
                var g = image.createGraphics();
                try {
                    g.translate(index % COLUMNS * cell, index / COLUMNS * cell);
                    g.clipRect(0, 0, cell, cell);
                    g.scale(cell / 24.0, cell / 24.0);
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.setColor(Color.WHITE);
                    if ("currentColor".equals(element.getAttribute("fill"))) g.fill(path);
                    g.draw(path);
                } finally {
                    g.dispose();
                }
            }
        } catch (SAXException | ParserConfigurationException | IllegalArgumentException | java.util.NoSuchElementException e) {
            throw new IOException("Invalid UI icon sprite", e);
        }
        return image;
    }

    // The sprite uses only absolute SVG path commands with explicit coordinates.
    private static Path2D parsePath(String data) {
        var tokens = new StringTokenizer(data);
        var path = new Path2D.Float();
        while (tokens.hasMoreTokens()) {
            switch (tokens.nextToken()) {
                case "M" -> path.moveTo(number(tokens), number(tokens));
                case "L" -> path.lineTo(number(tokens), number(tokens));
                case "Q" -> path.quadTo(number(tokens), number(tokens), number(tokens), number(tokens));
                case "C" -> path.curveTo(number(tokens), number(tokens), number(tokens), number(tokens), number(tokens), number(tokens));
                case "Z" -> path.closePath();
                default -> throw new IllegalArgumentException("Unsupported SVG path command");
            }
        }
        return path;
    }

    private static float number(StringTokenizer tokens) {
        return Float.parseFloat(tokens.nextToken());
    }
}
