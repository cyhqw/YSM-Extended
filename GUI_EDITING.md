# 角色切换与模型禁用 GUI 编辑

角色切换菜单右上方的模型禁用按钮切换到模型禁用模式，图标以角色模型轮廓和减号标识禁用功能。禁用模式由同一个 `PlayerModelScreen` 承载：左侧显示来源与目录树，右侧显示模型卡片。点击返回按钮、模型禁用按钮或 Esc 返回角色切换，保留原来的搜索、目录和分页位置。

原始布局参考 `model-gallery-gui.svg` 的深色双面板、五列两行卡片与青色选中状态。禁用卡片现使用暗化、低饱和度缩略图和斜向平铺文字。SVG 中的窗口标题栏和背景桌面不属于游戏菜单。

## 修改布局、颜色和动画

资源文件：`common/src/main/resources/assets/yes_steve_model/gui/model_gallery.json`。

| 字段 | 用途 |
| --- | --- |
| `layout` | 面板尺寸、行列数、卡片尺寸与间距、目录行高、缩进 |
| `regions` | 命名区域，格式为 `[x, y, width, height]`，坐标相对菜单左上角 |
| `colors` | `AARRGGBB` 颜色，如 `FF28585D`；前两位表示透明度 |
| `motion` | 动画开关、界面切换、悬停与禁用水印淡入时长 |

角色切换与禁用模式共享 `directory`、`browser`、`search`、`grid`、卡片尺寸、分页按钮等配置。`playerPreview` 与 `playerName` 属于角色切换；`disableAction`、`selectAll`、`clearSelection`、`retry`、`returnToModels` 属于禁用模式。图标的笔画和业务回调由 Java 组件提供。

资源包可在 `assets/yes_steve_model/gui/model_gallery.json` 覆盖这些配置。配置与内置默认值递归合并，因此允许只写需要修改的字段。例如：

```json
{
  "colors": {
    "selected": "FF28585D",
    "focus": "FFA5D7D9"
  },
  "motion": {
    "enabled": true,
    "lock": 520,
    "unlock": 260
  }
}
```

设置 `motion.enabled` 为 `false` 可立即切换状态，并让禁用卡片的斜向水印保持静止。非法尺寸、网格溢出或非法颜色会写入日志，并回退到内置布局。修改资源包后按 F3+T 重载资源，再关闭并重新打开角色切换菜单。直接修改项目中的资源文件则需要重新构建或重启开发客户端。

改变列数或行数时，同时调整 `grid` 的尺寸：

```text
grid.width  >= columns × cardWidth  + (columns - 1) × columnGap
grid.height >= rows    × cardHeight + (rows    - 1) × rowGap
```

角色切换和禁用模式都根据行列数分页。每页最多支持 64 个卡片。禁用模式在较小的 GUI 尺寸下缩小面板并减少卡片行列，保持卡片与文字可读；点击区域与实际布局一致。

## 操作与持久化

- 卡片支持点击和键盘激活；Tab 移动焦点，Ctrl+F 聚焦搜索，Ctrl+A 选择当前搜索与目录下的所有可禁用模型，包括其他页。Page Up / Page Down 翻页；聚焦可展开目录时，左右方向键折叠或展开。
- 目录行右侧显示“已禁用数/总数”，统计包括子目录。点击展开箭头只改变目录树的展开状态，点击目录名称才改变右侧筛选。
- 搜索支持模型 ID、名称和拼音匹配。选择跨分页、搜索和目录筛选保留；全选作用于当前筛选，清空作用于全部选择。
- 默认模型标记为“必须保留”，不能选中或禁用。
- 禁用后，卡片保留在禁用模式中，在缩略图内错行平铺半透明的“已禁用”与“YSME”；角色切换菜单不再展示这些模型。
- 点击已禁用卡片可恢复模型，并触发客户端或内置服务器的目录刷新。保存失败时保留选择，显示错误提示。
- 旧版 `blacklist.txt` 的精确 GUI 规则可以恢复；手写正则规则可能覆盖多个模型，界面保留这些规则并提示编辑后刷新。
- 同名模型 ID 的禁用仍作用于所有来源，沿用 `ClientModelBlacklist` 的持久化规则。

## 实现入口

| 类 | 职责 |
| --- | --- |
| `PlayerModelScreen` | 菜单、模式切换、角色切换状态与返回行为 |
| `ModelDisableView` | 目录、卡片、工具栏、禁用水印绘制、禁用与恢复操作 |
| `GallerySelection` | 选择、搜索、来源筛选、目录树与分页，不依赖 GPU |
| `GalleryStyle` | 资源配置、校验、默认值合并与坐标换算 |
| `UiMotion` | 基于实际时间的缓动，可从当前值中断和反向播放 |
| `ModelDisableCatalog` | 枚举来源和禁用条目、兼容旧规则 |
| `GalleryThumbnails` | 捕获并缓存卡片的最后一帧预览，供已禁用卡片显示 |

禁用模式为当前页未禁用且已加入客户端目录的模型申请预览。未禁用的卡片在没有可用模型预览时，显示与角色切换菜单相同的 `YSME` 加载动画。已禁用的卡片不申请模型预览，保留禁用水印，有缓存时显示上次捕获的预览。

`ModelBlacklistScreen` 现在仅保留兼容入口 `open(Screen)`，不再继承 `Screen` 或创建独立禁用菜单。设置页中的旧入口也会进入角色切换菜单的禁用模式。

## 验证与绘制预览

```powershell
.\gradlew.bat :common:test --tests '*GallerySelectionTest' --tests '*GalleryStyleTest' --tests '*UiMotionTest' --tests '*ModelDisableViewTest' --tests '*ModelListQueryTest' --tests '*ClientModelBlacklistTest' --tests '*ModelButtonTest'
.\gradlew.bat :fabric:compileJava :neoforge:compileJava
```

`ModelDisableViewTest` 调用实际界面的绘制方法，将 GUI 绘制指令保存为：

- `common/build/reports/gui/model-disable-480.svg`
- `common/build/reports/gui/model-disable-320.svg`

这些预览验证自定义绘制部分的布局、禁用状态、保护状态与文字位置，使用测试数据、系统字体和占位缩略图，不是游戏 GPU 截图。搜索框边框和“优先显示模型 ID”复选框等原生控件通过 Minecraft 内部绘制器输出，预览不完整模拟这些内容。Minecraft 字体、实际模型缩略图、上传时序和游戏内连续动画仍需在运行客户端中观察。
