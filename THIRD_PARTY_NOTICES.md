# Third-Party Notices

YSM-Extended project code is licensed under MIT (`LICENSE.txt`). That license
does not replace the licenses of bundled libraries or model assets. Original
copyright notices and author credits must be retained in redistributions.

## Project lineage

- ModernYSM / OpenYSM: https://github.com/OpenYSMDev/ModernYSM, MIT.
  The original `Copyright (c) 2026 OpenYSM` notice is preserved in `LICENSE.txt`.
- YSM-Extended is an independently maintained port, not an official release of
  Minecraft, Mojang, Microsoft or the upstream YSM projects.

## Vendored source

| Component | Location | License / notice |
| --- | --- | --- |
| Concentus / Opus Java port | `common/src/main/java/org/concentus/` | BSD-3-Clause; `LICENSES/Concentus-LICENSE.txt` and `LICENSES/Concentus-SOURCE-NOTICES.txt` |
| VorbisJava (Ogg/Vorbis/FLAC/Opus containers) | `common/src/main/java/org/gagravarr/` | Apache-2.0; `LICENSES/Apache-2.0.txt` and `LICENSES/VorbisJava-NOTICE.txt` |
| Airlift aircompressor-derived Zstd | `common/src/main/java/com/elfmcys/yesstevemodel/zstd/` | Apache-2.0; `LICENSES/Apache-2.0.txt` and `LICENSES/Aircompressor-NOTICE.md` |
| GeckoLib 3-derived code | `common/src/main/java/com/elfmcys/yesstevemodel/geckolib3/` | MIT; `LICENSES/GeckoLib-LICENSE.txt` |
| Mocha-derived Molang parser/runtime | `common/src/main/java/com/elfmcys/yesstevemodel/molang/` | MIT; `LICENSES/Mocha-LICENSE.txt` |

Sources: https://github.com/lostromb/concentus,
https://github.com/Gagravarr/VorbisJava, https://github.com/airlift/aircompressor
https://github.com/bernie-g/geckolib/tree/1.19 and
https://github.com/unnamed/mocha/tree/v3.0.0.
These copies were inherited from the local
ModernYSM snapshot; their exact upstream revisions are not established. Existing
file-level notices are preserved. They must not be described as MIT-only code.

## Build-time bundled libraries

| Component | Coordinate / version | License |
| --- | --- | --- |
| TinyPinyin | `io.github.biezhi:TinyPinyin:2.0.3.RELEASE` | Apache-2.0, `LICENSES/TinyPinyin-LICENSE.txt` |
| Aho-Corasick (TinyPinyin runtime dependency) | `org.ahocorasick:ahocorasick:0.4.0` | Apache-2.0, `LICENSES/AhoCorasick-LICENSE.txt` |
| Architectury API | `dev.architectury:architectury-{fabric,neoforge}:21.1.12` | LGPL-3.0; nested JAR notice and `LICENSES/architectury-fabric-LICENSE.md` |
| Forge Config API Port (Fabric only) | `fuzs.forgeconfigapiport:forgeconfigapiport-fabric:26.2.1` | MPL-2.0; embedded Forge portions LGPL-2.1, NightConfig Apache-2.0, assets reserved; notices in `LICENSES/forgeconfigapiport-fabric-*` |
| TwelveMonkeys ImageIO WebP and its core/metadata/common dependencies | `com.twelvemonkeys.imageio:imageio-webp:3.15.3` | BSD-3-Clause; `LICENSES/TwelveMonkeys-LICENSE.txt` |
| TwelveMonkeys VP8L decoder, with upstream color-table padding fix, adapted to the internal package | `common/src/main/java/com/elfmcys/yesstevemodel/resource/webp/lossless/`; upstream commit `35eb98f2c9ef1c1d316053a317bfd4b1036c2933` | BSD-3-Clause; original notices retained in each source file and `LICENSES/TwelveMonkeys-LICENSE.txt` |
| AVIF ImageIO Native Reader | `com.github.ustc-zzzz:avif-imageio-native-reader:3d344ee6a6` | LGPL-3.0; `LICENSES/AVIF-ImageIO-LGPL-3.0.txt` and `LICENSES/AVIF-ImageIO-GPL-3.0.txt` |
| libavif / dav1d (inside the AVIF reader's native libraries) | libavif 1.2.1 / dav1d 1.5.1 | BSD-2-Clause; `LICENSES/libavif-LICENSE.txt` and `LICENSES/dav1d-LICENSE.txt` |
| Rust model CPU JNI bridge | `jni:0.21.1` and locked dependencies | MIT or Apache-2.0; `LICENSES/Rust-model-cpu-LICENSES.txt` |
| Rust geometry JSON reader | `serde_json:1.0.145` and locked dependencies | MIT or Apache-2.0; Ryu also offers BSL-1.0; `LICENSES/Rust-model-cpu-LICENSES.txt` |
| Rust model decompression | `zstd:0.13.3`, `zstd-safe:7.4.1`, `zstd-sys:2.1.3+zstd.1.5.7` | MIT, BSD-3-Clause and BSD-2-Clause; statically linked Zstd 1.5.7 notices in `LICENSES/Rust-model-cpu-LICENSES.txt` |
| Rust model cache digests | `sha2:0.10.9` and locked dependencies | MIT or Apache-2.0; `LICENSES/Rust-model-cpu-LICENSES.txt` |
| Rust WebP decoder | `libwebp-sys:0.14.4` and statically linked libwebp | MIT; included in `LICENSES/Rust-model-cpu-LICENSES.txt` |

The Rust library is built from `native/` and packaged under `model-cpu/`.
`native/Cargo.lock` records exact crate versions. The Rust license collection
also includes notices for supporting build dependencies and Unicode data.

TinyPinyin and Aho-Corasick are shaded into a private Java namespace to avoid
collisions with other mods. The former GPL-licensed pinyin implementation and
its dictionary resources are no longer included. Pinyin search still uses full
syllables and initials, with the first reading of polyphonic characters.

Library sources and license evidence:

- https://github.com/biezhi/TinyPinyin (Apache-2.0 license checked at
  `e335735714f084640b4255f1c07bb22e097c5386`)
