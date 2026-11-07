# Publication Status

Assessment date: 2026-11-08. This is a development source repository, not a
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
- Unit tests and synthetic fixtures are published. Caches, game instances,
  private model collections, local research and build outputs are excluded.
- Community guidance, a bug-report template and a build/test workflow are
  included. CI does not upload JARs.

Run `python scripts/check-repository.py` to check the declared model/license
boundary. It is not an ownership or security certification. A credential-pattern
scan of the staged source files found no matches during maintenance; only the
new snapshot is pushed, not the old history. Future changes need the same review.

## Maintenance validation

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
unit-test source files (26 tests). The test-package exception is now included so
a checkout retains the same test coverage as the maintainer's working tree.

The clean-export check is not a fresh online dependency-resolution test. The
GitHub Actions result is separate. No interactive Minecraft/Vulkan acceptance
test was performed as part of this maintenance. Compiler warnings about internal
JDK APIs and future Gradle deprecations remain; they are not test failures.

## Binary release blockers

1. **ImageStream permission:** the pinned source, POM, parent repository and JAR
   have no explicit license grant. Obtain redistribution permission or replace
   the codec before uploading any JAR that includes it.
2. **Nested dependency compliance:** retain the LGPL/MPL/Apache notices and make
   exact corresponding sources available for the included versions. Confirm
   Forge Config API Port's separately reserved asset rights, or distribute that
   dependency separately. See `THIRD_PARTY_NOTICES.md`.
3. **Runtime acceptance:** validate Fabric and NeoForge in Minecraft 26.2,
   including Vulkan rendering, first-person arms, model selection/preview,
   local models and optional server synchronization. Unit tests do not establish
   this. Do not claim untested optional-mod compatibility.

Public source availability alone does not clear these binary release blockers.
Do not upload `dist/` or attach its development JARs to issues/releases yet.

## When the owner approves public visibility

Recheck this source snapshot and any later commits, then change visibility in
GitHub repository settings. Keep this mixed-license notice and the development
status visible. Enable private vulnerability reporting (its setup endpoint
returned 404 while private) and verify the Actions result
after the change; do not publish binary artifacts until all blockers above are
resolved.
