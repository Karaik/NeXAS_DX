# 角色移植与实测记录

[文档索引](../../README.md) · [玩家指南](玩家指南.md) · [构建和局部更新](../../../tools/bfe_delivery/README.md) · [流水线验收](pipeline-performance-20261215.md)

## 现在用哪一版

当前 Neko 采用 [BsdxMechMods v3 转换流程](../../../tools/bfe_source/README.md#bsdxmechmods-v3)。透、ゲンハ和两台利维坦使用新版动作，赤緒同步配装与武装调整。机体维持 127 台，第二页仍为 24 个位置。第 235 关对应 v3 第 111 关，日和继续代演雪希。

[NIGHTMARE 实机验收](nightmare-runtime.md) · [工坊图文使用说明](../../stage-studio.md#主界面) · [新增机体编号位置图](玩家指南.md#选机位置图) · [101～256 关图鉴](nightmare-stages.md) · [BFE 地狱地图与音乐](nightmare-bfe-media.md)

- 想直接玩，先看[启动与旧存档](玩家指南.md#启动与旧存档)和[选人表](玩家指南.md#选人)。分享包只含六件文件。透的选人和战斗均使用第 41 组。[独立预留声组](相馬透移植.md#语音)只供后续开发使用。
- 想构建，先看[维护导航](../../mod-architecture.md)、[BFE 本地素材准备](../../../tools/bfe_source/README.md)和[组合构建](../../../tools/bfe_delivery/README.md)。按赤緒、十台 BHE、透、其余八台 BFE、四台 PS2 特典机的顺序追加 24 台。蒼依次显示普通武装、FC、初始器、FEI 和两件新武装。[完整的 213 项对照](sou-weapons.md)可按名称查找。
- 想复核，先区分[后台测试](../../../tools/bhe_background_test/README.md)、[隔离会话](runtime-harness.md)和[成品比较](pipeline-performance-20261215.md)。静态验证、原生事件执行和主观观感各有独立的证据范围。

[蒼的全国武装使用次数](../../../src/main/resources/stage/sou-weapon-usage.tsv) · [旧版 50 关评分](pressure-and-genha.md) · [原版 ES 和地狱的长局闪退调查](es-memory.md)

## 交付与证据

| 范围 | 记录 |
| --- | --- |
| BsdxMechMods v3 | [五台机体和第 235 关](nightmare-runtime.md#bsdxmechmods-v3) · [武装逐项记录与封包校验](../../../src/test/resources/bhe-runtime-evidence-nightmare/mech-mods-v3.json) · [AI、工坊和六件包](../../../src/test/resources/bhe-runtime-evidence-nightmare/mech-mods-v3-delivery.json) |
| 早期本地交付 | [整链、六件包与回归](../../../src/test/resources/bhe-runtime-evidence-nightmare/assembly.json) · [独立桌面](../../../src/test/resources/bhe-runtime-evidence-nightmare/studio.json) |
| 开场镜头与 DX 恶梦 | [焦点、分镜和起手时机](../../../src/test/resources/bhe-runtime-evidence-nightmare/opening-camera.json) |
| 213、217、229、230、235 | [五关实测和两次 213 通关](../../../src/test/resources/bhe-runtime-evidence-nightmare/bfe-encounters.json) |
| 黒空预览和实战闪退 | [菜单与第 163 关现场](../../../src/test/resources/bhe-runtime-evidence-nightmare/sora-shadow.json) · [52 台机体的 693 招贴图引用](../../../src/test/resources/bhe-runtime-evidence-nightmare/sprite-audit.json) |
| 旧版蒼的全国武装使用率 | [候选包回读及十项变化](../../../src/test/resources/bhe-runtime-evidence-nightmare/sou-selection.json) |
| OVERDRIVE 版 1,028 项武装预览 | [分机体计数、桌面监测与中断记录](../../../src/test/resources/bhe-runtime-evidence-nx1/final-previews.json) · [实测解读](#武装预览实测) |
| OVERDRIVE 版 50 关实机回归 | [逐关伤害、起手与退场](../../../src/test/resources/bhe-runtime-evidence-nx1/final-stages.json) · [实测解读](pressure-and-genha.md#最终版的-50-关回归) |
| 127 ID、94 格、50 关 | [前版实机关卡记录](../../../src/test/resources/bhe-runtime-evidence-20261227/roster-127.json) · [选人、CPU 与武装](../../../src/test/resources/bhe-runtime-evidence-20261227/controls-and-combat.json) |
| 九名 BHE 角色的 54 件追加武装 | [逐件热量、按键与命中](../../../src/test/resources/bhe-runtime-evidence-20261212/active-weapons.json) |
| 相馬透与其余八人 | [透](../../../src/test/resources/bfe-runtime-evidence-20261212/tooru.json) · [八机](../../../src/test/resources/bfe-runtime-evidence-20261213/eight.json) |
| 初始器 | [逐人动作和语音](../../../src/test/resources/bhe-runtime-evidence-20261214/initializers.json) · [12 月 14 日旧版安装与 ZIP](../../../src/test/resources/bhe-runtime-evidence-20261214/installed.json) |
| 透的语音 | [第 41 与 50 组](相馬透移植.md#语音) · [本次选人、装备预览与训练记录](../../../src/test/resources/bhe-runtime-evidence-20261215/tooru-groups.json) |
| 旧版 | [九角色使用说明](使用说明.md) · [实施账本](progress.md) · [10 月实机文本归档](../../../src/test/resources/bhe-runtime-evidence-20261030/README.md) |

## 武装预览实测

[蒼的分组与 FEI](nightmare-runtime.md#武装扩容验证)为现行范围。此前 NIGHTMARE 已验证[蒼旧版的 153 项装备预览](../../../src/test/resources/bhe-runtime-evidence-nightmare/sou-previews.json)及[两台利维坦的训练回放](../../../src/test/resources/bhe-runtime-evidence-nightmare/leviathan-trials.json)。以下 1,028 项全量记录对应前一版 OVERDRIVE。

**OVERDRIVE 版 24 台机体的 1,028 个可见武装槽均已实测发动。** 按机体和武装编号组合去重，1,020 项正常清场，8 项已收招并留下已知物件，随后都能发动下一招。23 台有可见初始器的机体均记录到集中线执行及复位，当时蒼的初始器隐藏。各批次的完整游戏文件清单、存档种子一致，六个发布文件与定稿版 50 关实测一致。

| 批次 | 计入项数 | 核验范围 |
| --- | ---: | --- |
| 103～114 | 479 | 12 次正常退出，含蒼的 153 项和透的 86 项 |
| 限速试跑 | 2 | 115、116 的首招各一次，均正常返回训练菜单 |
| 桌面告警前 | 278 | 115～122 剩余 203 项，以及 123 的 0～74。每项均有原生 READY 和游戏控制器的后续确认，保留这次会话的失败状态 |
| 从 123 的 75 号武装续测 | 269 | 123 的 75～85，124～126 各 86 项。四次正常返回训练菜单，进程正常退出 |

两次中断分开记录。第一次在 115 的启动阶段停滞，尚未发动武装，之后 Windows 异常重启。第二次是桌面响应监测主动停止测试。123 的 75 号武装当时已经发动，尚未收招，只计入后来重新选中且正常收尾的那一次。菜单刚打开时自行播放的动作不另计。装备预览只验证当前菜单中的发动与收尾，实战命中、连段和长局稳定性需要各自的证据。

[本次完整记录](../../../src/test/resources/bhe-runtime-evidence-nx1/final-previews.json) · [首次中断现场](../../../src/test/resources/bhe-runtime-evidence-nx1/interrupted-previews.json) · [桌面响应实测](runtime-harness.md#装备预览的桌面响应实测) · [本次 50 关实测](../../../src/test/resources/bhe-runtime-evidence-nx1/final-stages.json)

### 较早版本的全量记录

此前 127 ID 版的 **24 台新增机体**共检查了 **1,028 项**可见武装。每台机体单独启动一次，按菜单编号依次选中并等待实际发动。全部 24 次都正常退出，未观察到闪退。蒼检查到编号 152，即第 153 项。四名 PS2 特典角色的 344 项全部自动收尾。

| 检查项 | 结果 |
| --- | ---: |
| 选中武装与游戏实际发动的机体、编号一致 | 1,028 / 1,028 |
| 双方回到待机且没有弹体或脚本残留 | 1,020 / 1,028 |
| 75 秒内未清场，角色已收招且下一项成功发动 | 8 / 1,028 |
| 可见初始器出现集中线并复位 | 23 / 23 |

下表的装备编号从 0 开始。八项超时都发生在角色收招之后。数量取自下一次预览请求前的记录，保留了追击和持续效果的实际状态。

| 角色 | 编号 | 武装 | 观察到的留场物 | 数量 | 下一项 |
| --- | ---: | --- | --- | ---: | ---: |
| ユーリ | 16 | アサシンダガー・速刺 | 命中后留在目标身上的追击匕首 | 1 | 17 |
| 凪 | 4 | 防壁展開 | 防壁 | 4 | 5 |
| みさき | 12 | 本気：血水晶のカンオケ | 血水晶 | 10 | 13 |
| みさき | 17 | 本気：呪い：走行 | 诅咒效果 | 1 | 18 |
| ヴィルヘルム | 5 | 冷却ビット | 冷却浮游机 | 1 | 6 |
| 礎 | 5 | 妨害ミサイル | 妨害弹 | 2 | 6 |
| 蒼 | 121 | アタック・プロクター | 防护装置 | 6 | 122 |
| 蒼 | 122 | ブースト・プロクター | 防护对象和持续效果 | 2 | 123 |

单独复查「アサシンダガー・速刺」时，`Tama05.waz` 中编号 330 的「アサシンダガー」仍在目标处运行。切换武装后可以继续预览。装备菜单的结果只反映当前预览条件下的发动与收尾，不能据此推断实战命中、连段或不同存档的表现。

[逐人计数与超时记录](../../../src/test/resources/bhe-runtime-evidence-20261227/controls-and-combat.json) · [定稿后 50 关的 CPU、雷达和退场记录](../../../src/test/resources/bhe-runtime-evidence-nx1/final-stages.json)

## 按角色查历史回归

以下链接对应特定日期或构建。早期失败用例保留用于追溯，不能直接推断当前版仍有相同故障。旧说明中的 Update 包名、磁盘路径、测试编号和复测结果只用于重现当时的条件。

- **月詠**　[銀鈴](silver-bell-recovery-20261028.md) · [袈裟・一閃](tsukuyomi-combo-runtime-20261029.md) · [三人新增动作](tyf-six-variants-implementation-20261030.md)
- **ユーリ**　[跨武装](yuri-combo-runtime-20261029.md) · [两轮连段](yuri-repeat-runtime-20261030.md) · [与フレイア的操作对照](task3-freja-yuri-report.md)
- **フレイア**　[原生蓄热](freja-heat-research.md) · [FC 预算](freja-fc-budget-runtime-20261030.md) · [高预算](freja-fc-high-runtime-20261030.md)
- **凪**　[验证范围](nagi-runtime-scope-20261106.md) · [命中状态](nagi22-hit-confirm-lifecycle-20261111.md) · [命中和落空](nagi22-ground-baseline-20261112.md) · [条件修复](nagi22-condition-root-cause-20261113.md) · [盾打](nagi22-background-ground-20261114.md) · [跨武装](nagi-cross-weapon-runtime-20261114.md) · [与カトウ的变体](nagi-katou-report.md)
- **みさき**　[与直翔的变体](misaki-naoto-report.md) · [三人追加动作](mnk-six-variants-implementation-20261030.md)
- **直翔**　[六招范围](naoto-six-runtime-20261106.md) · [连段](naoto-combo-runtime-20261029.md) · [受击硬直](naoto-eye-runner-reaction-diagnosis-20261110.md) · [中断计划](naoto-miss-interruption-plan-20261110.md) · [再次起手](naoto-reuse-gates-20261110.md) · [搜索冲刺](naoto-search-cancel-20261110.md) · [直拳强化](naoto-straight-rework-20261114.md) · [落空与取消](naoto-miss-and-startup-cancel-20261114.md)
- **カトウ**　[二連打](katou-combo-runtime-20261029.md) · [单招](katou-six-runtime-20261112.md) · [连段](katou-combo-runtime-20261112.md) · [D 取消](katou-dcancel-runtime-20261112.md) · [再次起手](katou-repeat-runtime-20261112.md) · [落空](katou-whiff-runtime-20261112.md)
- **ヴィルヘルム与礎**　[三人追加动作](nwm-six-variants-implementation-20261030.md) · [自主起飞设计](motoki-flight-design-20261028.md) · [投弹运行](motoki-flight-runtime-20261029.md) · [移动光束](motoki-mobile-beam-runtime-20261113.md) · [目标空投](motoki-target-combo-runtime-20261029.md)
- **蒼的菜单与保真**　[153 格边界](sou-menu-bank-20261028.md) · [菜单验收](sou-menu-validation-20261105.md) · [预览进度](sou-preview-progress-20261030.md) · [效果复查](sou-fidelity-review-20261113.md) · [资源与脚本](sou-resource-interface-review-20261114.md) · [相机复测](sou-counter-camera-runtime-20261030.md)
- **蒼的减热与回收**　[热量](cool-gain-heat-20261105.md) · [回收](cool-gain-return-20261105.md) · [冰片通道](cool-gain-ice-channel-review-20261114.md) · [受击者适配](sou-coolgain-victim-native-20261114.md) · [新包构建](sou-coolgain-victim-build-20261114.md) · [受击者实测](sou-coolgain-victim-runtime-20261114.md)
- **蒼的其他动作**　[持续冲刺](boost-procter-dash-20261105.md) · [蝙蝠动作](sou-bats-motion-review-20261106.md) · [Nightmare Party](sou-nightmare-motion-options-20261110.md) · [呪装刀](sou-cursed-blade-single-target-fix-20261030.md) · [フレアシーカー](sou-flare-seeker-finite-fix-20261031.md) · [人間砲弾](sou-human-cannon-counter-fix-20261030.md) · [雪月花](sou-snow-moon-finite-fix-20261030.md)

## 按问题查历史记录

<details>
<summary>批次与验收范围</summary>

- [九角色54个追加武装 · 130704构建检查点](54-weapon-build-checkpoint-20261030.md)
- [2026-11-06 当前包验收矩阵与下一批实机顺序](acceptance-matrix-20261106.md)
- [强化方向 · 低热耗与高机动第一批（2026-11-13）](combat-tuning-20261113.md)
- [九个移植角色原有武装覆盖范围（2026-11-10，只读核查）](imported-original-weapon-coverage-20261110.md)
- [2026-11-03恢复验证记录](resumed-validation-20261103.md)
- [2026-11-10 恢复实机验收](resumed-validation-20261110.md)
- [2026-11-11 继续验收 · Naoto准备段中断与再用](resumed-validation-20261111.md)
- [2026-11-12 继续验收 · Naoto后三招起手中断与再用](resumed-validation-20261112.md)
- [2026-10-31源码阶段记录](source-only-status-20261031.md)
- [九角色产物复审与实机边界（2026-10-27）](static-and-runtime-review-20261027.md)
- [用户手动校验包（2026-11-13）](user-validation-20261113.md)
- [第一批可装备变体 · 复制工具与三个角色](variants-first-report.md)
- [七角色可装备变体 · 实施边界与第一批](variants-implementation-brief.md)

</details>

<details>
<summary>资源、文本与兼容性</summary>

- [ACTION_WAZA条件与方向图片交付修复](action-waza-and-direction-images-20261105.md)
- [BHE camera位置快照到DX对象目标的兼容适配](bhe-camera-object-compatibility-20261030.md)
- [源码乱码复查（2026-11-14）](code-text-audit-20261114.md)
- [九角色基础计数恢复 · 限定channel0](counter-recovery.md)
- [代码文字乱码恢复记录（2026-10-26）](encoding-recovery.md)
- [日文操作说明校准与032001构建](japanese-descriptions-20261030.md)
- [保留原生错误处理入口](native-error-handler.md)
- [原生机体加载器容量校准](native-loader-capacity-20261027.md)
- [装备预览摄像头异常的EXE基线对照](render-baseline-comparison-20261027.md)
- [第13条 · 清理冻结素材检查（2026-11-14）](revised13-cleanup-20261114.md)
- [唯一事件允许合法改帧（2026-11-14）](single-event-selection-20261114.md)
- [Task1公共Change跳转 · 实现与验证](task1-common-change-report.md)
- [Task2源对象隔离](task2-source-isolation-report.md)
- [Vanilla 保存菜单标题编码取证（2026-10-27）](vanilla-encoding-forensics.md)

</details>

<details>
<summary>后台回放、崩溃与环境隔离</summary>

- [同进程两份Replay验收（2026-11-14，case43通过）](background-batch-replay-20261114.md)
- [后台静音测试与case31结果（2026-11-14）](background-frida-test-20261114.md)
- [后台多角色模板与真实输入隔离（2026-11-14）](background-multiactor-template-20261114.md)
- [后台正常UI生成回放模板（2026-11-14，case39通过）](background-template-ui-20261114.md)
- [地狱模式入口闪退取证](hell-entry-crash-20261027.md)
- [共斗语音访问冲突调查与新包复验（2026-11-14）](hell-friendlies-voice-crash-20261114.md)
- [条件观察器回放隔离修复（2026-11-13）](observer-epoch-isolation-20261113.md)
- [case20启动被外写守卫拦截及三PNF隔离（2026-11-13）](pnf-isolation-20261113.md)
- [原生训练录像输入验收](replay-validation-20261029.md)
- [rework-04 驱动文件隔离修正](runtime-driver-selector-recovery.md)
- [rework-07 NVIDIA Drs 私有状态树](runtime-drs-state-recovery.md)

</details>

<details>
<summary>阶段交接记录</summary>

- [BHE九角色改造暂停检查点](checkpoint-20261027-paused.md)
- [2026-11-05 暂停交接点](checkpoint-20261105-paused.md)
- [2026-11-06 暂停交接点](checkpoint-20261106-paused.md)
- [2026-11-10 暂停交接](checkpoint-20261110-paused.md)
- [2026-11-11 暂停交接](checkpoint-20261111-paused.md)
- [2026-11-12 用户暂停交接](checkpoint-20261112-paused.md)
- [2026-11-13 paused · 移动光束已固定，直拳改造保留未提交进度](checkpoint-20261113-active.md)
- [2026-11-13 用户暂停 · 新包与条件观察器草稿](checkpoint-20261113-paused.md)
- [2026-11-14 active · 后台正常UI与直拳两轮真连已通过，继续完整目标](checkpoint-20261114-active.md)
- [2026-11-14 用户暂停 · 凪复用、FC与冰片适配](checkpoint-20261114-paused.md)
- [2026-11-25 九角色与蒼的可玩改造](checkpoint-20261125-active.md)

</details>
