# Tests / Workflow Playbook

本文件面向需要跑测试或调试数据流水线的 AGENT，配合仓库根目录的 `AGENT.md` 一起阅读。

---

## 执行入口

项目采用 JUnit 5。Maven 默认 includes 只点选部分测试，部分旧测试会在 `src/main/resources` 写入或清理数据。选择具体类或方法前请确认其输入和输出。CSV／JSON 补丁沿用已有测试流程。

| 任务 | 建议入口与依赖 |
| --- | --- |
| 完整构建 | [Invoke-ModPipeline.ps1](../../../tools/Invoke-ModPipeline.ps1) → [ModPipeline](../../main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java)，读取已准备的原版、外部素材与动作 |
| 验收已有成品 | 加 `-VerifyInstalled`，或单独运行 `python -B tools/bfe_delivery/verify_assembly.py`，需要已安装命名版与受管 Neko 结果 |
| 指定测试 | [Invoke-BheChecks.ps1](../../../tools/Invoke-BheChecks.ps1) 的 `-Test` 接受逗号分隔的类名和 `Class#method`，`-Heap` 控制测试 JVM 堆 |
| BHE 局部改动 | `BheAssetWorkspaceTest,LayeredAssetDeliveryTest,ImportStaticAssetsStepBheOutputTest` |
| 交接和回收 | `ModPipelinePlanTest,BheActorTest,BheCheckpointTest,BatchHandoffTest,BuildReceiptTest,InventoryDigestsTest,ManagedPlayableBuildTest` |
| 原生 PAC 与解压验证 | `PacUtilExecutionTest,PacDeliveryVerifierTest` |
| 完成五段后 | `EightPlayerIntegrationTest,GenhaV2MediaTest,MenuOutlinesTest,NamedModPacksTest,AkaoEnhancementTest,AppendedRosterTest,LeviathanBossTest,QuickExitPluginTest` |
| 桌面窗口与打包 | 见[独立桌面流程](../../../tools/desktop_checks/README.md)和[定向回归清单](../resources/desktop-v1.5.0/checks.json)。使用隔离偏好和临时目录，`NEXAS_WORKSPACE_FULL_SPM=1` 启用完整 SPM 样本。 |
| 追加地狱关卡、AI 与关卡工坊 | `HellStageCompilerTest,FormationCameraTest,OverdriveTest,HellPilotAiTest,Ps2OpponentsTest,CampaignProfilesTest,StageEditorTest,ProjectHistoryTest,StageEditTest,StudioTest`，实机范围与原生菜单见[Stage Studio](../../../docs/stage-studio.md) |
| 游戏内动作验收 | [后台测试说明](../../../tools/bhe_background_test/README.md)，使用隔离存档和受管进程 |

角色流水线沿用 V2 → 月詠 → Followup → 透 → Trio → Second → Eight → Neko 的顺序。完整发行回执位于 `target/bfe-{playable,trio,second,eight,neko}-builds/latest.json`。单机体、单资源编辑和调试输出见[交付手册](../../../tools/bfe_delivery/README.md)。桌面 JAR 不含测试调度器。

---

## BSDX 套件
| 类 | 关键测试 | 输出目录 | 备注 |
| --- | --- | --- | --- |
| `com.giga.nexas.bsdx.TestDat` | `testGenerateDatJsonFiles` → `testGenerateDatFilesByJson` → `testDatParseGenerateBinaryConsistency` | `datBsdxJson`, `datBsdxGenerated`, `datBsdxCsvGenerated` | 排序由 `@Order` 控制。Consistency 成功后会🧹清空 JSON/Generated 目录。若要跑 `testToCsv`/`testCsvPatchToJson`，请在 Consistency 之前手动调用。 |
| `TestBin` / `TestGrp` / `TestMek` / `TestSpm` / `TestWaz` | 解析 → 回写 → 二进制比对 | `binBsdxJson`, `grpBsdxGenerated`, … | 无自动清理。`.bin` 测试会自动跳过 `__GLOBAL.bin`。运行命令示例：`mvn "-Dtest=com.giga.nexas.bsdx.TestBin#testGenerateBinJsonFiles" test`。 |
| `bsdx.tmp.*` | 手动实验（编辑器草稿） | - | 这些类不会被常规流程引用，如需参考请确认其副作用。 |

---

## BHE、BFE 与 JINKI

- BHE 的 `TestDat`、`TestGrp`、`TestMek`、`TestSpm`、`TestWaz` 和 `TestMapData` 覆盖不同资源流程。服务注册和桌面可用操作见[格式边界](../../../docs/workspace.md)。
- BFE 使用 `BfeEngineTest`、`BfeRoundTripTest`、`BfeMediaTest` 和 `BfeTrioSpriteTest`。依赖本机原盘和已提取资源的用例，按[素材指南](../../../tools/bfe_source/README.md)准备。
- JINKI 的独立格式测试位于 `com.giga.nexas.jinki`。`TestJinki2BsdxPipelineV2FinalParity` 核对同一原版基线及赤緒获准的差异。
- 部分测试数据来自 `src/main/resources/game/<engine>`，环境专用媒体和 BFE 样本不会随普通克隆自动齐备。

