# 2026-11-25 九角色与蒼的可玩改造

> 交接记录中的状态和操作约束对应当时的工作会话。　[后续组合版](玩家指南.md) · [实施账本](progress.md) · [当前入口与证据](README.md)

当前正式测试包由 `TestBheByJinkiRunner#testRunNineCharacterRework` 生成。受管构建 `target/bhe-combat-builds/run_20261125_165656_934_49d9f8a7` 已完整封存，Maven 正常退出，EXE 与 11 月 14 日包相同（bc7e33c9…），PAC 为 33ab3071…。同目录有构建收据和清单。使用入口与角色说明见[使用说明](使用说明.md)。

## 当前包的实测

- 蒼的 153 个可选武装与九角色的 218 个可选武装，在装备菜单 variant 0 均取得与机体、武装相符的实际 START。364 项自然收尾，包括 54 件新增武装全部、九角色原武装 159/164、蒼 151/153。其余 7 项释放后仍有对象留场。礎 case76 全列表运行在退出菜单阶段被工具超时终止，case79 在同包复查最后两项并正常退出。[蒼 153](../../../src/test/resources/bhe-runtime-evidence-20261125/sou-153-menu.json) · [九角色 218](../../../src/test/resources/bhe-runtime-evidence-20261125/nine-menu-218.json)
- 蒼冷却增益改用私有 WAZ 的带符号预算表达回收阶段。新包在两次正常使用中观测到晚到 P5 的冰片于次帧进入 P6，以及父预算耗尽后 P2/冰片 P7 的连续帧。错过整个 P1 的分支目前由生成回读测试覆盖。147 份 WAZ、MEK、GRP、DAT 中仅 `tama05.waz` 与上包不同。[构建与实测](../../../src/test/resources/bhe-runtime-evidence-20261125/sou-cool-gain-ice.json)
- 已在新包实测ユーリ 16→15 四击 309、直人 0→20→1 两轮各 219、礎 22→19 两轮各 452。此前同 EXE／上包 PAC 的凪数据包含 22→20 的同场复用、长按限一轮、原 FC 与初始化器的有无对照。[新包训练](../../../src/test/resources/bhe-runtime-evidence-20261125/yuri-and-current-package-training.json) · [凪对照](../../../src/test/resources/bhe-runtime-evidence-20261114/nagi-repeat-fc-initializer.json)
- 蒼 121 正常部署、接拳击并在设施仍处场时再次部署。122 使用后按搜索冲刺，期间目标受伤 150，最终对象归零。34 的首次空挥和第二次触发已区分。后者 P1 方向时钟 15 时记录到主机速度参数为 0，同一录像最后仍有 66 个 5/525。该缺口须独立解决。[蒼训练基线](../../../src/test/resources/bhe-runtime-evidence-20261125/sou-nightmare-and-procters.json)
- case78 在同一游戏进程中由正常 UI 保存并回读 26 套真实配装，覆盖 10 名角色。81 份普通按键录像用来单独核对九角的 54 件新增、18 件原 FC 与 9 个初始化器。计划文件 `target/bhe-tmp/normal-input-trials-from78.json` 记录每个槽的来源与意图。实际 START、目标伤害、成功分支和连段按各轮实录判断。[配装回读](../../../src/test/resources/bhe-runtime-evidence-20261125/twenty-six-loadouts.json)

case83 在同一进程中顺序实播并封存 78 轮。54 件新增均有匹配的外部 START、USE 和自然末态，48 件造成伤害。ヴィルヘルム原 FC15 在末帧保留一个对象，原来的严格模式经正常 167 退出后结束批次，游戏退出码 0，整批记为未全通过。其余 3 个礎的原 FC／初始化器还需要播放。保留未闭合读数继续下一轮的选项只用于各次录像互相独立的收集。[各轮证据](../../../src/test/resources/bhe-runtime-evidence-20261125/single-weapon-training.json)

## 接续验证

运行实例在 `target/bhe-playable-runtime/frida-background-20261125-*`。case83 是上述 81 轮训练。case84 计划由正常菜单另存 94 套配装，覆盖其余 137 件九角色原普通武装、蒼 138 件普通及 15 件 FC。case85/86 专用于凪的真实来袭条件，对手候选为 27 和 97，常规训练保持 CPU0。接续时先查实际进程、各实例状态和已保存收据；这里的计划数不计为已通过。直接启动已结束实例会被原有受管锁拒绝。

蒼 34 的三维运动、63 呪装刀有限锁表、134 フレアシーカー及 135 雪月花多目标仍待保真验收。呪装刀原版对单一敌人也可多次登记，实际次数与等级、采集时点有关。54 招的成功防反、反射、空中分支、对手中断与跨武装连接按实际条件补齐。完整目标保持 active。
