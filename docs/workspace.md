# 桌面端操作与格式边界

[文档索引](README.md) · [简体中文](../README_zh.md) · [English](../README.md) · [日本語](../README_ja.md) · [v1.5.0 下载](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.5.0)

打开 **NeXASConverter.exe**。**Workspace** 负责转换文件，**Hell Script** 读取已解包的原生关卡。想在地图上排兵布阵，点右上角 **Stage Studio**。界面使用英文，各图的编号在本节内独立使用。

## 明暗主题与 SFW 纯文字模式

默认白色。点 **Dark** 或按 **F7** 切换深色，点 **SFW** 或按 **F8** 隐藏图片。转换器与从它打开的工坊会同步，单独启动的进程各自设置。常规入口可加 `--dark`、`--sfw`。希望从启动时就只显示文字，直接用 **NeXASConverter-SFW.exe** 或 **NeXASStageStudio-SFW.exe**。

**Hell Script** 的文字选图窗口可以搜索编号、名称或资源前缀，双击文字行或按 **OK** 确认。**Stage Studio** 将画布换成可编辑脚本和坐标表。见[图解 40–49](sfw.md)。切换视图不改游戏文件，角色名和脚本文字仍然可见。

## 第一次导出和回写

建议准备三个目录，分别放原件、JSON 和回写结果。下面使用 [Kou.waz](../src/main/resources/game/bsdx/waz/Kou.waz)，截图遮去了本机路径的前半段。

![Workspace 的游戏选择、目录与编码、文件列表、转换结果](../docimages/readme/workspace.png)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **01** | Workspace · 游戏下拉框 | 选择 **BALDR SKY DIVEX**。左侧是文件树，右侧按格式显示操作卡片。 |
| **02** | Input · Output · 编码 | 将 **Input** 指向原件所在文件夹。可以拖入目录、点 **Browse**，也可以键入路径后按 Enter。取消 **Lock output path**，再将 **Output** 指向空目录。日文原版用 `windows-31j`。 |
| **03** | WAZ files | 单击 `Kou.waz` 后点 **Parse selected**。双击文件可单独转换该文件。卡片只显示有内容的一侧。 |
| **04** | Activity | 确认显示 **1 converted**，检查输出目录中的 `Kou.waz.json`。右键可复制选中文本或整个日志，**Clear** 清空显示。 |