## CLARIAS 套件
| 类 | 说明 |
| --- | --- |
| `com.giga.nexas.clarias.TestDat` | 逻辑与 BSDX `TestDat` 完全一致，目录为 `datClariasJson` / `datClariasGenerated` / `datClariasCsvGenerated`。 | 
| `com.giga.nexas.clarias.TestMek` | 目录为 `mekClariasJson` / `mekClariasGenerated`。当前仓库内 `game/clarias/mek` 真实样本已可完成 parse → JSON → generate → binary consistency。 |
| `com.giga.nexas.clarias.TestGrp` | 真实 GRP 样本和各分组读写，校准范围按文件区分。 |
| `com.giga.nexas.clarias.TestWaz` | WAZ 服务层测试。桌面目录扫描的扩展名集合另行配置。 |

部分 DAT 后缀文件实际为视频，不能按通用列结构解析。了解各测试生成和清理路径后再执行。CLARIAS 的实现和待校准项见[格式路线图](../../main/java/com/giga/nexas/dto/clarias/README.md)。

## 组合移植与旧实验

- [TestModPipeline](com/giga/nexas/bhe2bsdx/byJinki/TestModPipeline.java) 保留原命令，委托给[主源码中的组装入口](../../main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java)。单独检查 BHE 十人构建可用 `TestBheByJinkiRunner#testRunNineCharacterRework`。名称中的九人指重做范围，保留蒼。
- `TestBfeByBheRunner#testRunBfeByBhe` 产出包含 BHE 的透阶段，`TestBfeTrioRunner` 读取前序回执生成各批资源。`-From` 负责补齐缺失前序。变更共享配置或外部媒体后优先完整重建。
- `TestJinki2BsdxRunner` 和 `TransferTest` 保留早期单角色或独立批量实验。它们的输出和索引不可用来判定现行组合包，参见[入口对照](com/giga/nexas/bhe2bsdx/README.md)。
---

## 运行技巧
1. 单测例子为 `./tools/Invoke-BheChecks.ps1 -Test 'ModPipelinePlanTest'`。测试临时目录和 Maven 依赖缓存由脚本设置。
2. 写同一组资源的任务按依赖串行执行。清单计算内部的并行读取不会改变角色顺序。
3. 大样本使用 `-Heap 6g` 等明确的测试堆配置。先分辨格式，再调整内存。
4. 保留手动编辑内容、原版、可玩包和待验证候选。受管目录会核对用途与内容后回收旧批次。
5. 受管构建根必须在本仓库的 `target` 下，不能用目录链接把它指向别处。

---

## 故障排查速记
| 症状 | 排查步骤                                                                     |
| --- |--------------------------------------------------------------------------|
| `extensionName missing` | 检查字段和文件名。BFE 的 DAT 还按文件名分派。 |
| `Unsupported file type` | 依次核对引擎后缀、扫描器、适配器和服务注册。 |
| `OutOfMemoryError` | 先排除伪装成 DAT 的视频，再确认实际运行测试的 JVM 堆。 |
| Consistency 测试没有比较任何文件 | 检查 JSON/Generated 目录是否为空（可能被上一次成功运行清空）                                   |

---

维护规则：新增测试或更改输出目录时，请同步更新本文件，让每位 AGENT 能准确了解应该怎么跑、会产出什么、有哪些坑。

## BHE九角色改造定向回归（2026-10-27）

- 九角色构建入口为`tools/Invoke-BheChecks.ps1 -Test "TestBheByJinkiRunner#testRunNineCharacterRework"`：Maven缓存、JVM临时目录和构建输出均在仓库内。`bhe.playableBuildRoot`覆盖值也只接受本仓库target子目录；外部目录在写入前拒绝。保留Sou阶段且只最终封包，中间JINKI V2封包关闭。成功验证新receipt后清旧受管理run；活动/准备中的case、使用锁、未知文件或不完整失败现场会阻断删除和后续堆积。2026-11-03用户已允许仓库内构建、测试和实机验收；禁止仓库外写删及上传二进制，实际验证范围见`docs/project-deep-dive/bhe-playable-rework/resumed-validation-20261103.md`。
- 玩法定向测试包含`FrejaCustomizerTest,YuriCustomizerTest,CharacterWeaponVariantsTest,NagiVariantTest,KatouVariantTest,MisakiVariantTest,NaotoVariantTest,PlayableWeaponLoadoutsTest`，均使用原版只读输入/内存或JUnit临时输出。必须显式`-Dtest`串行运行，禁止默认资源套件。
- `MotokiFlightBombVariantTest`补充真实回环、四条SkillSuffix入口、类型0端点插值、原数据保全及漂移零写；局部运动模型仍不能代替引擎碰撞／命中。整链与固定靶投弹／接地证据见`motoki-flight-runtime-20261029.md`，跨武装及中断仍单独验收。
- `BheChannelZeroCounterRecoveryTest,CommonChangeRedirectTest,RebindWazSourceIsolationTest,NativeErrorHandlerPreservationTest`覆盖共通计数、公共跳转、源隔离和原生异常链；不把active channel0恢复宣称为四通道等价。
- 实机准备/启动和原存档保护见`docs/project-deep-dive/bhe-playable-rework/runtime-harness.md`。每次用新case，保留文本现场和锁；进程及guard确认结束后只清理哈希仍一致且原件仍在的game输入副本，改变/新增文件保留。外部写入和native-driver诊断模式被拒绝；不运行会修改WER/吞异常的旧试跑脚本。
- 训练Replay输入夹具为`python tools/bhe_replay_input_fixture.py inspect --template <录像>`及`create --template <录像> --out <新录像> --input-json <时序JSON>`；模板须由当前角色正常UI保存，输出不得已存在。该工具不直接出招；通过游戏正常载入／播放并读取真实取消／受击链后，才能记录跨武装连段，见`replay-validation-20261029.md`。
- `MekaPreloadBudgetTest,ImportStaticAssetsStepBheOutputTest`验证103／104／114行费用输出、继承前缀保全及坏表拒绝；`MekaLoaderCapacityTest,MekaLoaderPatchApplicationTest,NativeErrorHandlerPreservationTest`使用与runner相同的`ida-reverse/BaldrSky.exe`基线。静态费用权重验证不能代替原生调度实测。

