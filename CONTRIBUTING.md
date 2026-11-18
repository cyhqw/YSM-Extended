# Contributing to YSM-Extended

The active Minecraft 26.2 branch is `26.2`. Open issues and pull requests at
https://github.com/cyhqw/YSM-Extended.

## Development

1. Install JDK 25 or newer and set `JAVA_HOME`.
2. Clone the repository and check out `26.2`.
3. Run `./gradlew :common:test :fabric:test :neoforge:test stageRelease`
   (`.\gradlew.bat` on Windows).
4. Run `python scripts/check-repository.py` before submitting license/resource
   changes. Tests belong in the corresponding module's `src/test` directory
   and remain local. Do not commit or push test sources, fixtures, or benchmark
   scripts to GitHub; these files are intentionally ignored by Git.

Client model computation also uses the Rust workspace in `native/`. On
Windows/Linux x86-64, install Rust and the host C linker, and put `cargo` on
`PATH` (or pass `-PcargoExecutable=/path/to/cargo`). Gradle builds the host
library with `--locked` and includes it in both loader JARs. Windows development
uses the GNU/UCRT toolchain. Use `-PmodelCpuNative=false` for a Java-only build;
native differential tests require a build with the library present. The client
setting `ModelCpuBackend=java` selects Java at runtime; `auto` tries Rust and
falls back when the platform, library or ABI is unavailable. Launchers that
enforce native access must allow `--enable-native-access=ALL-UNNAMED` to use Rust.

The native workspace covers compressed/binary model reading, geometry and
animation preprocessing, and mesh preparation. See `native/README.md` for
the ABI, host checks and the Linux glibc 2.28 build. Release resources contain
both platform libraries and can be merged with
`-PmodelCpuReleaseResources=/path/to/resources`, using the
`model-cpu/<platform>/` layout. This skips the host build so a newer host
library cannot replace the collected Linux baseline artifact. Run
`:common:verifyModelCpuNative` for the host architecture, dependency and actual
JNI/native-access checks; game and differential acceptance remain separate.

The default `test` tasks exclude the independent legacy-reader compatibility
suite. When changing import/export, binary formats, or wire encryption, also run
`./gradlew :common:legacyCompatibilityTest`. This opt-in task requires a sibling
`OpenYSMExport` checkout with its original reader compiled and model fixtures
under `build/offline-tests`; missing prerequisites fail the task rather than
silently skipping compatibility checks. It always rechecks those external files
instead of reusing a cached result. The suite stays in `common/src/test`
with the JUnit `legacy-compatibility` tag and is not part of the default `check`.

Do not commit caches, game instances, logs, credentials, compiled JARs or local
model collections. Keep the technical `yes_steve_model` ID and existing resource,
configuration and network namespaces stable unless an explicit migration is
part of the change.

## Source boundaries

`common` is shared by Fabric and NeoForge; it is not a server-only module or a
promise that every imported package is loader-neutral.

- Keep shared model, animation, GUI and compatibility behavior in `common`.
  When both loaders delegate to the same common implementation, call that
  implementation directly rather than adding mirrored platform wrappers.
- Keep loader entry points and operations with different loader APIs or
  behavior in `fabric` and `neoforge`. Examples include configuration
  registration, payload transport, key modifiers, render events and
  loader-specific optional-mod integration.
- Use `@ExpectPlatform` for those actual differences. Its static method must
  have a matching `*Impl` method in each supported loader's package; the
  Architectury build wires the common stub to that implementation. Do not treat the
  throwing common stub as an implementation usable outside that transform.
- Configuration is an intentional shared-API exception: common code uses
  `ModConfig` and `ModConfigSpec` from the NeoForge API namespace. The compile
  dependencies are declared in `common/build.gradle`; NeoForge supplies the
  runtime API natively, and Fabric bundles Forge Config API Port. Registration
  still goes through `ConfigRegistration`. This is not permission to call
  unrelated NeoForge loader APIs from common code.
- Preserve the physical client/server boundary independently of the loader
  boundary. Keep client-only helpers and existing `@Environment` annotations
  isolated from server-callable code; Architectury transforms the annotations
  for the target loader. An annotation is not a substitute for side-safe call
  paths: avoid eagerly initializing client classes from shared entry points,
  and preserve the existing `PlatformAPI.isServer()` guards.

After changing a boundary, run both loaders' tests and build their transformed
artifacts, not just common compilation. Client-only moves also need a dedicated
server loading check; optional-mod bridges must retain their absent-mod behavior.

### MoLang layers

There is one MoLang parser engine, with a model-facing adapter:

```text
ModelExpressionParser / animation JSON readers
  -> geckolib3.core.molang.MolangParser
  -> molang.MolangEngine
  -> molang.parser.MolangParserImpl
```

The Gecko-namespaced class supplies YSM bindings, script comment handling,
diagnostics and `IValue` wrapping; it is not an obsolete second parser. The
`molang` package owns lexing, AST parsing and runtime evaluation. `MolangValue`
uses that package's `ExpressionEvaluator` to execute the parsed AST.

Use the existing model expression entry points so model-scoped reuse and binding
cleanup remain intact. Change grammar or evaluation semantics in `molang`, and
change model bindings or parse-error presentation in the adapter/integration
layer. Preserve that distinction instead of deleting a layer based on its name.

## Code and assets

Project-code contributions are under MIT. Contributions to third-party files
must retain their original license and notices. New dependencies need a
compatible, explicit license and a matching entry in `THIRD_PARTY_NOTICES.md`.

For every model, supply the original author credits, source, permission/license,
and a local license file. Preserve `ysm.json` metadata. Do not upload models
marked `All Rights Reserved`, decrypted/private collections, or recordings
without redistribution permission. Code and model licenses are separate.

## Bug reports

Include the Minecraft version, loader/version, YSM-Extended build, reproduction
steps and relevant sanitized logs. Redact access tokens, server addresses and
personal filesystem paths. Share a model only if its license permits doing so.
State whether the issue occurs with an included model and without optional mods.
