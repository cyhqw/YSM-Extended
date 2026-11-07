Synthetic lossless WebP fixtures; no third-party model artwork.

Generated with Pillow/libwebp, lossless=True, exact=True, method=6.
Names are <pattern>-<width>x<height>.webp. Patterns:
0: repeating ARGB palette 00123456, 01789abc, 7fffffff, fe010203, ff223344
1: A=(5*x+3*y)%256, R=2*x%256, G=3*y%256, B=(x+y)%256
2: Python random.Random(793).getrandbits(32), carried across dimensions
3: uniform ARGB ff14283c
Dimensions, in order: 1x1, 1x23, 31x1, 37x29, 97x71.

The test compares the pinned ImageStream decoder with the accelerated raster,
including the RGBA upload copy and cropped/translated views. Encoding is not
performed in the test: ImageStream's own encoder emits streams that its pinned
decoder cannot read for some tiny images (HuffmanTable.fastLength is null).
