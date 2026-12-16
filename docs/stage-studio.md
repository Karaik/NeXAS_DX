# Stage Studio 关卡工坊使用说明

**版本对应**　当前本地工坊匹配 123 ID 组合包，选机界面保留前 70 格并追加 20 格。此前的 v1.4.0 安装包使用旧机体编号，不能直接编辑新版游戏。读取旧版工程后另存一份新版 JSON，旧工程留作回退。

只想看代码和文字，可直接打开 **NeXASStageStudio-SFW.exe**。另见[纯文字模式图解 40–49](sfw.md)，该页不含游戏画面。按 **F8** 可在两种模式间切换。

打开 **NeXASStageStudio.exe**，初始工程是 [OVERDRIVE](../src/main/resources/stage/overdrive.json)。每个金色指示框都有编号，按图下方的同号说明操作。点击图片可放大。

[01–10 主界面](#主界面) · [11–22 编队与数值](#编队与数值) · [23–25 选图](#选择地图) · [26–36 两种伪代码](#两种伪代码) · [37–39 导出](#导出与安装) · [40–49 纯文字](sfw.md) · [20 关一览](#overdrive-选关表)

本地交付目录中的 `target/NeXASStageStudio/使用说明.html` 可直接双击，支持离线放大图片。只看纯文字界面可打开同目录的 `SFW.html`。

**第一次使用**　先用 **01** 另存工程，再选 **04** 中的第 110 关，完成 **12** 的阵形调整，最后点 **10** 导出。想直接玩，见[玩家指南](project-deep-dive/bhe-playable-rework/玩家指南.md)。

[v1.4.0](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.4.0) 提供工坊和转换器的常规、SFW 两种启动方式。本地版位于 `target/NeXASStageStudio/NeXASStageStudio.exe`，也可以从转换器顶部打开 **Stage Studio**。程序会查找同级的 `bhe-user-playable/game`，素材来自你本机的组合版游戏。

## 主界面

![工坊主界面，编号 40 标出 SFW，01 到 10 标出工程、名称、游戏目录、选关、地图、敌我位置、波次、脚本和导出](../docimages/readme/stage-studio.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **01** | Project · Open · Save | **Project → Save As** 保留副本。**Open** 读取工程，**Save** 或 Ctrl+S 保存 JSON。弯箭头和 Ctrl+Z、Ctrl+Y 用于撤销、重做。 |
| **02** | Names · EN / JP | 在英文名和日文名之间切换。关卡、地图、机体名称一起变化，控件仍为英文，游戏文本保持原值。 |
| **03** | Connect Game / Connected | 选含有 `05ModBfe.pac` 的游戏目录。连上后显示 **Connected**，下方状态栏显示地图与机体数量。 |
| **04** | 左侧关卡列表 | 选中 **110 Knuckle Carnival**。可在上方搜索关卡编号、英文名、日文名或地图名。下方 **+ New / Copy / Delete** 分别新建、复制和删除关卡。 |
| **05** | Hell 与地图名称 | 图中为地狱度 101、地图 **Offshore Walkway 5**。点击地图名进入 **23–25**。改难度用 **17**。 |
| **06** | 四个敌方标记 | 点选机体或拖动它。按住 Shift 吸附到 16 单位网格，双击空地加敌机。拖空白处平移，滚轮缩放。 |
| **07** | 绿色 P | 玩家出生点。拖动 P 会平移整组开场机体，保留阵形。进入游戏后使用玩家自己选的机体。 |
| **08** | Waves | **Start** 显示开场阵容，图中只有四台首发。自制关卡可点右侧 **+ Wave**，再按 **20–22** 设置触发条件。 |
| **09** | Script | 打开当前关的脚本编辑器，快捷键 Ctrl+E。高级和低级两种视图都能修改并应用到主界面。 |
| **10** | Export Pack | 将整个工程导出为关卡包。写入模式和目标文件夹见 **37–39**。 |

图中 **40 SFW** 可在当前关卡的可视化布阵与纯文字界面之间切换。按 **F8** 也能切换，详见[纯文字图解 40–49](sfw.md)。

## 编队与数值

下图并排放了三种界面状态。左侧是 **Enemies**，中间是 **Stage**，右侧是新增一批援军后的自制示例。**当前 20 关只有四台首发敌机，没有增援。**

![编号 11 到 22 依次标示敌机列表、阵形、单机参数、关卡参数和自制增援规则](../docimages/readme/guide/inspector.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **11** | Starting enemies | 四行对应 **06** 中的 01～04 号标记。点一行即可切换正在编辑的机体，右侧数字为耐久参数。 |
| **12** | + Add Enemy · Formation | 正好有四台首发时出现 **Formation**。可套用原版第 72、75、77、83、86、90 关的镜像阵形。只移动位置，不换机体。 |
| **13** | Unit 下拉列表 | 选机型。图中 `110 Kato` 的 110 是机体编号，地图上显示的是该机在本关的部署序号 01。 |
| **14** | Durability · Initial EN | 当前这一台的耐久和开场能量。图中カトウ的耐久为 745，能量为 0。按 Enter 或离开输入框提交。 |
| **15** | X offset · Y offset | 相对 **19** 的偏移。左右镜像时令 X 互为相反数、Y 相同，如 `(-50, 50)` 与 `(50, 50)`。 |
| **16** | Edit in-game text | 编辑实际写进游戏的标题和说明。界面显示英译时，点这里仍能查看日文原文。说明中的 `@n` 表示换行。 |
| **17** | Stage slot · Hell level · BGM · Player EN | 追加模式下工程序号 10 对应游戏第 110 关。图中的 55 是**玩家**起始能量，敌机能量在 **14** 设置。 |
| **18** | Enemy attack (%) | 全关敌方打击、射击攻击力。100 为基准，当前为 70。玩家攻击力不受这项影响，实际扣血还受防御和连段修正影响。 |
| **19** | Formation center · Choose Map | 图中的阵形中心为 `(2232, 1544)`，玩家出生于 `(2232, 1944)`。点 **Choose Map** 也能进入选图界面。 |
| **20** | Wave rules | 示例中选择 **Left ≤ 3**、等待 90 帧。敌方从四台降至三台或更少后才开始计时。**On clear** 等待清场，**Timer** 只计时。 |
| **21** | Wave 1 | 本批的机体列表。由游戏分配落点，所以地图仍展示开场阵容。多批按顺序等待触发，同一批同时到场。 |
| **22** | 援军机体与数值 | 本例选择首发中没有的 **Ayane Shido**，耐久 520、能量 0。若要始终保持最多四台在场，每少一台最多补一台。 |

**照图改一次阵形**　选第 110 关，点 **12 → Box · DX 83**，看到地图上的四台敌机变成方阵。按 Ctrl+Z 即可回到原来的 **Chevron · DX 72**。这一步无需改脚本。

## 选择地图

从 **05** 或 **19** 打开。以下是选中 BHE 分类时的列表。

![编号 23 是地图搜索，24 是来源筛选，25 是地图缩略图](../docimages/readme/guide/maps.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **23** | 搜索框 | 输入地图编号、英文名、日文名或资源文件名。输入 373 可找到第 101 关使用的荒野。 |
| **24** | 来源筛选 | **BHE** 有 112 张可用地图，**DiveX** 有 70 张，**All maps** 合并显示。旧角色包缺少 BHE 依赖时，列表会更短。 |
| **25** | 地图卡片 | 点击缩略图切换。阵形中心会移到新地图中部。返回主界面用 **Fit Map** 看边界，再用 **Fit Units** 看机体间距。 |

## 两种伪代码

点 **09** 打开脚本草稿。两个视图编辑同一关，切换时会先解析当前内容。语法错误会指出所在行并保留草稿。只想用鼠标编排时，可以直接跳到[导出与安装](#导出与安装)。

### High-level

![高级脚本界面，26 到 32 对应视图切换、源码、参数、阵容、参考栏、检查和应用](../docimages/readme/guide/script.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **26** | High-level / Low-level | 高级视图用机体代号和相对坐标，低级视图显示游戏原生调用与绝对坐标。 |
| **27** | Load · Save Source | 以当前视图的语法读取或另存源文件。需要保留手写注释、常量和排版时，请用 **Save Source**。 |
| **28** | 关卡参数 | 图中是地图 434、地狱度 101、BGM 57、敌方攻击力 70%、玩家能量 55。与 **17–19** 的数值对应。 |
| **29** | opening | 每条 `unit` 是一台首发敌机。`at` 写相对偏移，`hp` 写耐久参数，`energy` 写该机开场能量。 |
| **30** | 右侧参考栏 | 向下滚动查机体代号和地图编号，点击条目可插入当前光标位置。 |
| **31** | Check | 按 F5 检查草稿和可用地图边界。**Reset** 重新载入画布上的配置。 |
| **32** | Apply to Stage | 按 Ctrl+Enter 应用，回到地图。可以用 Ctrl+Z 一次撤销，随后用 **01** 保存工程。 |

**将四行改成两排**　下面与第 110 关使用相同地图和阵位。示例用 `let` 把四台耐久统一为 460，便于看出修改效果。`from` 是首机位置，`step` 是下一台相对上一台的位移。

```text
let armor = 460
map 434 at (2232, 1544)
level 101
music 57
enemy attack 70
player energy 55

opening {
  line katou, naoto from (-50, 50) step (100, 0) hp armor energy 0
  line genha, tsukuyomi from (-100, 0) step (200, 0) hp armor energy 0
}
```

想复现 **20–22** 的自制增援，可在上面的右花括号后加上以下片段。

```text
when enemies <= 3 wait 90 {
  unit ayane hp 520 energy 0
}
```

`when clear wait 60` 表示清场后等待 60 帧。`when timer wait 180` 表示单纯计时 180 帧。行尾可用 `//` 写注释。

### Low-level

![低级脚本界面，33 到 36 对应原生调用、地图、部署和机体参数](../docimages/readme/guide/native.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **33** | Low-level | 查看入口 1002 中可编辑的原生调用。每行一条，使用十进制整数。 |
| **34** | entry · LoadMap | 第一个地图参数 434 对应图 **05** 的 Offshore Walkway 5。 |
| **35** | InitDeployMek | 槽 0 表示玩家，1～4 对应四台敌机。第一台敌机 X 为 2232 − 50 = 2182，Y 为 1544 + 50 = 1594。 |
| **36** | SetMekEnergy · SetMekBuff | 图中玩家槽 0 能量 55，敌方槽 1 能量 0。3 和 4 分别是打击、射击攻击修正，填 −30 对应 **18** 的 70%。 |

`CreateMekWithoutDeploy` 从 100 号预备槽开始，`MidDeployPreparedMek` 登记触发条件。敌方两项攻击修正须成对且全关一致。编译器负责资源加载、释放、AI、镜头和胜负条件。两个视图只接受可以回写到可视化模型的内容。完整自由格式 BIN 与汇编可在转换器的旧脚本工具中单独编辑。

## 导出与安装

先用 **01** 保存工程，再点 **10 Export Pack**。每次导出的内容是当前整个工程。想保留已有自制关卡时，先打开原 JSON，或选 **Project → Import Stages from PAC** 从之前导出的 05 恢复工程。

![导出选项，37 追加、38 覆盖、39 选择目录](../docimages/readme/guide/export.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **37** | Append after the 100 original stages | OVERDRIVE 使用这一项。保留原版 100 关，工程从 1 连续编号，最多追加 39 关。编号有空缺时用 **Project → Renumber in List Order**。 |
| **38** | Replace the original stages at the selected slots | 覆盖对应原版关卡。工程编号直接对应 1～100，沿用这些位置的既有成绩。 |
| **39** | Choose Folder | 选游戏目录外的文件夹。程序创建带时间的新目录，里面只有一份 `05ModBfe.pac`。 |

关闭游戏并备份旧的 `game/05ModBfe.pac`。把 **39** 导出的文件复制到同一版本的组合包 `game` 目录，其他五件文件保持原样。重新进入「バルド地獄」，在第 100 关之后查找新增关卡。安装后若想恢复，关闭游戏再换回备份的 05。

## 关卡和机体

| 参数 | 范围和行为 |
| --- | --- |
| 标题、说明 | Windows-31J，分别最多 30 和 210 字节。说明中用 `@n` 换行 |
| 地狱度与 CPU | 0～101。OVERDRIVE 全部为 101。独立的固定敌方 CPU 等级取 10 |
| 开场阵容 | 1～8 台。敌机位置相对于中心。玩家出生于中心下方 400，沿用选人界面的机体和装备 |
| 地图 | 原版 70 张和 BHE 112 张。地图按组合包优先级查找，原版回退到 Bmp.pac。每格 16 单位。**Tile Flags** 高亮非零格，具体效果以游戏为准。引擎可能微调出生点 |
| 增援 | 每批 1～8 台，每关最多 11 台后备。全场最多 8 种敌机。按顺序等待触发，计时上限 4,500 帧 |
| 机体参数 | 耐久参数 1～999，初始能量 0～200。玩家和敌方的能量分别设置 |

[专用 AI](../src/main/java/com/giga/nexas/stage/ai/HellPilotAi.java) 把 `HELL_EX` 加在每台移植机体原有的行为表之后，仅通过关卡部署参数选用。20 台合计 180 条移动、310 条攻击，其中 38 条为必杀技规则。每台的接近、远射、对空、反击和后续动作见[机体策略](../src/main/java/com/giga/nexas/stage/ai/HellPilotTactics.java)。

## OVERDRIVE 选关表

第 101～120 关都在 BHE 地图开场。敌方初始能量为 0，打击与射击基础攻击力为 70%。每关四台不同敌机同时登场，没有预备机。对照原版 100 关的 `InitDeployMek` 部署指令后，选用了六组以玩家为中轴的原版坐标。下表的 DX 编号表示阵形来源，敌方列按原生部署槽位顺序列出。

| 游戏编号 | 英文名 ／ 日文名 | BHE 地图 | DX 阵形 | 开场机体 |
| ---: | --- | --- | ---: | --- |
| 101 | Point Blank ／ 零距離の挨拶 | 373 · 荒野01 | 86 | 相馬 透、海東 直翔、三納岸 ユーリ、月詠 |
| 102 | Cherry Blossom Trap ／ 桜花包囲網 | 399 · アウトサイダー区画03：夕方 | 75 | 月詠、三納岸 ユーリ、鈴宮 凪、岩永 礎 |
| 103 | Wolf Pack ／ 狼の食卓 | 423 · 屑鉄広場07：テロリスト拠点 | 72 | ゲンハ、カトウ、海東 直翔、クーウォン |
| 104 | Crossfire ／ 堤防の交差点 | 428 · 海上通路02 | 90 | 三納岸 ユーリ、フレイア、みさき、鈴宮 凪 |
| 105 | White Night Echo ／ 白夜の残響 | 468 · 野神サナトリウム01：夜 | 77 | 鈴宮 凪、みさき、三納岸 ユーリ、カトウ |
| 106 | Barrage Overload ／ 弾幕測定不能 | 381 · 荒野05 | 83 | フレイア、岩永 礎、みさき、海東 直翔 |
| 107 | Running Game ／ 疾走遊戯 | 388 · 廃墟06 | 86 | 海東 直翔、カトウ、八木澤 宗次、三納岸 ユーリ |
| 108 | No Return ／ 帰還禁止 | 448 · バイオ施設02 | 75 | みさき、月詠、瀧沢 蒼、カトウ |
| 109 | Retake the Bridge ／ 艦橋を奪還せよ | 463 · 戦艦内部 | 83 | 八木澤 宗次、紫藤 彩音、笹桐 月菜、クーウォン |
| 110 | Knuckle Carnival ／ 拳闘祭 | 434 · 海上通路05 | 72 | カトウ、海東 直翔、ゲンハ、月詠 |
| 111 | Auxiliary Power ／ 補助電源、全開 | 486 · バルドルシステム | 90 | ヴィルヘルム、岩永 礎、フレイア、三納岸 ユーリ |
| 112 | Break the Canopy ／ 天蓋突破 | 420 · 屑鉄広場06：戦艦上 | 86 | 岩永 礎、フレイア、鈴宮 凪、海東 直翔 |
| 113 | Masquerade ／ 仮面舞踏会 | 480 · 自宅構造体03 | 77 | バチェラ、相馬 透、ゲンハ、クーウォン |
| 114 | Prison Guards ／ 監獄の番人 | 464 · リンカネーター | 83 | クーウォン、八木澤 宗次、紫藤 彩音、バチェラ |
| 115 | Scarlet Grace ／ 緋色の猶予 | 457 · 戦艦03 | 90 | 紫藤 彩音、笹桐 月菜、八木澤 宗次、バチェラ |
| 116 | Moonlit Sanatorium ／ 月下の療養所 | 473 · 野神サナトリウム04 | 75 | 笹桐 月菜、紫藤 彩音、クーウォン、相馬 透 |
| 117 | Sisters of the Deep ／ 深淵の姉妹 | 485 · 海神の中枢02 | 86 | 橘 玲佳、水坂 憐、クーウォン、笹桐 月菜 |
| 118 | Threads of Ruin ／ 綻びの糸 | 495 · ESの海02 | 77 | 水坂 憐、橘 玲佳、相馬 透、ゲンハ |
| 119 | Azure Finale ／ 蒼き終末 | 504 · 天ヶ原：亡者融合 | 72 | 瀧沢 蒼、鈴宮 凪、フレイア、カトウ |
| 120 | The World Goes On ／ 世界の続き | 505 · 地獄の門 | 83 | 柊 赤緒、相馬 透、月詠、瀧沢 蒼 |

## 从源码运行

使用项目的 JDK 17 和 Maven 配置执行 `mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile`。在 IDE 中启动 [StageStudioApplication](../src/main/java/com/giga/nexas/stage/studio/StageStudioApplication.java)，或在转换器顶部打开 **Stage Studio**。可用启动参数 `--game=D:\Games\DiveX\game` 指定本地游戏目录。当前工坊只编译自己的结构化工程，不会改写原版地图地形。

```powershell
./tools/Invoke-BheChecks.ps1 -Test 'HellStageCompilerTest,OverdriveTest,HellPilotAiTest,StudioTest,EnglishStudioTest,EncounterScriptTest,NativeStageScriptTest,ScriptDraftTest,SfwModeTest,MainViewFxmlSmokeTest,MainViewHellEditorInteractionTest,BheArenaAssetsTest'
```

`StudioTest` 的实包往返测试使用本机试玩目录。没有完整游戏时仍可运行纯工程、历史、编译器和 AI 的基础检查。原始角色素材测试还需要从组合版提取的 MEK/WAZ。发布和验收入口见[关卡版交付](../tools/bfe_delivery/README.md#关卡版交付)。

## 版本说明

123 ID 版工坊将 BFE 机体登记为 114～122，原版 ID 0～102 保留。新工程写入 `rosterVersion: 2`，读取旧版无版本工程时会迁移开场和增援里的九个旧 BFE 编号，重新保存不会二次迁移。独立脚本文本中的数字仍按当前 ID 解释。建议在高级脚本中使用机体代号。

[当前 20 关实机记录](../src/test/resources/bhe-runtime-evidence-20261216/roster-123.json)覆盖 20 名玩家和 80 台敌机。此前的[多批增援记录](../src/test/resources/bhe-runtime-evidence-20261215/overdrive.json)和[跨页记录](../src/test/resources/bhe-runtime-evidence-20261215/overdrive-menu.json)仅供历史对照。
