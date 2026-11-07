# Third-Party Notices

YSM-Extended project code is licensed under MIT (`LICENSE.txt`). That license
does not replace the licenses of bundled libraries or model assets. Original
copyright notices and author credits must be retained in redistributions.

## Project lineage

- ModernYSM / OpenYSM: https://github.com/OpenYSMDev/ModernYSM, MIT.
  The original `Copyright (c) 2026 OpenYSM` notice is preserved in `LICENSE.txt`.
- Sparkle Morpher-derived code retains its existing MIT notice at
  `common/src/main/resources/META-INF/LICENSE-Sparkle-Morpher.txt`.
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
| ImageStream | `com.github.TartaricAlkaline:ImageStream:b543665ea5` | No explicit license found; binary release blocker described below |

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
- https://github.com/TartaricAlkaline/ImageStream/tree/b543665ea567479fba1570cb20258ba87d4c36c4

Architectury and Forge Config API Port are included as nested, replaceable JARs,
not copied into the project's MIT source. When distributing binaries, preserve
their notices and provide the corresponding source for the exact versions under
the applicable LGPL/MPL terms; links here are not a substitute for those duties.
Forge Config API Port's asset notice reserves rights separately from its code;
confirm upstream permission for redistributing those assets with the nested JAR,
or ship the dependency separately rather than assuming MPL covers its artwork.
The Gradle wrapper is from Gradle and is licensed under Apache-2.0.

## ImageStream: do not publish bundled binaries yet

On 2026-11-08 the pinned ImageStream source tree, POM and built JAR, as well as
its parent repository `OpenYSM/ImageStream`, contained no explicit license grant.
Being publicly accessible on GitHub is not redistribution permission. This
repository contains build references, not ImageStream source or binaries.

ImageStream is currently required for existing texture functionality. Local
builds still resolve/include it; removing the codec without a replacement would
break supported formats. Do not upload the resulting JARs as releases until the
rights holder supplies a suitable license/permission or the codec is replaced.
CI intentionally does not publish build artifacts. See `PUBLISHING.md`.

## Models

See `MODEL_LICENSES.md` and every model's `LICENSE` / `LICENSE.txt`,
`ATTRIBUTION.md`, and `ysm.json`. Default models use CC0-1.0. Included wine-fox
models use CC-BY-NC-SA-4.0. Reserved-rights models and unverified recordings are
excluded. Model licenses do not apply to unrelated code, and the MIT code
license does not apply to model artwork.

All files in `LICENSES/`, this notice, the model license index and model-local
notices are included in the platform JARs. Runtime dependencies supplied by the
Minecraft installation or other mods keep their own licenses.
