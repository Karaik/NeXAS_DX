# BALDR FORCE EXE 原始输入和格式对照

在仓库根目录运行。整条流水线仍用 `./tools/Invoke-ModPipeline.ps1`。准备单个批次的素材时，用 [run.py](run.py) 选择批次和步骤。输入 `python -B tools/bfe_source/run.py --help` 可以查看可用的分组。

| 任务 | 代码位置 |
| --- | --- |
| 读盘、资源清单与透 | [prepare.py](prepare.py)、[prepare_dx.py](prepare_dx.py) |
| 三人组、公共转换函数与编解码器桥接 | [pilots/trio](pilots/trio) |
| 第二组三人 | [pilots/second](pilots/second) |
| 两台利维坦、吸引判定与终结技 | [pilots/leviathan](pilots/leviathan)、[八机整合入口](leviathan_boss.py) |
| v3 现有机体动作与核对 | [离线装配](mech_mods.py) · [源码与素材](johalon) · [成品对表](verify_mech_mods.py) |
| 特典四人、动作与模型 | [pilots/neko](pilots/neko)、[缓存与整合入口](neko_bundle.py) |
| 台词与语音资料 | [dialogue](dialogue) |
| 地狱场地、编队与行动参数 | [ps2_hell](ps2_hell) |

需要 Python 3.11 以上、Pillow 和带 libvorbis 的 FFmpeg。开发时使用 Python 3.13 和 FFmpeg 9.0.1。Java 读写和 GUI 不依赖这些解码工具。

```powershell
python -B tools/bfe_source/test_prepare.py
python -B tools/bfe_source/prepare.py
python -B tools/bfe_source/prepare.py --check
tools/Invoke-BheChecks.ps1 -Test "BfeRoundTripTest,BfeMediaTest,BfeEngineTest"
```

- 默认从 `D:\BDY\[PS2] BALDR FORCE EXE\[SLPM-65904] BALDR FORCE EXE` 读取唯一的 2048 字节扇区 MDF 或 ISO。`--disc` 可传镜像或所在目录。PC 输入默认在 `D:\Code\BALDRFORCEReforge\source\BaldrForceCN_Runtime\src\assets`，可用 `--pc` 指定。脚本仅读这两处。
- 结构样本保存在 Git 忽略的 `src/main/resources/game/bfe/{pc,ps2}`。本地 `source-index.json` 保存原名、成员序号、字节偏移、长度与 SHA-256。PS2 偏移相对镜像起点，PC 补丁偏移相对 Update.pac 起点，独立文件序号为 −1。ALLPAC 的 NAM 只覆盖 HED 的具名部分，脚本保留同名记录的物理顺序。
- 持久媒体只放在 `D:\BDY\NeXAS_Resources\bfe_resources`。准备时先对两处输出作完整冲突检查。已有同内容文件复用，异内容同名文件会报错并保留。写入使用排他新建。`--check` 重新提取、编码和比较，不写文件。缺失或冲突时返回非零。不同 FFmpeg 或 Pillow 版本可能生成不同字节。
- GUI 选择 **BALDR FORCE EXE**，按单层目录扫描，例如 `ps2/dat`。默认编码 `windows-31j` 适合 PS2 日文样本。PC 中文补丁需要 GBK 时，通过传入字符集的编解码接口处理。当前主窗口未启用字符集设置菜单，详见[工作区说明](../../docs/workspace.md)。导出文件保留全名并加 `.json`。回写时使用相同编码并保留文件名及扩展名。建议独立指定输出目录。在 JSON 所在目录生成且已存在同名二进制时，适配器使用该目录下的 `generated` 子目录。

## 透的 DX 发行包

在 Windows 仓库根目录运行 `python -B tools/bfe_source/prepare_dx.py`。此入口独立使用 Python 标准库和仓库内的 `src/main/resources/exe/NexasPack.exe`，无需 Java 构建结果、Pillow、FFmpeg 或网络。

