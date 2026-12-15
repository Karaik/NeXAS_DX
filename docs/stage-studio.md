# Stage Studio 关卡工坊

在转换器顶部点击 **Stage Studio**，或直接启动本地的 `target/NeXASStageStudio/NeXASStageStudio.exe`。打开后会显示 [OVERDRIVE 示例工程](../src/main/resources/stage/overdrive.json)。独立版会查找同级的 `bhe-user-playable/game`。如果没有自动连接，点右上角 **Connect Game**，选择带 01、02、03、05 的组合版游戏目录。

Stage Studio 在 v1.3.0 发布后加入 `develop`。旧版 **Hell Script** 仍可对照原版 BIN 和汇编。两个窗口各自维护数据。新编辑器通过 [HellStage](../src/main/java/com/giga/nexas/stage/compiler/HellStage.java) 和资源编解码器操作游戏文件，可以单独运行。

![第 110 关 Knuckle Carnival 的镜像阵形](../docimages/readme/stage-studio.webp)

界面保持英文。右上角 **Names → EN / JP** 可切换关卡、地图和机体的显示名，搜索支持两种名称。切换不会触发未保存标记，也不会改动关卡编号、脚本或存档。用 **Stage → Edit in-game text** 编辑游戏原文。

## 从第一关动手

1. **改阵型**。在左侧选中「101 Point Blank」，拖动橙色敌机，按住 Shift 吸附到 16 单位网格。拖动绿色 P 会移动整组。双击空地加入敌机，右侧下拉列表选择机体。拖动空地平移地图，滚轮缩放。
2. **改关卡**。在右侧切到 **Stage**，可以改难度、BGM、玩家能量和敌阵中心。点 **Edit in-game text** 编辑标题与说明。按 Enter 或离开输入框提交。点击地图名称，按 **BHE**、**DiveX** 或 **All maps** 筛选。切换地图后先点 **Fit Map** 检查位置，再点 **Fit Units** 检查间距。
3. **换阵形或添加增援**。正好四台开场敌机时，**Enemies → Formation** 可套用六种镜像阵形。示例工程每关只用这四台。若自制关卡需要增援，点 **+ Wave**，选一个没有使用过的机型，设置 **Left ≤ 3** 或 **On clear**，可让它在击破后登场。增援落点由游戏分配。
4. **保存**。按 Ctrl+S 保存 JSON。Ctrl+Z 撤销，Ctrl+Y 重做。用 **Project → Save As** 保留另一套方案。导入本工具生成的包时选 **Project → Import Stages from PAC**，可恢复机体、数值、位置、地图、触发条件与增援顺序。工程名需重新填写。
5. **导出**。选择 **Export Pack** 和写入模式，再选一个游戏目录外的输出位置。程序新建带时间的文件夹，只写一份 `05ModBfe.pac`。关卡表、脚本和角色 AI 会先回读，封包完成后逐成员校验。结束游戏，备份原 05，再将新文件放入同版游戏的 `game` 目录。其他五件文件保持不变。

| 写入模式 | 游戏中的位置 | 注意事项 |
| --- | --- | --- |
| 追加 | 从第 101 关开始，最多 39 关 | 保留原版 100 关和原序号。工程内从 1 连续编号，有空号时可用 **Project → Renumber in List Order** |
| 覆盖 | 工程编号直接对应 1～100 | 会沿用对应位置的既有成绩。适用于有意替换指定原版关卡 |

导出始终从原版 `Update.pac` 读取菜单与入口。每次导出包含当前工程的完整关卡集合。想在上个工程上再加一关，先打开那个 JSON 或导入已有的关卡版 05。其他作者任意编写的原版 BIN 需要用 **Hell Script** 分析。

## 两种伪代码

主界面默认显示地图。选中关卡，按 **Ctrl+E** 或点击地图工具条的 **Script** 打开当前关的草稿。两种视图都可以修改并应用到同一份可视化工程。**F5** 检查脚本，**Ctrl+Enter** 将草稿作为一次编辑应用到当前关，回到主界面后可用 **Ctrl+Z** 撤销。

