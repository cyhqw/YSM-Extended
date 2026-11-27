# 暂停的模组联动

以下联动在 Minecraft 26.2+ 中暂时关闭。兼容源码继续保留，但运行时不会进行可选 API 检测、注册或调用联动逻辑，避免模组未来推出新版本后误触发基于旧 API 编写的适配代码。

| 模组 | Mod ID | 策略键 | 停用时的行为 |
| --- | --- | --- | --- |
| Create | `create` | `CREATE` | 不检查模组列表或调用 Create；控制器变量使用空操作回退值。 |
| Elytra Slot | `elytraslot` | `ELYTRA_SLOT` | 不查询 Elytra Slot；鞘翅渲染继续使用原版胸甲槽。 |
| Iron's Spells 'n Spellbooks | `irons_spellbooks` | `IRONS_SPELLBOOKS` | 不查询动画 API、不注册控制器，也不覆盖动画状态。 |
| Oculus | `oculus` | `OCULUS` | 检测到 Oculus 时跳过共享的 Iris API 查询、着色器通道检测和 PBR 注册；独立的 Iris 模组不受影响。 |
| ParCool | `parcool` | `PARCOOL` | 不查询动画 API、不注册控制器，也不覆盖动作状态。 |
| Player Animator | `playeranimator` | `PLAYER_ANIMATOR` | 不查询 Player Animator API，也不覆盖玩家渲染决策。 |
| Simple Planes | `simpleplanes` | `SIMPLE_PLANES` | 不查询飞机 API，也不覆盖载具旋转。 |
| Timeless and Classics Zero（TaCZ） | `tacz` | `TACZ` | 不启用 TaCZ 联动；现有回退方法保持空操作。 |
| Touhou Little Maid | `touhou_little_maid` | `TOUHOU_LITTLE_MAID` | 不查询女仆 API、不注册动画，也不安装女仆渲染器或控制器。 |
| Cosmetic Armor Reworked | `cosmeticarmorreworked` | `COSMETIC_ARMOR_REWORKED` | 不查询 CAR API；盔甲和鞘翅继续使用原版装备槽。 |
| Motion 物品渲染桥 | — | `MOTION` | 不通过 motion 包中的物品渲染桥提取物品。 |
| SlashBlade | `slashblade` | `SLASHBLADE` | 不查询 SlashBlade API、不处理连招动画，也不注册控制器。 |
| SWEM | `swem` | `SWEM` | 不执行 SWEM 专用逻辑；现有控制器值继续使用空操作回退。 |

策略键集中在 `common/src/main/java/com/elfmcys/yesstevemodel/compat/CompatPolicy.java`。只有在目标模组发布 Minecraft 26.2+ 版本并完成对应 API 与运行行为核对后，才能启用对应策略键；若 API 有变化，应先更新适配代码，不能假设保留的旧代码仍兼容。

TaCZ 的兼容方法原本已是空实现，SWEM 原本已使用安全回退；这里仍列出它们，避免后续维护者把保留的源码误认为已启用 26.2+ 联动。Motion 这一项指 `compat/motion` 下现有的可选物品渲染桥，不代表其他使用 `OptionalMotionApi` 反射工具的联动。
