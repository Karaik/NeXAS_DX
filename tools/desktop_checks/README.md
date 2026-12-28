# Windows 桌面包构建与验证

[使用说明](../../docs/workspace.md) · [实测对照](../../docs/desktop-performance.md) · [运行清单](../../src/test/resources/desktop-v1.5.0/checks.json) · [原始数据](../../src/test/resources/desktop-v1.5.0/samples.json)

在仓库根目录运行。需要 Windows x64 图形会话、带 JavaFX 的 JDK 17、Maven 3.9、PowerShell 7、Git 和 Python 3.11 或以上。构建脚本只用 Python 标准库。桌面验证另需 `psutil`、`pywin32` 和 `pefile`，图文工具还需 `Pillow`、`markdown-it-py` 和 `beautifulsoup4`。

## 生成桌面镜像

```powershell
python -B tools/desktop_checks/build_image.py --out target/desktop-release
```

[build_image.py](build_image.py) 从 HEAD 读取源码、许可和资源白名单，编译到指定的新目录。未提交的修改不进入镜像。Maven 仓库为 `.mvn/repository`，可加 `--offline`。输出中的 `build.json` 记录源码提交、项目图标与每个 JAR 的 SHA-256。四个 EXE 在 `target/desktop-release/NeXASConverter`，共用 `app/` 与 `runtime/`。

本地源码版可执行 `python -B tools/desktop_checks/offline_help.py --out target/NeXAS-Nightmare --checkout`，在本地工坊旁生成两份图文手册。这个选项把 101～256 的关卡表、PS2 地图和音乐表放进主手册，其他工程链接相对当前仓库解析。请使用尚未生成过手册的目录。分享用的六件 MOD 压缩包不会包含手册。

## 独立桌面功能检查

准备本地匹配的 127 机体试玩目录，以及一份独立的 `Config.dat` 测试副本。默认用 `target/bhe-user-playable/game` 与 `target/NeXAS-Recommended-SET20/Config.dat`，可以用 `--game`、`--config` 指向 `target/` 下的其他验证副本。套装测试会选 SET 19，请使用该套装仍处于初始状态的副本。

```powershell
python -B tools/desktop_checks/check_image.py --app target/desktop-release/NeXASConverter --out target/desktop-ui-check
```

- [launchers.py](launchers.py) 比较 EXE 资源与 ICO 里的每一个尺寸，依次启动四个入口，核对标题和正常退出。
- [StudioWorkflow.java](StudioWorkflow.java) 使用实际窗口、地图和脚本，验证部署、波次、两种语言、主题、SFW、保存、装备副本、关卡包导出和重新导入。只替换原生文件选择动作，避免修改系统目录历史。连接 NIGHTMARE 时还会从 Project 菜单加载 156 关，检查重点关、BFE 分类及五张 PS2 场地，导出新 05 并对照导入的全部关卡。
- [ConverterWorkflow.java](ConverterWorkflow.java) 从界面完成 Kou.waz 的 JSON 往返，检查脚本右键入口、查找、切换、关闭保护、Hell 关卡以及联动窗口。[CompactLayout.java](CompactLayout.java) 另检 1,000 × 620 内容区。
- [private_run.py](private_run.py) 让子进程在独立桌面运行。窗口使用测试偏好设置。测试只操作自己启动的窗口，不使用物理键鼠，不启动游戏。
- 工作目录包含截图和本地样本，勿提交或发到 Release。新的检查使用新的目录。清理时只处理自己为本轮指定的目录，保留安装目录、项目和存档。

## 同环境采样

在检查命令后加 `--measure`。有改造前的本地桌面镜像时，用 `--before` 指向包含 `app/` 和 `runtime/` 的目录。

```powershell
python -B tools/desktop_checks/check_image.py --app target/desktop-release/NeXASConverter --out target/desktop-benchmark --measure --before target/NeXASStageStudio-before-v1.5.0
```

计时轮从 [4a4bc950d](https://github.com/Karaik/NeXAS_DX/commit/4a4bc950d) 取同一份工程，要求本地有这次提交。只在基准进程中将它放到应用 JAR 之前。每条负载先预热并截图一次，再用 7 个独立 JVM 采样。[measure.py](measure.py) 将数据写到各子目录的 `samples.json`。运行性能测试时关闭游戏和其他高负载任务。

[DesktopProbe.java](DesktopProbe.java) 计时启动、连接游戏、读取 50 张地形、40 次等级编辑、24 次工坊语言切换、80 次文件扫描及空目录切页。[EditorProbe.java](EditorProbe.java) 使用真实的 Hell 脚本、分组、选关表和预览图，测量有内容的工作区和脚本切换。比较前请核对工程、探针、游戏和目录样本摘要。发行版 ZIP 另行验证，历史桌面镜像和测试数据不放入下载包。

## 运行定向回归

以下命令使用本次验证过的测试名单。完整本地 BFE、关卡游戏文件与 AI 解包输入缺失时，部分检查将无法执行。不要改成不带限定条件的历史测试套件。AI 路径需指向按 01、02、03、05 覆盖顺序提取的实际 MEK 和同名 WAZ 所在的平铺目录。请把示例中的 `target/rework-127/ai-genha` 替换为本次输入位置。

```powershell
$cases = Get-Content -LiteralPath 'src/test/resources/desktop-v1.5.0/checks.json' -Raw -Encoding utf8 | ConvertFrom-Json
$env:NEXAS_WORKSPACE_FULL_SPM = '1'
$env:JAVA_TOOL_OPTIONS = "-XX:-UsePerfData -Dprism.order=sw -Dstage.ai.mekDir=$PWD/target/rework-127/ai-genha -Dnexas.bin.checkReferences=true"
python -B tools/desktop_checks/private_run.py --timeout 1440 --log target/desktop-checks/maven.log -- pwsh -NoLogo -NoProfile -File tools/Invoke-BheChecks.ps1 -Heap 4g -Test ($cases.junit_selection -join ',')
python -B -m unittest discover -s tools/bfe_delivery
python -B -m unittest discover -s tools/bhe_background_test
python -B -m unittest discover -s tools/bfe_source
python -B -m unittest discover -s tools -p test_bhe_runtime_session.py
```

每次采用新的日志文件名。在新的 PowerShell 会话中运行这些命令，避免将测试专用的 Java 参数带给日常工作。JUnit 结果以 `target/surefire-reports/TEST-*.xml` 中本次所选的类为准。

## 导出截图、帮助和下载包

```powershell
$run = 'target/desktop-benchmark'
python -B tools/desktop_checks/guides.py --studio "$run/StudioWorkflow" --converter "$run/ConverterWorkflow" --before-ui "$run/before-ui" --before-editor "$run/before-editor" --after-ui "$run/after-ui" --after-editor "$run/after-editor" --out "$run/annotated"
python -B tools/desktop_checks/offline_help.py --out target/desktop-help
python -B tools/desktop_checks/archive.py --build target/desktop-release
python -B tools/desktop_checks/archive.py --build target/desktop-release --check
```

[guides.py](guides.py) 负责截图编号和工作目录遮挡，按本次窗口大小定位。测试目录前缀长度、系统缩放或字体变化时需人工复核编号与遮挡位置。两份本地 HTML 支持点击放大，文字模式帮助中只含文字界面截图。它们不进入游戏 MOD 或桌面 ZIP。

[archive.py](archive.py) 使用排他创建，已有同名 ZIP 时用 `--check` 重新核对。实际发布前解压到新目录并对解压出来的镜像重新运行 `check_image.py`。只发布 `target/NeXASConverter-1.5.0-win-x64.zip`。
