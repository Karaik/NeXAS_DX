# AGENT 指南

> **唯一硬性规范**：所有文件保持 UTF-8（无 BOM）编码 + CRLF 换行。

> **分支约束**：所有修改直接在 `develop` 上完成，不创建或保留 `codex/` 分支，不为本仓库另建开发工作树。

---

## 入口与职责

- 桌面端从 [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) 启动，提供 Workspace 和按需载入的 Hell Script。各引擎分支、GUI 可见格式和服务层差异见[桌面说明](docs/workspace.md)。
- 关卡工坊从 [StageStudioApplication](src/main/java/com/giga/nexas/stage/studio/StageStudioApplication.java) 独立启动。工程和撤销在 `stage/project`，JavaFX 在 `stage/studio`，原生脚本和战术在 `stage/compiler`、`stage/ai`。用法见[Stage Studio](docs/stage-studio.md)。
- 组合移植用 [Invoke-ModPipeline.ps1](tools/Invoke-ModPipeline.ps1)。[ModPipeline](src/main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java) 在主源码内执行组装。职责和验收见[维护导航](docs/mod-architecture.md)及[构建说明](tools/bfe_delivery/README.md)。
- 直接在 `develop` 提交。仅在用户明确要求 push 时推送。不要把本机游戏、临时构建、截图副本或未授权的已有修改带入提交。
- [文档索引](docs/README.md)区分现行入口、格式笔记、实测证据和旧实验。按日期记录的路径、哈希和未完成项对应那次运行。

---

## 关键目录对照
| 路径 | 用途 |
| --- | --- |
| `MainApplication` / `resources/fxml/MainView.fxml` | JavaFX 入口与主界面，原生关卡面板在 `HellView.fxml` |
| [桌面验收与发布](tools/desktop_checks/README.md) | 已提交源码镜像、独立桌面功能检查、截图、实测数据和 ZIP 校验 |
| `controller/*` | 各种 GUI 控制器（文件选择、树/卡片、按钮、拖拽、设置等） |
| `controller/model/*` | `WorkspaceState`、树节点描述、类别/动作枚举 |
| `controller/support/DirectoryScanner` | 基于 `EngineType` 扩展集合扫描目录，输出 `WorkspaceCategory` |
| [dto](src/main/java/com/giga/nexas/dto/AGENT.md) | BSDX、BHE、BFE、CLARIAS、KINGDOM 的数据结构和编解码器 |
| `service/*BinService` | 各自注册格式，BFE 对部分文件按名称分派 |
| `service/engine/adapter` | Workspace 与引擎服务的桥接层 |
| `io/BinaryReader`、`io/BinaryWriter`、`util/ParserUtil` | 二进制读写和 DAT 列类型 |
| `transfer/jinki2bsdx/v2` | 赤緒基线、索引重绑、菜单与 EXE 适配 |
| `transfer/bhe2bsdx/meka` | 月詠、Followup、角色定制、素材继承和校验 |
| `transfer/bfe2bsdx` | 透和后续四批十二台机体的资源装配，含双页选机和早期退场 |
| `src/main/java/com/giga/nexas/transfer/pipeline` | 跨角色次序、续接点、清单、回收、局部变更校验 |
| `tools/bfe_delivery`、`tools/bfe_source`、`tools/bhe_background_test` | 单份 05 候选、输入准备与后台实机测试 |
| [协议笔记](docs/protocol-notes/index.md) | 组号、组内编号、素材容量和缺图语义 |
| `src/main/resources/game/<engine>` | 格式样本。BFE 和外部媒体需要按本地素材指南准备 |

---

## GUI 运行链
1. **目录与偏好**：`FilePickerController` 负责目录选择、`Preferences` 读写以及触发 `DirectoryScanner`。
2. **树 + 卡片联动**：`ModeTreeController` 与 `BranchGridController` 共享 `WorkspaceState`，双击文件等同于点击 “Run selected”。
3. **批处理调度**：`ActionButtonController` 根据 `state.engineType` 调用 `BinaryEngineFactory#create(engine)`，既支持单文件也支持 Category / Run All 批量执行，进度条与状态栏同步更新。
4. **格式分派**在适配器中进行。保留 JSON 的 `extensionName`，BFE 同后缀文件还需保留原名。
5. **输出目录**可能沿用输入。同目录已有同名目标时，转换结果进入 `parsed/` 或 `generated/`。锁定后输出框不可编辑。原生关卡使用 `mod/` 覆盖层，独立 BIN 窗口直接写入选中的脚本。

### 扩增格式/引擎的必走步骤
1. 在目标引擎的 `dto/<engine>/<format>` 下定义 DTO。
2. 实现 Parser / Generator，并在 `<Engine>BinService` 的构造器中注册。
3. `MainConst` 里为新扩展定义常量，`EngineType` 的 `parseExtensions`/`generateExtensions` 里补充该扩展，`BinaryEngineAdapter#mapPayload` 内增加 JSON → DTO 的分支。
4. 若 GUI 需要操作该格式，确保 DirectoryScanner 能识别扩展，并在测试中覆盖该流程。
5. 更新本指南与 `src/test/java/AGENT.md`，避免下一位 AGENT 误解。

