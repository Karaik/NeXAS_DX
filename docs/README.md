# NeXAS_DX 文档导航

[English](../README.md) · [简体中文](../README_zh.md) · [日本語](../README_ja.md) · [桌面端操作](workspace.md) · [玩家指南](project-deep-dive/bhe-playable-rework/玩家指南.md)

## 先选一件要做的事

**按图找控件**　[01–10 主界面](stage-studio.md#主界面) · [11–22 编队与数值](stage-studio.md#编队与数值) · [23–25 选图](stage-studio.md#选择地图) · [26–36 伪代码](stage-studio.md#两种伪代码) · [37–39 导出](stage-studio.md#导出与安装) · [40–49 纯文字模式](sfw.md#工坊操作) · [50 明暗主题](stage-studio.md#主界面) · [58–60 配装](stage-studio.md#推荐配装) · [61–63 兼容性](stage-studio.md#兼容性检查)

**游戏内操作**　[51–53 自机早期退场](project-deep-dive/bhe-playable-rework/玩家指南.md#自机早期退场) · [54–55 战斗小地图](project-deep-dive/bhe-playable-rework/玩家指南.md#战斗小地图) · [56–57 选机翻页](project-deep-dive/bhe-playable-rework/玩家指南.md#两页选机) · [游戏内选机位置](project-deep-dive/bhe-playable-rework/玩家指南.md#选机位置图)

| 目标 | 从这里开始 | 接着看 |
| --- | --- | --- |
| 比较桌面版改造前后 | [性能数据、截图和回归结果](desktop-performance.md) | [复现步骤](../tools/desktop_checks/README.md) |
| 导出一个文件，编辑后回写 | [Workspace 操作与图解](workspace.md#第一次导出和回写) | [引擎与 DTO](../src/main/java/com/giga/nexas/dto/AGENT.md) |
| 仅用文字和代码操作 | [SFW 模式与键盘操作](sfw.md) | [Windows 桌面版](https://github.com/Karaik/NeXAS_DX/releases/latest) |
| 创建地狱关卡、调整敌方 AI | [Stage Studio 与追加的 156 关](stage-studio.md) · [逐关图鉴](project-deep-dive/bhe-playable-rework/nightmare-stages.md) | [NIGHTMARE](../src/main/resources/stage/nightmare.json) · [OVERDRIVE 示例](../src/main/resources/stage/overdrive.json) |
| 修改原版脚本 | [Hell Script 图解 01–11](workspace.md#hell-script) | [BIN 编辑器图解 01–06](bin-pseudo-editor.md#editing-a-script) |
| 启动试玩版、翻页选机或设置推荐装备 | [玩家指南](project-deep-dive/bhe-playable-rework/玩家指南.md) | [角色实测与历史记录](project-deep-dive/bhe-playable-rework/README.md) |
| 从本机素材构建或局部试改 | [素材准备](../tools/bfe_source/README.md) | [构建与交付](../tools/bfe_delivery/README.md) |
| 核对构建、检查移植影响 | [性能和成品对照](project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md) | [隔离实机测试](../tools/bhe_background_test/README.md) |
| 查找索引语义和历史证据 | [协议笔记](protocol-notes/index.md) | [分组与素材](../src/main/java/com/giga/nexas/dto/bsdx/grp/BsdxGrpCatalog.notes.md) |

## 代码与执行位置

| 位置 | 负责内容 |
| --- | --- |
| [主源码](../src/main/java/com/giga/nexas) | JavaFX 窗口、格式解析与生成、移植算法、资源重绑、菜单、封包和解压校验 |
| [MOD 维护导航](mod-architecture.md) · [主流程](../src/main/java/com/giga/nexas/transfer/pipeline) | 调度、续接、受管构建、回执与回收。生产入口为 `ModPipeline` |
| [流水线回归](../src/test/java/com/giga/nexas/transfer/pipeline) · [旧命令适配](../src/test/java/com/giga/nexas/bhe2bsdx/byJinki) | 按模块验证构建策略，保留原来的 JUnit 定向命令 |
| [PowerShell](../tools/Invoke-ModPipeline.ps1) | 完整组装、选择起点、局部资源导出和候选生成 |
| [Python 工具](../tools/bfe_delivery) | 已安装版成员提取、声组检查、成品对照与六件版 ZIP |

`Workspace` 转换单个资源或批量处理，`Hell Script` 操作原生关卡的 `mod/pac/Update4.pac`，`Stage Studio` 读取本地游戏并导出带关卡的组合版 `05ModBfe.pac`。打开桌面程序无需运行角色移植。执行移植需要本地原版与外部素材，详见上表。

## 移植开发

- **项目维护**　[仓库约定](../AGENT.md) · [测试入口](../src/test/java/AGENT.md) · [移植分层原则](../src/main/java/com/giga/nexas/transfer/skill/SKILL.md) · [DTO 模型约定](../src/main/java/com/giga/nexas/dto/AGENT.md)
- **赤緒**　[JINKI V2 结构](../src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [维护与一致性](../src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/AGENT.md) · [独立 JINKI 记录](../src/main/java/com/giga/nexas/transfer/jinki2bsdx/README.md) · [重构清单](../src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/rewrite-checklist.md)
- **BHE**　[主代码与旧实验](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [调度入口对照](../src/test/java/com/giga/nexas/bhe2bsdx/README.md) · [Term 转换](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/bhecommon/term/README.md) · [迁移计划](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/bhecommon/term/TERM_MIGRATION_PLAN.md) · [初始器共性](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/initializer/initializer-commonality.md) · [接入步骤](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/initializer/initializer-usage.md)
- **BFE**　[PC 和 PS2 输入](../tools/bfe_source/README.md) · [相馬透与选机图](project-deep-dive/bhe-playable-rework/相馬透移植.md) · [交付和回退](../tools/bfe_delivery/README.md)
- **分析工具**　[行为差分分析器](../tools/mod_diff_analyzer/README.md) · [样本差分](project-deep-dive/mod-sample-skill-behavior-diff.md) · [归一化候选](project-deep-dive/mod-sample-skill-normalization-candidates.md)

## 按格式查阅

- **BSDX 脚本**　[BIN 编辑器](bin-pseudo-editor.md) · [Hell 文件关联](../src/main/java/com/giga/nexas/dto/bsdx/bin/Hell关卡文件关联调查.md) · [编辑字段](../src/main/java/com/giga/nexas/dto/bsdx/bin/关于如何编辑bin文件.md) · [操作数验证](../bsdx-operand-verification.md)
- **BSDX 资源**　[GRP 分组](../src/main/java/com/giga/nexas/dto/bsdx/grp/BsdxGrpCatalog.notes.md) · [GRP 入口笔记](../src/main/java/com/giga/nexas/dto/bsdx/grp/grp逆向相关.md) · [ProgramMaterial](../src/main/java/com/giga/nexas/dto/bsdx/grp/groupmap/ProgramMaterialGrp.notes.md) · [MEK 概览](../src/main/java/com/giga/nexas/dto/bsdx/mek/reserch/关于mek.md) · [MEK 尾部](../src/main/java/com/giga/nexas/dto/bsdx/mek/reserch/关于末尾的解析.md) · [SPM 判定框](../src/main/java/com/giga/nexas/dto/bsdx/spm/README.md)
- **动作与条件**　[WAZ 笔记](../src/main/java/com/giga/nexas/dto/bsdx/waz/针对逆向waz的思路.md) · [Makoto 转换样本](../src/main/java/com/giga/nexas/dto/bsdx/waz/wazfactory/wazinfoclass/obj/TRANSBHE_REPORT_MAKOTO.md) · [BSDX 条件语义](../src/main/java/com/giga/nexas/dto/bsdx/BsdxInfoCollection.notes.md) · [BSDX 维护](../src/main/java/com/giga/nexas/dto/bsdx/agent.md) · [BHE 条件语义](../src/main/java/com/giga/nexas/dto/bhe/BheInfoCollection.notes.md) · [BHE 维护](../src/main/java/com/giga/nexas/dto/bhe/agent.md)
- **BHE 资源**　[GRP 记录](../src/main/java/com/giga/nexas/dto/bhe/grp/grp逆向相关.md) · [GRP 原始摘录](../src/main/java/com/giga/nexas/dto/bhe/grp/memo/memo.txt) · [SPM 对照](../src/main/java/com/giga/nexas/dto/bhe/spm/README.md) · [判定框伪代码](../src/main/java/com/giga/nexas/dto/bhe/spm/hitbox/hitbox_pseudo.md) · [tky.pac 样包](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/TKY_PAC_ANALYSIS_AND_GENERAL_FLOW.md) · [样包清单](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/tky.pac.unpack.list.txt)
- **其他**　[CLARIAS 路线图](../src/main/java/com/giga/nexas/dto/clarias/README.md) · [KINGDOM 字体记录](../src/main/java/com/giga/nexas/dto/kingdom/tfn/字体文件.txt) · [移植字段备忘](../src/main/java/com/giga/nexas/dto/transplantMemo.txt)

## 历史证据与实施计划

下列文章保留分析时的地址、样本、命令、文件名和判断。文中的“当前”以对应实验日期为准。`target`、本机原盘和反编译目录里的文件可能没有随 Git 分发。现行操作请使用上面的入口。

<details>
<summary>EXE 与运行环境</summary>

- [BaldrSky.exe GRP 容量硬编码全面扫描报告](project-deep-dive/exe-grp-capacity-scan.md)
- [早期动态验证工作流](project-deep-dive/runtime-verification.md)

</details>

<details>
<summary>五项流水线修复</summary>

- [五项修复进度](project-deep-dive/pipeline-fixes/progress.md)
- [Sou武装与Material同步](project-deep-dive/pipeline-fixes/01-sou-material.md)
- [MEK Material 内部公共动画映射](project-deep-dive/pipeline-fixes/02-material-animation.md)
- [aux按消费者和表达式分支转换](project-deep-dive/pipeline-fixes/03-aux-consumers.md)
- [叠加资源、最终字节与PAC交付验证](project-deep-dive/pipeline-fixes/04-layered-assets.md)
- [第4项 · 缺图兼容纠正](project-deep-dive/pipeline-fixes/04-missing-image-compatibility.md)
- [05 Misaki 公共弹幕发射数按身份及追加计划定位](project-deep-dive/pipeline-fixes/05-misaki-emission.md)

</details>

<details>
<summary>格式与机体研究</summary>

- [BSDX 机体武装超过 153 后翻页闪退分析](../src/main/resources/research/01-meka-weapon-over-153-crash-analysis.md)
- [BSDX 武装超过 153 的 exe 补丁位点清单](../src/main/resources/research/02-meka-weapon-153-patch-plan.md)
- [BSDX 真正追加一个新机体时必须改哪些东西](../src/main/resources/research/03-add-new-meka-requirements.md)
- [BSDX 新增机体所需文件与索引链](../src/main/resources/research/04-add-new-meka-required-files-and-links.md)
- [BSDX 机体武装超过 153 的最终根因](../src/main/resources/research/05-meka-weapon-over-153-final-root-cause.md)
- [AKAO 并入 BSDX 的迁移方案](../src/main/resources/research/06-akao-bsdx-graft-plan.md)
- [AKAO 选人菜单确认链静态消费分析](../src/main/resources/research/07-akao-select-menu-consumption-chain.md)
- [AKAO 战斗语音运行时对照调查](../src/main/resources/research/08-akao-battle-voice-runtime-diff.md)
- [AKAO 弹幕 WAZ 嫁接策略](../src/main/resources/research/09-akao-projectile-waz-graft-strategy.md)
- [SurvivalMeka DAT 运行时逻辑分析](../src/main/resources/research/10-survival-meka-dat-runtime-analysis.md)
- [BHE via JINKI V2 总设计与实施计划](../src/main/resources/research/11-bhe-via-jinki-v2-master-plan.md)
- [BHE 公共弹幕资源簇接入口径确认清单](../src/main/resources/research/12-bhe-common-projectile-append-checklist.md)

</details>

<details>
<summary>历史实施计划</summary>

- [BHE 多角色流水线五项修复实施计划](superpowers/plans/2026-10-07-bhe-pipeline-fixes.md)
- [BHE九角色实装与交付实施计划](superpowers/plans/2026-10-26-bhe-playable-rework.md)
- [Motoki自主起飞投弹 Implementation Plan](superpowers/plans/2026-10-28-motoki-ground-flight-bomb.md)
- [九角色各六追加武装与Sou列出技能验收](superpowers/plans/2026-10-30-six-variants-and-sou-validation.md)
- [BHE 构建输出约束与有限保留实施计划](superpowers/plans/2026-10-31-controlled-build-storage.md)
- [蒼共斗减热验收实施计划](superpowers/plans/2026-11-14-sou-friendlies-recording.md)
- [蒼冰片原父信号适配实施计划](superpowers/plans/2026-11-14-sou-ice-signal-native.md)
- [BFE 数据支持与相馬透移植实施计划](superpowers/plans/2026-12-12-bfe-tooru.md)

</details>

<details>
<summary>历史角色设计</summary>

- [Misaki／Naoto／Katou各六个追加武装设计](superpowers/specs/2026-10-30-six-variants-misaki-naoto-katou.md)
- [Nagi／Wilhelm／Motoki · 每人六个独立新增武装设计稿](superpowers/specs/2026-10-30-six-variants-nagi-wilhelm-motoki.md)
- [月詠／Yuri／Freja · 每人六个独立追加武装设计](superpowers/specs/2026-10-30-six-variants-tsuk-yuri-freja.md)

</details>
