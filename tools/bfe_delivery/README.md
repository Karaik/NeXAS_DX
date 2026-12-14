# BFE 本地试玩交付

## 当前八机版

在仓库根目录读取[构建顺序](../bfe_source/README.md)。保留官方 `Update.pac` 和 `Update2.pac`。游戏读两次包名，第一轮来自 `Config.pac`，第二轮取已挂载包里的 `system.dat`。后者应沿用官方 1.08 版表格，只换五个名字。两轮不一致时，游戏会回到 103 行的旧配装表，无法供 114 台机体使用。

| 文件 | 来源和用途 |
| --- | --- |
| `Config.pac` | 重新封装原版配置，67 个成员中只改包名表。 |
| `01ModBhe.pac` | 现有试玩目录的旧 BHE 基础包，或新生成的 BHE 完整版。 |
| `02ModBhe.pac` | 旧 BHE 的 22 项差分。使用新完整 BHE 时省略。 |
| `03ModBfe.pac` | 透的增量包依赖同一版 BHE。透的全量包已含 BHE，可独立使用。两种构建选其一。 |
| `04ModBfe.pac` | 透的备用战斗语音，默认放在 `game` 外。 |
| `05ModBfe.pac` | 最后一层累计资源。只放最后一批，备用版和默认版仅 `BatVoice.grp` 不同。 |

### 从本地原版构建

```powershell
python -B tools/bfe_delivery/prepare_named.py --standalone
python -B tools/bfe_delivery/prepare_named.py --standalone --check
```

使用本机 `src/main/resources/bsdx_game/Config.pac` 生成 `target/bfe-named/Config.pac`，无需旧试玩目录。其余输入可从各层 `latest.json` 的 `exe`、`pac`、`alternateVoicePac` 取出。新建八机版默认组合为原版 1.08 资源、此配置、透的全量 03、累计 05 和最后一层的程序。若使用分层组合，改用完整 01 加对应增量 03。不要加载旧基础包的差分覆盖新完整包。

### 核实菜单与训练的覆盖范围

`python -B tools/bfe_delivery/runtime_report.py --roster eight <用例目录名> ...` 统计新增八台的 205 项，含 8 个初始化器。省略 `--roster` 只统计透、赤緒和 BHE 的 479 项。`--roster all` 统计合计 684 项。程序、配置或任一包的哈希不同会拒绝合并。多招回放不能直接用来判断单招伤害，位移、护盾和初始化器也需要另外验证。

### 迁移已安装的三机版或更新已命名版

下列命令使用 `target/bhe-user-playable`。第一次把旧名迁为新名，并保留原来的语音选择。以后在 EXE 不变时，按差异更新两份 05、切换脚本、说明与收据。旧名 01～04 的暂存文件是只读用途的硬链接，不要原地改写。

```powershell
python -B tools/bfe_delivery/prepare_named.py
python -B tools/bfe_delivery/prepare_named.py --check
$run = (Get-Content 'target/bfe-eight-builds/latest.json' -Raw | ConvertFrom-Json).buildRoot
$build = Join-Path $run 'build.json'
python -B tools/bfe_delivery/named.py inspect --build $build
```

先完成主备两套后台实测。`$primary` 和 `$alternate` 分别填 `target/bhe-playable-runtime` 下的已退出用例目录名。两套校验都要比对实际运行文件、原始清单及退出后的内容。更新玩家指南与 JSON 证据后，在游戏关闭时执行以下步骤。

```powershell
$guide = 'docs/project-deep-dive/bhe-playable-rework/玩家指南.md'
$proof = 'src/test/resources/bfe-runtime-evidence-20261213/eight.json'
python -B tools/bfe_delivery/named.py generate --build $build --guide $guide --evidence $proof --case $primary --case $alternate
$candidate = Join-Path 'target/bfe-second-tmp/named-delivery' (Join-Path (Split-Path $run -Leaf) 'candidate.json')
python -B tools/bfe_delivery/named.py verify --candidate $candidate
python -B tools/bfe_delivery/named.py install --candidate $candidate
python -B tools/bfe_delivery/named.py verify --installed
```