---

## 测试与数据流水线

[测试手册](src/test/java/AGENT.md)记录各套件的副作用。运行仓库内的 PowerShell 脚本时，从项目根目录启动。

| 操作 | 命令 | 范围 |
| --- | --- | --- |
| 定向回归 | `./tools/Invoke-BheChecks.ps1 -Test 'LayeredAssetDeliveryTest,BheAssetWorkspaceTest'` | 资源分层、缺图与串行目录 |
| 完整重建 | `./tools/Invoke-ModPipeline.ps1` | JINKI V2 → BHE 十台 → 透 → Trio → Second → Eight → Neko |
| 对照已安装版 | `./tools/Invoke-ModPipeline.ps1 -VerifyInstalled` | 重新构建并比较 EXE、有效成员、独立声组和现有六件 ZIP |
| 从角色或批次续跑 | `./tools/Invoke-ModPipeline.ps1 -From Sou` | 前序结果缺失时重建。公共输入、外部媒体变更用完整入口 |
| 局部试改 | `./tools/Invoke-ModPipeline.ps1 -Actor Tsukuyomi` | 导出 edit 目录。修改后加 `-PackEdited` 生成候选 |
| 单资源试改 | `./tools/Invoke-ModPipeline.ps1 -Asset ayane_000_0001.png` | 已挂载的 PNG、OGG 或 WAV。修改后加 `-PackEdited` |

受管构建写在 `target` 下。完整和局部入口都不会自动替换试玩包。历史资源测试仍可能写入或清理 `src/main/resources` 下的 JSON、CSV 和生成文件。先读测试实现，按需点选，避免运行无关套件。

---

## 常见坑位
1. **编码**：UTF-8（无 BOM）+ CRLF 是强约束，尤其是 `resources` 下的 JSON（供测试 diff 使用）。
2. **`extensionName`**：所有生成流程都会读取 DTO 的 `extensionName`，新增字段或序列化定制时不要遗漏该属性。
3. **默认 charset**：Reader/Writer 与 GUI 状态都默认 `windows-31j`，手动覆盖时必须同步更新 `WorkspaceState.charset`。
4. **测试顺序**：`TestDat` 依赖 `@Order`；若想使用 CSV patch，需要在 Consistency 测试前运行 `testToCsv` 和 `testCsvPatchToJson`。
5. CLARIAS 中后缀为 DAT 的视频不能按普通表格解析。先确认样本类型，保留原件。
6. 新增格式后要同步检查服务注册、适配器、`EngineType` 和目录扫描。BFE 还要验证文件名匹配。
7. 大型媒体与原盘保留在本地。`target` 中可能同时存在构建、试玩目录和用户编辑内容，避免用 `mvn clean` 清理这些数据。

---

## 常用命令
```powershell
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile
./tools/Invoke-BheChecks.ps1 -Test 'BfeEngineTest,ModPipelinePlanTest'
./tools/Invoke-BheChecks.ps1 -Test 'TestJinki2BsdxPipelineV2FinalParity' -Heap 6g
```

桌面运行入口及 Windows 发行包配置见[中文首页](README_zh.md)。下方保留各日期的专项记录。九角色入口只构建到 BHE，联合交付使用上面的完整命令。

---

如需了解具体测试目录、生成文件及额外注意事项，请务必阅读 [`src/test/java/AGENT.md`](src/test/java/AGENT.md)。新增或修改流程后，同步更新两个 AGENT 文件，保证下一位同学能「一眼上手」。

### BHE九角色可玩改造（2026-10-27）

