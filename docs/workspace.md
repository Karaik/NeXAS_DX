# 桌面端操作与格式边界

[文档索引](README.md) · [简体中文](../README_zh.md) · [English](../README.md) · [日本語](../README_ja.md)

桌面窗口标题是 **NeXAS DX Converter**。从 [MainApplication](../src/main/java/com/giga/nexas/MainApplication.java) 启动后，上方的 **Engine** 选择格式分支，**Workspace**、**Hell Script** 和 **BSDX Resources** 切换工作模式。最后一项目前只显示占位提示。

## 明暗主题与 SFW 纯文字模式

转换器和工坊默认白色，点 **Dark** 或按 **F7** 切换深色。由转换器打开的工坊会同步，独立启动的进程各自设置。可用 `--dark` 以深色启动。

直接运行 `NeXASConverter-SFW.exe` 或 `NeXASStageStudio-SFW.exe`。常规入口可加 `--sfw`。按 **F8** 或点 **SFW**，从转换器打开的工坊会同步切换。独立启动的两个进程各自控制显示。要从第一帧起就不显示游戏图片，请使用 SFW 入口。

**Hell Script** 保留地图名称和资源前缀，**Choose Map** 通过编号或名称搜索，双击文字行或按 **OK** 确认。**Stage Studio** 将画布换成可编辑脚本和坐标表。见[图解 40–49](sfw.md)。切换视图不改游戏文件，工程、角色名及脚本中的文字保持原样。

## 第一次导出和回写

用仓库中的 [Kou.waz](../src/main/resources/game/bsdx/waz/Kou.waz) 练习时，建议把原始输入、导出的 JSON 和回写的二进制分成三个目录。