默认来源是 `D:\Code\BsdxMechMods\release\v1.1.0\Update3.pac`，可通过 `--pac` 指定同一发行版原包。SHA-256 为 `a552f25283e01a6a29a94a2e5702555966268d63a9cc845777602797b9ecd729`。与试玩目录的同名包分开。

目标为 `D:\BDY\NeXAS_Resources\bfe_resources\dx`，只放 182 个按原名解出的文件。对照 [逐项清单](dx-v1.1.0.sha256) 校验名称和 SHA-256。完整目录无需再次解包。缺文件时仅在仓库 `target/bfe-tmp/source` 下解包原件副本，整体验证后排他新建缺失项。同名异内容、额外文件和子目录会阻止写入。

`python -B tools/bfe_source/prepare_dx.py --check` 仅检查持久目录。`python -B tools/bfe_source/test_prepare_dx.py` 在仓库临时目录内测试真实提取、补缺、复用和冲突保护。

## 已验证的输入

| 样本 | 读写和可编辑范围 | 验证 |
| --- | --- | --- |
| PC、PS2 的 TOORU.WAZ，PS2 的 Tama.dat | 名称、热量、经验、循环、阶段跳转、伤害、弹体引用、动画事件、语音类别、指定号、概率和保留字段。事件中类别和指定号同为 −1 时保留未启用概率。 | 213、213、453 条，逐字节回环。改动概率后仅目标字节变化。 |
| 两平台 EquipmentInfo.DAT | 每行 240 字节的说明，保留终止符后的尾部数据。中文来自 PC Update.pac 的第 7 项。 | 每侧 85 行，逐字节回环。超出字段宽度或无法编码的编辑被拒绝。 |
| PS2 的 TOORU.DAT、TOORU2.DAT | 12 类各 4 个别名槽，每槽 32 字节。空槽保留位置。 | 每表 48 格，20 和 9 个非空，逐字节回环。 |
| PS2 的 TOORU.CPU、PC 的 genha.cpu | 基本数值、移动、连段、技能、条件和反击。 | 移动／连段／反击分别为 13／86／3 和 10／28／5，逐字节回环。 |
| PS2 的 TOORU.SPR | 图名、帧数和各动画槽记录数。 | 80 个图名，3960 帧，512 槽，逐字节回环。 |
| PS2 的 TOORU.MZX | 对应 SPR 的 ACT 动画、CHP 图块引用和矩形、DAT 帧、HIT 矩形与 LST 原名。压缩和分段由 BfeArchive 处理。 | 848 条动画记录、8856 图块、3960 帧和 10201 个矩形。校验 SPR 对应关系及重新封装后的全部字段。 |
| PC 的 hell_Menu03.grp、Font.grp | GR2 的宽、高、8 位索引与 RGB 调色板或 24 位像素。 | 两个实际样本使用全字面量控制流，逐字节回环。 |
| PS2 的两份 TOORU001.GRP | ALLPAC 第 4336、4337 项。MRG 头、128×128 分块网格、标志位和解压后的每块 6144 字节。 | 640×2400 和 320×2400，95 和 57 块。验证重新封装后元数据和每块解码数据。 |

计数和序号以 0 为首个下标。压缩媒体回写用确定性的字面量指令，文件大小与压缩字节可变。测试验证 Java 重新解码后的结果，未在 PS2 上验证重新封装文件。PS2 图块内部像素排列尚未完整还原。当前 PC 输入没有透的 SPR、CPU、专用图集、Tama 或战斗语音表。PC 压缩 SPR、GR1、GR3 和任意 MZX 归档均未开放。缺少业务语义的字段按原顺序保留。

## 媒体

`ps2/voice-index.json` 将 TOORU 两张表的别名与 SE_NAM.MRG 第 2 项的名称、VSE.AFS 第 435～463 项的 ADX 物理序号关联。保留素材原名、表格槽位、时长、原始和编码后 SHA-256。生成的 `voice/*.ogg` 均为 24 kHz 单声道 Vorbis。每条核验 ADX 帧数与结束标记、OGG 元数据和解码时长。此项检查不证明游戏内触发或听感。WAZ 事件由 Java 从原始文件读取，不依赖历史试听索引。

