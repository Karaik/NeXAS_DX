# Stage Studio 关卡工坊

在转换器顶部点击 **Stage Studio**，或直接启动本地的 `target/NeXASStageStudio/NeXASStageStudio.exe`。打开后会显示 [OVERDRIVE 示例工程](../src/main/resources/stage/overdrive.json)。独立版会查找同级的 `bhe-user-playable/game`。如果没有自动连接，点右上角 **Connect Game**，选择带 01、02、03、05 的组合版游戏目录。

Stage Studio 在 v1.3.0 发布后加入 `develop`。旧版 **Hell Script** 仍可对照原版 BIN 和汇编。两个窗口各自维护数据。新编辑器通过 [HellStage](../src/main/java/com/giga/nexas/stage/compiler/HellStage.java) 和资源编解码器操作游戏文件，可以单独运行。

![第 110 关 Knuckle Carnival 的开场编队和增援](../docimages/readme/stage-studio.webp)

界面、地图名和机体名使用英文。示例关卡列表和提示显示英文译名。只有点击 **Stage → Edit in-game text** 才会看到可编辑的游戏原文。只改阵形和数值时，导出会保留原来的日文标题和说明。

## 从第一关动手

1. **改阵型**。在左侧选中「101 Point Blank」，拖动橙色敌机，按住 Shift 吸附到 16 单位网格。拖动绿色 P 会移动整组。双击空地加入敌机，右侧下拉列表选择机体。拖动空地平移地图，滚轮缩放。
2. **改关卡**。在右侧切到 **Stage**，可以改难度、BGM、玩家能量和敌阵中心。点 **Edit in-game text** 编辑标题与说明。按 Enter 或离开输入框提交。地图名称按钮可打开原版 70 张地图的选择器。切换地图后先点 **Fit Map** 检查位置，再点 **Fit Units** 检查间距。
3. **改增援**。点下方的 **Wave 1**，把**Left ≤ 1** 调成 **On clear**，第一批援军就会等开场敌人全部退场再开始计时。也可以选**Timer**。同一批同时到场。游戏决定增援的落点，地图只画开场阵容。
4. **保存**。按 Ctrl+S 保存 JSON。Ctrl+Z 撤销，Ctrl+Y 重做。用 **Project → Save As** 保留另一套方案。导入本工具生成的包时选 **Project → Import Stages from PAC**，可恢复机体、数值、位置、地图、触发条件与增援顺序。工程名需重新填写。
5. **导出**。选择 **Export Pack** 和写入模式，再选一个游戏目录外的输出位置。程序新建带时间的文件夹，只写一份 `05ModBfe.pac`。关卡表、脚本和角色 AI 会先回读，封包完成后逐成员校验。结束游戏，备份原 05，再将新文件放入同版游戏的 `game` 目录。其他五件文件保持不变。

| 写入模式 | 游戏中的位置 | 注意事项 |
| --- | --- | --- |
| 追加 | 从第 101 关开始，最多 39 关 | 保留原版 100 关和原序号。工程内从 1 连续编号，有空号时可用 **Project → Renumber in List Order** |
| 覆盖 | 工程编号直接对应 1～100 | 会沿用对应位置的既有成绩。适用于有意替换指定原版关卡 |

导出始终从原版 `Update.pac` 读取菜单与入口。每次导出包含当前工程的完整关卡集合。想在上个工程上再加一关，先打开那个 JSON 或导入已有的关卡版 05。其他作者任意编写的原版 BIN 需要用 **Hell Script** 分析。

## 关卡和机体

| 参数 | 范围和行为 |
| --- | --- |
| 标题、说明 | Windows-31J，分别最多 30 和 210 字节。说明中用 `@n` 换行 |
| 地狱度与 CPU | 0～101。OVERDRIVE 全部为 101。独立的固定敌方 CPU 等级取 10 |
| 开场阵容 | 1～8 台。敌机位置相对于中心。玩家出生于中心下方 400，沿用选人界面的机体和装备 |
| 地图 | 原版地图 1～70。贴图从本地 Bmp.pac 读取，每格 16 单位。**Tile Flags** 高亮非零格，具体效果以游戏为准。引擎可能微调出生点 |
| 增援 | 每批 1～8 台，每关最多 11 台后备。全场最多 8 种敌机。按顺序等待触发，计时上限 4,500 帧 |
| 机体参数 | 耐久参数 1～999，初始能量 0～200。玩家和敌方的能量分别设置 |

[专用 AI](../src/main/java/com/giga/nexas/stage/ai/HellPilotAi.java) 把 `HELL_EX` 加在每台移植机体原有的行为表之后，仅通过关卡部署参数选用。20 台合计 180 条移动、310 条攻击，其中 38 条为必杀技规则。每台的接近、远射、对空、反击和后续动作见[机体策略](../src/main/java/com/giga/nexas/stage/ai/HellPilotTactics.java)。

## OVERDRIVE 选关表

原版 100 关之后开放以下 20 关，每关用一种不同的机体领队。表中位置是原生菜单序号，名称列依次列出编辑器英文名和游戏内原名。增援栏按批次列出每次的数量，括号表示触发方式和后续等待帧数。

