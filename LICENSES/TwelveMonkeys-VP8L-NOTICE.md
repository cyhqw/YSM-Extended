# Adapted TwelveMonkeys VP8L decoder

The Java lossless WebP path includes the TwelveMonkeys VP8L decoder and its
helper classes under `com.elfmcys.yesstevemodel.resource.webp.lossless`.

Source revision:
https://github.com/haraldk/TwelveMonkeys/tree/35eb98f2c9ef1c1d316053a317bfd4b1036c2933/imageio/imageio-webp/src/main/java/com/twelvemonkeys/imageio/plugins/webp/lossless

License: BSD-3-Clause. The original copyright notices, license conditions and
disclaimer are retained in each adapted Java source. The redistribution
license is also reproduced in `TwelveMonkeys-LICENSE.txt`.

Changes from this revision: the lossless package is relocated to the internal
YSM resource namespace. `ColorIndexingTransform` can delegate to YSM's optional
packed-palette raster implementation, which expands up to eight RGBA pixels
per copy. Its LSB bit reader and generic raster utility remain
provided by the bundled TwelveMonkeys 3.15.3 dependency.

The selected revision contains upstream fix #1361: color-table subtraction
coding only reconstructs actual palette entries, leaving out-of-range palette
entries transparent. The 3.15.3 release reconstructs the padded entries too,
which can turn transparent pixels opaque.

YSM's separate `RgbaRaster` and `WebpLosslessImageDecoder` adapters supply a
borrowed RGBA buffer to this decoder. They handle static, unprofiled VP8L
images; other WebP variants use the bundled ImageIO provider.