游戏关闭时双击 `切换透语音.cmd`，再次双击恢复。两种位置都可执行 `verify --installed`。要回退时，保留每次交付的 `candidate.json` 和相邻的 `rollback` 目录，按安装顺序从新到旧执行 `python -B tools/bfe_delivery/named.py rollback --candidate $candidate`。清空 `target` 会同时删除试玩目录和回退数据。

### 从已安装八机版更新九台 BHE 初始化器

只需当前已命名的试玩目录和安装收据。脚本从实际生效的 01、02、03、默认 05 中取出九组 MEK、WAZ、SPM 及四张共用表。已有输入须与安装一致。Java 只向 `target/bhe-init-build/patched` 写入九组 MEK 和 WAZ。

```powershell
python -B tools/bfe_delivery/bhe_init.py prepare
./tools/Invoke-BheChecks.ps1 -Test 'TestBheInitializerOverlay#writeOverlay'
$build = python -B tools/bfe_delivery/bhe_init.py pack
$run = Split-Path $build -Parent
python -B tools/bfe_delivery/named.py inspect --build $build
```

`$run` 下的 `05ModBfe.pac` 和 `alternate/05ModBfe.pac` 只更换或追加上述 18 个成员，其余压缩数据保持原样。相同输入复用已核验的输出目录。用这两份 05 分别完成实测，备用版同时选择 04。随后沿用上节的 `generate`、`verify`、`install`，指定本轮指南和实测证据。

### 同时补齐新增机体的初始器集中线

集中线版本包含九人的动作和短句，可从旧版直接生成。执行这一组命令即可。

```powershell
python -B tools/bfe_delivery/bhe_init.py prepare --lines
./tools/Invoke-BheChecks.ps1 -Test 'InitializerRadialLinesTest,TestBheInitializerOverlay#writeLinesOverlay'
$build = python -B tools/bfe_delivery/bhe_init.py pack --lines
$run = Split-Path $build -Parent
python -B tools/bfe_delivery/named.py inspect --build $build
```

脚本提取 54 个文件到 `target/bhe-init-build/lines-inputs`。Java 将九份 MEK、二十份 WAZ 和 `赤緒.waz` 别名写到同级 `lines-patched`。任一阶段已有集中线的初始器沿用原效果。普通 FC 和蒼的隐藏配置保持原样。输出目录以 `run_b2_` 开头，保留原 `run_b1_` 目录。脚本要求 `Akao.waz` 和 `赤緒.waz` 内容相同，拒绝蒼等额外十一台的 MEK。后续校验和交付步骤相同，证据文件用 `src/test/resources/bhe-runtime-evidence-20261214/initializers.json`。

已有六件 ZIP 时，生成候选会核对旧 ZIP 与安装清单。安装后按下列命令更新 ZIP。原 ZIP 和旧包保留在本轮候选旁的 `rollback` 目录，回退前请保留该目录和候选。

```powershell
python -B tools/bfe_delivery/mod_zip.py --default-only --replace-verified
python -B tools/bfe_delivery/mod_zip.py --default-only --check
```

需要同时恢复试玩目录和旧 ZIP 时，关闭游戏，先执行 `named.py rollback --candidate $candidate`，再执行 `python -B tools/bfe_delivery/mod_zip.py --restore-verified $candidate`。

### 导出独立 MOD 包

在已安装的八机目录通过校验后，可运行以下命令生成并逐项核对 `target/BHE_BFE_Mod.zip`。

```powershell
python -B tools/bfe_delivery/mod_zip.py --default-only
python -B tools/bfe_delivery/mod_zip.py --default-only --check
```

六件版只包含 `game` 下的程序、配置、01、02、03 和默认 05，解压后将这六个文件放入独立的原版 DiveX 1.08 游戏目录。保留官方两个更新包，备份原程序和配置。试玩目录另有备用语音、切换脚本和指南。去掉 `--default-only` 可另行生成含这四项的完整版。两种模式都不会打入完整游戏、存档、测试录像和本地构建收据。再次运行先验证现有 ZIP。由 R6 更新时，`--replace-verified` 会先核对旧压缩包与旧安装回执，只有已登记且逐项通过的文件能被替换。

## 历史透单机版

以下旧名工具仅用于旧目录和当时生成的回执。带有新包名表的资源须配合新版配置使用。

