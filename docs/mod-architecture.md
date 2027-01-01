# MOD 维护导航

[文档索引](README.md) · [本地输入](../tools/bfe_source/README.md) · [构建与回退](../tools/bfe_delivery/README.md) · [关卡工坊](stage-studio.md) · [实机记录](project-deep-dive/bhe-playable-rework/nightmare-runtime.md)

第一次接手时，先从要修改的内容找到源文件，再决定从哪个阶段构建。**正式构建入口是主源码中的 [ModPipeline](../src/main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java)**。日常用 PowerShell 启动，测试目录里保留了原有命令的适配器。

## 从需求定位代码

| 想修改什么 | 先读这里 | 修改后怎样确认 |
| --- | --- | --- |
| 阶段顺序、从指定角色续跑 | [ModPipelinePlan](../src/main/java/com/giga/nexas/transfer/pipeline/ModPipelinePlan.java) · [BHE 名单和菜单素材](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/BheActor.java) · [BFE 四批名单](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/BfeBatch.java) | `ModPipelinePlanTest`、`BheActorTest`、`BuildReceiptTest` |
| 批次交接、缓存、磁盘堆积 | [受管构建](../src/main/java/com/giga/nexas/transfer/pipeline/build) · [BHE 续接点](../src/main/java/com/giga/nexas/transfer/pipeline/bhe/BheCheckpoint.java) · [BFE 交接](../src/main/java/com/giga/nexas/transfer/pipeline/bfe/BatchHandoff.java) | `ManagedPlayableBuildTest`、`InventoryDigestsTest`、`BheCheckpointTest`、`BatchHandoffTest` |
| 赤緒、BHE 十人、单角色武装 | [JINKI V2](../src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2) · [月詠与 Followup](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [蒼的安装顺序](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/SouRepair.java) | 先测该角色，再从最早受影响的角色续跑 |
| 透、ゲンハ、利维坦、特典四人 | [原始动作和贴图](../tools/bfe_source/pilots) · [透](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/tooru) · [ゲンハ](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/genha) · [批次装配](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/batch) | `TooruGraftTest`、`GenhaV2MediaTest`、`LeviathanBossTest`、`EightPlayerIntegrationTest` |
| 机体编号、选人、分页、语音 | [编号](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/BfeRoster.java) · [菜单](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/menu) · [声组](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/voice) | `AppendedRosterTest`、`TooruMenuTest` 和对应的语音测试 |
| MOD 程序图标、容量、扩张机能 | [EXE 装配](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/runtime) · [扩张菜单](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/menu/plugins/BattlePlugin.java) · [原生源码与离线验证](../tools/bfe_delivery/runtime) | `ModGameIconTest`、`QuickExitPluginTest` 和原生离线测试 |
| 实战镜头与空连追踪 | [原生镜头调整](../tools/bfe_delivery/runtime/battle_camera.asm) · [菜单树](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/menu/plugins) · [工坊版本核对](../src/main/java/com/giga/nexas/stage/game/PluginCompatibility.java) | [原生函数对照](../tools/bfe_delivery/runtime/test_follow_camera.py)与[实机开关验收](../tools/bhe_background_test/camera.py) |
| 关卡编队、等级、地图、开场曲 | [NIGHTMARE](../src/main/resources/stage/nightmare.json) · [英日名称](../src/main/resources/stage/nightmare-en.tsv) · [地图表](../src/main/resources/stage/maps.tsv) | `NightmareCampaignTest`、`NightmareStageLabelsTest`、[图鉴对照](../tools/bfe_delivery/checks/test_stage_guide.py) |
| BHE、DX 和 PS2 复刻的例外 | [BHE 原关](../src/main/java/com/giga/nexas/stage/campaign/bhe) · [DX 三场恶梦](../src/main/java/com/giga/nexas/stage/campaign/dx) · [PS2 五关](../src/main/java/com/giga/nexas/stage/campaign/bfe) | `BheMirrorsTest`、`DxNightmaresTest`、`CampaignProfilesTest` |
| 开场镜头、部署、增援 | [取景](../src/main/java/com/giga/nexas/stage/compiler/camera/FormationCamera.java) · [脚本生成](../src/main/java/com/giga/nexas/stage/compiler/HellScriptEmitter.java) · [原生回读](../src/main/java/com/giga/nexas/stage/compiler/HellScriptReader.java) | `FormationCameraTest`、`HellStageCompilerTest`，实机选一关紧凑阵和一关分散阵 |
| 普通、强化和 PS2 专用 AI | [行动表选择](../src/main/java/com/giga/nexas/stage/ai/CampaignProfiles.java) · [机体战术](../src/main/java/com/giga/nexas/stage/ai/tactics) · [MEK 写入](../src/main/java/com/giga/nexas/stage/ai/io/MekProfileWriter.java) | `HellPilotAiTest`、`MirrorAiTest`、`Ps2OpponentsTest` |
| 小地图、场景物件、普通生存 | [BHE 场地](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/campaign/BheArenaAssets.java) · [PS2 原盘](../tools/bfe_source/ps2_hell) · [生存轮换](../tools/bfe_delivery/campaign/survival.py) | `BheArenaAssetsTest`、`EightPlayerIntegrationTest`、`test_survival.py` |
| 工坊编辑、撤销、脚本和 SFW | [工程操作](../src/main/java/com/giga/nexas/stage/project/edit) · [地图交互](../src/main/java/com/giga/nexas/stage/studio/map) · [脚本工作区](../src/main/java/com/giga/nexas/stage/studio/script) | `StageEditorTest`、`ProjectHistoryTest`、`StudioInteractionTest`、`SfwModeTest` |
| 交付、六件 ZIP、回退 | [候选与安装](../tools/bfe_delivery/named.py) · [生效成员对照](../tools/bfe_delivery/verify_assembly.py) · [压缩包](../tools/bfe_delivery/mod_zip.py) | [独立交付测试](../tools/bfe_delivery/checks)使用合成 PAC 和临时安装目录 |

## 一次构建如何流转

```text
tools/Invoke-ModPipeline.ps1
  └─ tools/build_support/launch_mod.py
       ├─ mvn compile
       └─ transfer.pipeline.ModPipeline
            ├─ ModPipelinePlan          选择实际起点
            ├─ bhe.BheAssembly          赤緒 → 月詠 → Followup → 蒼
            ├─ bfe.TooruStage           透和交接点
            └─ bfe.BfeStages            Trio → Second → Eight → Neko
                 ├─ BfeBatchBuilder     机体、语音、菜单、程序
                 └─ StageExporter       地狱脚本、行动表
                         ↓
              target/bfe-neko-builds/latest.json
                         ↓
    named.py inspect → 实机抽测 → generate → verify → install
                         ↓
              mod_zip.py → verify_assembly.py
```

- **构建与安装分开。** 构建只生成受管候选。修改文件后直接运行 `verify_assembly.py` 比较的是已有候选和已有安装。要验证源码改动，先重建对应阶段。
- **续跑依赖回执。** 后段缺少前序回执时从较早的阶段补齐。现有回执被修改、路径越界、EXE 摘要不匹配时应先查明原因。每批的 `build.json` 和目录标记记录来源。不得手改标记来消除报错。
- **续接点有边界。** 指定 BHE 角色时仍会构建赤緒。首次从该角色启动会准备前序交接点。修改外部媒体、共享编解码器、公共动作或菜单布局时，使用完整入口。
- **回收有边界。** 受管层验证清单、占用和回执后才回收上一批。独立安装副本、存档、交付回退、尚在使用的测试现场都要分别处理。清空整个 `target` 会把这些内容一起删掉。
- **对照两层内容。** 原生中间 PAC 可以有不同的封装字节。成品先按加载顺序核对所有生效文件，再核对实机使用的 EXE、Config 和四个 MOD 包的完整摘要。只有后一组完全匹配，才能复用那次实机记录。

## 关卡从编辑到运行

```text
表单和地图 ─┐
SFW 脚本  ─┼─ StageEditor → ProjectHistory → StageProject
独立脚本窗 ─┘                         │
                                     ├─ StageExporter ↔ StageImporter
GameLibrary 读取游戏资源 ───────────────┤
                                     └─ HellStageCompiler → 菜单、分派表、关卡脚本
                                         ├─ campaign    原作关卡特例
                                         ├─ camera      开场分镜
                                         └─ ai          行动表与武装引用
```

[HellStage](../src/main/java/com/giga/nexas/stage/model/HellStage.java) 和增援波创建后只读。一次操作使用 [StageEdit](../src/main/java/com/giga/nexas/stage/project/edit/StageEdit.java) 修改当前行。校验通过才提交给历史，失败时保留原工程、选中位置及重做分支。素材加载和缓存由地图视图管理，工程操作本身不需要 JavaFX。

**关号与数组下标要分开。** 追加槽从 1 起，游戏里的 235 对应槽 135，JSON 数组下标为 134，脚本名为 `HellEX135.bin`。原版 100 个位置加上 156 个追加位置用完整个 256 项成绩表。覆盖模式仍用原版槽号。玩家的选人页位置也与实际 MEK 编号不同。

**选择行动表要看关卡。** 普通生存使用 `DEFAULT`，强化关使用 `HELL_EX`，PS2 复刻按槽号、地图、首发和后备登记顺序匹配 `BFE_HELL`。修改原盘招式的对应关系时，改 [weapons.tsv](../src/main/resources/stage/bfe/weapons.tsv)，并用原盘 [CPU 对照](../src/test/java/com/giga/nexas/stage/ai/bfe/Ps2OpponentsTest.java)核查。普通关卡不应因此改变行为。

**v3 战斗数据在最后一批重绑。** 保留透、ゲンハ和两台利维坦已经分配的编号及 voice bank。[输入准备](../tools/bfe_source/README.md#bsdxmechmods-v3)只生成战斗素材，[MechMods](../src/main/java/com/giga/nexas/transfer/bfe2bsdx/mechmods)同步装备位置、双层 CPU、预载与公共动作引用。赤緒沿用 JINKI V2，另处理热量、初始配装和空中长枪爆风。选人、存档与 DLL 都不随外部工程迁入。关卡只改 235，详见[编译与回读](project-deep-dive/bhe-playable-rework/nightmare-bfe-media.md#第-235-关取自哪一关)。

**蒼的武装分开维护。** [weapons](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/weapons) 管理原盘 211 项可见武装和素材绑定。[SouWeaponCatalog](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/weapons/SouWeaponCatalog.java)确定分组和原号顺序，[旧配装迁移](../tools/bfe_delivery/README.md#蒼的旧配装迁移)按武装代码换位。[actions](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/actions) 负责动作协议，[targeting](../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/targeting) 处理锁定和目标登记。雪月和 Flare 各有独立实现。追加动作会改变后续动作号，BHE 阶段的安装顺序只在 `SouRepair` 登记一次。最终 Neko 阶段才开放高编号，并在甲和蒼的动作末尾各追加两招。[协议测试](../src/test/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/SouProtocolFixture.java)复用相同顺序，并把被测武装留给正式入口首次安装。

## 日常修改与验收

在仓库根目录执行。以下命令按改动范围选用。全量组装需要本机原版资源和配套媒体，准备方法见[本地输入清单](../tools/bfe_source/README.md)。

```powershell
# 表单、撤销、脚本和镜头的无游戏回归
./tools/Invoke-BheChecks.ps1 -Test 'StageEditorTest,ProjectHistoryTest,ScriptDraftTest,FormationCameraTest'

# 包依赖、启动参数和交付策略
python -B -m unittest discover -s tools -p test_source_layout.py -v
python -B -m unittest discover -s tools -p test_launch_mod.py -v
python -B -m unittest discover -s tools/bfe_delivery -p test_stage_guide.py -v

# 只改战役或特典批次时，从 Neko 起跑。首次构建或改动公共逻辑时省略 -From
./tools/Invoke-ModPipeline.ps1 -From Neko

# 已安装版和已有构建的独立对照，不会重新构建
python -B tools/bfe_delivery/verify_assembly.py
```

- 更改 UI 后，按[独立桌面功能检查](../tools/desktop_checks/README.md#独立桌面功能检查)验证四个启动器和导入导出。桌面镜像只读取已提交的源码。
- 更改实战逻辑后，按[后台实测说明](../tools/bhe_background_test/README.md#nightmare)选与修改直接相关的几关。测试域分为 [操作计划](../tools/bhe_background_test/plans)、[主机进程](../tools/bhe_background_test/host)、[驱动脚本](../tools/bhe_background_test/driver)、[报告](../tools/bhe_background_test/reports)。使用独立存档、进程静音和后台限载。
- 成品安装到 `target/bhe-user-playable/game`。六件 ZIP 位于 `target/BHE_BFE_Mod.zip`，本地说明单独放置。回退需保留 `target/bfe-second-tmp/named-delivery/<批次>/candidate.json` 及相邻的 `rollback`。
