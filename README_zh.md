<div align="center">
  <img src="src/main/resources/images/head.png" width="152" alt="NeXAS_DX">
  <h1>NeXAS_DX</h1>
  <p>
    <strong>NeXAS 资源转换、BSDX 地狱关卡编辑与角色移植</strong>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Language-Java_17-ed8b00?style=flat-square&logo=openjdk" alt="Java">
    <img src="https://img.shields.io/badge/GUI-JavaFX_21-blue?style=flat-square" alt="JavaFX">
    <img src="https://img.shields.io/badge/Engine-NeXAS-purple?style=flat-square" alt="Engine">
    <img src="https://img.shields.io/badge/Status-Active-success?style=flat-square" alt="Status">
  </p>
</div>

---

> 首先非常感谢 [kdw-code](https://github.com/kdw-code)，感谢他引领我入门逆向工程做出的巨大贡献，没他就没有此项目。（恩情还不完）

[English](README.md)

---

## 概述

NeXAS_DX 面向 GIGA／戯画、Entergram 等使用 NeXAS 引擎的游戏。JavaFX 桌面端可以在游戏资源和 JSON 之间转换、编辑《BALDR SKY DiveX》的地狱关卡。仓库还提供 JINKI、BALDR HEART EXE 和 BALDR FORCE EXE 的角色移植流水线。

- [Windows 发布页](https://github.com/Karaik/NeXAS_DX/releases) · [桌面操作与格式说明](docs/workspace.md) · [全部文档](docs/README.md)
- [玩家指南](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [构建 MOD](tools/bfe_delivery/README.md) · [耗时与成品验收](docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)

## 桌面功能

- **Workspace** 扫描单层目录。可以单文件或批量导出 JSON，修改副本后再生成二进制。文件名需保留原始扩展名，例如 `Kou.waz.json`。
- **Hell Script** 打开 BSDX 资源目录，编辑关卡信息、地图、敌方槽位和内嵌 BIN 脚本。该模式写入 `mod/`，有独立的 `Package Update4.pac` 按钮。
- **BIN 编辑器** 提供 ASM 与 Pseudo 模式。回编依赖配套脚本数据和隐藏元数据，详见[编辑与回编说明](docs/bin-pseudo-editor.md)。

`BSDX Resources` 仍是占位页。[旧版 Workspace 截图](docimages/image-20251215145506259.png)展示了文件树和转换按钮，拍摄时尚未加入模式栏。

## Workspace 格式支持

| 引擎 | 解析 | 生成 |
| --- | --- | --- |
| BSDX · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | 左列六种 |
| BHE · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| BFE · BALDR FORCE EXE | `.waz` `.cpu` `.grp` 及指定名称的 DAT、SPR、MZX | 与解析范围相同 |
| CLARIAS | `.dat` `.mek` `.grp` | 左列三种 |
| KINGDOM | 已有 `.tfn` 解析器，目录扫描存在已知限制 | 未实现 |

BFE 按文件名识别 `Tama.dat`、`EquipmentInfo.dat`、`Tooru.dat`、`Tooru2.dat`、`Tooru.spr`、`Tooru.mzx`。BSDX、BHE 的地图等格式在服务层另有支持，详见[格式边界](docs/workspace.md)。不同游戏版本、同后缀文件的样本覆盖范围各有差异。

## 快速开始

1. 从 [Windows 发布页](https://github.com/Karaik/NeXAS_DX/releases)获取发行包，或在 Maven 项目中运行 `com.giga.nexas.MainApplication`。
2. 选择 **Engine** 和 **Workspace**。首次试用可选 BSDX，将 **Input** 指向 `src/main/resources/game/bsdx/waz`。
3. 取消勾选 **Lock output path**，把 **Output** 设为独立目录。选中 `Kou.waz`，点击 **Parse selected**。
4. 将 **Input** 切换到 JSON 所在目录，再指定一个独立的二进制输出目录，使用 **Generate selected** 回写。保留 `extensionName` 和原始文件备份。

### 从源码构建

当前 [POM](pom.xml) 使用 JDK 17、Windows 版 JavaFX 21 和 Maven 3.9+。如需制作 Windows 发行包，请将 `JAVA_HOME` 指向带有所需 JavaFX 模块的 JDK。在 PowerShell 中执行以下命令。

```powershell
git clone --branch develop https://github.com/Karaik/NeXAS_DX.git
cd NeXAS_DX
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile
```

生成带依赖的 JAR 和 Windows 发行包时，再执行以下命令。

```powershell
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" "-Dmaven.test.skip=true" "-Dpackager.jdk=$env:JAVA_HOME" package
```

当前 JAR 路径为 `target/NeXAS_DX-1.2.0-FULL.jar`，Windows 打包名称为 `NeXASConverter`。**`mvn clean` 会删除 `target`，其中可能还有你唯一的试玩包、局部编辑文件和分享 ZIP。**

## 角色移植

目前的组合顺序为 JINKI V2 → 十台 BHE → 相馬透 → BFE 三批八台，合计 20 台移植机体。请先准备[本地素材](tools/bfe_source/README.md)和[构建输入](tools/bfe_delivery/README.md)。整条流水线依赖源码仓库中的脚本和 JUnit 调度器，单独运行桌面 JAR 无法启动。

```powershell
./tools/Invoke-ModPipeline.ps1
```

与已有安装版核对内容时加 `-VerifyInstalled`。从指定阶段续跑可用 `-From Sou` 或 `-From Eight`。已有命名试玩版时，可用 `-Actor Tsukuyomi` 导出月詠的局部资源。候选输出、双语音切换与六件版 ZIP 见[构建与交付说明](tools/bfe_delivery/README.md)。构建不会自动安装或上传发行包。

## 源码导航

| 模块 | 入口 |
| --- | --- |
| 桌面端 | [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) · [MainView.fxml](src/main/resources/fxml/MainView.fxml) |
| 资源读写 | [DTO 和解析器](src/main/java/com/giga/nexas/dto/AGENT.md) · [服务层](src/main/java/com/giga/nexas/service) |
| 移植实现 | [JINKI V2](src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [BHE](src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [BFE](src/main/java/com/giga/nexas/transfer/bfe2bsdx) |
| 流程调度 | [PowerShell](tools/Invoke-ModPipeline.ps1) · [JUnit 入口](src/test/java/com/giga/nexas/bhe2bsdx/byJinki/TestModPipeline.java) · [Python 交付工具](tools/bfe_delivery) |

## 许可

项目代码采用 [MIT License](LICENSE)。游戏资源和第三方材料的权利、许可归各自权利人。