| 关卡 | 名称 | 地图 | 领队 | 开场 | 增援 |
| ---: | --- | --- | --- | ---: | --- |
| 101 | Point Blank ／ 零距離の挨拶 | アリーナ | 相馬 透 | 3 | 2（≤1 +45） → 3（清场 +70） |
| 102 | Cherry Blossom Trap ／ 桜花包囲網 | 星修学園グラウンド | 月詠 | 4 | 2（≤2 +68） → 2（≤1 +40） |
| 103 | Wolf Pack ／ 狼の食卓 | 狼の庭 | ゲンハ | 3 | 2（定时 +300） → 3（≤1 +55） |
| 104 | Crossfire ／ 堤防の交差点 | 河川敷 | 三納岸 ユーリ | 4 | 2（≤1 +20） → 3（≤1 +96） |
| 105 | White Night Echo ／ 白夜の残響 | 現実の草原（夜） | 鈴宮 凪 | 3 | 2（≤1 +144） → 2（≤1 +72） → 2（≤1 +22） |
| 106 | Barrage Overload ／ 弾幕測定不能 | ブートキャンプ2 | フレイア | 4 | 2（定时 +480） → 3（≤1 +55） |
| 107 | Running Game ／ 疾走遊戯 | 遺棄されたアーケード | 海東 直翔 | 3 | 1（≤2 +36） → 2（≤1 +45） → 3（≤1 +32） |
| 108 | No Return ／ 帰還禁止 | イーサ・リターントリップ | みさき | 4 | 2（≤2 +60） → 3（清场 +52） |
| 109 | Retake the Bridge ／ 艦橋を奪還せよ | フェンリルベースＣＩＣ | 八木澤 宗次 | 3 | 2（≤1 +90） → 2（≤1 +30） → 2（清场 +60） |
| 110 | Knuckle Carnival ／ 拳闘祭 | コロッセオ | カトウ | 4 | 3（≤1 +24） → 2（清场 +84） |
| 111 | Auxiliary Power ／ 補助電源、全開 | 旧軍施設・副動力炉制御室 | ヴィルヘルム | 4 | 1（≤2 +72） → 1（≤2 +50） → 3（≤1 +35） |
| 112 | Break the Canopy ／ 天蓋突破 | アーク・ゲート | 岩永 礎 | 4 | 2（定时 +420） → 3（≤1 +30） |
| 113 | Masquerade ／ 仮面舞踏会 | スマックジャックズ・テリトリー | バチェラ | 3 | 2（≤2 +80） → 2（≤1 +50） → 2（清场 +68） |
| 114 | Prison Guards ／ 監獄の番人 | NPC業者・監禁獄 | クーウォン | 4 | 2（≤1 +25） → 3（≤1 +25） |
| 115 | Scarlet Grace ／ 緋色の猶予 | NPC業者・メンテナンスルーム | 紫藤 彩音 | 4 | 2（定时 +390） → 2（≤2 +60） → 2（清场 +60） |
| 116 | Moonlit Chapel ／ 月下の礼拝堂 | ドミニオン構造体・礼拝堂 | 笹桐 月菜 | 3 | 3（≤1 +54） → 2（≤1 +22） → 2（清场 +80） |
| 117 | Sisters of the Deep ／ 深淵の姉妹 | ドミニオン構造体・礼拝堂2 | 橘 玲佳 | 3 | 2（≤2 +120） → 2（≤1 +75） → 2（清场 +50） |
| 118 | Threads of Ruin ／ 綻びの糸 | 綻びる世界 | 水坂 憐 | 4 | 2（≤2 +95） → 2（≤2 +85） → 3（清场 +50） |
| 119 | Azure Finale ／ 蒼き終末 | 滅びる世界 | 瀧沢 蒼 | 5 | 2（定时 +480） → 3（≤1 +45） → 3（≤1 +36） |
| 120 | The World Goes On ／ 世界の続き | 続く世界 | 柊 赤緒 | 4 | 3（≤2 +90） → 3（≤1 +60） → 3（≤1 +28） |

## 从源码运行

使用项目的 JDK 17 和 Maven 配置执行 `mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile`。在 IDE 中启动 [StageStudioApplication](../src/main/java/com/giga/nexas/stage/studio/StageStudioApplication.java)，或在转换器顶部打开 **Stage Studio**。可用启动参数 `--game=D:\Games\DiveX\game` 指定本地游戏目录。当前工坊只编译自己的结构化工程，不会改写原版地图地形。

```powershell
./tools/Invoke-BheChecks.ps1 -Test 'HellStageCompilerTest,OverdriveTest,HellPilotAiTest,StudioTest'
```

`StudioTest` 的实包往返测试使用本机试玩目录。没有完整游戏时仍可运行纯工程、历史、编译器和 AI 的基础检查。原始角色素材测试还需要从组合版提取的 MEK/WAZ。发布和验收入口见[关卡版交付](../tools/bfe_delivery/README.md#关卡版交付)。

## 验证范围

[逐关记录](../src/test/resources/bhe-runtime-evidence-20261215/overdrive.json)覆盖 5 次后台静音会话。20 台新增机体各以玩家身份进入一关。83 台实际出现的敌机均有 CPU 更新和原生攻击记录，20 种敌方机体共发动 789 次攻击。116 个后备位置全部核对了登记信息，10 台定时增援实际登场。

测试时玩家没有操作，20 次战斗均以玩家败北结束。其余增援的击破门槛、通关结算和难度平衡尚未逐关实测。地图脚本仅使用角色 MOD 和原生游戏已有资源。参见[实机复测命令](../tools/bhe_background_test/README.md#overdrive)和[关卡编译器](../src/main/java/com/giga/nexas/stage/compiler/HellStageCompiler.java)。

另一次安装后复测先使用月詠进入原版第 100 关，再切换相馬透进入追加的第 120 关。两次使用同一可见行，自动化先离开旧高亮再核对新行号，确保没有误选。[原版与追加版连续选择记录](../src/test/resources/bhe-runtime-evidence-20261215/overdrive-menu.json)
