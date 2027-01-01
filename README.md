# YSM-Extended

YSM-Extended 是一个独立维护的 YSM 移植版。本项目将 YSM-Extended 26.4.1 的功能移植到 Minecraft 1.21.1，支持 Fabric 和 NeoForge。它将默认玩家外观替换为自定义玩家模型和动画，支持基岩版（Bedrock Edition）的模型和动画文件，以及粒子效果、音频播放和动画控制器。

依赖的许可和对应源码要求见[第三方声明](THIRD_PARTY_NOTICES.md)。

## 下载

前往 [GitHub Releases](https://github.com/cyhqw/YSM-Extended/releases) 下载对应 Minecraft 版本与平台的 JAR。

## 构建

| 项目 | 版本 |
| --- | --- |
| Minecraft | `1.21.1` |
| Java 编译目标 | `21` |
| Gradle Wrapper | `8.14.3` |
| Architectury Loom | `1.11.458` |
| Fabric Loader / API | `0.16.14` / `0.116.17+1.21.1` |
| NeoForge | `21.1.248` |
| Architectury API | `13.0.8` |
| Forge Config API Port（Fabric） | `21.1.6` |

使用 JDK 21，在仓库根目录运行 Gradle Wrapper。

```sh
./gradlew build stageRelease stageLiteRelease
```

Windows 可使用 `.\gradlew.bat`。标准版输出到 `dist/`，保留默认和示例模型的 Lite 版输出到 `build/dist-lite/`。

## 安装与配置

将适用于当前加载器的标准版或 Lite 版 JAR 放入 `mods/`。Fabric 还需安装 Fabric API。可选模组的接入条件见[模组联动](docs/DEFERRED-COMPATIBILITY.md)。

实例模型目录为 `ysm/model/`。游戏还会读取共享的 `.minecraft/ysm/model/` 和用户级 YSM 模型目录。Windows 默认使用 `%LOCALAPPDATA%\ysm\model`，设置了绝对路径 `YSM_HOME` 时改用 `%YSM_HOME%\model`。同一模型 ID 优先使用实例中的版本。

## 许可证与来源

本项目是基于ModernYSM的独立移植和延续。
项目主体代码采用 [Apache License 2.0](LICENSE.txt)。第三方库保留各自许可，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

**模型资源不适用项目 Apache-2.0 许可证。** 每个模型都有自己的 `LICENSE` / `LICENSE.txt`、`ATTRIBUTION.md` 和原始 `ysm.json` 作者信息；完整清单见 [MODEL_LICENSES.md](MODEL_LICENSES.md)。

本项目与 Mojang、Microsoft 或上游 YSM 项目不存在官方隶属关系。