将 **Input** 改为 JSON 目录，重新检查 **Output** 并指向第三个目录。保留完整文件名和 JSON 的 `extensionName`。选中 `Kou.waz.json` 后按 **Generate selected**。不改内容时，两份文件的 SHA-256 应相同。

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath 'src/main/resources/game/bsdx/waz/Kou.waz'
Get-FileHash -Algorithm SHA256 -LiteralPath 'D:\your-output\Kou.waz'
```

**输出目录**　未锁定时，更换输入目录会更新输出目录。锁定后可保留原目的地。输入和输出相同时，首次写入没有同名目标就直接生成。有同名目标时，导出改写到 `parsed/`，回编改写到 `generated/`。这些子目录以及单独指定的输出目录中，已有的同名结果可能被替换。

**批量操作**　只扫描当前目录顶层的普通文件。**Reload** 重扫，**Run selected** 处理树中的选中项，**Run all** 处理所有可用组合。卡片里的 **Parse all** 和 **Generate all** 只处理本组。转换期间不可切换引擎、改路径、重复启动任务或关闭窗口。个别文件失败时，查看 **Activity** 中的文件名与原因，修正后重试。

## 识别规则

[引擎列表](../src/main/java/com/giga/nexas/controller/model/EngineType.java)和[目录扫描器](../src/main/java/com/giga/nexas/controller/support/DirectoryScanner.java)确定可见格式。[适配器](../src/main/java/com/giga/nexas/service/engine/adapter)负责读写分派。

| 引擎 | 读取 | 生成 | 使用限制 |
| --- | --- | --- | --- |
| BSDX | WAZ、MEK、SPM、GRP、BIN、DAT | 同左 | `__GLOBAL.bin` 仅作符号表读取。MAP 用服务层。 |
| BHE | WAZ、MEK、SPM、GRP | SPM、GRP | WAZ 和 MEK 可导出供分析。工作区不启用其生成操作。 |
| BFE | WAZ、CPU、GRP，以及下列指定文件 | 同左 | 按原文件名分派。部分 PS2 压缩图块重封后长度可能改变，须比较解码内容。 |
| CLARIAS | DAT、MEK、GRP | 使用原有编解码器 | 仅代表有对应入口。特殊表和部分 GRP 已知不能无损回编，请只在副本上操作。 |
| KINGDOM | TFN | 无 | 能扫描并解析 TFN，生成入口禁用。 |

工作区的 BSDX 与 BHE **SPM** 会保留原有尾段，BHE 的碰撞框也参与回写。跨游戏移植使用独立的映射逻辑，不将源游戏的尾段直接移入新包。预期缺失的图片引用不作为转换失败条件。

[BFE 的注册表](../src/main/java/com/giga/nexas/service/BfeBinService.java)比较名称时忽略大小写，读取 JSON 时去掉最后的 `.json`。

| 文件 | 用途 |
| --- | --- |
| `*.waz`、`Tama.dat` | 动作与公共弹体 |
| `EquipmentInfo.dat` | 装备说明 |
| `Tooru.dat`、`Tooru2.dat` | PS2 语音映射。组合版使用 `TOORU`，`TOORU2` 单独登记备用。 |
| `Tooru.spr`、`Tooru.mzx` | 精灵及配套动作、图块和判定数据 |
| `*.cpu`、`*.grp` | AI 与已支持的分组。样本见 [BFE 格式说明](../tools/bfe_source/README.md)。 |

**编码**　根据来源选择 `windows-31j`、`GBK` 或 `UTF-8`。实测 PS2 日文样本使用前者，PC 汉化版 `EquipmentInfo.dat` 和 `TOORU.WAZ` 使用 GBK。不要只根据主机类型猜测编码。格式本身固定编码的字段仍遵守原定义。

## Stage Studio

从 **Stage Studio** 打开[可视化工坊](stage-studio.md#主界面)。在 **04** 选关，**12** 切换阵形，**18** 调整攻击倍率，**37–39** 导出独立的 `05ModBfe.pac`。OVERDRIVE 在原版 100 关后增加 50 关。配套的 127 机体版本总上限 256 关，还能再加 106 关。

## Hell Script

打开已解包的 BSDX 平铺资源目录。顶层需要 `HellConfig.dat`、`Hell.bin` 和所选关卡的子脚本。保留配套的 `MekaGroup.grp`、`MapGroup.grp`、地图预览和 `__GLOBAL.bin`。同名文件优先读取 `mod/` 下的覆盖版本。

![Hell Script 的选关、表单、脚本及封包按钮](../docimages/readme/hell-script.png)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **01** | Hell Script | 没选目录时，可直接点 **Choose BSDX folder**。 |
| **02** | Hell stages | 选中 `014`，右侧打开 `Hell100：ノイ.bin`。左侧编号是从 0 开始的表行号。 |
| **03** | Stage · Enemies | **Stage** 编辑标题、难度、商店、头像、气泡和说明。**Enemies** 编辑选关表中的机体与计数。 |
| **04** | Map | 输入地图编号后按 Enter 或移开焦点。也可双击预览或用 **Choose Map**。缺少预览图时仍可编辑。 |
| **05** | Save Metadata | 将表单写入 `mod/HellConfig.dat`。只改表单中的敌机摘要不会改战斗脚本。 |
| **06** | Pseudo · ASM | **Compile Back** 将当前子脚本写入 `mod/`。切换、重载或关闭时会确认未保存草稿。详见 [BIN 图解](bin-pseudo-editor.md#editing-a-script)。 |
| **07** | Append to mod | 基于当前关卡和表单创建副本。检查新标题后再追加。保存前后核对分支，失败时回滚本次写入的关卡表、分派脚本和新子脚本。 |
| **08** | Package Update4.pac | 后台打包 `mod/` 顶层普通文件，排除原有 PAC 和临时文件。结果为 `mod/pac/Update4.pac`。空目录会报错，打包或回读失败时保留旧包。 |

![Enemies 的机体编号、数量和查找面板](../docimages/readme/guide/hell-enemies.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **09** | Enemies | 进入敌机槽面板，仍用同一关卡的 **Save Metadata** 保存。 |
| **10** | Enemy slots | 先点击希望填入的 **ID** 框。最多 8 个槽，左侧编号为 0～7。 |
| **11** | Unit lookup | 按名称、编号或文件筛选。双击结果或按 Enter 回填。对照右侧的部署脚本检查实际出场机体。 |

第 140 关起需要支持扩展成绩的 127 机体 EXE。到第 256 关时禁用追加。**Package Update4.pac** 仅用于上述平铺资源工作流，角色组合包请看[构建与交付](../tools/bfe_delivery/README.md)。

## 打包四个 Windows 启动器

使用带 JavaFX 的 JDK 17、Maven、PowerShell 7 与 Python 3.11 或更高版本。下面的[构建工具](../tools/desktop_checks/build_image.py)读取当前提交的源码和运行资源。请为每次执行指定一个新的 `target` 子目录。

```powershell
python -B tools/desktop_checks/build_image.py --out target/desktop-release
```

本地 Maven 仓库已备齐依赖时可加 `--offline`。启动器共用同一份 `app/` 和 `runtime/`。需要自备 JAR 时，可直接使用 [New-DesktopImage.ps1](../tools/New-DesktopImage.ps1)。[测试与复现](../tools/desktop_checks/README.md)列出了独立桌面、截图、切换和实包往返的检查命令。