- https://github.com/promeG/TinyPinyin (original project)
- https://github.com/robert-bor/aho-corasick
- https://github.com/architectury/architectury-api
- https://github.com/Fuzss/forgeconfigapiport
- https://github.com/haraldk/TwelveMonkeys/tree/twelvemonkeys-3.15.3
- https://github.com/haraldk/TwelveMonkeys/tree/35eb98f2c9ef1c1d316053a317bfd4b1036c2933/imageio/imageio-webp/src/main/java/com/twelvemonkeys/imageio/plugins/webp/lossless
- https://github.com/ustc-zzzz/avif-imageio-native-reader/tree/3d344ee6a6985e5b076dfc8213e5e093f8690978
- AVIF native source/build details: `LICENSES/AVIF-ImageIO-NOTICE.md`

Architectury and Forge Config API Port are included as nested, replaceable JARs,
not copied into the project's MIT source. When distributing binaries, preserve
their notices and provide the corresponding source for the exact versions under
the applicable LGPL/MPL terms; links here are not a substitute for those duties.
Forge Config API Port's asset notice reserves rights separately from its code;
confirm upstream permission for redistributing those assets with the nested JAR,
or ship the dependency separately rather than assuming MPL covers its artwork.
The Gradle wrapper is from Gradle and is licensed under Apache-2.0.

## Image codecs

ImageStream was removed on 2026-11-09 because its pinned version had no explicit
license grant. No ImageStream code or binary is needed by current builds.
WebP decoding prefers the bundled Rust/libwebp backend and falls back to
TwelveMonkeys ImageIO, shaded into a private namespace. AVIF uses
an unmodified, nested AVIF ImageIO Native Reader JAR; it is not shaded or
relocated, and its LGPL license does not become MIT.

When distributing the AVIF reader, retain the LGPL/GPL and native-library
notices and provide its exact corresponding Java/JNI source and build scripts,
including the libavif/dav1d sources used to build its native libraries. Allow
replacement/relinking of the reader and reverse engineering for debugging such
modifications. See `LICENSES/AVIF-ImageIO-NOTICE.md` for the source revisions and
rebuild/replacement instructions. These duties also apply to nested JARs.

The reader bundles Windows and macOS x86-64/ARM64 and Linux x86-64 natives.
Linux ARM64 and other architectures are not included in this pinned artifact.
Static WebP and AVIF textures use the native decoder where available and retain
the ImageIO fallback for animated or unsupported WebP inputs. Both formats are
read as a static first frame; this change
does not add animated texture playback. Do not publish development JARs until
the dependency redistribution requirements above are met and both Fabric and
NeoForge have been validated in-game, including native decoding on target platforms.

## Models

See `MODEL_LICENSES.md` and every model's `LICENSE` / `LICENSE.txt`,
`ATTRIBUTION.md`, and `ysm.json`. Default models use CC0-1.0. Included wine-fox
models use CC-BY-NC-SA-4.0. Reserved-rights models and unverified recordings are
excluded. Model licenses do not apply to unrelated code, and the MIT code
license does not apply to model artwork.

All files in `LICENSES/`, this notice, the model license index and model-local
notices are included in the platform JARs. Runtime dependencies supplied by the
Minecraft installation or other mods keep their own licenses.
