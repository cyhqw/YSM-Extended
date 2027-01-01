# Minecraft 1.21.1 模组联动

Fabric 和 NeoForge 根据当前加载器及已安装模组提供的 API 启用可选联动。

| 模组 | 接入条件与行为 |
| --- | --- |
| Create | NeoForge 使用 Create 6.0.0 及以上版本识别悬挂状态。Fabric 上的 `create_hanging_skyhook` 返回 `false`。 |
| Timeless and Classics Zero（TaCZ） | NeoForge 适配 MUKSC 的 1.21.1 移植版，需另行安装。Fabric 使用常规持物动画。 |
| Elytra Slot、Cosmetic Armor Reworked | 根据可见装备槽选择鞘翅与盔甲，缺少对应 API 时读取原版装备槽。 |
| Iron's Spells 'n Spellbooks、ParCool、Player Animator | 检测各自动画 API，按可用的动作状态处理动画与玩家渲染。 |
| Simple Planes、Touhou Little Maid | 检测对应实体类型，分别接入载具旋转与女仆模型渲染。 |
| SlashBlade、Superb Warfare | 通过 `compat/motion` 接入专用持物渲染，其他物品使用模型的手部定位点。 |
| SWEM | 两个加载器均提供默认控制器值。`swem_is_ride` 返回 `false`，`swem_state` 返回空字符串。 |
