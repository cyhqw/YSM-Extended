package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.mojang.blaze3d.platform.NativeImage;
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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

public enum UiIcon {
    GRID, STAR, STAR_FILLED, SHIELD_CHECK, FOLDER, FOLDER_OPEN, SETTINGS, BACK,
    INFO, PALETTE, REFRESH, BAN, SEARCH, CHECK, SQUARE, SELECT_ALL, CLEAR, CLOSE,
    CHEVRON_DOWN, CHEVRON_UP, CHEVRON_LEFT, CHEVRON_RIGHT, COPY, OPEN,
    ARCHIVE, MONITOR, SERVER, SLIDERS, PLAY, UP, DOWN, PLUS, MINUS, SMILE;

    private static final Identifier ATLAS = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/ui_icons.svg");
    private static final int COLUMNS = 7;
    private static final int ROWS = Math.ceilDiv(values().length, COLUMNS);
    private static int cachedSize;

    public void draw(GuiGraphicsExtractor g, int x, int y, int size, int tint) {
        var client = Minecraft.getInstance();
        int cell = 16 * Math.clamp(client.getWindow().getGuiScale(), 1, 8);
        if (cell != cachedSize) {
            // Replacing the provider releases the old texture. Reloads reuse the current scale.
            client.getTextureManager().registerAndLoad(ATLAS, new Atlas(cell));
            cachedSize = cell;
        }
        g.blit(RenderPipelines.GUI_TEXTURED, ATLAS, x, y, ordinal() % COLUMNS * cell, ordinal() / COLUMNS * cell,
                size, size, cell, cell, COLUMNS * cell, ROWS * cell, tint);
    }

    private static final class Atlas extends ReloadableTexture {
        private final int cell;

        Atlas(int cell) {
            super(ATLAS);
            this.cell = cell;
        }

        @Override
        public TextureContents loadContents(ResourceManager resources) throws IOException {
            BufferedImage raster;
            try (var stream = resources.open(resourceId())) {
                raster = rasterize(stream, cell);
            }
            int[] pixels = ((DataBufferInt) raster.getRaster().getDataBuffer()).getData();
            // Keep transparent texels white too, so linear filtering only interpolates coverage.
            for (int i = 0; i < pixels.length; i++) pixels[i] |= 0xFFFFFF;
            NativeImage image = new NativeImage(raster.getWidth(), raster.getHeight(), false);
            image.getPixelBytes().order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(pixels);
            return new TextureContents(image, new TextureMetadataSection(true, true, MipmapStrategy.AUTO, 0));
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