在仓库根目录使用 Windows 和 Python 3.11 以上运行。只读 PAC 校验使用 Python 标准库，直接按成员读取 mode 4 包，不调用解包程序，不产生完整包副本。

```powershell
$build = Join-Path (Get-Content 'target/bfe-playable-builds/latest.json' -Raw | ConvertFrom-Json).buildRoot 'build.json'
$trial = Join-Path (Get-Content 'target/bfe-overlay-builds/latest.json' -Raw | ConvertFrom-Json).buildRoot 'tooru'
python -B tools/bfe_delivery/publish.py compare --build $build --trial $trial
python -B tools/bfe_delivery/publish.py generate --build $build --trial $trial --guide <新版说明.md> --evidence <验收记录.json> --case <普通版用例名> --case <另一用例名>
$candidate = "target/bfe-tmp/delivery/<run>/candidate.json"
python -B tools/bfe_delivery/publish.py verify --candidate $candidate
```

- `compare` 检查 `target/bhe-user-playable` 的既有清单、说明和所有游戏文件，验证受管构建完成标记、完整包与源目录、EXE 及备用包。按 `Update5.pac` 优先、再 `Update4.pac`、最后 `Update3.pac` 计算有效资源。成员集合和每项解压后内容必须与完整构建相同。试包目录包含 `assets`、`BaldrSky.exe`、`Update5.pac`。若有 `alternate/Update6.pac`，一并核对。
- `generate` 还需要仓库内的 Markdown 说明和非空 JSON 证据。每个 `--case` 对应 `target/bhe-playable-runtime` 下的用例目录名。至少提供一例普通版。核对退出、隔离、清单与游戏文件哈希。早期不同 EXE 或补丁的案例只适合作为历史证据。工具核实记录来源，具体验收结论由证据编写者负责。
- `verify --candidate` 重新构建候选并验证输入没有变化。上述步骤均不改动现有试玩目录。候选文件只存来源、哈希和元数据。

### 实机记录

`python -B tools/bfe_delivery/runtime_report.py <预览用例名> <单招用例名> --out target/bfe-tmp/coverage.json` 接受同一版程序和补丁的已退出用例，可连续列出多个角色。预览按机体、武装、原生预览标记和退出核对。实际发动还需录制输入、玩家身份、已装备槽和消费记录相符。单招报告只计恰好一次实际发动的轮次，多招连段单独查验。自然收招再检查场景清理前的状态，未命中和仅完成退出均如实保留。

## 发布与恢复

实际安装前关闭游戏。在候选确认后显式执行。

```powershell
python -B tools/bfe_delivery/publish.py install --candidate $candidate
python -B tools/bfe_delivery/publish.py verify --installed
```

只替换 `game/BaldrSky.exe`、`使用说明.md`、`build.json`，新增 `game/Update5.pac`、父目录的 `Update6.pac` 和 `切换透语音.cmd`。原版 `Update3.pac` 和 `Update4.pac` 保持原状。默认启用第一套。游戏关闭后双击命令文件可把已验哈希的 `Update6.pac` 在父目录与 `game` 之间移动，再次双击恢复。只有一个备用包，遇到同名冲突时停止。安装清单按默认状态记录，`verify --installed` 支持两种状态。

安装逐文件原子替换，写入失败时逆序恢复本次已变更文件。旧 EXE、说明和清单保存在候选同级的 `rollback` 目录，确认不再需要回退前保留该目录及候选。若要恢复安装前版本，在游戏关闭后执行 `python -B tools/bfe_delivery/publish.py rollback --candidate $candidate`。已有文件、清单、备份或候选发生意外改变时拒绝覆盖。多文件操作不保证断电时整体原子性。

若只需更新已安装的语音切换脚本，关闭游戏后运行 `python -B tools/bfe_delivery/publish.py refresh-switch --candidate $candidate`。它会核对原清单，再原子替换脚本及更新清单中的校验值，保留原来的程序和补丁。切换脚本通过 .NET 计算 SHA-256，兼容未提供 `Get-FileHash` 的 Windows PowerShell。

`python -B tools/bfe_delivery/test_delivery.py` 在 `target/bfe-tmp/delivery` 的临时目录使用独立小文件验证安装、脚本更新、备用包位置、冲突拒绝和恢复。若仍有 `trial01`，还会对其执行真实 PAC 散文件回读。