## Sou Boost Procter定向回归（2026-11-05）

- `SouBoostProcterDashContinuationTest`覆盖各等级独立私有图、实际映射／source-slice内双名定位、原公共前缀和既有Cool Gain保全、三值条件及原时限、动态尾部／幂等、漂移零发布与两次真实二进制回环。纯DX fixture宿主fallback不能套实机组号；先核源slice与完整双名再定位同宿主里的重复英文名。与其余六类Sou共52项回归串行运行，源码GREEN不代表122横向攻击已实机通过。

## Sou Cool Gain回收定向回归（2026-11-05）

- `SouCoolGainReturnProtocolTest`使用真实源输入，覆盖三体完整安装、预算保全、父阶段快照及父NULL优先、公共／私有节点身份隔离、动态尾部／三caller、旧两体／漂移拒绝与两次二进制回环；另核原版Bomb23的slot40字节语法、源冷却量-100 raw和原3f发射频率。只写仓库内JUnit临时目录；与Boost／Human／CursedBlade／Snow／Flare／SouCustomizer串行回归并保留其整图断言。触发差异及实际热量验收边界见`docs/project-deep-dive/bhe-playable-rework/cool-gain-heat-20261105.md`。

## BHE条件与方向图片定向回归（2026-11-05）

- `ActionWazaReferenceRebindTest`覆盖真实Sou／Nagi条件、非identity映射、私有组晚分配、源隔离、原DX前缀／尾段边界及两次真实二进制回环。`rebindSourceCopy`只接受新建源副本，重复输出必须从共享未改基线重新复制。
- `SpmDirectionalImageDeliveryTest`覆盖原生旋转／镜像方向页、负基址的最终页过滤、三处collector与validator、Heat Procter真实供体交付；缺图片仍为nonfatal审计，缺必需SE的独立失败合同不变。通过`tools/Invoke-BheChecks.ps1 -Test "ActionWazaReferenceRebindTest,SpmDirectionalImageDeliveryTest,OutputBheCommonProjectileResourcesStepTest,LayeredAssetDeliveryTest"`串行运行，产物只在仓库target。
- 这些测试不代表Sou123已实机修复；case07/08崩溃、旧包130项菜单闭环和剩余验收范围见`docs/project-deep-dive/bhe-playable-rework/sou-menu-validation-20261105.md`。

## BHE流水线定向回归（2026-10-08）

- `mvn -q "-Dtest=SouCustomizerTest" test`验证等级Material切片、过滤/AI索引、幂等、真实Sou二进制回环及其余九角色单条布局。生成文件仅写`@TempDir`。
- 本轮测试必须显式指定类，不运行会写出/清理JSON输入的默认资源套件。逐项根因和验证记录见`docs/project-deep-dive/pipeline-fixes/`。
- `mvn -q "-Dtest=LayeredAssetDeliveryTest,ImportStaticAssetsStepBheOutputTest,RebindMekStepBheResourceRebindTest,AuxConsumerRebindTest,MisakiCustomizerTest,SouCustomizerTest" test`覆盖本轮回归，使用临时目录进行真实资源回环与PAC解包内容验证。LayeredAssetDeliveryTest还覆盖两Importer、公共SPM输出、未用imageData条目以及实际引用图片缺失时继续处理/封包；缺图仅审计，结构损坏等错误单独检查。不能用单测通过宣称实机或整链通过。
- `BheMapResourceConflictTransactionTest`以临时目录中的两个有效SPM验证prepare同批冲突后地图／MapGroup／资源均零提交、既有内容保全且manifest只计一次；与`BheMapResourceMaterializerTest,BheMapOutputConflictPolicyTest,BheMapOutputResourceReferenceConsistencyTest`显式串行运行。完整媒体根通过`-Dbhe.staticResourceRoot`指定，不运行默认资源套件。
