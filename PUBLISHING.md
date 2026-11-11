# Publication Status

Assessment date: 2026-11-11. This branch targets Minecraft 1.21.1 with Java 21.
It is a development source repository, not a validated stable release.

## Visibility and release authority

The repository must remain **private** until cyhqw explicitly confirms that it
may be made public. Permission to port, rename, clean, commit or push a branch
is not permission to change visibility. No workflow changes repository
visibility, uploads development JARs or publishes releases.

## Branch and source boundary

- `1.21.1` derives from YSM-Extended commit `2819593`; the old ModernYSM
  repository history is not merged. The current 1.21.1 implementation supplies
  platform APIs while the `26.2` working state supplies shared behavior,
  internal naming and package organization.
- Project/build/UI branding is YSM-Extended. The technical `yes_steve_model` ID,
  configuration and resource paths, model IDs, `.ysm` format and existing
  network encoding remain compatible. Internal Java names are not an external
  model-format contract.
- MIT project code remains distinct from third-party code and model licenses.
  The same 24 curated models carry local license text and attribution. Three
  reserved-rights models, unverified recordings, old promotional artwork and
  private/internal model notes are not reintroduced from the old workspace.
- TinyPinyin replaces the former GPL pinyin implementation and dictionaries.
  TwelveMonkeys WebP and the nested AVIF ImageIO Native Reader replace
  ImageStream; all dependencies retain their own notices.
- Tests, fixtures, verification tools, caches, game instances, credentials,
  private model collections and build outputs remain local and untracked.
  A fresh source checkout therefore does not include the local regression
  suites. CI builds this branch with Java 21 and does not upload artifacts.

Run `python scripts/check-repository.py` to check the declared model/license
boundary. This checks source declarations, not ownership or binary release
clearance.

## Branch-specific validation

The validation results previously recorded for Minecraft 26.2 do not establish
correctness on this branch. The final installable files must come from
`remapJar`, staged as
`dist/ysm-extended-{fabric,neoforge}-mc1.21.1-<version>.jar`.

Required local checks:

```text
gradlew :common:test :fabric:test :neoforge:test stageRelease
gradlew :common:legacyCompatibilityTest
python scripts/check-repository.py
```

The opt-in compatibility task uses the independently built OpenYSMExport reader
and its local fixtures; it is not a substitute for a game/server handshake.
Packaging checks must inspect Java 21 compatibility, entry points, actual
Fabric refmaps, merged ImageIO service descriptors, nested AVIF/loader
dependencies and exact-version licenses. Decode representative model textures
using the libraries in each final JAR, not just the development classpath.

The 1.21.1 runtime checks cover both Fabric and NeoForge: client and dedicated
server loading, body and first-person rendering, model selection/preview,
local models, handshake/synchronization and failure fallback. The retained
Iris/PBR, SlashBlade, Simple Hats and NeoForge TaCZ bridges require targeted
acceptance with their matching 1.21.1 mods; they are not disabled merely because
a newer Minecraft API lacks their equivalents. Do not treat compilation or
an absent-mod check as evidence that those integrations render correctly.

Local validation completed on 2026-11-11 with Windows x86-64 and JDK 21.0.6:

| Check | Result |
| --- | --- |
| `:common:test` | 547 passed; one opt-in geometry benchmark skipped |
| `:fabric:test` | 15 passed |
| `:neoforge:test` | 35 passed |
| `:common:legacyCompatibilityTest` | Two passed with the independent reader and format-15/32 fixtures |
| `stageRelease` and final JAR inspection | Both remapped artifacts passed Java 21, entry point, refmap, service, dependency and license checks |
| Repository/resource check | 24 curated models passed |
| Packaged texture decoders | Each final JAR decoded 25 fixtures and 20 included avatars |

Both production dedicated servers started, discovered and reloaded 24 models,
persisted player selections, saved and stopped normally. Five actual-client
network runs covered 12 sessions: cross-loader synchronization, version
rejection with local fallback, compatible reconnect, vanilla-server local mode
and server-scoped selection persistence. Two further interface runs verified
both first-person arms, model preview and typed selector search.

Earlier integrated runs covered body rendering, shields, swords and projectile
flight/ground/pickup. Their renderer and resource entries are byte-identical to
the final JARs; only three networking classes changed afterward. That evidence
retains its recorded scope, including cutout rather than translucent rendering
for the tested binary-alpha projectile.

Detailed reports, fixtures and screenshots remain in the ignored local build
directories. These results come from this branch, not `26.2`. Actual game
acceptance with Iris/PBR, SlashBlade, Simple Hats and NeoForge TaCZ, non-Windows
native loading, long-running multiplayer behavior and manual visual acceptance
on other hardware remain unexecuted.

## Binary release blockers

The codec replacement removes ImageStream's missing-license blocker. It does
not clear the remaining obligations:

1. **Nested dependency compliance:** retain LGPL/MPL/other notices and make
   exact corresponding sources available for the included versions. This
   includes Architectury 13.0.8, Forge Config API Port 21.1.6, and the AVIF
   reader's Java/JNI sources, build scripts and native dependencies. The old
   Forge Config API Port artifact includes a NightConfig LGPL-3.0 notice;
   its notices are taken from that artifact, not the 26.2 dependency version.
   Confirm permission for its separately reserved assets or distribute that
   dependency separately. See `THIRD_PARTY_NOTICES.md` and
   `LICENSES/AVIF-ImageIO-NOTICE.md`.
2. **Remaining runtime acceptance:** complete and record the optional-mod,
   platform and long-running scenarios listed above before presenting a stable
   release. The completed local Windows matrix does not cover those scenarios.
   AVIF native loading still needs platform acceptance: the pinned reader
   includes Windows/macOS x86-64 and ARM64 and Linux x86-64, but not Linux ARM64
   or 32-bit targets. WebP is pure Java; successful tests on one OS do not
   establish native support elsewhere.

Do not upload `dist/`, attach development JARs to issues/releases, change the
default branch or repository visibility, or publish a release as part of this
port. Public source availability alone does not clear the binary blockers.
