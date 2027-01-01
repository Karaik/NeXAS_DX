<p align="center">
  <a href="docimages/readme/amber-visor.svg"><img src="docimages/readme/dive-x.webp" width="100%" alt="NeXAS_DX 橙金面甲，左侧是蒼的シュベルティーガ，右侧是赤緒的モリビト２号"></a>
</p>

<p align="center"><a href="README.md">English</a> &nbsp;·&nbsp; <strong>简体中文</strong> &nbsp;·&nbsp; <a href="README_ja.md">日本語</a></p>

<p align="center">
  <strong>转换 NeXAS 游戏资源，编辑 BSDX 关卡，把其他作品的机体带进 DiveX。</strong>
</p>

<p align="center">
  <a href="https://github.com/Karaik/NeXAS_DX/releases/latest"><img alt="Windows x64 v1.5.0" src="https://img.shields.io/badge/Windows_x64-v1.5.0-e86422?style=flat-square"></a>
  <a href="pom.xml"><img alt="JDK 17" src="https://img.shields.io/badge/JDK-17-294461?style=flat-square"></a>
  <a href="pom.xml"><img alt="JavaFX 21" src="https://img.shields.io/badge/JavaFX-21-187ea7?style=flat-square"></a>
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/License-MIT-33435b?style=flat-square"></a>
</p>

<p align="center">
  <a href="docs/sfw.md">SFW</a> &nbsp;·&nbsp;
  <a href="docs/stage-studio.md">关卡工坊</a> &nbsp;·&nbsp;
  <a href="docs/workspace.md">桌面操作</a> &nbsp;·&nbsp;
  <a href="docs/project-deep-dive/bhe-playable-rework/玩家指南.md">玩家指南</a> &nbsp;·&nbsp;
  <a href="tools/bfe_delivery/README.md">构建 MOD</a> &nbsp;·&nbsp;
  <a href="docs/README.md">文档索引</a>
</p>

## Windows x64 · v1.5.0

