# Third-Party Notices

YSM-Extended project code is licensed under Apache-2.0 (`LICENSE.txt`). That license
does not replace the licenses of bundled libraries or model assets. Original
copyright notices and author credits must be retained in redistributions.

## Project lineage

- Yes Steve Model (YSM): https://github.com/YesSteveModel/YesSteveModel,
  Apache-2.0. YSM-Extended is an independent port of YSM; apart from the
  decryptor noted below, its project code corresponds to the official
  open-source YSM version and keeps that Apache-2.0 grant.
- ModernYSM / OpenYSM: https://github.com/OpenYSMDev/ModernYSM, MIT.
  OpenYSM code is itself derived from the YSM mod. Only the model decryptor
  (`common/src/main/java/com/elfmcys/yesstevemodel/security/YsmCrypt.java`)
  and a few other pieces absent from the official YSM source are inherited
  from ModernYSM; the original `Copyright (c) 2026 OpenYSM` notice is
  preserved in `LICENSES/ModernYSM-MIT.txt`.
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

Upstream sources: https://github.com/lostromb/concentus,
https://github.com/Gagravarr/VorbisJava, https://github.com/airlift/aircompressor,
https://github.com/bernie-g/geckolib/tree/1.19 and
https://github.com/unnamed/mocha/tree/v3.0.0.
Existing file-level notices are preserved. These files are not Apache-2.0-only code.

## Build-time bundled libraries

| Component | Coordinate / version | License |
| --- | --- | --- |
| TinyPinyin | `io.github.biezhi:TinyPinyin:2.0.3.RELEASE` | Apache-2.0, `LICENSES/TinyPinyin-LICENSE.txt` |
| Aho-Corasick (TinyPinyin runtime dependency) | `org.ahocorasick:ahocorasick:0.4.0` | Apache-2.0, `LICENSES/AhoCorasick-LICENSE.txt` |
| Architectury API | `dev.architectury:architectury-{fabric,neoforge}:21.1.12` | LGPL-3.0; nested JAR notice and `LICENSES/architectury-LICENSE.md` |
| Forge Config API Port (Fabric only) | `fuzs.forgeconfigapiport:forgeconfigapiport-fabric:26.2.1` | MPL-2.0; embedded Forge portions LGPL-2.1, NightConfig Apache-2.0, assets reserved; notices in `LICENSES/forgeconfigapiport-fabric-*` |
| TwelveMonkeys ImageIO WebP and its core/metadata/common dependencies | `com.twelvemonkeys.imageio:imageio-webp:3.15.3` | BSD-3-Clause; `LICENSES/TwelveMonkeys-LICENSE.txt` |
| TwelveMonkeys VP8L decoder, with upstream color-table padding fix, adapted to the internal package | `common/src/main/java/com/elfmcys/yesstevemodel/resource/webp/lossless/`; upstream commit `35eb98f2c9ef1c1d316053a317bfd4b1036c2933` | BSD-3-Clause; `LICENSES/TwelveMonkeys-VP8L-NOTICE.md`, original notices retained in each source file and `LICENSES/TwelveMonkeys-LICENSE.txt` |
| AVIF ImageIO Native Reader | `com.github.ustc-zzzz:avif-imageio-native-reader:3d344ee6a6` | LGPL-3.0; `LICENSES/AVIF-ImageIO-LGPL-3.0.txt` and `LICENSES/AVIF-ImageIO-GPL-3.0.txt` |
| libavif / dav1d (inside the AVIF reader's native libraries) | libavif 1.2.1 / dav1d 1.5.1 | BSD-2-Clause; `LICENSES/libavif-LICENSE.txt` and `LICENSES/dav1d-LICENSE.txt` |

TinyPinyin and Aho-Corasick are shaded into a private Java namespace to avoid
collisions with other mods. TwelveMonkeys ImageIO is shaded the same way.

Architectury and Forge Config API Port are included as nested, replaceable JARs,
not copied into the project's Apache-2.0 source. When distributing binaries, preserve
their notices and provide the corresponding source for the exact versions under
the applicable LGPL/MPL terms; links here are not a substitute for those duties.
Forge Config API Port's asset notice reserves rights separately from its code;
confirm upstream permission for redistributing those assets with the nested JAR,
or ship the dependency separately rather than assuming MPL covers its artwork.

## Image codecs

Static lossless WebP uses the adapted Java VP8L decoder; other WebP inputs use
TwelveMonkeys ImageIO. AVIF uses an unmodified, nested AVIF ImageIO Native Reader
JAR; it is not shaded or relocated, and its LGPL license does not become Apache-2.0.

When distributing the AVIF reader, retain the LGPL/GPL and native-library
notices and provide its exact corresponding Java/JNI source and build scripts,
including the libavif/dav1d sources used to build its native libraries. Allow
replacement/relinking of the reader and reverse engineering for debugging such
modifications. See `LICENSES/AVIF-ImageIO-NOTICE.md` for the source revisions and
rebuild/replacement instructions. These duties also apply to nested JARs.

The reader bundles Windows and macOS x86-64/ARM64 and Linux x86-64 natives.
Linux ARM64 and other architectures are not included in this pinned artifact.

## Models

See `MODEL_LICENSES.md` and every model's `LICENSE` / `LICENSE.txt`,
`ATTRIBUTION.md`, and `ysm.json`. Default models use CC0-1.0
(`LICENSES/CC0-1.0.txt`). Included wine-fox models use CC-BY-NC-SA-4.0
(`LICENSES/CC-BY-NC-SA-4.0.txt`). Reserved-rights models are excluded. Model
licenses do not apply to unrelated code, and the Apache-2.0 code license does
not apply to model artwork.

All files in `LICENSES/`, this notice, the model license index and model-local
notices are included in the platform JARs. Runtime dependencies supplied by the
Minecraft installation or other mods keep their own licenses.