| 视图 | 编辑内容 | 坐标 |
| --- | --- | --- |
| High-level | 机体代号、耐久、能量、地图、音乐、地狱度、阵列和增援触发条件 | 敌机使用相对部署中心的偏移 |
| Low-level | 对应原生入口 1002 的部署、参数和增援调用 | 使用地图上的绝对坐标 |

### High-level

下面的示例创建左右对称的四机开场。使用常量与 `line` 可以一次排列多台机体，`from` 指第一台的位置，`step` 指每台之间的位移。机体既能写右侧列表中的代号，也能直接写编号。

```text
let armor = 460
map 373 at (1784, 3288)
level 101
music 48
enemy attack 70
player energy 60

opening {
  line tooru, naoto from (-75, 50) step (150, 0) hp armor energy 0
  line tsukuyomi, yuri from (-50, -25) step (100, 0) hp armor energy 0
}
```

自制工程如需在击破后增加一台不同的敌机，可在上面的右花括号后加上以下片段。敌机从四台降至三台或更少后才开始等待 90 帧。当前 OVERDRIVE 成品没有这批增援。

```text
when enemies <= 3 wait 90 {
  unit genha hp 520 energy 0
}
```

`when clear wait 60` 表示清场后等待 60 帧。`when timer wait 180` 表示纯计时，只用于需要定时事件的自制关卡。每批使用大括号，增援无需填写位置。行尾可用 `//` 写注释。

### Low-level

该视图从实际生成的指令中还原可编辑的原生调用，每行一条。示例中的部署中心为 `(1784, 3288)`，玩家位置为 `(1784, 3688)`，第一台敌机的绝对位置为 `(1709, 3338)`。下面只摘录三条，不是完整脚本。

```text
syscall LoadMap(373, 0, 1)
syscall InitDeployMek(0, 1, -1, 16, 1784, 3688, 1000, 180)
syscall InitDeployMek(1, 2, 10, 10, 1709, 3338, 3000, 0)
```

**Stage → Enemy attack (%)** 或高级脚本的 `enemy attack 70` 会把敌方打击、射击攻击力设为基础值的 70%。低级视图中对应每个敌方场地槽的 `SetMekBuff(slot, 3, -30)` 与 `SetMekBuff(slot, 4, -30)`，两项须成对且全关一致。玩家槽 0 不受影响。旧工程没有该字段时沿用原来的 100%。最终掉血还取决于防御、连击和其他修正。

`CreateMekWithoutDeploy` 从 100 号预备槽开始，`MidDeployPreparedMek` 负责登记登场条件。编译器成对生成资源加载与释放、AI、镜头和胜负条件。两个视图只接受可以回写到可视化模型的内容。无法表示的调用会提示所在行，草稿保留。完整自由格式 BIN 与汇编仍可在转换器的旧脚本工具中单独编辑。

**Save Source** 保存当前视图的原始文本，包括手写注释、常量和排版。**Load** 在当前视图中打开文本。关闭脚本窗口后，工程 JSON 保存的是已经应用的关卡数据，重新打开脚本时会按模型重建源码。标题和说明在 **Stage** 面板中独立编辑，切换视图不改游戏原文。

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
./tools/Invoke-BheChecks.ps1 -Test 'HellStageCompilerTest,OverdriveTest,HellPilotAiTest,StudioTest,EnglishStudioTest,EncounterScriptTest,NativeStageScriptTest,ScriptDraftTest,BheArenaAssetsTest'
```

`StudioTest` 的实包往返测试使用本机试玩目录。没有完整游戏时仍可运行纯工程、历史、编译器和 AI 的基础检查。原始角色素材测试还需要从组合版提取的 MEK/WAZ。发布和验收入口见[关卡版交付](../tools/bfe_delivery/README.md#关卡版交付)。

## 版本说明

本次四机镜像版在最后一次降低敌方攻击力、清空初始能量后未做实机测试。前代原版地图的[多批增援记录](../src/test/resources/bhe-runtime-evidence-20261215/overdrive.json)和[跨页选择记录](../src/test/resources/bhe-runtime-evidence-20261215/overdrive-menu.json)仅供历史对照。
