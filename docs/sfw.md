# SFW 纯文字模式

本地 123 ID 版与原 v1.4.0 操作相同。新版游戏应配套使用同一批次的工坊，图中透的 ID 为 114。

想从打开窗口起就只看文字和代码，解压 [Windows 版](https://github.com/Karaik/NeXAS_DX/releases/latest) 后，直接双击文件名带 **-SFW** 的程序。下图只含编辑器的文字界面。

| 用途 | 纯文字启动 | 常规启动 |
| --- | --- | --- |
| 编排关卡、导出 `05ModBfe.pac` | `NeXASStageStudio-SFW.exe` | `NeXASStageStudio.exe` |
| 转换文件、编辑 Hell Script | `NeXASConverter-SFW.exe` | `NeXASConverter.exe` |

四个入口共用 `app` 和 `runtime`，请保持解压后的目录结构。常规入口也接受命令行参数 `--sfw`。打开后，标题栏中的 **[SFW]** 表示纯文字模式已生效。

## 工坊操作

![第 101 关的纯文字界面。金色指示框 40 至 49 依次标出模式开关、选图、脚本、坐标、属性、增援和导出](../docimages/readme/guide/sfw.webp)

| 图号 | 位置 | 操作 |
| --- | --- | --- |
| **40** | SFW | 按 **F8** 或点 **SFW** 切换。转换器与从它打开的工坊会同步，单独启动的窗口各自独立。模式只在本次运行中有效。 |
| **41** | Wasteland 1 | 点击当前地图名称。连接游戏后可按编号、英日名称或文件名查找地图，按 BHE 或 DiveX 筛选。选择后，阵形会移到新地图中部。 |
| **42** | High-level · Low-level | 高级脚本使用相对坐标和机体代号，低级脚本使用原生调用与绝对坐标。切换时会先解析当前内容。 |
| **43** | Source | **Load** 打开源码，**Save Source** 保存带注释、常量和原排版的文本。**Script Reference** 可查编号和语法。 |
| **44** | 脚本区 | 直接改当前关卡的代码。示例中的 `enemy attack 70` 是敌方攻击倍率 70%，每个 `unit` 末尾的 `energy 0` 是该敌机的初始能量。 |
| **45** | Reset · Check · Apply | **F5** 检查并定位错误。**Ctrl+Enter** 将草稿应用到当前关卡，整次修改可一次撤销。**Reset** 重新读取当前关卡，丢弃草稿前会请求确认。 |
| **46** | Deployment | 这里显示已应用的世界坐标、耐久和能量。点敌机行编辑该机，点 **P** 调整阵形中心。玩家出生位置在中心下方 400。 |
| **47** | Enemies · Stage | **Enemies** 可改机体、耐久、初始能量及相对偏移。**Stage** 可改中心坐标、难度、BGM 和攻击倍率。 |
| **48** | Waves | **Start** 对应开场。点 **+ Wave** 设置增援条件和延迟帧数。援军的坐标显示 `auto`，落点由游戏决定。 |
| **49** | Export Pack | 先用 **Connect Game** 连接带角色 MOD 的游戏目录，再导出到新目录。默认追加到原版 100 关之后，也可选择替换指定关卡。 |

## 试改一个数值

1. 在左侧选 **101 Point Blank**，点击 **42 High-level**。第一台机体的偏移是 `(-75, 50)`，阵形中心是 `(1784, 3288)`。
2. 在 **44** 里把 `unit tooru at (-75, 50)` 的 `-75` 改为 `-60`。按 **F5** 检查。此时表格仍显示已应用的位置。
3. 按 **Ctrl+Enter**，在 **46** 中确认 Tooru 的 X 从 **1709** 变为 **1724**，Y 保持 **3338**。按 **Ctrl+Z** 撤销，或按 **Ctrl+S** 保存工程 JSON。

编辑草稿期间，换关、修改表单、保存工程、导出和退出 SFW 会暂时锁定。先 **Apply** 或 **Reset**。要保留手写注释，请在应用前用 **Source → Save Source** 另存，工程 JSON 保存解析后的关卡数据。

## 转换器与 Hell Script

打开 **NeXASConverter-SFW.exe**，选择 **BALDR SKY DIVEX**，用 **Workspace** 指向解包资源，再进入 **Hell Script**。地图区保留名称和资源名。点 **Choose Map**，搜索编号、名称或资源前缀，选中一行后点 **OK** 或双击该行。点 **Save Metadata** 写入覆盖层，**Compile Back** 回编脚本。该工具的打包输出是 `mod/pac/Update4.pac`。

SFW 只控制工具里的图像显示。它保留文件名、剧情文字、角色名及用户输入，也保留导出包中运行游戏所需的素材。游戏画面和工程格式不变。
