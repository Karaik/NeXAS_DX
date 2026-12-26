<p align="center">
  <a href="docimages/readme/amber-visor.svg"><img src="docimages/readme/dive-x.webp" width="100%" alt="NeXAS_DX 橙金面甲，左侧是蒼的シュベルティーガ，右侧是赤緒的モリビト２号"></a>
</p>

<p align="center"><a href="README.md">English</a> &nbsp;·&nbsp; <strong>简体中文</strong> &nbsp;·&nbsp; <a href="README_ja.md">日本語</a></p>

<p align="center">
  <strong>转换 NeXAS 游戏资源，编辑 BSDX 关卡，把其他作品的机体带进 DiveX。</strong>
</p>

<p align="center">
  <a href="https://github.com/Karaik/NeXAS_DX/releases/latest"><img alt="Windows x64 v1.4.0" src="https://img.shields.io/badge/Windows_x64-v1.4.0-e86422?style=flat-square"></a>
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

## Windows x64 · v1.4.0

**[直接下载 ZIP · 72.3 MiB](https://github.com/Karaik/NeXAS_DX/releases/download/v1.4.0/NeXASConverter-1.4.0-win-x64.zip)** · [发布说明](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.4.0) · [纯文字模式](docs/sfw.md)

完整解压 ZIP 后，从下面四个入口中选一个。已内置 Java，请保留程序旁边的 `app` 和 `runtime` 目录。游戏资源和角色 MOD 需另行准备。

> **版本提示**　下文的白色主题、127 个机体 ID 和 50 关 OVERDRIVE 需要当前源码构建的版本。v1.4.0 下载包沿用旧机体编号。[构建与安装](tools/bfe_delivery/README.md) · [旧配装迁移](tools/bfe_delivery/README.md#旧配装迁移)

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

**OVERDRIVE** 保留原版 100 关，新关为第 101～150 关，每关一张不同的 BHE 地图。开场四名不同敌人，敌方能量为零，玩家可以操作后的第一秒敌机不会发起攻击。各关单独评定地狱度。配套工坊与游戏最多支持 **256 关**。

[可视化图解 · 01–39](docs/stage-studio.md#主界面) · [纯文字图解 · 40–49](docs/sfw.md) · [可编辑工程](src/main/resources/stage/overdrive.json)

## 打开地狱关卡，对照地图和脚本

在 NeXAS_DX 中打开已解包的《BALDR SKY DiveX》资源目录，切到 **Hell Script**。从左侧选择关卡，就能同时查看地图、敌方机体和 BIN 脚本。图中的第 071 关加载了四种カゲロウ。

要编辑已有的 **BIN 伪代码和 ASM**，从转换器进入 **Hell Script**，或在 **Workspace** 中右击 BSDX 的 `.bin`，选择 **Open as pseudo code**。独立窗口会直接回写所选文件，建议先复制一份。

<p align="center">
  <a href="docimages/readme/hell-script.png"><img src="docimages/readme/hell-script.png" alt="第 071 关的地图预览、四个敌方机体槽位和内嵌脚本" width="100%"></a>
</p>

**Save Metadata** 将关卡设置写入 `mod/HellConfig.dat`，**Compile Back** 将当前脚本写入 `mod/`。确认修改后，点击 **Package Update4.pac** 打包。[关卡编辑步骤 →](docs/workspace.md#hell-script)

<details>
<summary><strong>展开对照同一段脚本的 ASM 和伪代码</strong></summary>

以 `Hell359：カゲロウ.bin` 为例，左边 ASM 的 `0015` 号指令，对应右边 Pseudo 的第一处 `LoadMek` 调用。点击图片可查看原图。

<p align="center">
  <a href="docimages/readme/script-asm.png"><img src="docimages/readme/script-asm.png" alt="ASM 模式下的 LoadMek 调用和参数" width="49%"></a>
  <a href="docimages/readme/script-pseudo.png"><img src="docimages/readme/script-pseudo.png" alt="Pseudo 模式下的四次 LoadMek 调用" width="49%"></a>
</p>

**v1.4.0 提醒** · 从 **Pseudo** 切到 **ASM** 或重新加载 BIN 之前，先点 **Compile Back**。否则未回编的修改会丢失。[BIN 编辑器说明](docs/bin-pseudo-editor.md)

</details>

## 24 台新机体与两页选人

第一页 **01 DX** 保留原版 70 个位置，第二页 **02 EXTRA** 放 24 台新增机体。键盘或手柄从第七行向下即可翻页，也可以用 Page Up、Page Down、鼠标滚轮或姓名栏上方的页签。方向键沿同列循环，末行会跳过空位。 [实机翻页图解](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#两页选机)

组合包注册 127 个 ID，保留原版 103 台，追加 **JINKI 1 台、BALDR HEART EXE 10 台、BALDR FORCE EXE 13 台**。PS2 特典的进藤、清香、ひよりん和ファウ位于第二页第三行。每台新增机体都有独立的默认 CPU。请成套使用同一批 EXE 和五个 PAC。[升级和配装迁移说明](tools/bfe_delivery/README.md#旧配装迁移)

**自机早期退场**默认开启。进入「機能拡張 → 戦闘関連」，在「オーバーキラー」下方切换「自機の早期退場」。开启后自机零血即可退场，不用等敌方连段打完。敌机的退场设置独立保留。[开关位置和实测](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#自机早期退场) 112 张可选 BHE 地图均已补齐[战斗小地图](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#战斗小地图)。 [1,028 项武装预览与留场记录](docs/project-deep-dive/bhe-playable-rework/README.md#武装预览实测)

<p align="center">
  <a href="docimages/readme/roster.webp"><img src="docimages/readme/roster.webp" alt="从赤緒到ファウ，按菜单顺序排列的 24 台机体及其独立 ID" width="100%"></a>
</p>

[查选人位置、配装和连段](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [选机页位置图](docimages/readme/guide/roster.webp) · [按角色查看实测记录](docs/project-deep-dive/bhe-playable-rework/README.md)

## 从一个 WAZ 文件开始

<p align="center">
  <a href="docimages/readme/workspace.png"><img src="docimages/readme/workspace.png" alt="v1.4.0 的 Workspace，01–04 标出引擎、目录、Kou.waz 选择和导出结果" width="100%"></a>
</p>

**01** · 打开 `NeXASConverter.exe`，进入 **Workspace**，选择 **BALDR SKY DIVEX**。

**02** · 将 **Input** 设为 [WAZ 样本目录](src/main/resources/game/bsdx/waz)，取消勾选 **Lock output path**，把 **Output** 指向另一个目录。

**03** · 在 **Binary files** 选中 `Kou.waz`，点击 **Parse selected**。

**04** · 确认日志显示成功 1、失败 0，在输出目录找到 `Kou.waz.json`。

要回写，把 **Input** 换成 JSON 所在目录，再指定一个新的 **Output** 目录。保留 `Kou.waz.json` 文件名和 `extensionName` 字段，点击 **Generate selected**。

<details>
<summary><strong>展开查看工作区支持的格式与文件名规则</strong></summary>

| 引擎 | 解析 | 生成 |
| --- | --- | --- |
| **BSDX** · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | 同左 |
| **BHE** · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| **BFE** · BALDR FORCE EXE | `.waz` `.cpu` `.grp` 及指定名称的 DAT、SPR、MZX | 同左 |
| **CLARIAS** | `.dat` `.mek` `.grp` | 同左 |
| **KINGDOM** | 已有 `.tfn` 解析器，目录扫描存在已知限制 | 未提供 |

BFE 按文件名识别 `Tama.dat`、`EquipmentInfo.dat`、`Tooru.dat`、`Tooru2.dat`、`Tooru.spr` 和 `Tooru.mzx`。BSDX、BHE 的地图等格式在服务层另有支持。**BSDX Resources** 暂为占位页。[格式边界与字符集](docs/workspace.md)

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
<summary><strong>生成 JAR 和 Windows 发行包</strong></summary>

将 `JAVA_HOME` 指向包含 JavaPackager 所需 JavaFX 模块的 JDK。

```powershell
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" "-Dmaven.test.skip=true" "-Dpackager.jdk=$env:JAVA_HOME" package
```

带依赖的 JAR 为 `target/NeXAS_DX-1.4.0-FULL.jar`，Windows 打包名称为 `NeXASConverter`。

</details>

<details>
<summary><strong>构建角色 MOD，或从已有阶段继续</strong></summary>

先准备[本地素材](tools/bfe_source/README.md)。PowerShell 入口通过源码仓库内的 JUnit 调度器执行整条流水线。单独运行桌面 JAR 无法启动这条流程。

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
| 流程调度 | [PowerShell](tools/Invoke-ModPipeline.ps1) · [TestModPipeline](src/test/java/com/giga/nexas/bhe2bsdx/byJinki/TestModPipeline.java) · [交付工具](tools/bfe_delivery) |

## 致谢与许可

特别感谢 [kdw-code](https://github.com/kdw-code) 带我入门逆向工程，并为这个项目做出大量贡献。没有他的帮助，就没有这个项目。

项目代码采用 [MIT License](LICENSE)。游戏图像、数据和第三方材料的权利及许可归各自权利人。
