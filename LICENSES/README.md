# License index

Every file here backs a component that ships in, or is adapted into, the
YSM-Extended JARs. `build.gradle` copies this whole directory to
`META-INF/licenses/` in both platform JARs; `THIRD_PARTY_NOTICES.md` is the
narrative notice, and this file is the file-by-file index.

| File | Component | License | Where it is used |
| --- | --- | --- | --- |
| `Apache-2.0.txt` | Shared Apache-2.0 text | Apache-2.0 | Referenced by the VorbisJava and Aircompressor notices |
| `ModernYSM-MIT.txt` | ModernYSM / OpenYSM code (model decryptor and a few pieces absent from official YSM) | MIT | Original upstream notice for code inherited from ModernYSM |
| `AhoCorasick-LICENSE.txt` | Aho-Corasick 0.4.0 | Apache-2.0 | Runtime dependency of TinyPinyin; shaded to `internal.ahocorasick` |
| `TinyPinyin-LICENSE.txt` | TinyPinyin 2.0.3 | Apache-2.0 | `common/src/main/java/com/elfmcys/yesstevemodel/pinyin/`; shaded to `internal.tinypinyin` |
| `Aircompressor-NOTICE.md` | Airlift aircompressor-derived Zstd | Apache-2.0 | Vendored under `common/src/main/java/com/elfmcys/yesstevemodel/zstd/` |
| `VorbisJava-NOTICE.txt` | VorbisJava (Ogg/Vorbis/FLAC/Opus) | Apache-2.0 | Vendored under `common/src/main/java/org/gagravarr/` |
| `Concentus-LICENSE.txt` | Concentus / Opus Java port | BSD-3-Clause | Vendored under `common/src/main/java/org/concentus/` |
| `Concentus-SOURCE-NOTICES.txt` | Concentus source notices | BSD-3-Clause | File-level notices from the vendored Concentus sources |
| `GeckoLib-LICENSE.txt` | GeckoLib 3-derived code | MIT | Vendored under `common/src/main/java/com/elfmcys/yesstevemodel/geckolib3/` |
| `Mocha-LICENSE.txt` | Mocha-derived Molang engine | MIT | Vendored under `common/src/main/java/com/elfmcys/yesstevemodel/molang/` |
| `TwelveMonkeys-LICENSE.txt` | TwelveMonkeys ImageIO WebP 3.15.3 | BSD-3-Clause | `com.twelvemonkeys.imageio:imageio-webp`; shaded to `internal.twelvemonkeys` |
| `TwelveMonkeys-VP8L-NOTICE.md` | Adapted TwelveMonkeys VP8L decoder | BSD-3-Clause | `common/src/main/java/com/elfmcys/yesstevemodel/resource/webp/lossless/` |
| `architectury-LICENSE.md` | Architectury API 21.1.12 | LGPL-3.0 | Nested `architectury-fabric` / `architectury-neoforge` JARs |
| `forgeconfigapiport-fabric-LICENSE.md` | Forge Config API Port 26.2.1 | MPL-2.0 | Nested `forgeconfigapiport-fabric` JAR (Fabric only) |
| `forgeconfigapiport-fabric-LICENSE-FORGE.md` | Embedded Forge portions | LGPL-2.1 | Inside the Forge Config API Port JAR |
| `forgeconfigapiport-fabric-LICENSE-NIGHT-CONFIG.md` | NightConfig | Apache-2.0 | Inside the Forge Config API Port JAR |
| `forgeconfigapiport-fabric-LICENSE-ASSETS.md` | Forge Config API Port assets | All rights reserved | Inside the Forge Config API Port JAR; redistribution needs separate permission |
| `AVIF-ImageIO-LGPL-3.0.txt` | AVIF ImageIO Native Reader `3d344ee6a6` | LGPL-3.0 | Nested, unmodified `avif-imageio-native-reader` JAR |
| `AVIF-ImageIO-GPL-3.0.txt` | LGPL-3.0 base text | GPL-3.0 | Required by the AVIF reader's LGPL-3.0 grant |
| `AVIF-ImageIO-NOTICE.md` | AVIF reader source/rebuild notes | LGPL-3.0 | Corresponding-source and replacement instructions |
| `libavif-LICENSE.txt` | libavif 1.2.1 | BSD-2-Clause | Statically linked inside the AVIF reader natives |
| `dav1d-LICENSE.txt` | dav1d 1.5.1 | BSD-2-Clause | Statically linked inside the AVIF reader natives |
| `CC0-1.0.txt` | Default and misc models; synthetic audio fixture | CC0-1.0 | `builtin/default`, `builtin/misc/*`, `common/src/test/resources/audio/` |
| `CC-BY-NC-SA-4.0.txt` | Wine Fox models | CC-BY-NC-SA-4.0 | `builtin/wine_fox/*` (see `MODEL_LICENSES.md`) |

Notes:

- Model artwork is not covered by the project Apache-2.0 license; the CC texts above
  are the authoritative terms for those assets.
- The AVIF reader and the Architectury / Forge Config API Port JARs are nested,
  replaceable dependencies. Their LGPL/MPL obligations apply to distributed
  binaries; see `THIRD_PARTY_NOTICES.md` and `AVIF-ImageIO-NOTICE.md`.
- `.github/scripts/check-repository.py` requires `Apache-2.0.txt`,
  `CC0-1.0.txt` and `CC-BY-NC-SA-4.0.txt` to remain present.
