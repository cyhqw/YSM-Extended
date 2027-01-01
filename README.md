# YSM-Extended

YSM-Extended 是一个独立维护的 YSM 移植版，适用于 Minecraft 26.2 及以上版本，支持 Fabric 和 NeoForge 框架。它将默认玩家外观替换为自定义玩家模型和动画，并支持基岩版（Bedrock Edition）的模型和动画文件。
YSM-Extended 的绝大多数行为与 YSM 保持一致，因此您可以像使用 YSM 一样使用它。它支持加载与 YSM 兼容的模型，并提供完整的功能（包括粒子效果、音频播放、动画控制器等）。即使是复杂的模型也能正常运行。YSM-Extended 兼容 Iris 和 Vulkan 渲染。如果您遇到任何错误，欢迎在 GitHub 上提交问题 :)

依赖的许可和对应源码要求见[第三方声明](THIRD_PARTY_NOTICES.md)。

## 下载

前往 [GitHub Releases](https://github.com/cyhqw/YSM-Extended/releases) 下载对应 Minecraft 版本与平台的 JAR。

## 构建

| 项目 | 版本 |
| --- | --- |
| Minecraft | `26.4.1` |
| Java 编译目标 | `25` |
| Gradle Wrapper | `9.5.1` |
| Architectury Loom | `loom-no-remap 1.17-SNAPSHOT` |
| Fabric Loader / API | `0.20.1` / `0.170.1+26.4.1` |
| NeoForge | `26.4.1.5-beta` |
| Architectury API | `23.3.6` |
| Forge Config API Port | `26.4.4` |

使用 JDK 25 或更高版本，在仓库根目录运行 Gradle Wrapper：

```sh
./gradlew build stageRelease stageLiteRelease
```

Windows 可使用 `.\gradlew.bat`。标准版输出到 `dist/`，Lite 版输出到 `build/dist-lite/`；Lite 版仅保留 `default` 与 `misc` 内置模型，移除 `wine_fox` 系列以减小体积。

## 安装与配置

将适用于当前加载器的标准版或 Lite 版 JAR 放入 `mods/`。Fabric 还需安装 Fabric API。
部分模组联动未适配 Minecraft 26.4.1，详见[暂停的模组联动](docs/DEFERRED-COMPATIBILITY.md)。
## 许可证与来源

本项目是基于ModernYSM的独立移植和延续。
项目主体代码采用 [Apache License 2.0](LICENSE.txt)。第三方库保留各自许可，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

**模型资源不适用项目 Apache-2.0 许可证。** 每个模型都有自己的 `LICENSE` / `LICENSE.txt`、`ATTRIBUTION.md` 和原始 `ysm.json` 作者信息；完整清单见 [MODEL_LICENSES.md](MODEL_LICENSES.md)。

本项目与 Mojang、Microsoft 或上游 YSM 项目不存在官方隶属关系。