**[直接下载 ZIP · 52.7 MiB](https://github.com/Karaik/NeXAS_DX/releases/download/v1.5.0/NeXASConverter-1.5.0-win-x64.zip)** · [发布说明](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.5.0) · [纯文字模式](docs/sfw.md)

完整解压 ZIP 后，从下面四个入口中选一个。已内置 Java，请保留程序旁边的 `app` 和 `runtime` 目录。游戏资源和角色 MOD 需另行准备。

> **v1.5.0** 默认白色界面，支持 127 个机体 ID，内置 50 关 OVERDRIVE 工程。用 **Project → Game Compatibility** 检查本机游戏版本。[性能对照与回归结果](docs/desktop-performance.md) · [推荐配装图解](docs/stage-studio.md#推荐配装)

| 用途 | 常规启动 | 纯文字启动 |
| --- | --- | --- |
| 用关卡工坊编排战斗 | `NeXASStageStudio.exe` | `NeXASStageStudio-SFW.exe` |
| 转换资源或编辑 BIN 脚本 | `NeXASConverter.exe` | `NeXASConverter-SFW.exe` |

## 同一关，地图和代码两种视图

关卡工坊默认显示白色界面，点 **Dark** 或按 **F7** 切换明暗。按 **F8** 切换地图与可编辑脚本。下图左右两边都是 **110 · Knuckle Carnival**，四台首发敌机、坐标和撤销记录始终对应同一份工程。

<p align="center">
  <a href="docimages/readme/stage-views.webp"><img src="docimages/readme/stage-views.webp" alt="当前版本第 110 关，左侧为白色地图界面，右侧为深色 SFW 脚本和坐标表" width="100%"></a>
</p>

**地图布阵** · 拖动机体、套用阵形或添加增援。按 Ctrl+E 打开 **Script**，用 **High-level** 编写阵形，或用 **Low-level** 编辑原生调用。

**纯文字模式** · 直接编辑脚本，按 **F5** 检查，按 **Ctrl+Enter** 应用。保留手写注释用 **Source → Save Source**。两种视图都能通过 **Names** 切换英日显示名。

**NIGHTMARE · 源码版** 保留原版 100 关，追加 156 关。用配套工坊的 **Project → Load NIGHTMARE · 101–256** 打开。168 是 BHE 的六机恶梦，180、194、200 改编自 DX 的三场恶梦。开场镜头按首发敌机的位置取景，阵型跨度大时分镜展示。

201～256 的地狱度均为 **∞**。其中 51 关四台首发，四台后援逐台补位。**213、217、229、230、235** 分别复刻 PS2 地狱 13、17、29、30、35，采用原地图与原曲。213 的第五台改为击破后增援。

**[BsdxMechMods v3](https://github.com/johalon/BsdxMechMods/releases/tag/v3.0.0)** 的调校已接入透、ゲンハ和两台利维坦，赤緒的初始配装也已更新。第 235 关采用 v3 第 111 关的阵形与 AI，日和继续代演雪希。保留 127 个机体编号、94 个选机位置。用本项目配套的六个文件即可，无需额外 DLL。[构建与核对](tools/bfe_source/README.md#bsdxmechmods-v3)

[NIGHTMARE 工程](src/main/resources/stage/nightmare.json) · [逐关图鉴](docs/project-deep-dive/bhe-playable-rework/nightmare-stages.md) · [BFE 地图与配乐](docs/project-deep-dive/bhe-playable-rework/nightmare-bfe-media.md) · [OVERDRIVE 示例](src/main/resources/stage/overdrive.json)

[可视化图解 · 01–39](docs/stage-studio.md#主界面) · [纯文字图解 · 40–49](docs/sfw.md)

## 打开地狱关卡，对照地图和脚本

点 **Hell Script** 打开已解包的《BALDR SKY DiveX》资源目录。下图选中的是列表第 **014** 行。点 **Stage** 查看地图和关卡信息，点 **Enemies** 查看选关表里的八个敌机槽，右侧直接编辑 `Hell100：ノイ.bin`。

要编辑已有的 **BIN 伪代码和 ASM**，从转换器进入 **Hell Script**，或在 **Workspace** 中右击 BSDX 的 `.bin`，选择 **Open as pseudo code**。独立窗口会直接回写所选文件，建议先复制一份。

<p align="center">
  <a href="docimages/readme/hell-script.png"><img src="docimages/readme/hell-script.png" alt="Hell Script 中的第 014 行、地图 45、关卡表单和内嵌脚本" width="100%"></a>
</p>

**Save Metadata** 将关卡设置写入 `mod/HellConfig.dat`，**Compile Back** 将当前脚本写入 `mod/`。确认修改后，点击 **Package Update4.pac** 打包。[关卡编辑步骤 →](docs/workspace.md#hell-script)

<details>
<summary><strong>展开对照同一段脚本的 ASM 和伪代码</strong></summary>

两张图是同一份 `Hell100：ノイ.bin`。左边 ASM 的多条参数指令，在右边 Pseudo 中合成一次 `LoadMek` 调用。点图可放大。

<p align="center">
  <a href="docimages/readme/script-asm.png"><img src="docimages/readme/script-asm.png" alt="Hell100 的 ASM 指令和操作数" width="49%"></a>
  <a href="docimages/readme/script-pseudo.png"><img src="docimages/readme/script-pseudo.png" alt="Hell100 的 Pseudo 视图及选中的 LoadMek" width="49%"></a>
</p>

切换 **Pseudo / ASM**、重载或关闭窗口前会提示处理未保存内容。回编失败时，原稿会保留在编辑器里。[BIN 编辑器图解与快捷键](docs/bin-pseudo-editor.md)

</details>

## 24 台新机体与两页选人

第一页 **01 DX** 保留原版 70 个位置，第二页 **02 EXTRA** 放 24 台新增机体。键盘或手柄从第七行向下即可翻页，也可以用 Page Up、Page Down、鼠标滚轮或姓名栏上方的页签。方向键沿同列循环，末行会跳过空位。 [实机翻页图解](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#两页选机)

组合包注册 127 个 ID，保留原版 103 台，追加 **JINKI 1 台、BALDR HEART EXE 10 台、BALDR FORCE EXE 13 台**。PS2 特典的进藤、清香、ひよりん和ファウ位于第二页第三行。每台新增机体都有独立的默认 CPU。请成套使用带金色面甲图标的 MOD 版 EXE 和同批五个 PAC。[升级和配装迁移说明](tools/bfe_delivery/README.md#旧配装迁移)

**自机早期退场**默认开启。进入「機能拡張 → 戦闘関連」，在「オーバーキラー」下方切换「自機の早期退場」。开启后自机零血即可退场，敌机退场独立设置。[开关位置和实测](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#自机早期退场) · [武装测试记录](docs/project-deep-dive/bhe-playable-rework/README.md#武装预览实测)

**地狱与普通生存**可花游戏内金币购买四项扩张。全开时，玩家从 2,000 耐久和 4 个推进器提升到 4,000 耐久和 6 个推进器。普通生存增加 24 台敌机、119 张地图。ES 保持原样。114 张 BHE 地图都有[战斗雷达](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#战斗小地图)，5 张 PS2 场地只提供选关缩略图。

**战斗镜头**　在「機能拡張 → 戦闘関連」打开「戦闘カメラ距離」，选「ワイド」或「超ワイド」。空连时可独立开启「空中の自機追従」。两项关闭即恢复原生跟随。付费升级分别位于「耐久力ブロック」和「ブースター」分支末尾。[菜单说明](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#战斗镜头与空中追踪)

**升级前请备份存档。** 六个 MOD 文件必须配套使用。新版保存 514 项地图统计，每台机体预留 256 格玩家武装。降级前请恢复旧版存档。[蒼的 213 件武装及全部 36 个 FEI](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#瀧沢-蒼--シュベルティーガ)

<p align="center">
  <a href="docimages/readme/roster.webp"><img src="docimages/readme/roster.webp" alt="从赤緒到ファウ，按菜单顺序排列的 24 台机体及其独立 ID" width="100%"></a>
</p>

[查选人位置、配装和连段](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [选机页位置图](docimages/readme/guide/roster.webp) · [按角色查看实测记录](docs/project-deep-dive/bhe-playable-rework/README.md)

## 从一个 WAZ 文件开始

<p align="center">
  <a href="docimages/readme/workspace.png"><img src="docimages/readme/workspace.png" alt="v1.5.0 的 Workspace，01–04 标出引擎、目录、Kou.waz 选择和导出结果" width="100%"></a>
</p>

**01** · 打开 `NeXASConverter.exe`，进入 **Workspace**，选择 **BALDR SKY DIVEX**。

**02** · 将 **Input** 设为 [WAZ 样本目录](src/main/resources/game/bsdx/waz)，取消勾选 **Lock output path**，把 **Output** 指向另一个目录。

**03** · 在 WAZ 卡片里选择 `Kou.waz`，按 **Parse selected**。

**04** · 在 **Activity** 确认出现 **1 converted**，再去输出目录查看 `Kou.waz.json`。

要回写，把 **Input** 换成 JSON 所在目录，再指定一个新的 **Output** 目录。保留 `Kou.waz.json` 文件名和 `extensionName` 字段，点击 **Generate selected**。

<details>
<summary><strong>展开查看工作区支持的格式与文件名规则</strong></summary>

| 引擎 | 解析 | 生成 |
| --- | --- | --- |
| **BSDX** · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | 同左，`__GLOBAL.bin` 只读 |
| **BHE** · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| **BFE** · BALDR FORCE EXE | `.waz` `.cpu` `.grp` 及指定名称的 DAT、SPR、MZX | 同左 |
| **CLARIAS** | `.dat` `.mek` `.grp` | 同左 |
| **KINGDOM** | `.tfn` | 只读 |

BFE 按文件名识别 `Tama.dat`、`EquipmentInfo.dat`、`Tooru.dat`、`Tooru2.dat`、`Tooru.spr`、`Tooru.mzx`。日文原版用 `windows-31j`，实测的 PC 汉化样本用 `GBK`。导出和回编时请使用相同编码。[目录、格式与限制](docs/workspace.md)

</details>

## 从源码构建

当前 [Maven 项目](pom.xml) 使用 Windows 版 JavaFX 21、JDK 17 和 Maven 3.9+。在 PowerShell 中执行以下命令。

```powershell
git clone --branch develop https://github.com/Karaik/NeXAS_DX.git
cd NeXAS_DX
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile
```

在 IDE 中打开项目，运行 `com.giga.nexas.MainApplication` 即可启动桌面端。

<details>
<summary><strong>打包四个 Windows 启动器</strong></summary>

将 `JAVA_HOME` 指向带 JavaFX 的完整 JDK 17。在 PowerShell 7 中使用 Python 3.11 或以上版本，从已提交源码构建到新的输出目录。

```powershell
python -B tools/desktop_checks/build_image.py --out target/desktop-release
```

打包结果位于 `target/desktop-release/NeXASConverter`。分发前可运行[发行包验证及回归命令](tools/desktop_checks/README.md)。

</details>

<details>
<summary><strong>构建角色 MOD，或从已有阶段继续</strong></summary>

先准备[本地素材](tools/bfe_source/README.md)。PowerShell 编译主源码后直接启动 MOD 流水线。桌面程序有独立入口。仓库已有完整的 Maven 缓存时可加 `-Offline`。

```powershell
./tools/Invoke-ModPipeline.ps1
```

指定 `-From Sou` 或 `-From Neko` 可以续跑。基于已有安装版试改时，用 `-Actor Tsukuyomi` 导出月詠的资源，编辑后再加 `-PackEdited` 生成候选包。[输入、产物与声组说明](tools/bfe_delivery/README.md)

加 `-VerifyInstalled` 可以和已有安装版逐项比对，原试玩目录保持不变。[性能和成品验收](docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)

</details>

> **清理前先保留成果。** `mvn clean` 会删除 `target/`，其中可能还有试玩目录、局部编辑内容和唯一的 MOD 压缩包。

### 源码导航

| 模块 | 入口 |
| --- | --- |
| 桌面端 | [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) · [MainView.fxml](src/main/resources/fxml/MainView.fxml) |
| 格式读写 | [DTO](src/main/java/com/giga/nexas/dto/AGENT.md) · [BinService](src/main/java/com/giga/nexas/service) · [索引关系](docs/protocol-notes/index.md) |
| 移植实现 | [JINKI V2](src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [BHE](src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [BFE](src/main/java/com/giga/nexas/transfer/bfe2bsdx) |
| 流程调度 | [PowerShell](tools/Invoke-ModPipeline.ps1) · [ModPipeline](src/main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java) · [维护导航](docs/mod-architecture.md) · [交付工具](tools/bfe_delivery) |

## 致谢与许可

特别感谢 [kdw-code](https://github.com/kdw-code) 带我入门逆向工程，并为这个项目做出大量贡献。没有他的帮助，就没有这个项目。

项目代码采用 [MIT License](LICENSE)。游戏图像、数据和第三方材料的权利及许可归各自权利人。
