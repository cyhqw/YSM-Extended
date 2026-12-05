# YSM-Extended

**Minecraft 26.2** 的 YSM 模组移植，支持 **Fabric / NeoForge**。
本项目基于 [ModernYSM](https://github.com/OpenYSMDev/ModernYSM) 的独立移植与维护。

依赖的许可和对应源码要求见[第三方声明](THIRD_PARTY_NOTICES.md)。

## 下载

前往 [GitHub Releases](https://github.com/cyhqw/YSM-Extended/releases) 下载对应 Minecraft 版本与平台的 JAR。

## 构建

| 项目 | 版本 |
| --- | --- |
| Minecraft | `26.2` |
| Java 编译目标 | `25` |
| Gradle Wrapper | `9.5.1` |
| Architectury Loom | `loom-no-remap 1.17-SNAPSHOT` |
| Fabric Loader / API | `0.19.5` / `0.160.0+26.2` |
| NeoForge | `26.2.0.82` |
| Architectury API | `21.1.12` |
| Forge Config API Port | `26.2.1` |

使用 JDK 25 或更高版本，在仓库根目录运行 Gradle Wrapper：

```sh
./gradlew build
```


## 安装与配置

与官方版 YSM 一致。
部分模组联动未适配 Minecraft 26.2，详见[暂停的模组联动](docs/DEFERRED-COMPATIBILITY.md)。
## 许可证与来源

项目主体代码采用 [Apache License 2.0](LICENSE.txt)。第三方库保留各自许可，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

**模型资源不适用项目 Apache-2.0 许可证。** 每个模型都有自己的 `LICENSE` / `LICENSE.txt`、`ATTRIBUTION.md` 和原始 `ysm.json` 作者信息；完整清单见 [MODEL_LICENSES.md](MODEL_LICENSES.md)。

本项目与 Mojang、Microsoft 或上游 YSM 项目不存在官方隶属关系。
