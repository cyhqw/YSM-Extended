# AVIF ImageIO Native Reader

Upstream: https://github.com/ustc-zzzz/avif-imageio-native-reader
Author: Yanbing Zhao (ustc-zzzz).
License: LGPL-3.0; see AVIF-ImageIO-LGPL-3.0.txt and AVIF-ImageIO-GPL-3.0.txt.

The unmodified dependency is included as a nested, replaceable JAR, never
relocated into YSM-Extended's Apache-2.0 code:

`com.github.ustc-zzzz:avif-imageio-native-reader:3d344ee6a6`

Our adapter corrects the pinned reader's alpha channel layout through public
Raster APIs: the JNI produces BGRA, while the reader describes it as ABGR.
The dependency itself is unmodified. Alpha and RGB are covered by independent
libavif reference fixtures; do not remove this correction without retesting
when updating the reader.

## Corresponding source

- Java/JNI source and Gradle/CMake build scripts, exact revision:
  https://github.com/ustc-zzzz/avif-imageio-native-reader/tree/3d344ee6a6985e5b076dfc8213e5e093f8690978
- Source archive:
  https://github.com/ustc-zzzz/avif-imageio-native-reader/archive/3d344ee6a6985e5b076dfc8213e5e093f8690978.tar.gz
- libavif v1.2.1: https://github.com/AOMediaCodec/libavif/tree/v1.2.1
- dav1d 1.5.1: https://code.videolan.org/videolan/dav1d/-/tree/1.5.1

The native build's exact dependency configuration and libavif patch are in
`native/CMakeLists.txt` and `native/patches/` at that revision. It statically
links libavif and dav1d; it disables AOM, libgav1, rav1e, SVT, libyuv and
libsharpyuv. Native-library BSD notices are retained
in libavif-LICENSE.txt and dav1d-LICENSE.txt, as well as inside the dependency.

The archive includes the Java/JNI source, cross-platform CMake toolchains,
Gradle wrapper/build scripts and the upstream prebuilt native libraries.
Native rebuilds require the toolchain/SDK described by the relevant
`native/toolchains/*.cmake`; `native/build.gradle.kts` defines each setup/build
task and `:jdk:jar` packages the JNI resources. Supply the corresponding source
and build materials alongside distributed binaries; links alone are not a
substitute for the LGPL's distribution obligations.

## Replacement / relinking

To use an interface-compatible modified reader, publish it to a Maven repository
under a different version, configure that repository in `build.gradle`, and set
`avif_imageio_version` in `gradle.properties` to the replacement version. Build
both platform JARs with `gradlew stageRelease` (Java 25 or newer). The platform
`include` declarations package the replacement as a nested dependency.

Do not relocate `com.github.ustc_zzzz.imageio.avif`: its JNI names depend on that
namespace. YSM-Extended does not restrict modification/relinking of this library
or reverse engineering for debugging those modifications. No installation key
or signature controlled by YSM-Extended is needed to install a rebuilt mod JAR.

## Native targets

The pinned JAR contains Windows x86-64/ARM64, macOS x86-64/ARM64 and Linux
x86-64 binaries. It does not contain Linux ARM64 or 32-bit binaries. JNI is
loaded from a temporary file by the reader; Java must be permitted to load
native libraries. Only Windows x86-64 is exercised by the local codec tests.