1. 选择 **BALDR SKY DIVEX**，点击 **Workspace**，将 **Input** 设为 `src/main/resources/game/bsdx/waz`。扫描器只读这一层的普通文件。
2. 取消勾选 **Lock output path**，再把 **Output** 指向一个独立的空目录。勾选锁定会禁用输出框和浏览按钮。未指定输出路径时，程序可能直接沿用输入目录。
3. 在 WAZ 卡片的二进制列表里选择 `Kou.waz`，按 **Parse selected**。确认输出中出现 `Kou.waz.json`。
4. 将 **Input** 切换到导出目录，保留原文件名、`extensionName` 和未编辑字段。重新核对 **Output**，将它指向第三个目录。
5. 在 JSON 列表选择 `Kou.waz.json`，按 **Generate selected**。要验证无修改回写，可用下方命令比较原件和生成文件。两行 SHA-256 相同表示该样本逐字节一致。

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath 'src/main/resources/game/bsdx/waz/Kou.waz'
Get-FileHash -Algorithm SHA256 -LiteralPath 'D:\your-output\Kou.waz'
```

将第二行路径换成实际输出文件。**Run all** 会根据目录内容及可用操作处理多组文件。输入目录同时有二进制和 JSON 时，先用选中项试运行，避免覆盖要保留的修改。

## 识别规则

[EngineType](../src/main/java/com/giga/nexas/controller/model/EngineType.java) 和 [DirectoryScanner](../src/main/java/com/giga/nexas/controller/support/DirectoryScanner.java) 决定 Workspace 会显示哪些文件、哪些生成按钮可用。[适配器](../src/main/java/com/giga/nexas/service/engine/adapter) 再调用[各引擎服务](../src/main/java/com/giga/nexas/service)。三层的覆盖范围有差异。

| 分支 | 工作区可读 | 工作区可写 | 其他边界 |
| --- | --- | --- | --- |
| BSDX | WAZ、MEK、SPM、GRP、BIN、DAT | 同左 | 服务层和适配器还支持 MAP，工作区后缀表未列 MAP。 |
| BHE | WAZ、MEK、SPM、GRP | SPM、GRP | 服务层另有 WAZ 生成器及 MAP 读写。MEK 生成器未注册。 |
| BFE | WAZ、CPU、GRP 及下列指定文件 | 同左 | 同扩展名的 DAT 结构不同，必须保留原文件名。 |
| CLARIAS | DAT、MEK、GRP | 同左 | 服务层登记了 WAZ，GUI 未开放该分支。具体样本和已知限制见 [CLARIAS](../src/main/java/com/giga/nexas/dto/clarias/README.md)。 |
| KINGDOM | 已有 TFN 底层解析 | 未提供 | 生成扩展集为 `null`，扫描器创建分类时会调用其 `contains` 方法。含 TFN 的目录可能因此扫描失败。 |

[BFE 的注册表](../src/main/java/com/giga/nexas/service/BfeBinService.java) 按以下名称分派，比较时忽略大小写，扫描 JSON 时去掉最后的 `.json`。

| 文件 | 用途 |
| --- | --- |
| `*.waz`、`Tama.dat` | 动作与公共弹体 |
| `EquipmentInfo.dat` | 装备说明 |
| `Tooru.dat`、`Tooru2.dat` | 两张 PS2 原盘语音映射表。组合版使用 `TOORU`，`TOORU2` 独立登记供以后使用 |
| `Tooru.spr`、`Tooru.mzx` | 精灵及配套动作、图块和判定数据 |
| `*.cpu`、`*.grp` | AI 与已支持的 GRP 结构，样本范围见 [BFE 格式说明](../tools/bfe_source/README.md) |

默认编码是 `windows-31j`。BFE PC 汉化样本有使用 GBK 的情况，需要调用相应编解码器时明确指定字符集。源码中的设置菜单当前没有在主窗口启用。BFE 在 JSON 所在目录生成、且原同名二进制已存在时，会将目标放入 `generated/`。其他分支请先单独指定输出位置。

## Stage Studio

[查看带编号的主界面](stage-studio.md#主界面)。第一次改关可以从 04 选中关卡，在 12 套用镜像阵形，在 18 调整敌方攻击力，最后按 37–39 导出。

顶部 **Stage Studio** 在独立窗口中打开[可视化关卡编辑器](stage-studio.md)。选择已安装角色 MOD 的游戏目录后，可以在真实地图上拖动开场位置、设置增援条件、保存 JSON，并导出或重新读取一份关卡版 05。默认的 OVERDRIVE 工程用 BHE 地图在原版之后追加 50 关，配套版本的关卡总数上限为 256。**Names** 在 EN 和 JP 之间切换，界面保持英文。**Script** 或 Ctrl+E 打开高级和低级两种伪代码视图。

## Hell Script

1. 将 **Input** 指向已解包的 BSDX 资源目录。根目录应能直接找到 `HellConfig.dat`、`Hell.bin` 和所选关卡的子脚本。保留配套的地图、机体和全局脚本数据。
2. 切到 **Hell Script**，选择一个关卡。左侧是关卡列表，详情区可检查地图、敌方槽位和机体编号。使用 **Choose Map...** 更换地图，用 **Save Metadata** 保存关卡信息。
3. 在内嵌脚本编辑器选择 ASM 或 Pseudo。切换模式或重新加载前先处理未保存编辑，**Reload (discard changes)** 会放弃未保存内容。使用 **Compile Back** 回编，细节见 [BIN 编辑器](bin-pseudo-editor.md)。
4. 同名文件优先从 `mod/` 读取。需要写入时，[覆盖会话](../src/main/java/com/giga/nexas/controller/model/BsdxOverlayResourceSession.java)在工作目录下维护副本。检查 `mod/` 的变化后，可用 **Package Update4.pac** 生成 `mod/pac/Update4.pac`。打包器只收集 `mod/` 顶层的普通文件并排除 PAC。

这条命令面向关卡编辑。角色组合包使用 [Invoke-ModPipeline.ps1](../tools/Invoke-ModPipeline.ps1)，启动位置、产物名称和验收范围见[构建与交付](../tools/bfe_delivery/README.md)。

## 打包四个 Windows 启动器

使用带 JavaFX 模块的 JDK 17 和 PowerShell 7。从仓库根目录执行下列命令，先按首页的 Maven 打包说明生成带依赖的 JAR。将 JAR 与许可证放在单独的输入目录中，确保目录里没有游戏数据。每次打包使用空的输出目录。

```powershell
$inputDir = New-Item -ItemType Directory -Path target/desktop-input
$jar = 'NeXAS_DX-1.4.0-FULL.jar'
Copy-Item -LiteralPath "target/$jar", 'LICENSE' -Destination $inputDir
./tools/New-DesktopImage.ps1 -InputDirectory $inputDir.FullName -MainJar $jar
```

[打包脚本](../tools/New-DesktopImage.ps1) 也接受普通应用 JAR 加同目录运行时依赖的布局，JavaFX 由 JDK 提供。只分发 `target/desktop/NeXASConverter` 整个目录。四个入口共享同一份运行库，SFW 入口设置 `-Dnexas.sfw=true`，传入 `--game=...` 时仍然生效。