- 九角色构建入口为`TestBheByJinkiRunner#testRunNineCharacterRework`，只排除Sou的角色重做，保留原有Sou构建阶段及ID113，复用JINKI V2→Tsukuyomi→Followup。输入EXE使用只读`ida-reverse/BaldrSky.exe`（713cf…）；`bsdx_game`仅作运行资源目录，其2f8c…EXE带有会使预览视野异常的旧宽屏补丁。入口在首段process前校验完整基线hash，并在完成时核源未变；构建应使用`tools/Invoke-BheChecks.ps1`设置仓库内JVM临时目录与依赖缓存；`bhe.playableBuildRoot`仅接受本仓库`target`内路径。新产物验证成功后清理旧受管理产物，未标记或未知目录保留并警告；受管产物的活动消费者、清单变化、待清理状态或无法确认的失败现场会阻断清理和后续堆积；receipt仍记录实际源EXE路径及起始hash。
- 角色逻辑仍在现有Customizer；复制变体使用已重绑的本角色MEK/WAZ及独立Material，实际玩家武装号不得超过152。定制后再次补齐Material容量并同步WazaGroup技能数。
- 两个BHE静态输出器对九个重做角色从最终MEK按身份构造14槽初始装备，Sou保留旧默认行，继承行独立复制；普通武装、FC与initializer不能混槽。
- Motoki新投弹使用单block路由＋私有四block执行技能；TURN/INPUT参数先经SkillSuffix映射，新执行图独立建立四入口，不能只追加phase而继承单入口。多帧CEventVal的绝对恒100必须起终点均100，不能误把末值当作全程值；原技能和公共弹体不改。
- `build.json`记录EXE/PAC身份且初始`runtimeValidated=false`；封包字节一致与Java测试不代表实机通过。隔离试跑仅写固定`target/bhe-playable-runtime`，临时目录在case内，确认退出后只清理仍与原输入一致的game副本。正式代码不得写入target；需要长期保留的测试资料使用`src/test`，不提交二进制。游戏效果及说明书验收独立记录。
- 连段输入可用游戏原生训练Replay验收；`tools/bhe_replay_input_fixture.py`仅从当前角色正常UI保存的模板生成新录像，保留前两块，只替换普通按钮输入块，不覆盖旧文件。先经正常载入／播放，再核不同武装START、同一目标控制、热量与收尾；格式通过不能代替玩法通过，操作证据见`replay-validation-20261029.md`。
- 两个BHE静态输出器通过`MekaPreloadBudget`补齐`BQMekaMemory.dat`至最终MekaGroup行数；优先保留继承表的schema及全部行，只在本轮目录追加新ID。100M是显式调度权重，不是精确内存；原生force/release/queue与关卡推进仍须实机验收。

### Sou Boost Procter冲刺持续适配（2026-11-05）

- `SouBoostProcterDashContinuationFixer`按actual common plan定位本体／子体宿主及原源slice，支持Tama03／Tama04继承与Tama05／Laser fallback。三个等级各追加自己的私有本体，仅去除P1误译的END-OR，保留正确NOT-AND、149f上限、P2 40f及各级发射数据；玩家武装数量不增加。源码／测试／实机边界见`docs/project-deep-dive/bhe-playable-rework/boost-procter-dash-20261105.md`。

### Sou Cool Gain回收适配（2026-11-05）

- `SouCoolGainReturnProtocolFixer`在Tama05动态尾部添加本体／冰片／冷却三个深复制私有图，三等级caller改指私有本体，公共源图不改。本体保留channel0预算和原减耗／退场，P1原冷却发射边改指私有冷却体；冷却体以原生slot40单次0f事件向root减100 raw，金额和3f发射频率保留，触发为实体生效而非BHE自机命中确认。三体必须完整安装，旧两体不静默迁移。冰片先判direct parent NULL，再比较父阶段快照／预算耗尽，沿原P7收尾。完整依据与实机边界见`docs/project-deep-dive/bhe-playable-rework/cool-gain-return-20261105.md`及`cool-gain-heat-20261105.md`；源码测试不代替实际热量验收。

### BHE条件引用与方向图片交付（2026-11-05）

- `BheActionWazaReferenceRebinder`只消费重编译后条件里的`OBJECT3/ACTION_WAZA`组／技能参数；私有图使用实际分配映射，公共图在独立输出副本中只处理登记的BHE追加区间。累计私有映射不得反写共享源，不改原DX前缀或未登记尾段，也不以强制计时结束代替原驻留条件。
- 四处图片收集／验收入口统一使用`SpmAnimationPages`枚举原生方向和镜像实际可达页；保留整数除法行为（16方向可达17页）。原始负页须先参与方向计算，最终负页才不收图；结构越界独立拒绝，图片缺失继续仅审计，有真实供体才交付。

### BHE多角色流水线修复（2026-10-08）

- 实施计划与逐项笔记位于`docs/project-deep-dive/pipeline-fixes/`及`docs/superpowers/plans/2026-10-07-bhe-pipeline-fixes.md`。
- Sou武装过滤和Lv3选择必须同步其Material切片与AI索引；三等级源尾表不能原样用于非KOU目标。容量判断依据实际武装消费者，不能只以MEK文件条目数断言153边界。
- 验证只运行明确指定的测试；真实二进制回环使用临时输出，原版资源及共享JSON输入保持只读。
- 静态交付按原版、继承成果和当前覆盖解析资源；`bsdxStaticAssetRoot`仅提供平铺原版媒体，不提供索引表。双Import/Pack验收最终字节，PAC真实解包一致后才报告成功。SPM声明/静态动画引用的图片未找到时仅记`unresolvedImageReferences`，不能当作必需依赖阻断流水线；不制造占位图，保留原图名引用。实际有供体的新图片正常复制，原版继承图片无需重复打包。
- 地图资源prepare阶段的同目标异内容冲突必须在整个地图／MapGroup／资源事务提交前阻断；不能只检查已去重pending与磁盘的冲突。manifest分别累加输出与资源冲突，同一冲突不能重复计数。
