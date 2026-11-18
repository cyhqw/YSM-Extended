# Model CPU library

`model-core` contains model parsing/preprocessing and mesh calculations without
Minecraft or JNI dependencies. `model-jni` exposes synchronous calls and catches
Rust panics before they reach Java. The current JNI ABI is 4. Java owns the
immutable direct geometry buffers and each prepared mesh snapshot; Rust borrows
buffers only for the duration of a call. The geometry layout stores per-bone quad ranges and
copies prepared vertices directly into owned Java snapshot arrays. Warm cache
reads transfer runtime tables and decompress their original body only on demand.
Cold client loads produce standard Zstd cache frames in Rust and transfer compact
animation intervals without duplicate source keyframes. Java fallback and
serialization restore source keyframes only when required. Texture alpha
classification and tile aggregation share one Java pixel pass; Java owns the decoded
RGBA pixels and every resulting index. ABI 4 pairs the compressed and compact
transfers with the matching Java loader.

The client setting `ModelCpuBackend=auto` tries this library; `java` selects the
existing Java implementation. Unsupported hosts, missing libraries and ABI
mismatches use Java and record the reason once. Dedicated-server loading and
Java import/export remain independent of the client native loader.

Preprocessing falls back for Gson-only JSON syntax, compressed inputs without
an available decompressed length, and native intermediate output that exceeds
the loading allowance. An internal cache's declared raw length still permits
native decoding when the Zstd frame omits its size. These choices apply to the
whole model; malformed compressed data keeps the existing failure behavior.

## Host development

Use JDK 25+ and Rust 1.100.0 with Cargo on PATH. Windows builds use
`x86_64-pc-windows-gnu` and a GNU/UCRT linker; Linux builds use
`x86_64-unknown-linux-gnu`. The Cargo configuration selects the baseline x86-64
instruction set. Dependencies are resolved from `Cargo.lock` with `--locked`.

```text
gradlew :common:verifyModelCpuNative stageRelease
```

`-PcargoExecutable=...` and `-PpythonExecutable=...` select tool executables.
`-PmodelCpuNative=false` builds Java-only artifacts. Generated resources use
`model-cpu/windows-x86_64/ysm_model.dll` or
`model-cpu/linux-x86_64/libysm_model.so`; the retired `natives/**` exclusion
remains in place. Both Fabric and NeoForge consume these common resources.

Tests and development launch configurations enable
`--enable-native-access=ALL-UNNAMED`. A production launcher enforcing restricted
native access needs the same JVM argument. `verifyModelCpuNative` loads the
host library in a fresh JVM, checks actual native access and calls the ABI
entry point. It also inspects the architecture and dynamic dependencies.

## Both-platform packages

The CI native jobs build Windows with UCRT and Linux in the
`manylinux_2_28_x86_64` container. Linux symbol requirements are checked against
glibc 2.28. Each host executes the JNI/native-access probe. The packaging job
collects both libraries before building the two loader JARs. CI compiles and
checks public source; ignored local regression tests are not present in its
checkout. It does not publish development JARs.

To package previously built and verified libraries, arrange both platform
directories under a resource root and run:

```text
gradlew stageRelease -PmodelCpuReleaseResources=build/model-cpu-release
```

The staging task requires both libraries and does not overwrite the collected
Linux baseline library with a newer host build. Verify a foreign-platform
artifact without attempting to execute it with:

```text
python native/verify-library.py path/to/libysm_model.so --platform linux-x86_64 --max-glibc 2.28 --skip-runtime
```

Cross-compilation with `cargo-zigbuild` is also supported from `native/`:

```text
cargo zigbuild --release --locked --target x86_64-unknown-linux-gnu.2.28 -p ysm-model-jni
```

A cross-build and symbol inspection do not execute JNI. Run the loader probe
on Linux separately. Compatibility, game-scene and performance evidence stays
in the local ignored verification/report directories, alongside the fixtures.
