# Publication Status

Assessment date: 2026-11-10. This is a development source repository, not a
validated stable release.

## Visibility: owner confirmation required

The repository must remain **private** until cyhqw explicitly confirms that it
may be made public. Permission to rename, clean, initialize Git or push a branch
is not permission to change visibility. No workflow changes repository
visibility or publishes releases.

## Source repository preparation

- Project/build/UI branding is YSM-Extended. Technical mod IDs, Java packages,
  configuration paths and model/network namespaces remain compatible.
- Git starts from the cleaned current snapshot on branch `26.2`. Upstream
  attribution is retained even though the previous commit history is not used.
- MIT project code is distinguished from third-party code and model licenses.
  Every included model has its own license text and attribution.
- Three reserved-rights models, 54 unverified recordings, legacy promotional
  images and private/internal model notes are excluded. Originals are retained
  outside the repository, not lost.
- The old GPL pinyin source/dictionaries are replaced by Apache-2.0 TinyPinyin;
  full-pinyin, initials, original-text and source-index tests cover the change.
- Unit tests, synthetic fixtures and verification tooling remain local under
  the current ignore rules. Caches, game instances, private model collections,
  local research and build outputs are excluded.
- Community guidance, a bug-report template and a build/test workflow are
  included. CI does not upload JARs.

Run `python scripts/check-repository.py` to check the declared model/license
boundary. It is not an ownership or security certification. A credential-pattern
scan of the staged source files found no matches during maintenance; only the
new snapshot is pushed, not the old history. Future changes need the same review.

## Maintenance validation (2026-11-08)

Validated on Windows with JDK 26 (Java 25 bytecode target):

| Check | Result |
| --- | --- |
| `:common:test` | 543 tests: 542 passed, 1 opt-in geometry benchmark skipped |
| `:fabric:test` | 5 passed |
| `:neoforge:test` | 12 passed |
| `stageRelease` | Both renamed platform JARs built |
| Clean tracked-source export | Same test/build command passed with `--offline`, using existing Gradle dependency/build caches, without ignored local files |
| Model/license boundary | 24 models, each with license and attribution; excluded models/recordings and old GPL classes/dictionaries absent from platform JARs |
| Shaded pinyin smoke test | Full-pinyin, initials and source offsets work using each platform JAR alone |

The clean-export review also caught an inherited `cache/` ignore rule hiding six
unit-test source files (26 tests), which were included in that historical
snapshot. Tests were subsequently removed from tracked source and are now kept
local under the current ignore rules; a fresh checkout does not include this
test coverage.

The clean-export check is not a fresh online dependency-resolution test. The
GitHub Actions result is separate. No interactive Minecraft/Vulkan acceptance
test was performed as part of this maintenance. Compiler warnings about internal
JDK APIs and future Gradle deprecations remain; they are not test failures.

## Codec replacement validation (2026-11-09)

Validated locally on Windows x86-64 with JDK 26 (Java 25 project bytecode):

- `:common:test`: 545 tests, 544 passed, 1 opt-in benchmark skipped.
- `:fabric:test`: 5 passed; `:neoforge:test`: 12 passed.
- `stageRelease`: both platform JARs built; package inspection found no
  ImageStream classes, bytecode references or nested dependencies. The new
  codecs and their license notices are present.
- Codec coverage includes 20 lossless WebP fixtures with independent reference
  pixels, lossy WebP, AVIF RGB/alpha, animated first frames, dimensions, PNG
  conversion, malformed inputs, RGBA upload copying and old-cache rejection.
- Each final platform JAR was tested with only its packaged codecs: all 20
  built-in WebP/AVIF avatars decoded, and five synthetic WebP/AVIF cases matched
  the independent references within the documented YUV tolerances, with exact
  alpha. The pinned AVIF reader's BGRA/ABGR mismatch is corrected by our adapter.
- Repository model/license checks passed for 24 models. Tests and verification
  tooling are local, not newly added to Git against the current ignore rules.

These checks do not establish in-game rendering, performance relative to the
removed codec, or native loading on Linux/macOS. Existing release restrictions
remain in effect.

## Shared-code and compatibility maintenance (2026-11-09 to 2026-11-10)

- Randomize client-cache filename seeds while retaining the legacy filename
  encoding; preserve opaque binary footer values without assigning semantics.
- Isolate mutable MoLang struct copies, fix animation blend-weight mapping and
  make the client tick clock visible to audio workers. Retain existing network
  and decoder-pool synchronization and keyframe endpoint tolerances.
- Move 24 pairs of identical compatibility wrappers into common code, removing
  48 loader implementations. Retain actual platform differences, the shared
  configuration API exception, the client/server boundary and the separation
  between the MoLang adapter and parser engine.
- Bind optional Motion calls by exact parameter signatures. Validate and
  isolate Better Combat / First Person proxy registration failures, and use
  the normal item-rendering fallback instead of obsolete SlashBlade APIs.
- Remove unused GUI, command and hash helpers without broad API renaming or
  removing the active MoLang adapter and compatibility entry points.

On 2026-11-10, the following command completed successfully on Windows x86-64
with JDK 26 (Java 25 bytecode target) and existing local dependency caches:

```text
gradlew :common:test :fabric:test :neoforge:test :fabric:shadowJar :neoforge:shadowJar --offline --console=plain
```

All 23 tasks were up-to-date; Gradle reused the matching test/build outputs.
The local XML reports record 632 passed, 1 skipped and no failures or errors:
common 615 passed / 1 skipped, Fabric 5 passed, NeoForge 12 passed. Both platform
JARs are current. `python scripts/check-repository.py` passed for 24 models.
Regression tests and fixtures remain local and are not included in this source
commit. No game, dedicated-server or optional-mod runtime acceptance is claimed.

## Binary release blockers

ImageStream has been replaced with BSD-3-Clause TwelveMonkeys (WebP) and the
LGPL-3.0 AVIF ImageIO Native Reader (libavif/dav1d). Its missing permission is no
longer a dependency blocker. This does not clear the remaining requirements:

1. **Nested dependency compliance:** retain the LGPL/MPL/Apache notices and make
   exact corresponding sources available for the included versions. Confirm
   Forge Config API Port's separately reserved asset rights, or distribute that
   dependency separately. This includes the AVIF reader's Java/JNI source,
   build scripts and native dependencies; see `LICENSES/AVIF-ImageIO-NOTICE.md`
   and `THIRD_PARTY_NOTICES.md`.
2. **Runtime acceptance:** validate Fabric and NeoForge in Minecraft 26.2,
   including Vulkan rendering, first-person arms, model selection/preview,
   local models and optional server synchronization. Unit tests do not establish
   this. Do not claim untested optional-mod compatibility.
   AVIF native loading also needs platform acceptance: the pinned reader ships
   Windows/macOS x86-64 and ARM64, and Linux x86-64, but not Linux ARM64.

Public source availability alone does not clear these binary release blockers.
Do not upload `dist/` or attach its development JARs to issues/releases yet.

## When the owner approves public visibility

Recheck this source snapshot and any later commits, then change visibility in
GitHub repository settings. Keep this mixed-license notice and the development
status visible. Enable private vulnerability reporting (its setup endpoint
returned 404 while private) and verify the Actions result
after the change; do not publish binary artifacts until all blockers above are
resolved.
