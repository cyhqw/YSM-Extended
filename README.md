# YSM-Extended

面向 **Minecraft 26.2** 的 YSM 模型模组，支持 **Fabric / NeoForge**，目标为原生 Vulkan 渲染管线。基于 [ModernYSM](https://github.com/OpenYSMDev/ModernYSM) 的独立移植与维护，当前开发分支为 [`26.2`](https://github.com/cyhqw/YSM-Extended/tree/26.2)。

**当前为开发版本，不是经过完整游戏验收的稳定发行版。** ImageStream 已替换为许可明确的 WebP / AVIF 解码库；发行包仍需完成嵌套依赖分发合规和游戏验收，详见 [发布检查](PUBLISHING.md)。

## 功能与边界

- 模型、贴图、动画、模型选择与预览；支持本地模型与可选服务端握手/同步。
- 角色切换菜单内的模型禁用模式：目录筛选、多选禁用、点击锁链恢复；布局、颜色与动画支持资源包配置，详见 [GUI 编辑说明](GUI_EDITING.md)。
- 使用 26.2 原生状态提取、延迟提交与 PIP 预览，不以旧 OpenGL/JNI 路径替代 Vulkan 支持。
- 内置模型直接从 JAR 读取；支持缓存回收、贴图上传队列、按服务器/世界保存模型选项。
- 保留拼音全拼、首字母和原文搜索，拼音实现改为 Apache-2.0 的 TinyPinyin。
- 包含 5 个 CC0 默认/示例模型和 19 个 CC BY-NC-SA 4.0 酒狐模型；受限模型和未经核实授权的录音不再随附。

跨 Minecraft 版本联机、Vulkan 全场景表现及可选模组兼容仍需游戏内验证。Iris/PBR、SlashBlade、Simple Hats 和 TaCZ 不作为本版本已验收兼容功能。

## 构建

| 项目 | 版本 |
| --- | --- |
| Minecraft | `26.2` |
| Java 编译目标 | `25` |
| Gradle Wrapper | `9.5.1` |
| Architectury Loom | `loom-no-remap 1.17-SNAPSHOT` |
| Fabric Loader / API | `0.20.1` / `0.161.0+26.2` |
| NeoForge | `26.2.0.82` |
| Architectury API | `21.1.12` |
| Forge Config API Port | `26.2.1` |

安装 JDK 25 或更高版本，将 `JAVA_HOME` 指向该 JDK。无需本地历史仓库、私人模型或机器专用脚本。

```powershell
.\gradlew.bat :common:test :fabric:test :neoforge:test stageRelease
python scripts/check-repository.py
```

Linux/macOS 使用 `./gradlew`。Windows 也可以运行 `./build.ps1`。`stageRelease` 本身不运行测试，因此命令显式包含三个模块的测试任务。

开发产物位于 `dist/ysm-extended-{fabric,neoforge}-mc26.2-<version>.jar`。`dist/` 专用于生成输出，任务会同步清除旧文件，不要存放手工文件。不要安装 `raw` 中间包。Fabric 运行时需要 Fabric API；其余嵌入依赖见 [第三方说明](THIRD_PARTY_NOTICES.md)。这些开发 JAR **暂不可作为公开发行包上传**。

## 安装与配置兼容

品牌名、项目名和产物名改为 YSM-Extended；为保留已有模型、存档、配置和通信兼容，技术 ID `yes_steve_model`、Java 包名和资源命名空间不变。不要与旧 YSM/ModernYSM 同时安装。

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
