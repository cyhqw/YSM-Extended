package com.elfmcys.yesstevemodel.resource.webp.lossless;

/** Optional packed-palette expansion supplied by the application's RGBA raster. */
public interface PaletteRaster {
    void expandPalette(byte[] colorTable, int widthBits);
}