`ps2/portrait-index.json` 对应 ALLPAC 第 2201 项 ST_TORU100.BMP。其 MRG 存放调色板和一个 MZX 索引块。按 PS2 CSM1 顺序还原调色板，取 48×128 内容顶部的 48×48 静态脸部，略去下方口型差分，清除与左右边缘相连的纯黑背景。输出 `image/ST_TORU100.png`。这是一张小头像，原样本不含完整身体。

## 选人图与战斗界面

在 Windows 仓库根目录执行以下命令。准备脚本从同一 PS2 镜像提取，已有同名异内容文件保留。日常打包只读取持久目录里的成品，清空 `target` 不需要重新处理图片。

```powershell
python -B tools/bfe_source/prepare_art.py --publish
python -B tools/bfe_source/run.py dialogue voices --install
```

选择页用 `BALD_HKK.PSS` 第 898 帧的半身图 `TOORU_STAND.png`。人物介绍随后写出相馬透的名字。剧情事件 `VISUAL_119.BMP` 中刘海遮眼的侧身图保留为备选。机体用 `MEKACG001.BMP` 中的俯冲姿势，沿轮廓分出 594×410 的透明源图。首次制作高清机体图还需要 NumPy、SciPy 和 PyTorch，使用 [waifu2x 插画模型](https://github.com/nagadomi/waifu2x/tree/master/models/upconv_7/art) 在 CPU 上放大两倍。

```powershell
curl.exe -fsSL "https://raw.githubusercontent.com/nagadomi/waifu2x/master/models/upconv_7/art/scale2.0x_model.json" -o target/bfe-tmp/art/scale2.0x_model.json
python -B tools/bfe_source/upscale_meka.py --publish
```

| 位置 | 使用的图 |
| --- | --- |
| `MekaPilot.spm` 第 26 行 | 透的半身图和 1188×820 的机体图。按眼睛和面罩取景，手臂可超出画面。 |
| `SelectMekaMenuMeka.spm` | 选机格用 DX 移植包的 `s_tooru_1.png` 和 `s_tooru_2.png`。 |
| `C_Tooru.spm` | PS2 `MEKAPNL.GRP` 首格，制作两帧小机体。 |
| `G_Tooru.spm`、`M_Tooru.spm` | 从同一半身图裁出大小眼部头像和暗色脸图，复用 DX 甲的页和裁切矩形。 |

原盘语音筛选用脚本中的说话人、语音号和原文关联。12 条剧情候选中，4 条供第 41 组选机、初始器、锁定和增援使用，另有 4 条只在第 50 组登记。试听页在 `target/bfe-tmp/story/listen.html`。用 `python -B tools/bfe_source/run.py dialogue coverage <case>/events.jsonl` 核对运行记录。原版选机与实战登场共用第 6 行的第 0 槽，两处可出现同一句。

## 透以后的十二台机体

透的供体包从 ID 10 读取动作和配装，在 DX 组合版登记为独立 ID 114。下表依次新增 115～126。原版、赤緒和 BHE 保留原编号，选机界面分为 70 格原版和 24 格追加两页。供体包和早期验收材料中的编号不适用于新版。

游戏素材留在 `D:\BDY\NeXAS_Resources\bfe_resources`。首次转换需要本机的 SLPM-65904 原盘、`D:\Code\BsdxModKit\tools`、仓库编译好的 Java 编解码器、FFmpeg 和上述放大模型。原盘和工具库只读。各批次使用 `sprites`、`media`、`actions` 子目录。

| 阶段 | 角色及新战斗 ID | 武装数，不含初始化器 | 动作组 | 图组 | 语音组 |
| --- | --- | --- | --- | --- | --- |
| `trio` | ゲンハ 115、八木澤 116、バチェラ 117 | 24、32、29 | 122～124 | 152～154 | 42～44 |
| `second` | クーウォン 118、彩音 119、月菜 120 | 14、24、40 | 125～127 | 156～158 | 45～47 |
| `leviathan` | 玲佳 121、憐 122 | 16、18 | 128～129 | 159～160 | 48～49 |
| `neko` | やかま進藤 123、清香 124、まじかるひよりん 125、ファウ 126 | 每人 85 | 130～133 | 161～164 | 51～54 |

图组 155 是前三批共用的 `TrioEft.spm`。战斗图从原盘 SPR、MZX、GRP 和 WAZ 生成，按八个朝向保留原始帧、裁片、判定和发射点。月菜四套动作按 10、11、3、16 招合并，首领形态保留原始比例。13 台 BFE 机体的普通、选中缩略图均有白边。

### 两台利维坦

以下数值说明中间层 Eight。最终 Neko 包另按 [v3](#bsdxmechmods-v3) 更新两台利维坦的动作、尺寸、装甲与 FC，不会叠乘下面的十倍调整。

Eight 调用 [leviathan_boss.py](leviathan_boss.py)，从原盘裁片生成 216 × 222 的战斗图，主体为 144 × 144。全图、碰撞框和射击原点统一按 3/4 缩放。旧 3/8 图集不用于二次放大。超过 1024 像素宽的纹理沿实际列边界拆分。基础耐久 820 / 850，常驻装甲参数为 18。普通近战、FC 直接攻击、普通弹和线状攻击分别按旧版的 1.65、1.50、1.80、1.65 倍调整。地狱模式会另设开场耐久。

在此基础上，[pilots/leviathan/finishers.py](pilots/leviathan/finishers.py) 独立检查两台机的 FC 资源引用。「安らぎの歌」「輪廻」只放大专用弹体的伤害与下限，各为上一版的 10 倍。「永遠の世界」的吸引区独立于中心判定，外圈不扣血。终击使用 DX 的当前耐久比例伤害，保留无敌、脚本保护和原生受击流程。

### 地狱场地与配乐

Neko 调用 [ps2_hell/arenas.py](ps2_hell/arenas.py) 从同一份 PS2 光盘读取地狱表、场景和声音。PS2 的 13、17、29、30、35 关分别放在 213、217、229、230、235。原盘 35 关用到的十首配乐全部进入 DX 曲目表。[原盘检查器](ps2_hell/inspect_source.py)对照派发表、机体编号、耐久参数和地图出生点。复刻阵容及替代关系见[逐关图鉴](../../docs/project-deep-dive/bhe-playable-rework/nightmare-stages.md#bfe-地图与音乐)。使用原盘缩略图，无原生战斗雷达时保持空缺。[场地合层、曲号、首播与循环点、验证命令](../../docs/project-deep-dive/bhe-playable-rework/nightmare-bfe-media.md)

### PS2 特典四人

Neko 调用 [neko_bundle.py](neko_bundle.py)，从 SLPM-65904 原盘取得四份可操作角色资源。图组 165 为独立的 `NekoEft.spm`。选机图使用原盘片头的角色画面和战斗图，语音按 59、32、37、33 条单独注册。保留第 50 组 `TOORU2`。武装 0～63 为普通武装，64～84 为 FC，85 是带集中线的初始器。清香的卫星炮使用完整的线状激光父段、子段与末端，避免靠墙时反复创建末端。

`target/bfe-neko-input/inputs.json` 记录原盘信息、输入指纹和缓存清单。命中时仍逐项核对文件，内容有变化时保留现场并报错。缓存同时校验实际读取的八个光盘资源包、模型、脚本、工具版本、编译后的编解码器与依赖。需要重算时运行 `./tools/Invoke-ModPipeline.ps1 -From Neko -RebuildAssets`。原盘、外部转换工具和持久素材只读。临时解码目录、未压缩帧和中间 JSON 只在转换时存在。

[四人专长表](pilots/neko/roles.py)按装备编号指定耗热比例、独立命中伤害与起收招。进藤强化突进，清香偏向卫星射击，ひよりん偏向连击与支援机，ファウ偏向控制后追击。调整时保留发弹、命中、循环及落地事件的时序，不把同一发公用弹的伤害按机体改写。四人的固定等级说明由转换器在生成目录中修正。累计 05 阶段再按[武装对照表](../../src/main/resources/stage/weapon-guide.tsv)补齐 BHE 与蒼的菜单说明、标明派生招并修正透的固定等级提示。

### BsdxMechMods v3

最终 Neko 步骤采用 [johalon 的 v3.0.0 调校表](https://github.com/johalon/BsdxMechMods/tree/ad1bd62b05b134097e212d9aed50e363bb2ada45)和 [BsdxModKit 的对应源码](https://github.com/johalon/BsdxModKit/tree/59694f9f98646dc39971deebf40f515b3f8543e5)。从本机 SLPM-65904 原盘转换动作、CPU 和战斗图。本项目保留自己的菜单、档案、语音和运行时，沿用 127 台、94 格，不安装 `dinput8.dll` 或 `BsdxPatch.ini`。v3 的 BFE 关卡中只把同源的第 111 关应用到本项目第 235 关。原 101～111 和其他关卡均保留。

首次准备时，可以用下面的命令取得固定版本的 43 个工具源文件、字段定义与许可。它只写入仓库内的 `target/bfe-mechmods-kit`，不会改动已有的独立 BsdxModKit。已在本机准备此版本的开发者也可以把环境变量 `BSDX_V3_KIT` 指向该目录。Neko 仍使用原有的编解码器、八机素材和 PS2 原盘。请先准备下节所述的 v2 输入。外部仓库 `BsdxMechMods` 的 v3 表格用于成品核对，默认在项目的同级目录，可用 `BSDX_MECH_MODS` 指定。

```powershell
# 已有指定版本的源码时可跳过这条联网命令
python -B tools/bfe_source/mech_mods.py --fetch-kit
# 已完成 Eight 时从这里继续。首次整链构建时省略 -From Neko
./tools/Invoke-ModPipeline.ps1 -From Neko -Offline
python -B tools/bfe_source/mech_mods.py --check
# 交付后核对现装六件包。交付前可用 --pac 指向已合成的候选 05
python -B tools/bfe_source/verify_mech_mods.py --combat
```

[转换入口](johalon/convert.py)执行固定版本的两轮动作转换和敌方调校，不执行其注册、选人、封包或安装步骤。[原盘适配](johalon/disc.py)读取 PS2 的 SPR、MZX、WAZ、语音索引和 CPU；特效索引取自本地 v2 的 `Tama02.waz`。中间目录随转换结束回收。缓存为 `target/bfe-mechmods-input` 下的 159 个文件，每次运行校验文件名与内容。需要重建时使用 `-RebuildAssets`。校验不符会保留旧文件并报告差异。

| 机体 | 本项目处理 |
| --- | --- |
| 透 114 | 保持 88 条登记和 63、64 两个隐藏等级。重新按动作帧接入第 41 组 PS2 语音，保留第 50 组备用录音。 |
| ゲンハ 115 | 还原 22 号ワイヤーマイン和旧 FC 编号，武装、动作、预载及 CPU 同步换位。 |
| 玲佳 121、憐 122 | 憐使用全部 v3 招式，玲佳只取原盘已有的 16 招和初始器。两台独立语音，基础耐久 600，常驻装甲 1。两者沿用相同的战斗图集，殻的破裂分别引用 159 和 160 号本体。 |
| 赤緒 103 | 保留本项目强化版。同步说明、最低热耗字段和新档配装。武装表列出的空中长枪追加爆风使用 DX 原生 BOM01 的 150 基础威力、10 下限，在专用弹体里引用，其他机体保留原来的调用。 |

[Java 装配](../../src/main/java/com/giga/nexas/transfer/bfe2bsdx/mechmods)保留公共动作表的既有编号，v3 弹体、线和命中特效整体追加并重绑。落地烟尘沿用 v3 的 Effect 104 条件分支，只有带 257 标记的机体走放大效果。核对时使用作者的 `weapon_table.py` 读取实际挂载后的动作，按日文武装名对齐位置，再比较威力、补正、属性、早期排热、等级、装甲和 EX 取消各列。

`--combat` 额外调用[机体与 AI 对照](johalon/combat_check.py)。它校验本机 159 份输入的摘要，重新解析三份原始 MEK，以日文名和同名出现顺序独立建立四台成品的武装对应关系。检查武装数据和机体基础参数时允许本项目的编号、名称，以及透已有的固定等级说明。再按原顺序逐条比较 `DEFAULT` 和 `TAKKLE_ONLY` 的条件、概率、目标与招式。玲佳只允许去掉憐专有的两招及对应出招规则。地狱专用的后两张表由关卡测试检查。只需要公开武装表对照时可以省略此参数。

### ゲンハ的 v2.0.0 供体

八机版在最后一次封包前接入 [BsdxMechMods v2.0.0](https://github.com/johalon/BsdxMechMods/releases/tag/v2.0.0) 的ゲンハ。准备脚本从 `D:\Code\BsdxMechMods\release\v2.0.0\Update3.pac` 读取 63 个文件，核对整包 SHA-256 `6197c78df546dd55a2fc39b186438c98125546afaeb420a88ae672dcbcd689ef`。透仍使用原来经过验证的 v1.1.0 输入和本项目的语音配置。

```powershell
python -B tools/bfe_source/prepare_genha.py
python -B tools/bfe_source/prepare_genha.py --check
```

首批的旧版ゲンハ仍用来确定存档装备编号和既有资源表尾。Eight 阶段的 `GenhaV2` 把供体第 17 件「ワイヤーマイン」放回本项目已有的 22 号，第 18～22 件 FC 回到 17～21 号，AI、武装挂接和预载一起重排。第 24 件继续是初始化器。移动、伤害、热耗、取消时机、战斗图与音频来自供体，选人立绘、头像、白边和位置沿用本项目。

| 项目 | 供体 | 八机成品 |
| --- | --- | --- |
| 主动作 | 110 | 122，原来的 110 仍是赤緒 |
| 特效、本体 | 133、134 | 复用空位 133 和已有本体 152 |
| 弹体及激光 | Tama02 115～123、Tama04 192～203、Laser 205～207 | 依次接在本地三张表尾，按实际长度重绑 |
| 语音 | SORA 组 6 末尾 109～129 | 独立 42 组的 0～20，保留连段结束静音项 |
| 两条新增音效 | 第 37 组 168、169 | 接在第 37 组已有音效之后 |

打包后运行 `python -B tools/bfe_source/test_genha_v2.py`。测试从 Eight 阶段反查全部 37 个本体动作和 24 个递归关联动作，将编号还原到供体后逐字段比较，并比对原有公共动作前缀和真实音视频文件。

### 准备原盘素材

已有完整素材时跳过这一步。下列三个 `*_sprite.py` 不带参数时生成图集，增加 `--check` 可在仓库临时目录重建并对照。媒体与剧情短句的 `--publish` 仅新增缺失文件，`--check` 只读核对。

```powershell
python -B tools/bfe_source/run.py trio sprites
python -B tools/bfe_source/run.py trio media --publish
python -B tools/bfe_source/run.py second sprites
python -B tools/bfe_source/run.py second media --publish
python -B tools/bfe_source/run.py leviathan sprites
python -B tools/bfe_source/run.py leviathan media --publish
python -B tools/bfe_source/run.py dialogue ren --publish
```

憐的原生战斗语音表没有普通攻击喊声。DX 的 `COMBOEND` 是固定下标，预览「永遠の世界」收招后仍会查第 10 行第 3 档。三个情绪栏都要有 4 档，交替使用她自己的剧情应答 108472、109682。109196 用于锁定，108491 用于回避。说话人的锚点是 `REN01A.BIN` 第 108230 号语音中的自我介绍。原 FC 和普通招式的直接语音事件不变。

### 构建顺序

已有本机动作和媒体输入时，直接运行 `./tools/Invoke-ModPipeline.ps1` 即可在一次 Maven 调用内完成所有角色。修改单个角色或从中间批次继续时，参见[运行范围与单资源试改](../bfe_delivery/README.md#选择运行范围)。

从空 `target` 开始时，先备好上文所述的透资源与本地游戏输入。源码及依赖缓存由仓库脚本管理。完整组装使用 `./tools/Invoke-ModPipeline.ps1`。以下是分批准备动作时保留的兼容入口，每一批均从上一批已发布的回执读取确切路径。首次转换或修改动作时执行 `run.py <批次> actions`，它会更新该批的动作目录。增加 `--preview` 只输出到 `target`。

```powershell
python -B tools/bfe_delivery/prepare_named.py --standalone
./tools/Invoke-BheChecks.ps1 -Test 'TestBfeByBheRunner#testRunBfeByBhe'
python -B tools/bfe_source/run.py trio actions
./tools/Invoke-BheChecks.ps1 -Test 'TestBfeTrioRunner#testBuildBfeTrio'
python -B tools/bfe_source/run.py second actions
./tools/Invoke-BheChecks.ps1 -Test 'TestBfeTrioRunner#testBuildSecond'
# Eight 自动重建两台利维坦，Neko 使用前一批的实际索引。
./tools/Invoke-BheChecks.ps1 -Test 'TestBfeTrioRunner#testBuildEight'
./tools/Invoke-BheChecks.ps1 -Test 'TestBfeTrioRunner#testBuildNeko'
./tools/Invoke-BheChecks.ps1 -Test 'EightPlayerIntegrationTest,GenhaV2MediaTest,MenuOutlinesTest,NamedModPacksTest,AkaoEnhancementTest,AppendedRosterTest,QuickExitPluginTest,LeviathanBossTest'
python -B tools/bfe_source/test_genha_v2.py
```

只调整两台利维坦时使用 `./tools/Invoke-ModPipeline.ps1 -From Eight`。只改特典四人、早期退场或关卡输入时，从 `-From Neko` 续跑。更改上游公共表后应重建受影响的下游，检查 `Tama02.waz`、`Tama04.waz`、`Laser.waz` 的原始前缀和所有新增引用。

动作脚本依赖 `target/classes` 中的 Java 编解码器。等 Maven 结束再运行脚本，避免重新编译期间读到不完整的类。每次转换的中间 JSON 与二进制都在独立临时目录里处理，正常或异常返回时自动清理。显式请求 `--preview` 时保留本次预览成品。

五份回执依次位于 `target/bfe-{playable,trio,second,eight,neko}-builds` 各自的 `latest.json`。每层成功后仅回收本层上一份受管构建。最终 05 以 Neko 累计包为基础。03 中保留第 41 组 `TOORU` 的 24 条录音，05 中独立登记第 50 组 `TOORU2` 的 9 条机械声和 4 条剧情短句。后续见[本地交付与回退](../bfe_delivery/README.md)。

## 格式参考

结构字段对照 [johalon/BsdxModKit](https://github.com/johalon/BsdxModKit/tree/a7132c3f6548e2497d0219de5fc2c845d0e3fe3c/tools) 的 BFE WAZ、SPR 及 GR2 工具。MZX 指令对照本地 CARbro-Mod 的 `ArcFormats/HuneX/Decoder.cs`。两者不参与构建和运行。游戏及媒体权利归原权利人。两项参考实现的 MIT 许可声明如下。

```text
Copyright (c) 2026 BsdxModKit contributors
Copyright (C) 2026 by morkt

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
