# YSM-Extended

面向 **Minecraft 1.21.1** 的 YSM 模型模组，支持 **Fabric / NeoForge**。基于 [ModernYSM](https://github.com/OpenYSMDev/ModernYSM) 的独立移植与维护；本分支将 YSM-Extended `26.2` 的通用改进重新移植到 1.21.1，内部命名与代码组织跟随新版。当前分支为 [`1.21.1`](https://github.com/cyhqw/YSM-Extended/tree/1.21.1)。

**当前为开发版本。** 已在 Windows x86-64 / Java 21 完成本分支的本地回归、最终 JAR 检查和双平台客户端/服务端运行验证，覆盖模型同步、握手失败回退、本地选项持久化、身体/手部渲染及模型选择与预览。可选模组组合、其他系统的 AVIF 原生库和长期多人场景仍待验收；嵌套依赖分发要求与公开发行条件见 [发布检查](PUBLISHING.md)。

## 功能与边界

- 模型、贴图、动画、模型选择与预览；支持本地模型与可选服务端握手/同步。
- 保留 1.21.1 的身体、第一人称手部、贴图上传与模型预览渲染路径。
- 内置模型直接从 JAR 读取；支持缓存回收、贴图上传队列、按服务器/世界保存模型选项。
- 模型请求与驻留管理、目录存储与遍历、服务端同步及解析层沿用新版拆分，保留加载取消与资源释放行为。
- 保留拼音全拼、首字母和原文搜索，拼音实现改为 Apache-2.0 的 TinyPinyin。
- 包含 5 个 CC0 默认/示例模型和 19 个 CC BY-NC-SA 4.0 酒狐模型；受限模型和未经核实授权的录音不再随附。

保留 1.21.1 的 Iris/PBR、SlashBlade、Simple Hats 和 NeoForge TaCZ 兼容实现，不沿用新版因 API 缺失而停用桥接的做法。TaCZ 编译针对 MUKSC 的 1.21.1 移植版，用户另行安装；搭配这些模组及光影包的实际游戏验收尚未完成。

## 构建

| 项目 | 版本 |
| --- | --- |
| Minecraft | `1.21.1` |
| Java 编译目标 | `21` |
| Gradle Wrapper | `8.14.3` |
| Architectury Loom | `1.11.458` |
| Shadow | `8.1.1` |
| Fabric Loader / API | `0.16.14` / `0.116.17+1.21.1` |
| NeoForge | `21.1.248` |
| Architectury API | `13.0.8` |
| Forge Config API Port | `21.1.6`（Fabric） |
| 模组版本 | `2.6.6.6-server.1` |

安装 JDK 21，将 `JAVA_HOME` 指向该 JDK。常规构建无需本地历史仓库、私人模型或机器专用脚本。

```powershell
.\gradlew.bat :common:test :fabric:test :neoforge:test stageRelease
python scripts/check-repository.py
```

Linux/macOS 使用 `./gradlew`。Windows 也可以运行 `./build.ps1`。`stageRelease` 本身不运行测试，因此命令显式包含三个模块的测试任务。

测试、样本和验证工具按仓库规则只保留在本地，新的源码检出不包含这些测试。涉及模型格式或网络编码时，还需在准备好独立 OpenYSMExport 读取器与样本后运行 `./gradlew :common:legacyCompatibilityTest`，详见 [贡献指南](CONTRIBUTING.md)。

开发产物位于 `dist/ysm-extended-{fabric,neoforge}-mc1.21.1-<version>.jar`，来自 `shadowJar → remapJar → stageRelease` 的最终重映射结果。`dist/` 专用于生成输出，任务会同步清除旧文件，不要存放手工文件。不要安装 `dev`、`dev-shadow` 或 `sources` 中间包。Fabric 运行时需要 Fabric API；其余嵌入依赖见 [第三方说明](THIRD_PARTY_NOTICES.md)。这些开发 JAR **暂不可作为公开发行包上传**。

## 安装与配置兼容

品牌名、项目名和产物名采用 YSM-Extended；内部 Java 包结构与 `26.2` 对齐。为保留已有模型、存档、配置和通信兼容，技术 ID `yes_steve_model`、模型 ID、`.ysm` 格式、配置与资源路径及既有网络格式不变。不要与旧 YSM/ModernYSM 同时安装。

- 本地模型：`config/yes_steve_model/custom`。
- 世界级服务端配置：`serverconfig/yes_steve_model-server.toml`。
- `ForceLocalMode=false` 默认自动检测服务端；不使用旧的 `ForceClientMode`。
- 模型黑名单在发现阶段生效，默认模型不受影响；原有自定义模型不会因本次仓库清理被删除。
- `OffscreenAnimationThrottle` 仅针对符合条件的远端玩家，本地身体、手部和预览保持每帧动画更新。

## 许可证与来源

项目主体代码采用 [MIT](LICENSE.txt)，保留 OpenYSM 原始版权声明。第三方库保留各自许可，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

**模型资源不适用项目 MIT 许可证。** 每个模型都有自己的 `LICENSE` / `LICENSE.txt`、`ATTRIBUTION.md` 和原始 `ysm.json` 作者信息；完整清单见 [MODEL_LICENSES.md](MODEL_LICENSES.md)。酒狐模型的非商业和相同方式共享条件继续适用，不能把整个仓库或整个 JAR 宣称为 MIT-only。

本项目与 Mojang、Microsoft 或上游 YSM 项目不存在官方隶属关系。历史研究文档、私人模型、日志、缓存和本地构建结果不属于公开源码树。

## 参与维护

参见 [贡献指南](CONTRIBUTING.md)、[安全报告](SECURITY.md) 和 [发布检查](PUBLISHING.md)。提交问题前请删除日志中的令牌、服务器地址和个人路径，不要上传没有分发权限的模型。
