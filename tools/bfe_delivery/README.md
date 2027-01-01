# BFE 本地试玩交付

[文档索引](../../docs/README.md) · [代码与测试分工](../../src/test/java/com/giga/nexas/bhe2bsdx/README.md) · [玩家指南](../../docs/project-deep-dive/bhe-playable-rework/玩家指南.md)

从源码重建需要 PowerShell、Maven、JDK 17 和本地素材。交付脚本使用 Python，本文以 PowerShell 7 与 Python 3.13 的命令为例。单机体验收也调用主源码的 Java 入口。PNG 检查使用 Pillow，OGG／WAV 检查使用 FFmpeg。

## 选择运行范围

[维护导航](../../docs/mod-architecture.md)列出每类修改的入口。正式构建经 [launch_mod.py](../build_support/launch_mod.py) 运行 Maven 的 `compile`，随后直接调用 [ModPipeline](../../src/main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java)。运行时只加载主源码和[桌面工具共用的依赖](../build_support/java_runtime.py)。旧版 JUnit 命令仍可用于定向验证。缓存齐全时，组装命令可以加 `-Offline`。

在仓库根目录用 PowerShell 运行 [Invoke-ModPipeline.ps1](../Invoke-ModPipeline.ps1)。它使用本地素材库和仓库内 Maven 缓存，保留独立构建入口。以下命令只生成或检查候选结果，不替换试玩目录、存档或分享 ZIP。参见[PS2 复刻版整链对照](../../docs/project-deep-dive/bhe-playable-rework/nightmare-runtime.md#ps2-复刻版交付与回归)和[此前的耗时优化](../../docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)。

| 修改范围 | 命令 |
| --- | --- |
| 首次构建、修改公共代码或更换原版素材 | `./tools/Invoke-ModPipeline.ps1` |
| 验证本次重构能否重现已安装版本 | `./tools/Invoke-ModPipeline.ps1 -VerifyInstalled` |
| 修改 BHE 角色的定制代码，例如蒼 | `./tools/Invoke-ModPipeline.ps1 -From Sou` |
| 从上次蒼的成品接入透 | `./tools/Invoke-ModPipeline.ps1 -From Tooru` |
| 从 BFE 某批继续 | `./tools/Invoke-ModPipeline.ps1 -From Trio`、`-From Second`、`-From Eight` 或 `-From Neko` |
| 强制重建四名 PS2 特典角色素材 | `./tools/Invoke-ModPipeline.ps1 -From Neko -RebuildAssets`。仍会拒绝覆盖手改的缓存。 |
| 仅核对已有完整构建 | `python -B tools/bfe_delivery/verify_assembly.py` |

选择起点时，以最早受影响的角色或公共表为准。JINKI V2 后依次为 Tsukuyomi、Yuri、Freja、Nagi、Misaki、Naoto、Katou、Wilhelm、Motoki、Sou，再接 Tooru、Trio、Second、Eight、Neko。每步都记录执行时间。同一次构建的 BHE 角色在新建的资源目录内按顺序叠加，保留两次资源验收。独立移植仍使用独立输出目录。

指定 BHE 角色时仍会运行 JINKI V2。首次指定 Yuri 至 Sou 中的一名角色会在进入该角色前建立一份 `resume.zip`，下次选择同一起点即可复用。续接点保存前序资源、EXE、语音和公共动作索引、菜单与验收范围。它只存在于受管批次内，下一次成功构建会回收上次批次。切换角色、代码或仓库内上游输入不匹配时会重建前缀。更换外部媒体库或公共输入后用默认入口完整构建。指定后段 BFE 批次时复用之前的构建回执，缺少前序批次会自动补齐。已有但损坏的回执会报错。

透、Trio 和 Second 的动作源文件有变更时，先按照[动作构建顺序](../bfe_source/README.md#构建顺序)重新生成涉及的动作表。Eight 从原盘重建两台利维坦，Neko 校验或重建四名 PS2 特典角色的专用缓存。缓存键包含实际使用的光盘资源包、模型、转换脚本、Java 编解码器字节码与依赖、媒体工具及音效输入。改动界面不会使这批素材失效。转换时锁定本轮缓存，核对输入没有漂移后才替换。最后一段同时生成 127 ID 的 EXE、角色资源和关卡输入。

`-VerifyInstalled` 按实际加载顺序，对照新构建的全量 03、累计 05 与已安装分层包的全部有效成员，逐个核对名称和解压后的字节。它同时核对 EXE、已安装配置、透的两个独立声组及现有六件 ZIP。需要改变游戏内容时可省去这个开关。封包本身始终要通过逐项解压比对。

## 关卡版交付

图形界面的操作见[编号 37–39 导出与安装](../../docs/stage-studio.md#导出与安装)。使用 [SFW 纯文字模式](../../docs/sfw.md) 时先应用脚本草稿，再点 **49 Export Pack**。两种视图共用同一导出流程。试玩目录根部的 `使用说明.md` 通过相对路径引用仓库里的指示图。分享 ZIP 只保留六个游戏文件。

[Stage Studio](../../docs/stage-studio.md) 从已连接的组合版导出一份完整 05。先确认配套的 EXE 与五份 PAC 都在。新版必须用同一批次的 514 项地图统计、四个付费扩张、NIGHTMARE 专用 CPU 和曲目表。只把新版 05 放到旧 EXE 旁会让地图统计越界。启动前备份整个 `GIGA/BALDRSKY_DIVEX/Save`，旧版程序不能直接读取新版写回的 514 项配置，读取失败时还可能重写配置。回退须先关游戏、保存新版进度，恢复旧文件和完整的旧 Save 目录，再启动旧程序。

**NIGHTMARE 构建**使用 [nightmare.json](../../src/main/resources/stage/nightmare.json)。受管目录名沿用 `neko/overdrive`，检查内容时请看清单。156 个 `HellEXnnn.bin`、`Hell.bin`、`HellConfig.dat` 和 52 个含关卡 AI 的 MEK 共 210 份。52 台包含 20 台原有强化机、4 台 PS2 特典和 28 台 DX 原生机。普通生存使用各自的 `DEFAULT`。PS2 复刻关只在对应的十台机体上追加 `BFE_HELL`。第 235 关的 v3 编排让憐和透使用导入的 `DEFAULT`，日和仍用 `BFE_HELL`。其余四个复刻关沿用原盘 AI。原版 100 行、剧情变体预览编号、脚本入口、音频循环与五张 BFE 地图会在交付前分别校验。

[旧示例 OVERDRIVE](../../src/main/resources/stage/overdrive.json) 有 52 份关卡文件和 20 个带 `HELL_EX` 的 MEK。以下 `hell.py prepare` 适用于已安装匹配资源后的关卡层更新。首次装入地图、曲目、普通生存和 EXE 扩张时要走整个组合构建。用 `$assets` 指向平铺的关卡编译输出，`$pac` 指向同批次的完整 `05ModBfe.pac`。首次引入 BHE 地图物件时提供 `--bhe-resources`，后续只改关卡可以省略。

保留原版 100 关时，追加序号从 1 连续到最多 156。超过第 139 关必须使用配套 EXE。第 140～256 关的合计成绩从每台机体保存的两组 256 项计数汇总。覆盖模式仍限原版前 100 关。

```powershell
$project = 'src/main/resources/stage/nightmare.json'
$build = python -B tools/bfe_delivery/hell.py prepare --assets $assets --pac $pac --project $project --bhe-resources 'D:/BDY/NeXAS_Resources/bhe_resources'
$run = Split-Path $build -Parent
python -B tools/bfe_delivery/named.py inspect --build $build
```

正式验收时按[实机流程](../bhe_background_test/README.md#nightmare)取得这份 05 的对应记录，随后使用下文的 `named.py generate`、`verify`、`install` 和六件 ZIP 导出步骤。分享包中不添加 README、说明、截图或工程文件。

已安装关卡的本地数值更新明确不进行实机测试时，使用 `named.py generate --build $build --guide $guide --evidence $project --no-runtime`。此时项目必须与关卡编译回执的源工程一致，安装回执将写入 `runtime: not-run`，清空本次运行用例，不继承旧包的通过记录。

同一套 Neko 机体和关卡仅调整甲、蒼的动作表，交给玩家自行实测时，可用相同的 `--no-runtime` 参数，传入[本地武装核对清单](../../src/test/resources/bhe-runtime-evidence-nightmare/true-strikes-timed.json)作为 `--evidence`。每次以 `publish.jsonbytes` 写出对应构建号、前一版构建号、程序与合成 05 的 SHA-256 及实际变动的动作表散列。成员集合、关卡和 AI 必须相同，动作表只允许 `kou.waz`、`sou.waz`。清单与文件不符会拒绝安装。实机交付仍用 `--case`。

### BHE 地图读取

[BheArenaAssets](../../src/main/java/com/giga/nexas/transfer/bfe2bsdx/campaign/BheArenaAssets.java) 处理 137 条导入地图记录。按当前 SeGroup 实际宽度给原有 55 段补空槽至 82，保留原始精灵、音效和声组数据。选择器提供 114 张 BHE 地图，包含 506 和 507 两张地狱之门。506 的四处安防装置使用 DX 内已有的对应物件。地图文件中的外部路径需重绑到实际挂载的资源名。

原生读取 PNG 时不支持再次套用 PAC 外层 zlib。即使离线解压结果一致，运行时也可能拿不到贴图。增量封包和地图交付会检查这些 PNG 的存储方式。普通 SPM 中未被本次地图使用的历史缺图记录继续按原规则处理。

战斗雷达按 `MapGroup.grp` 中的名称查找 `R_<资源名>.spm`。114 张 BHE 地图各注册一份雷达 SPM 和 R、S 两张平面图，累计 05 中共 342 项。交付检查图片名称、尺寸和未压缩存储方式。保留第 470 号地图文件名中的空格。五张 [BFE 地狱场地](../../docs/project-deep-dive/bhe-playable-rework/nightmare-bfe-media.md) 使用 509～513，保留原选关缩略图，不合成战斗雷达。

### 音乐、普通生存和统计

[地图与音乐装配](nightmare_assets.py)读取本机 BHE 资源目录和用户提供的 PS2 原盘。保留 DX 的 92 行 `BGM.dat`，追加 BHE 23 首和 BFE 地狱 10 首。OGG 必须以原始成员写入 PAC。验证程序检查文件存在、Vorbis 头、结束页和循环点。第 167 关另有两次按敌机剩余数切曲。

[普通生存](campaign/survival.py)只改 `SurvivalMekaMain.dat`、`SurvivalMekaZako.dat` 和 `SurvivalMap.dat`。373 行原轮换穿插 119 个新增场地，5 层一换。第 6 层首次出现赤緒与 BHE 地图，第 26 层可进入 PS2 地狱 35 的场地。两台利维坦进入高成本敌机池。ES 的地图、敌机和商店表保持原样。

在 `named.py inspect` 完成后，对实际候选运行以下两项检查。前者验证旧档停在第 150 行时的预览访问，后者将 17 关的部署、物件与修正值同 BHE 原脚本比对。

```powershell
$receipt = Get-Content target/bfe-neko-builds/latest.json -Raw | ConvertFrom-Json
$runName = Split-Path $receipt.buildRoot -Leaf
$patch = "target/bfe-second-tmp/named-delivery/$runName/combined/05ModBfe.pac"
python -B tools/bhe_background_test/tests/battle/test_hell_menu_preview.py --exe $receipt.exe --pac $patch
python -B tools/bfe_delivery/verify_bhe_mirrors.py --compiled (Join-Path $receipt.buildRoot 'neko/overdrive')
```

## 单机体和单资源试改

在已有命名试玩版的基础上，先导出准备修改的资源。下面两组命令分别演示月詠和单张图片。

```powershell
./tools/Invoke-ModPipeline.ps1 -Actor Tsukuyomi
# 用项目的 DX 编解码工具修改输出的 edit 目录里的一个或多个二进制文件。
./tools/Invoke-ModPipeline.ps1 -Actor Tsukuyomi -PackEdited

./tools/Invoke-ModPipeline.ps1 -Asset ayane_000_0001.png
# 在 edit 目录内替换同名、同尺寸的 PNG。
./tools/Invoke-ModPipeline.ps1 -Asset ayane_000_0001.png -PackEdited
```

- `-Actor` 指定机体资源的英文文件名，省略扩展名。可编辑当前已重绑的 MEK、WAZ、SPM。赤緒复用原版 SPM，改动 `akao.waz` 时自动同步 `赤緒.waz`。
- `-Asset` 指定已挂载 MOD 中现有的单个 PNG、OGG 或 WAV。PNG 尺寸检查使用 Pillow，音频解码检查使用 FFmpeg。涉及声组表、公共资源、改变索引或依赖关系的修改应走完整流程。
- `target/bhe-init-build/local/<名称>/original` 是对照输入。只改同级 `edit` 中的原名资源。不要把中间 JSON 放在这里。重复导出会保留编辑内容，来源已变时应先另存修改并重新导出。
- 没有改动时不生成新 PAC。存在改动时，命令输出一份候选 05 的 `build.json` 路径，可交给下文的 `named.py inspect`。只有变化的成员会重压，其他 05 成员保留原压缩数据。局部检查覆盖表规模、主要绑定和读写完整性，发布前仍需针对修改进行实机验收。
- 局部试改不会自动写回移植源码。需要长期保留的效果要落实到相应的角色定制或原始资源，然后重新完整构建。清理 `target` 前务必保存要保留的编辑内容。

## 127 个机体 ID 的完整交付

当前从赤緒到ファウ按 103～126 连续追加。原版 0～102 和 70 个玩家位置保持原样，选机界面分页显示 **01 DX** 和 **02 EXTRA**。程序的机体数仍受有符号单字节立即数限制，127 台是现有布局的上限。关卡上限 256 与此独立。升级须成套替换 EXE 与累计 05，按相同构建验收和回退。原有 01～03 的差额由 05 补齐，旧 05 的生存、竞技场及 BQ 敌机替换不再继承。

在已安装的命名版上运行完整流水线或从 **Tooru** 恢复，确认最新回执含同一条链的 `overdrive` 散件。使用 `named.py inspect` 输出的最终 05 和该批 EXE 做隔离验收。示例命令见下方「迁移已安装的三机版或更新已命名版」。只有同一批文件的成功记录才能发布。

### 蒼的旧配装迁移

12 月 29 日版曾把十个 FC 交换到较低的编号。新菜单恢复 BHE 原盘顺序，保留 138 件普通武装、36 个 FC、初始器和 36 个 FEI。FEI 在 DX 中归入普通分类 0。原有动作号保持不变，MEK、预载切片和所有 CPU 攻击引用同时按武装代码重排。最后另加两招，蒼使用 211、212，甲使用 153、154。详见[运行时容量](../../docs/project-deep-dive/bhe-playable-rework/sou-capacity-review.md)。

游戏配置没有武装表版本标记。下列命令**只适用于 2026-12-29 混排版的原配置**，不能重复套用到已经迁好的文件。新开存档无需迁移。先退出游戏，把需要迁移的 `Config.dat` 备份到仓库下的独立目录。以下示例使用本轮本机路径，输出目录必须尚不存在。

```powershell
java -cp "target/NeXAS-Nightmare/app/*" com.giga.nexas.stage.game.SouEquipmentMigration --from-20261229 target/NeXAS-before-Sou-20261230/Save/Config.dat target/NeXAS-Sou-256
```

[迁移入口](../../src/main/java/com/giga/nexas/stage/game/SouEquipmentMigration.java)读取 127 机体的 DX 配置，生成独立副本。它对蒼的实装栏和每个 SET 的 14 格逐个查找旧武装的代码。153 个旧入口都能找到对应项。空槽保留 −1，无需换号时逐字节复制原文件。配置的其他内容不变。换用副本前先保留原件，不能用别人的 `Config.dat` 代替自己的进度。

### 战斗扩张与镜头

[BattlePlugin](../../src/main/java/com/giga/nexas/transfer/bfe2bsdx/menu/plugins/BattlePlugin.java) 统一登记追加的九项。[BattlePlugins](../../src/main/java/com/giga/nexas/transfer/bfe2bsdx/menu/plugins/BattlePlugins.java) 在原版 `PlugIn.dat` 的 306 条记录后追加 ID，`PlugInList.dat` 决定显示位置。306「自機の早期退場」在 36 号「オーバーキラー」下方，免费且首次默认开启。

类型 3 的子项按清单顺序寻找最近的非子项。307、308 接在耐久原生子项 24 之后，309、310 接在推进器原生子项 15 之后。原来的购买记录仍在各自的编号上。原生根项的说明图名为 `【标题】.png`，尺寸 80×60。子项用 `【父标题】【子标题】.png`，尺寸 64×48。图片直接读取本机 `src/main/resources/bsdx_game/System.pac`，可用 `bsdx.systemPac` 指定原盘文件。缺少整包时回退到 `bsdx.staticResourceRoot` 指定的已提取资源目录。

307、308「追加耐久ゲージ」各加 1,000 耐久，309、310「追加ブースター」各加 1 个推进器。两组中第 1 项为 500 コイン，第 2 项为 1,000 コイン。初始锁定且关闭，原生购买确认与扣款都使用游戏内的持久钱包，买后可以各自开关。只有普通生存和地狱的自机得到加成。关闭父项只停止本组加成，保留子项的购买和选择状态。

九个状态用配置的预留位存储。录像保留原 306 项快照的长度。尾部 `+2728` 为 NX v1 退场标记，`+2724` 为 NX v2 的四位购买启用掩码。录像回放只读取录制时生效的开关。地图统计单独扩容，保存后需用兼容 514 项的程序。

311「戦闘カメラ距離」是类型 2 的互斥组，后接 312「ワイド」、313「超ワイド」。314「空中の自機追従」是独立普通项。镜头不写入录像。仅地狱和普通生存的实时战斗读取这四个开关，菜单、ES、训练、录像和装备预览走原生逻辑。

[镜头逻辑](runtime/battle_camera.asm)调整原生每帧新计算的跟随目标值，保留原有平滑过渡。普通和更远两档分别乘 3/4 和 5/8，远端下限为 176 和 160。地图的滚动图块缓冲为 84×63，每格 16，最远视野 1,280×960。空中追踪只调整垂直边界计算的返回值，保留招式的原有特写倍率。地狱和普通生存按状态机各自判定实战阶段，普通生存的飞入演出不提前拉远。更新汇编后运行 `python -B tools/bfe_delivery/runtime/test_hell_runtime.py --assemble`，再从 Neko 构建并运行[原生函数对照](runtime/test_follow_camera.py)。

[运行逻辑](runtime/hell_runtime.asm)只在玩家零耐久且满足原有退场前提时请求正常的复活和战败判断。关闭后恢复原有追击规则。原版机体编号、练习、装备预览、敌方 Over Killer 和 BQ 独立列表保持原样。[开启和关闭的游戏画面](../../docimages/readme/guide/early-exit.webp)

### 程序图标和扩张逻辑

最终 Neko 步骤只对新生成的 MOD 程序调用 [ModGameIcon](../../src/main/java/com/giga/nexas/transfer/bfe2bsdx/runtime/ModGameIcon.java)。读取现有 [项目图标](../../src/main/resources/icon.ico) 的 32×32 帧，用原来的 DIB 和透明掩码布局写入 `RT_ICON` 1。原程序的 `LoadIconA` 和窗口类仍使用 `RT_GROUP_ICON` 150。无需另发 ICO，不会改动源 EXE。资源目录、版本、代码和预留数据区域均不因图标改动而改变。

选机分页、成绩尾部、退场与付费状态处理使用 [RosterGrid](../../src/main/java/com/giga/nexas/transfer/bfe2bsdx/menu/RosterGrid.java) 和 [HellRuntime](../../src/main/java/com/giga/nexas/transfer/bfe2bsdx/runtime/HellRuntime.java) 共同写入的 `.roster` 节。其文件偏移为 `0x492600`，紧接在 `0x472600` 起的 128 KiB 预留数据区域后面。耐久和推进器的购买及生效条件见 [hell_runtime.asm](runtime/hell_runtime.asm)。

### 旧配装迁移

适用于 114 ID 旧 BFE 替换版或 123 ID 追加版的 `Config.dat`。退出游戏，另存完整 Save 目录。运行以下命令使用已安装的 127 ID 版 05 生成迁移副本。测试安装前的候选时，追加 `--pac` 并传入同一批 `05ModBfe.pac`。原件保持不变。

```powershell
python -B tools/bfe_delivery/migrate_roster.py --source "$env:USERPROFILE\Documents\GIGA\BALDRSKY_DIVEX\Save\Config.dat"
```

输出为 `target/BFE-roster-save-127/Config.dat`。若已有输出，使用 `--output target/另一目录/Config.dat`。114 ID 版会重排五组统计、当前所选机体、工作配装及 20 个预设。原厂 NPC 配装、空配装或无效配置按新机体默认值处理。123 ID 版保留旧记录，不重复搬移。两种来源都会为 123～126 建立初始配装。只能把与自己备份对应的迁移文件用于游戏。旧回放和其他模式的进度文件不转换，回退应还原完整备份。

已用 123 ID 配置的隔离副本实测直接升级。游戏正常补成 127 个记录位，旧 123 台的配装和 20 个预设逐项一致。114 ID 替换版的九台机体涉及换号，仍应使用迁移工具。

### 当前组合包

在仓库根目录读取[构建顺序](../bfe_source/README.md)。保留官方 `Update.pac` 和 `Update2.pac`。游戏读两次包名，第一轮来自 `Config.pac`，第二轮取已挂载包里的 `system.dat`。后者应沿用官方 1.08 版表格，只换五个名字。两轮不一致时，游戏会回到 103 行的旧配装表，无法供 127 台机体使用。

| 文件 | 来源和用途 |
| --- | --- |
| `Config.pac` | 重新封装原版配置，67 个成员中只改包名表。 |
| `01ModBhe.pac` | 现有试玩目录的旧 BHE 基础包，或新生成的 BHE 完整版。 |
| `02ModBhe.pac` | 旧 BHE 的 22 项差分。使用新完整 BHE 时省略。 |
| `03ModBfe.pac` | 透的增量包依赖同一版 BHE。透的全量包已含 BHE，可独立使用。两种构建选其一。 |
| `04ModBfe` | 两轮包名表都保留这个空位。无需生成或加载对应的 PAC。 |
| `05ModBfe.pac` | 最后一层累计资源。使用 Neko 阶段和 156 关组装的最终版本，包含最终 `BatVoice.grp` 和 `TOORU2` 的 13 个预留音频。 |

### 透的声组

透固定使用第 41 组 `TOORU` 的 0～23 号，20 条战斗录音和 4 条剧情短句放在 03。八机合包完成 42～49 组后，单独登记第 50 组 `TOORU2`。预留组内 0～8 是机械声，9～12 是原先配套的剧情短句。预载和招式都不引用第 50 组。PS2 特典四人的语音组为 51～54，角色的动作和战斗请求不会借用 `TOORU2`。详见[声组与场景编号](../../docs/project-deep-dive/bhe-playable-rework/相馬透移植.md#语音)。

### 从本地原版构建

```powershell
python -B tools/bfe_delivery/prepare_named.py --standalone
python -B tools/bfe_delivery/prepare_named.py --standalone --check
```

使用本机 `src/main/resources/bsdx_game/Config.pac` 生成 `target/bfe-named/Config.pac`，无需旧试玩目录。其余输入可从各层 `latest.json` 的 `exe`、`pac` 取出。新建 127 ID 版组合为原版 1.08 资源、此配置、透的全量 03、累计 05 和最后一层的程序。若使用分层组合，改用完整 01 加对应增量 03。不要加载旧基础包的差分覆盖新完整包。

### 核实菜单与训练的覆盖范围

`python -B tools/bfe_delivery/runtime_report.py --roster neko <用例目录名> ...` 统计 PS2 四人共 344 项。`original` 是透、赤緒和 BHE 的 539 项，`eight` 是后来八台 BFE 的 205 项，`through-eight` 对应前 20 台的 744 项，`all` 统计 24 台共 1088 项，甲的原版栏和两招另测。各项包含可见的初始器。程序、配置或任一包的哈希不同会拒绝合并。装备预览、实战起手和收招分开统计，不能从预览次数推断实战命中率。

### 迁移已安装的三机版或更新已命名版

下列命令使用 `target/bhe-user-playable`。首次迁移会改名三个旧包。暂存的 01～03 是硬链接，请勿原地改写。旧版仅改 05 时保留原 EXE。扩容交付必须成套替换 EXE 和 05，基础包保持原样。旧版无论启用哪个语音包，安装器都会先验证原回执，再把切换脚本、04 和备用 05 移至回退目录。安装完成后只使用 `game` 下的一份 05。

```powershell
python -B tools/bfe_delivery/prepare_named.py
python -B tools/bfe_delivery/prepare_named.py --check
$run = (Get-Content 'target/bfe-neko-builds/latest.json' -Raw | ConvertFrom-Json).buildRoot
$build = Join-Path $run 'build.json'
python -B tools/bfe_delivery/named.py inspect --build $build
```

`inspect` 输出实测应挂载的 05 路径。127 ID 版从新构建重新生成累计包，核对已安装基础包与新编译的 EXE、角色及 156 关。按[后台测试](../bhe_background_test/README.md)同时传入 `--exe` 和 `--pac`。将 `$caseName` 设为 `target/bhe-playable-runtime` 下正常退出的用例目录名。可重复 `--case`。所有用例都要与待安装文件逐项一致。将 `$proof` 换成本轮 JSON 记录。以下示例引用五关复刻时的记录。更新玩家指南和证据后，在游戏关闭时执行以下步骤。

```powershell
$guide = 'docs/project-deep-dive/bhe-playable-rework/玩家指南.md'
$proof = 'src/test/resources/bhe-runtime-evidence-nightmare/bfe-encounters.json'
python -B tools/bfe_delivery/named.py generate --build $build --guide $guide --evidence $proof --case $caseName
$candidate = Join-Path 'target/bfe-second-tmp/named-delivery' (Join-Path (Split-Path $run -Leaf) 'candidate.json')
python -B tools/bfe_delivery/named.py verify --candidate $candidate
python -B tools/bfe_delivery/named.py install --candidate $candidate
python -B tools/bfe_delivery/named.py verify --installed
```

回退时需保留每次交付的 `candidate.json` 和相邻的 `rollback` 目录，按安装顺序从新到旧执行 `python -B tools/bfe_delivery/named.py rollback --candidate $candidate`。清空 `target` 会同时删除试玩目录和回退数据。

### 旧八机版的 BHE 初始化器单独升级流程

以下两个增量入口仅供旧回执复核。127 ID 版已在角色构建中包含相关动作、语音和集中线，正常交付无需重新套用旧补丁。

只需当前已命名的试玩目录和安装收据。脚本从实际生效的 01、02、03、05 中取出九组 MEK、WAZ、SPM 及四张共用表。已有输入须与安装一致。Java 只向 `target/bhe-init-build/patched` 写入九组 MEK 和 WAZ。

```powershell
python -B tools/bfe_delivery/bhe_init.py prepare
./tools/Invoke-BheChecks.ps1 -Test 'TestBheInitializerOverlay#writeOverlay'
$build = python -B tools/bfe_delivery/bhe_init.py pack
$run = Split-Path $build -Parent
python -B tools/bfe_delivery/named.py inspect --build $build
```

`$run` 下的 `05ModBfe.pac` 只更换或追加上述 18 个成员，其余压缩数据保持原样。相同输入复用已核验的输出目录。用这份 05 完成实测，随后沿用上节的 `generate`、`verify`、`install` 和 `rollback` 命令。

### 旧版集中线增量流程

集中线版本包含九人的动作和短句，可从旧版直接生成。执行这一组命令即可。

```powershell
python -B tools/bfe_delivery/bhe_init.py prepare --lines
./tools/Invoke-BheChecks.ps1 -Test 'InitializerRadialLinesTest,TestBheInitializerOverlay#writeLinesOverlay'
$build = python -B tools/bfe_delivery/bhe_init.py pack --lines
$run = Split-Path $build -Parent
python -B tools/bfe_delivery/named.py inspect --build $build
```

脚本提取 54 个文件到 `target/bhe-init-build/lines-inputs`。Java 将九份 MEK、二十份 WAZ 和 `赤緒.waz` 别名写到同级 `lines-patched`。任一阶段已有集中线的初始器沿用原效果。普通 FC 保持原样。仅补集中线时，蒼旧版的隐藏标记和新版第 174 号可见入口均按输入保留。输出目录以 `run_b2_` 开头，保留原 `run_b1_` 目录。脚本要求 `Akao.waz` 和 `赤緒.waz` 内容相同，拒绝蒼等额外十一台的 MEK。后续校验和交付步骤相同，12 月 14 日的历史记录见 `src/test/resources/bhe-runtime-evidence-20261214/initializers.json`。

已有六件 ZIP 时，生成候选会核对旧 ZIP 与安装清单。安装后按下列命令更新 ZIP。原 ZIP 和旧包保留在本轮候选旁的 `rollback` 目录，回退前请保留该目录和候选。

```powershell
python -B tools/bfe_delivery/mod_zip.py --replace-verified
python -B tools/bfe_delivery/mod_zip.py --check
```

需要同时恢复试玩目录和旧 ZIP 时，关闭游戏，先执行 `named.py rollback --candidate $candidate`，再执行 `python -B tools/bfe_delivery/mod_zip.py --restore-verified $candidate`。

### 导出独立 MOD 包

在已安装的命名版目录通过校验后，可运行以下命令生成并逐项核对 `target/BHE_BFE_Mod.zip`。

```powershell
python -B tools/bfe_delivery/mod_zip.py
python -B tools/bfe_delivery/mod_zip.py --check
```

ZIP 只含 `game` 下的程序、配置、01、02、03 和 05。解压后将这六个文件放入独立的原版 DiveX 1.08 游戏目录。保留官方两个更新包，备份原程序和配置。试玩说明、存档、录像和本地构建收据都留在 ZIP 外。重复运行时先验证已有 ZIP。`--replace-verified` 只替换有配套回执且内容核验一致的上一份六件 ZIP。

## 历史透单机版

下列入口供旧名 `Update3`～`Update5` 目录使用，生成单份候选。新包名表和已命名的试玩目录使用上面的 `named.py` 流程。

在仓库根目录使用 Windows 和 Python 3.11 以上运行。只读 PAC 校验使用 Python 标准库，直接按成员读取 mode 4 包，不调用解包程序，不产生完整包副本。

```powershell
$build = Join-Path (Get-Content 'target/bfe-playable-builds/latest.json' -Raw | ConvertFrom-Json).buildRoot 'build.json'
$trial = Join-Path (Get-Content 'target/bfe-overlay-builds/latest.json' -Raw | ConvertFrom-Json).buildRoot 'tooru'
python -B tools/bfe_delivery/publish.py compare --build $build --trial $trial
python -B tools/bfe_delivery/publish.py generate --build $build --trial $trial --guide <新版说明.md> --evidence <验收记录.json> --case <用例名> --case <另一用例名>
$candidate = "target/bfe-tmp/delivery/<run>/candidate.json"
python -B tools/bfe_delivery/publish.py verify --candidate $candidate
```

- `compare` 检查 `target/bhe-user-playable` 的既有清单、说明和所有游戏文件，验证受管构建完成标记、完整包与源目录、EXE。按 `Update5.pac` 优先、再 `Update4.pac`、最后 `Update3.pac` 计算有效资源。成员集合和每项解压后内容必须与完整构建相同。试包目录包含 `assets`、`BaldrSky.exe`、`Update5.pac`。
- `generate` 还需要仓库内的 Markdown 说明和非空 JSON 证据。每个 `--case` 对应 `target/bhe-playable-runtime` 下的用例目录名。至少提供一个当前候选用例。核对退出、隔离、清单与游戏文件哈希。早期不同 EXE 或补丁的案例只适合作为历史证据。工具核实记录来源，具体验收结论由证据编写者负责。
- `verify --candidate` 重新构建候选并验证输入没有变化。上述步骤均不改动现有试玩目录。候选文件只存来源、哈希和元数据。

### 实机记录

`python -B tools/bfe_delivery/runtime_report.py <预览用例名> <单招用例名> --out target/bfe-tmp/coverage.json` 接受同一版程序和补丁的已退出用例，可连续列出多个角色。预览按机体、武装、原生预览标记和退出核对。实际发动还需录制输入、玩家身份、已装备槽和消费记录相符。单招报告只计恰好一次实际发动的轮次，多招连段单独查验。自然收招再检查场景清理前的状态，未命中和仅完成退出均如实保留。

## 发布与恢复

实际安装前关闭游戏。在候选确认后显式执行。

```powershell
python -B tools/bfe_delivery/publish.py install --candidate $candidate
python -B tools/bfe_delivery/publish.py verify --installed
```

只替换 `game/BaldrSky.exe`、`使用说明.md`、`build.json`，新增 `game/Update5.pac`。保留 `Update3.pac` 和 `Update4.pac`。三机和第二批旧名交付分别由 `trio.py` 和 `second.py` 维护一份累计 `Update7.pac`。

安装逐文件原子替换，写入失败时逆序恢复本次已变更文件。旧 EXE、说明和清单保存在候选同级的 `rollback` 目录，确认不再需要回退前保留该目录及候选。若要恢复安装前版本，在游戏关闭后执行 `python -B tools/bfe_delivery/publish.py rollback --candidate $candidate`。已有文件、清单、备份或候选发生意外改变时拒绝覆盖。多文件操作不保证断电时整体原子性。

### 交付回归

在 `tools/bfe_delivery` 下运行 `python -B -m unittest discover`。测试用独立临时目录验证成员对照、单包更新、旧语音布局迁移、六件 ZIP、冲突拒绝和恢复。若仍有 `trial01`，也会使用它的真实 PAC 作散文件回读。
