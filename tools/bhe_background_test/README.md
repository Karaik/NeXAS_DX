# BSDX后台静音测试

后台验收需要 Windows、Frida 和 `psutil`。启动前会先测桌面响应，再将挂起的测试进程放进独立 Windows 作业对象，核实 CPU 硬上限为整机的 4%，优先级低于正常。游戏局部静音，输入限于测试进程，读写副本和校验哈希限速。关卡、预览、生存、训练和回放共享桌面保护，不设置 GPU 上限。NVIDIA 主机同时在处理其他工作时，可用 `$env:NEXAS_TEST_GPU_IDLE='1'` 在启动前等待 CPU、显卡和编码器负载连续三次达标。详见[退出与输入副本清理](../../docs/project-deep-dive/bhe-playable-rework/runtime-harness.md#退出与输入副本清理)。

## 代码入口

| 要检查什么 | 入口 |
| --- | --- |
| 启动参数和模式 | [run.py](run.py) · [stage.py](stage.py) · [preview_batch.py](preview_batch.py) |
| 选择素材与排列操作 | [plans](plans) |
| 子进程和运行限制 | [host](host) · [进程隔离](../bhe_runtime_session.py) |
| 注入脚本 | [输入和状态](driver/core) · [战斗](driver/battle) · [预览](driver/preview) · [隔离](driver/isolation) · [观察](driver/observers) |
| 从记录计算结果 | [reports](reports) · [战役报告入口](nightmare_report.py) |
| 无需启动游戏的测试 | [tests](tests) |

## NIGHTMARE

先在[本地交付流程](../bfe_delivery/README.md)中完成 `named.py inspect`。用其确认的 EXE、累计 05 和仓库 `target` 下的独立存档。下面的测试使用普通菜单进入战斗。每个标签只能用一次，开始前请关闭游戏。准备和退出后的检查各要读取多份文件，`checking_inputs` 表示游戏已关闭，请等到输出最终结果。

```powershell
$tag = Get-Date -Format 'yyyyMMdd-HHmmss'
$spec = 'src/main/resources/stage/nightmare.json'
$receipt = Get-Content target/bfe-neko-builds/latest.json -Raw | ConvertFrom-Json
$runName = Split-Path $receipt.buildRoot -Leaf
$patch = "target/bfe-second-tmp/named-delivery/$runName/combined/05ModBfe.pac"
$seed = 'target/NeXAS-Recommended-SET20'
$game = @('--exe', $receipt.exe, '--pac', $patch, '--seed', $seed)
python -B tools/bhe_background_test/stage.py @game --spec $spec --row-offset 100 --label "hell-$tag" --slots 68 113 135 --players 0 0 0
python -B tools/bhe_background_test/nightmare_report.py --labels "hell-$tag" --partial
```

工程槽号加 100 得到游戏关号。示例只抽测 168、213 和 235。单独检查 PS2 地狱 35 时用 `--slots 135 --players 0`。五关的槽号依次是 113、117、129、130、135。每关由 2,000 耐久的甲待机，使用未开启付费项的独立种子。

平时保留 `--partial`，报告只统计这次实测的关卡。程序核对同一批文件、真实战斗脚本、敌方 CPU 起手、失血、退场、音乐流、雷达与补员队列。退出后再次核对挑战和通关计数、地图统计以及 127 台机体的 2,667 组配装。需要复核历史全量样本时才用不带 `--partial` 的模式，标签应覆盖 1～156 且不重复。一次待机的结果反映开场压力，不能推算玩家通关率。

同批验收中如仅替换了游戏图标，`nightmare_report.py` 可传 `--icon-exe $receipt.exe`。此选项只识别已核验的两个 EXE 摘要。程序在内存中还原旧图标像素，再验证旧 EXE 的完整摘要，其余游戏文件必须逐一完全一致。报告为每批保留实际执行的 EXE 摘要。安装步骤仍只接受与最终文件完整匹配的用例。

| 目标 | 单独运行的命令 |
| --- | --- |
| 选过全部 24 台后用最后一台进入普通生存 | `python -B tools/bhe_background_test/survival.py @game --label "surv-$tag" --all-players --frames 300` |
| 独立配置中购买、重启、各开一个、全关 | `python -B tools/bhe_background_test/upgrade.py @game --label "shop-$tag" --spec $spec --cycle` |
| 蒼 213 件菜单预览 | `python -B tools/bhe_background_test/preview_batch.py @game --label "sou-$tag" --one-process --actors 113` |
| 两台利维坦的五条 FC 路线（旧 Eight 强化版） | `python -B tools/bhe_background_test/leviathan_trial.py @game --label "fc-$tag"` |

生存测试需已经达到第 6 层的副本，原生跳层扣费只发生在该副本。它会记录已经生成的轮换表，实战只进入第 6 层。购买测试需要副本里有至少 3,000 コイン且四项尚未解锁。训练回放需要敌方 CPU 关闭，敌人保持静止。各项测试按需单独启动，不同时开启多个游戏。

### 蒼的分组菜单和 FEI

蒼使用编号 0～137 的普通武装、138～173 的 FC、174「イニシャライザ」、175～210 的 FEI 和 211、212 两件追加武装。甲原有的脚本槽 152 保持隐藏，两件新武装从 153 开始。旧档先按[配装迁移说明](../bfe_delivery/README.md#蒼的旧配装迁移)生成副本。装备预览使用迁移副本。训练场另外选择已确认敌方 CPU 为 0 的测试副本，模板必须由游戏实际录制并读回。运行上一项的进程退出并完成回收后，再运行下一项。

```powershell
$seed = 'target/NeXAS-Sou-256'
$game = @('--exe', $receipt.exe, '--pac', $patch, '--seed', $seed)
python -B tools/bhe_background_test/preview_batch.py @game --actors 113 --one-process --label "sou-menu-$tag"
$stopped = 'target/nightmare/sou-bank-256-training'
python -B tools/bhe_background_test/sou_fei.py --exe $receipt.exe --pac $patch --seed $stopped --label "sou-fei-$tag" --compare-charges
```

- 菜单用例发出真实的选择请求，核对装备栏、请求、焦点、发动和收招。部署物件按最终编号 121、122 核对。196、198、208 号只接受对应的已登记物件连续留场至少 360 帧、双方均已收招且下一次预览确实发动或正常退出菜单的记录，单列为持续物件。
- [训练方案](plans/sou_fei.py)通过游戏菜单按三键分组建立静止靶录像。它覆盖全部 36 个 FEI、普通锁定导弹、大剑、首尾两个 FC、初始器及同键重置。另测连段中的电场与部署类动作。加 `--compare-charges` 会在不同距离和蓄力时间比较真实生命值变化。只换私有副本的按键时间线，保留游戏生成的配置块和关卡块。
- [判定](reports/sou_fei.py)区分装备、实际发动、武装消耗、收招与命中。移动和防御动作的效果另看位置、高度或场上物件。用 `--plan` 仅打印计划，`--report` 仅读现有记录。新一轮要使用新标签。`--templates-label` 可复用相同程序和封包下完成的模板。

### 甲、蒼与武装表边界

```powershell
python -B tools/bhe_background_test/true_strikes.py --exe $receipt.exe --pac $patch --seed $stopped --label "strike-$tag"
$sets = "target/bhe-playable-runtime/frida-background-strike-$tag-templates/docs/GIGA/BALDRSKY_DIVEX/Save"
python -B tools/bhe_background_test/preview_batch.py --exe $receipt.exe --pac $patch --seed $sets --label "columns-$tag" --actors 113 0 --one-process --check-columns --check-sets
```

[动作对照](plans/true_strikes.py)将「真・鉄山靠」「真・カイザーキック」与对应机体的普通版凯撒踢放进同一套配装。甲使用站立高度较高的ノインツェーン，蒼使用トランキライザー。静止靶的装甲来自原机体。需要验证受击强化的场合才切到会攻击的对手。动作、命中、装甲、坐标和伤害均从进程读取。测试不会向游戏注入命中或修改敌人的坐标。

**空连和多目标**　下列测试只把手柄信号送到测试进程。第一条命令为两名角色录制原版近战与射击对手的模板，改变跳跃和反击时机。第二条从独立配置启动地狱 180，观察甲每次命中的所有目标。测试场次和常规难度评估分开。

```powershell
python -B tools/bhe_background_test/true_strikes.py --air --exe $receipt.exe --pac $patch --seed $stopped --label "air-strike-$tag"
python -B tools/bhe_background_test/stage.py --exe $receipt.exe --pac $patch --seed $sets --spec $spec --row-offset 100 --slots 80 --players 0 --frames 900 --strike-trial ground --label "group-strike-$tag"
```

[空连判定](reports/strike_hell.py)要求被击中的同一台敌人与自机都处于空中。排除命中停顿后至少有五个高度保持一致的动作帧，下一招要在没有待机空档的情况下打中同一台敌人并再次扣血。只有招式名称或输入记录不会通过。

[列数检查](driver/preview/columns.js)按游戏的 435、436、437 按钮切换布局，在每个末页逐格核对可见武装、清空项与空白格。加 `--check-sets` 时，使用前一进程通过菜单写出的私有配置，遍历 20 个装备 SET 并返回原 SET。高编号只能用于验证过的 256 格运行时。

[上限夹具](weapon_limit.py)把普通武装的引用及对应预载复制到临时目录，填至 255。该测试包不能用于发布或作真实存档的迁移源。完整试验用 [limit_trial.py](limit_trial.py) 的 `--pac` 指向夹具，`--exe` 指向配套的 MOD 程序，另传 `--seed` 和新 `--label`，一次覆盖两台机的三种布局、录像和实战。要验证时使用独立标签，传入 `--source $patch --label <字母数字>`，把输出路径作为预览的 `--pac`，再加 `--one-process --actors 113 0 --check-columns --weapons 255 254 253`。

### BsdxMechMods v3

五台现有机体的菜单检查可用下面的命令。透的 63、64 是隐藏记录，其余 169 个可选项逐项核对原生启动与结束。表格字段比对另用[成品检查器](../bfe_source/verify_mech_mods.py)。

```powershell
python -B tools/bhe_background_test/preview_batch.py @game --actors 103 121 122 115 114 --one-process --item-timeout 90 --label "v3-menu-$tag"
python -B tools/bhe_background_test/stage.py @game --spec src/main/resources/stage/nightmare.json --slots 135 130 --players 115 103 --row-offset 100 --label "v3-hell-$tag"
```

第 235 关需读取憐、透、日和的 0／0／3 号 AI。第 230 关是两台利维坦同场的旧编排，两台仍用 3 号表。设置 `$env:NEXAS_TEST_GPU_IDLE='1'` 后，启动前会等待三次连续的 CPU、显存、GPU 和编码器采样都符合限制。若驱动无法结束查询，测试终止，不会把无效读数当作空闲。

[训练场抽测](mech_mods_trial.py)从关闭敌方 CPU 的独立存档录制八套配装，再用普通按键回放 34 轮。记录每轮实际发动、收招、命中次数、伤害及结束时的残留物。通过条件是预定武装均发动并恢复操作，且五台机体各有命中记录。远距离空挥单独保留。第二条命令只复核已有记录，不启动游戏。

```powershell
python -B tools/bhe_background_test/mech_mods_trial.py @game --label "v3-battle-$tag"
python -B tools/bhe_background_test/mech_mods_trial.py --label "v3-battle-$tag" --report
```

### 距离和空中追踪

使用同一份旧版配置副本进行多次正常启动。一次只运行一个游戏进程。相邻用例复用已校验的私有游戏文件，后一个进程读取前一个进程实际写出的存档。每个标签仅使用一次。选择少量地狱关卡和普通生存第 6 层，分别检查地面、挑空和模式范围。

```powershell
python -B tools/bhe_background_test/camera.py @game --label "camera-$tag" --modes wide wider air combined survival off restart --slot 1 --air-slot 88 --frames 180 --air-frames 1390
```

| 参数 | 复核内容 |
| --- | --- |
| `default`、`restart` | 不打开菜单，检查载入时四个开关和实战缩放都回到原始值 |
| `wide`、`wider` | 原生菜单打开距离分组，直接切换两个互斥子项 |
| `groupOff` | 保留超远子项，关闭父项后仍应恢复原生距离 |
| `air` | 只开空中追踪。记录实际高度、原生目标、镜头范围和玩家位置 |
| `edge` | 固定甲和 213 关，在隔离进程中使用方向和推进器靠近第 213 关上沿，交替尝试搜索冲刺 A、普通冲刺 C，记录实际动作和高度 |
| `combined` | 超远和空中追踪同时生效 |
| `survival` | 使用上次保存的选项进入普通生存第 6 层，要求副本已解锁该层 |
| `off` | 用菜单逐项关闭并核对 311～314 的持久状态 |
| `groupOff` | 从已选「超ワイド」的配置只关距离父项，保留子项的选择标记 |

指定 `--buy-first` 会先用独立存档的 3,000 コイン买齐四个原生子项。只适用于四项均未购买且已打开原版父项的副本。检查北侧边缘时，把 `edge` 放在需要的模式序列中，`--air-frames` 控制它和 `air` 的采样长度。只有 `edge` 会产生战斗输入，其他镜头模式保持待机。验收时甲的搜索冲刺 A 配「ブーストアッパー」、普通冲刺 C 配「カイザーキック」。脚本使用副本里的现有配装，不写入武装、坐标或浮空高度。该模式与难度统计分开。

[菜单驱动](driver/battle/camera_menu.js)只发送测试进程内按键。[镜头观察](driver/observers/combat_camera.js)读出原生跟随的目标值和场景数据。[报告](reports/combat_camera.py)核对游戏清单、设置、存档、进程退出和每次普通跟随的倍率。关掉距离后，至少要采到一次实际视野宽度与原生目标一致的稳定画面。特写和进场过渡不计入恢复证据。[视野换算](reports/camera_geometry.py)按 4:3 投影自机坐标，单列高度达到 100 的样本、中心修正和原中心下会出画的次数。发生挑空、实际触发跟随修正、画面无遮挡是三项不同的结论。只有读取到对应证据才记录。使用 `--report` 和原标签、相同的 `--modes` 顺序可复核已有记录。

### 利维坦回放

`leviathan_trial.py` 用于旧版外圈吸引、近身即死和强化光束的定向复核。v3 的 FC 使用另一套弹体与阶段，不能用旧版距离和击杀条件判断。旧脚本先录五份训练场原生模板，再只改普通输入块。默认 13 轮，每轮 600 帧。要单独跟踪两台机的「安らぎの歌」到 1,800 帧，可在同一版 EXE、05 和同一份种子下复用前一批的五份模板。

```powershell
python -B tools/bhe_background_test/leviathan_trial.py @game --label "tail-$tag" --templates-label "fc-$tag" --beam-end
```

训练靶零血后可能在回放结束前退场。只有实际扣血事件、原对象身份、时间和机体编号均匹配才接受这一状态。缺席的训练靶始终记为 `target=null`，不会据此宣称双方自然收招。切回训练界面必须再次得到双方可操作、无残留脚本和弹体的记录。

### 实战补位与贴图诊断

使用保留憐默认第一 FC 的独立配置。以下示例检查 213 的第五台。检查四台后援时改成 `--slots 101`。以下命令只向测试进程输入常规手柄按键，让玩家机尝试击破敌机。不会改耐久、能量、位置和增援计数。成功进入关卡与观察到补位是两项独立结论。只有 `nightmare_wave_refill` 事件才证明实机补位。该结果不进入待机压力统计。

```powershell
python -B tools/bhe_background_test/stage.py @game --spec $spec --row-offset 100 --label "wave-$tag" --slots 113 --players 122 --wave-trial
python -B tools/bhe_background_test/audit_nightmare_sprites.py --pac $patch
```

第 167 关的减员换曲可以另用 `--slots 67 --players 122 --score-trial` 测试。只在该关、该玩家和三台みさき的组合下接受这组参数。程序分别记录曲号请求、实际音频流和敌机数量。普通战斗结束并不保证触发了两次换曲，请另外核对输出的 `observedCues` 和 `allPhaseStreams`。改过耐久的诊断副本不得用于交付或难度统计。

[贴图诊断](audit_nightmare_sprites.py)沿强化 AI 的正概率攻击、WAZ 子动作与具体姿势追踪 SPM 中实际引用的图片。仅报告静态可解析的路径。原版有大量指向旧资源的占位项，检查结果不会阻断构建。[黒空修复前后对照](../../src/test/resources/bhe-runtime-evidence-nightmare/sprite-audit.json)

## OVERDRIVE

以下为旧版 OVERDRIVE 工程的命令和记录，需配套安装相同的关卡脚本。

127 ID 版分批轮换 24 台新增机体，检查第 101～150 关的部署、开场保护和退场。[50 关记录](../../src/test/resources/bhe-runtime-evidence-20261227/roster-127.json) · [选机与武装](../../src/test/resources/bhe-runtime-evidence-20261227/controls-and-combat.json) · [旧 123 ID 版 20 关记录](../../src/test/resources/bhe-runtime-evidence-20261216/roster-123.json)。

在仓库根目录执行下列命令。游戏须已关闭，存档能在普通菜单选到目标角色，原配置允许窗口化后台运行。每次启动都用新标签。命令复制隔离存档，所有战斗均由原生脚本和游戏 CPU 驱动，测试期间玩家待机。

```powershell
$tag = Get-Date -Format 'yyyyMMdd-HHmmss'
$labels = @()
$pilots = @(103..126)
foreach ($start in 1,11,21,31,41) {
    $label = "confirm-$tag-$start"
    $slots = @($start..($start + 9))
    $actors = @($slots | ForEach-Object { $pilots[($_ - 1) % $pilots.Count] })
    python -B tools/bhe_background_test/stage.py --label $label --row-offset 100 --slots $slots --players $actors
    if ($LASTEXITCODE -ne 0) { throw "Stage test failed at $start" }
    $labels += $label
}
python -B tools/bhe_background_test/stage_report.py --row-offset 100 --labels $labels
```

可分批运行。各次 `--players` 与 `--slots` 一一对应，最终汇总时把所有不同标签依次写在 `--labels` 后面。省略 `--pac` 使用已安装的 05。测试新候选时提供仓库内的独立 `05ModBfe.pac` 路径。每个关卡只计一次，单次限定帧数的诊断场次不作为完整战斗证据。 使用尚未安装的新 EXE 时搭配 `--exe target/.../BaldrSky.exe --pac target/.../05ModBfe.pac`。`--seed target/BFE-roster-save-127` 可单独验证迁移副本。首次读入 697～790 共 94 个按钮的坐标、实际机体和解锁项。选择机体时只发方向和确认输入，逐步核对真实焦点与翻页结果。

报告核对原生脚本名、两次加载、初始坐标与战斗修正值、实际 CPU 表号、动作选择和出招。增援队列登记与实际登场分别计数。每场还须检查存档、进程退出、静音、前台采样和受管副本回收。早期观察器因错误拦截函数内部位置导致的退出异常已修复，失败场次不计入报告。

`firstCounter` 为可操作后的第一次采样，`firstEnemyAttack` 为首个原生攻击 START。受保护的追加机体在地狱模式的前 60 帧只能移动。`deathCounter` 是首次观测到玩家 HP 为 0，`exitCounter` 由游戏完成复活判断后实际执行移除时记录。两者的差是零血后的滞留时间，菜单加载与结算不算在内。用「機能拡張 → 戦闘関連 → 自機の早期退場」验证开关，重启应使用上次的隔离配置。不要修改实际玩家存档。

`radar` 记录战斗 HUD 中雷达开关、实际加载的 SPM、可见状态和地图内部尺寸。即使主地图正确显示，也要核对这里的文件名与本关地图一致。关掉「レーダーマップ」时允许隐藏。已安装新版后，下面两次启动可检查早期退场的独立开关和存档延续。若使用迁移副本，在第一条命令中另加 `--seed target/BFE-roster-save-127`。

```powershell
$tag = Get-Date -Format 'yyyyMMdd-HHmmss'
python -B tools/bhe_background_test/stage.py --label "off-$tag" --row-offset 100 --slots 37 --players 117 --quick-exit off
if ($LASTEXITCODE -ne 0) { throw "OFF run failed" }
$privateSave = "target/bhe-playable-runtime/frida-background-stage-off-$tag/docs/GIGA/BALDRSKY_DIVEX/Save"
python -B tools/bhe_background_test/stage.py --label "on-$tag" --row-offset 100 --slots 37 --players 117 --seed $privateSave --quick-exit on
```

两次都通过原生菜单操作，不直接写标志。第二次的 `background.quickExit.before` 应为 `false`，启用后的 `active`、`saved` 应为 `true`。不要把测试用的配置复制到真实目录。

## 装备预览与断点续测

在仓库根目录准备独立的 127 机体测试存档。下面沿用命名包和当前 EXE，也可给每条命令指定同一批次的 `--exe` 与 `--pac`。没有这两个参数时读取 `target/bhe-user-playable/game`。每次测试都使用新的标签。

```powershell
$tag = Get-Date -Format 'yyyyMMdd-HHmmss'
$seed = 'target/NeXAS-Recommended-SET20'
python -B tools/bhe_background_test/preview_batch.py --label "menu-$tag" --seed $seed --one-process
# 只调查留场物件时，单独选择下面这条命令
python -B tools/bhe_background_test/preview_batch.py --label "objects-$tag" --seed $seed --one-process --persistent-only
```

第一条批次命令覆盖 24 台机体的 1,088 个可见武装槽。第二条只复查有留场物件的槽及其后续动作。单项 `run.py` 仍按原始 READY 条件验收。批量入口也要求请求、机体、动作和菜单焦点一一对应。已知留场类还须收招后双方空闲、脚本结束、指定弹体组和动作号连续存在至少 15 帧，再等下一项原生启动或菜单正常退出。报告将其列为 `lingering`，不会计入 `ready`。出现未知超时、异常或未复核的交接会中止。

建议用 `--one-process`。游戏只启动一次。每台完成后用普通 B 键输入离开装备界面，核实已回到训练菜单，再换下一台。机体、菜单序号和预览请求必须对应，前一台的记录不能用于下一台。期间仅使用本次的独立存档。省略此选项时每台单独启动，并重新建立 Documents、存档、驱动缓存和日志。前一例的游戏副本只在进程已退出、保护脚本已释放、原输入与副本逐项核对一致后移交。移交和删除分开计数。异常中断后不会自动接管遗留目录。

可先试两台的首招，再接着测这两台剩下的武装和其他机体。下例是独立的分批方案，和上面的全量命令任选其一。在同一个 PowerShell 会话中使用新的 `$tag` 和相同的 `$seed`。

```powershell
$runner = 'tools/bhe_background_test/preview_batch.py'
$actors = @(115..126)
python -B $runner --label "pilot-$tag" --seed $seed --one-process --actors 115 116 --limit 1
if ($LASTEXITCODE -ne 0) { throw 'Preview pilot failed' }
python -B $runner --label "rest-$tag" --seed $seed --one-process --actors @actors --skip-tested "pilot-$tag"
if ($LASTEXITCODE -ne 0) { throw 'Preview series failed' }
python -B $runner --label "rest-$tag" --one-process --actors @actors --skip-tested "pilot-$tag" --report
```

`--skip-tested` 只接受已成功结束的单进程标签。程序重放日志、核实每台的退出和输入，再按机体与武装编号组合扣除已测项。两批的完整游戏文件清单与存档种子哈希必须一致。最后一条 `--report` 只读复核，不启动游戏。手选范围可用 `--weapons 0 1`，或用 `--skip-first N` 和 `--limit N` 控制每台的起点和数量。手选跳过的项不会记为通过。

遇到桌面或供电告警，先确认游戏已退出，核查原始事件与输入清单，等环境稳定后再用新标签。已中断的用例始终保留失败状态，不能用作 `--skip-tested` 的成功凭据。若已独立核对前面的项目，可从第一个尚未完成的可见编号开始。例如下列命令从机体 123 的武装 75 开始，含 75 本身，其后 124～126 都从首项开始。该命令只验收本次范围，不能证明跳过的项目已通过。

```powershell
python -B $runner --label "resume-$tag" --seed $seed --one-process --resume-at 123 75
```

## 特典四人定点试招

```powershell
python -B tools/bhe_background_test/specialties.py --label "roles-$tag" --seed $seed
```

这项检查要求存档中的训练对手处于停止状态，录像槽 1～4 空闲。程序通过普通装备菜单给每人设置三个普通冲刺槽，由游戏保存四份模板。保留游戏写出的前两个压缩块，只重编普通按键输入。12 轮每轮只测试一招，同一名对手和初始位置，分别记录实机发动、命中、收招与自然结束。可以用同一标签加 `--report` 再次核对证据。零伤害表示该轮没有命中，不会被替换成技能表数值。

## 退场录像与压力评级

使用游戏设置开启地狱录像。仅在独立存档的空槽操作。先记录一场，在游戏内切换到相反的早期退场选项，再从原生菜单载入。校验槽号、机体、装备、关卡、退场计数和录像散列。旧录像和未知版本使用原版退场时序。切换录像不会改变菜单偏好。

```powershell
python -B tools/bhe_background_test/stage.py --label "replay-$tag" --row-offset 100 --slots 25 --players 0 --quick-exit on --exit-replay 4 --seed $seed
$pilots = @(1..50 | ForEach-Object { 0 })
python -B tools/bhe_background_test/stage.py --label "pressure-$tag" --row-offset 100 --players $pilots --quick-exit on --seed $seed
python -B tools/bhe_background_test/difficulty.py --campaign "pressure-$tag" --output "target/rating-$tag"
```

开发中优先用 `--slots` 定向跑修改涉及的关卡，完整 50 关放到最终验收。评级工具可以使用已有的完整记录，只向新目录写入建议工程与测量明细。每关一次即可。可用多个 `--campaign` 读取已有的同机体、同存档、同包记录，按指标取中位数。仅针对ゲンハ原编号修复，可加 `--genha-fix`，只替换有该机体的全部关卡的观测。此时工具会核实两次 05 只有 Genha、Tama04、Laser 三个 WAZ 不同。

固定甲的初始 HP 为 2,000。取开放操作后第 240、600 帧的掉血量，按敌机及武装槽统计前 600 帧的不同起手，每 120 帧抽查距离至少 250 且正在使用武装的敌机数，按机体去重。另计待机到零血的时长及四台敌机的耐久总和。远处使用武装不等于命中，待机记录不能推算玩家通关率。

## 通用入口

从[本地交付说明](../bfe_delivery/README.md)确定本次验收的候选包，再按本页准备静音用例。游戏中的 `イニシャライザ` 在本项目也写作“初始器”或“初始化器”。本页的放射线指事件 64 集中线。角色按钮、配装和实测范围见[玩家指南](../../docs/project-deep-dive/bhe-playable-rework/玩家指南.md)。

用户授权Frida后台实操后新增的专用测试工具。专用控制器与测试源码在此目录，`tools/bhe_runtime_session.py`仅增加显式opt-in接入；运行实例使用`target/bhe-playable-runtime/frida-background-*`，继续接受现有输入保护、使用锁、生命周期及退出回收。小报告独立写入`target/bhe-background-tests`。不复制或修改仓库外内容，不提交游戏/PAC/存档/Replay。

默认对测试进程静音，创建窗口时加NOACTIVATE；不发送系统鼠标或键盘输入，不更改OBS或系统音量，不抢前台、不限制或隐藏用户光标。Frida在主线程恢复前安装。所有次级音频Play必须先SetVolume(-10000)且GetVolume核实，否则不播放并报告失败。专用测试进程的窗口激活与光标修改调用被隔离。

三种后台模式均在728290普通轮询后中性化游戏私有的edge／held、原始键盘、鼠标按键／滚轮，虚拟鼠标坐标放在画布之外；不改系统鼠标或原生鼠标模式。合法标题和模板按键随后由正常输入边界消费。Replay播放时也隔离物理轮询，5FA990稍后调用4C2600原生写入录像edge／held，6221E0再交给角色；不在消费后清录像输入。case49通过正常选机配装保存，case51完整消费600／1200帧并按计划出招，旧47失败／48暂停不追认成功。

静音覆盖引擎BGM／SE／Voice；训练专用模式若走到CMCI或DirectShow电影Play，会在播放入口拒绝并中止测试，不播放未覆盖音轨。原生错误框请求也会记录失败并中止。前台采样只能证明采样点未激活，不能冒充连续系统事件监测。

游戏必须由私有配置允许窗口后台更新；工具只读核验，不伪造active，不改原frame代码或后台更新门。主消息泵初始化后，验证App虚表frame入口，再以该表的私有副本接入帧后调度；原frame返回后才执行排队的正常命令，保留原返回值、寄存器和标志。通过原生命令进入训练、开启录像生命周期，按原生加载函数读取正常UI种子及普通输入；不会直接改角色坐标、热量、伤害、取消门或战斗返回值。载入返回值不是通过证据，仍看真实输入消费、START、命中、控制与回收。

标题先在正常选择器选中对象80且可见／启用时，在游戏输入轮询后投一帧普通确认0x100；系统鼠标和键盘不动。等模式按钮789真实可用且未锁定后进入Hell，再走训练14/43。这一输入只作用于游戏全局普通输入边界，不修改脚本返回、模式锁或训练就绪门。

```powershell
python -B tools/bhe_background_test/run.py prepare --case frida-background-check-01 --from-case nine-mobile-beam-20261113-27 --replay 22
python -B tools/bhe_background_test/run.py run --case frida-background-check-01
```

武装预览可在一次启动中按指定 ID 遍历一名角色。`--actor` 接受 0（甲）或 103 至 126。此模式进入正常装备菜单，逐项保留焦点，宿主从原生请求、START、匹配 START、READY 候选及 READY 核对实际机体、等级（甲为 2，其余为 0）、对象身份与自然收尾，随后才切到下一项。蒼113沿用 `sou_`，其他角色的菜单记录使用 `actor_` 前缀，真实 START 均记为 `gameplay_start`。本例验蒼的0与2，其他角色可给出自己的武装编号。

```powershell
python -B tools/bhe_background_test/run.py prepare-preview --case frida-background-sou-preview-01 --from-case frida-background-20261125-63 --actor 113 --weapons 0 2
python -B tools/bhe_background_test/run.py run --case frida-background-sou-preview-01
```

`--item-timeout` 以秒计，默认240秒。正常菜单仍响应时，超时项会记为失败并继续。运行中可使用现有 case/STOP。按实际已发生的事件，单项状态记录在 state.json 和最终小报告的 `menu_previews`，完整五段原生记录位于通过项的 `chain`。装备、训练出招与连段仍须分别验证。

启动一次即结束；不得删除launch.lock重用。正常退出由主线程PostQuitMessage走原生清理、保存私有配置；异常/超时仍由原guard终止仅自有进程并回收一致输入副本。用户旧手验case24不使用本工具启动。

离线测试：`python -B -m unittest discover -s tools/bhe_background_test -p 'test_*.py'`。JavaScript语法检查可用`node --check tools/bhe_background_test/driver/core/native.js`。离线检查不等于失焦实机通过；初次全程后台启动、静音与前台记录必须实际验证。

2026-11-14 case31已完成一次全程后台回放：720帧、两轮各五击452，正常退出录像并exit0。113次Play预检均为−10000且113次原生成功返回；详细逐条Play日志仅记前12次。1088个前台采样点own0，不能宣称连续事件监测或所有场景永不激活。441为buffer登记次数（含别名和重用），不是441个唯一对象。21条未分类system异常保留，无访问违例。最后的安装失败重试登记顺序修正由离线反例验证，未为此重复复制完整游戏。

`probe_traps.py`只启动一个自有无窗口Python子进程，证明JS回调内NativeFunction文件调用的观测缺口，与native wrapper调用能够到达NT钩子的差异。所有临时文件仍在仓库target；不启动游戏、不操作桌面。该探针的64位宿主结果不能代替32位游戏ABI验证，case31实际加载私有Replay与完整回放才是集成证据。

单份Replay测试在退出167之前保存实际末态：角色/敌人HP、位置、active/state/control、热量与门、弹体及脚本数；另每60个Replay counter作稀疏只读采样。它用于区分技能自然收尾与退出场景后的清理，不作为连续热峰或每帧轨迹证明。`prepare`和`prepare-template`都可显式覆盖新EXE/PAC，私有Save仍继承指定源case。

## 初始化器语音、姿势与放射线

`initializer.py` 沿用后台静音与私有存档保护。以下例子用当前安装包验证 104 和 108。模板在游戏内生成，104～112 使用录像槽 41～49，赤緒、透和其余八名 BFE 角色使用 50～59。生成前检查原存档对应槽位为空。每次启动都要使用新标签。

```powershell
python -B tools/bhe_background_test/initializer.py templates --label init-ui --actors 104 108
python -B tools/bhe_background_test/initializer.py preview --label init-menu104 --source init-ui --actors 104
python -B tools/bhe_background_test/initializer.py batch --label init-pair --source init-ui --actors 104 108
python -B tools/bhe_background_test/initializer.py report --label init-pair
```

可用 `--pac` 指定构建目录的 `05ModBfe.pac`。不指定时使用 `game` 下的 05。透只使用第 41 组，后台运行拒绝挂载旧 04。批量录像保留游戏原生前两块，只替换普通按键输入。104～112 每人先单发 B+C，再对 A、B、C 各做一次插入 B+C 和省略 B+C 的同键对照。其余角色只做单发。加 `--solo` 可对两名以上角色只跑单发。

完整事件保存在 `target/bhe-playable-runtime/frida-background-init-<标签>`，摘要在 `target/bhe-init-runtime/<标签>.json`。语音按同一机体的直接请求、样本加载和静音 Play 成功关联。放射线记录原生管理器参数和计数归零。姿势记录原生解算后的动作组、子帧和方向图块变化，不能据此判断最终画面的美观程度。已有案例可单独用 `report` 复查，无需启动游戏。

## 正常 UI 创建角色与14槽模板

追加的 BFE 角色须使用对应构建。下表均为从零开始的装备编号，每位角色的普通槽可填其范围内除 FC 和初始化器以外的编号。与透一样，预览和配装按计划机体限定语音组，选机时无机体指针的登场台词要求派发与播放使用同一组。

| 角色 | 机体 | 全部装备 | FC | 初始化器 | 语音组 |
|---|---:|---|---|---:|---:|
| ゲンハ | 115 | 0～24 | 17～21、23 | 24 | 42 |
| 八木澤 宗次 | 116 | 0～32 | 19、22、23、31 | 32 | 43 |
| バチェラ | 117 | 0～29 | 17、25 | 29 | 44 |
| クーウォン | 118 | 0～14 | 5、13 | 14 | 45 |
| 紫藤彩音 | 119 | 0～24 | 9、22、23 | 24 | 46 |
| 笹桐月菜 | 120 | 0～40 | 8、22、23、37～39 | 40 | 47 |
| 橘 玲佳 | 121 | 0～16 | 12、13 | 16 | 48 |
| 水坂 憐 | 122 | 0～18 | 12～14 | 18 | 49 |
| やかま進藤 | 123 | 0～85 | 64～84 | 85 | 51 |
| 清香 | 124 | 0～85 | 64～84 | 85 | 52 |
| まじかるひよりん | 125 | 0～85 | 64～84 | 85 | 53 |
| ファウ | 126 | 0～85 | 64～84 | 85 | 54 |

玲佳的 4、10、11、15 与憐的 4、10、11、17 是位移技能。验收时按实际坐标变化、后续武装能否取消接入和自然收尾记录结果。

进入预览菜单时，`background_menu_loadout` 记录当前机体和 14 槽实值。验证持久化时，从正常菜单已保存配装的受管目录创建新预览场次，用该记录与上一份原生录像的配装逐槽比对。

柊赤緒的机体 ID 是 103，普通槽可填 0～16，FC 槽可填 17～20，初始化器槽可填 21。

相馬透的机体 ID 是 114，须使用含透的构建。普通槽可填 0～62、65，FC 槽可填 66～86，初始化器槽可填 87。63、64 是隐藏等级。普通武装与 FC 共有 85 项，初始化器另列预览，训练时按 B+C 验证。`tools/bfe_background_test/tooru-templates.json` 使用空录像槽 41～66，前 22 套覆盖全部可见武装，后 4 套用于连段。批量模板要求敌方 CPU 停止。下面每次 prepare 后均需用独立的 `run --case` 实际执行，已有同名 case 不可重用。

```powershell
python -B tools/bhe_background_test/run.py prepare-preview --case frida-background-tooru-menu-01 --from-case <含透的受管case> --actor 114 --weapons (0..62 + 65..87)
python -B tools/bhe_background_test/run.py prepare-templates --case frida-background-tooru-gear-01 --from-case <含透的受管case> --plan tools/bfe_background_test/tooru-templates.json
```

`prepare-template`复用指定受管case的构建输入及私有Save，创建新后台case。可用显式`--exe <新构建EXE> --pac <新构建PAC>`覆盖源case已退役的构建路径，多个PAC重复传入`--pac`，仍由现有`prepare_case`验证新资源；基底与Save继续继承源case。`--replay`指定1～100的空训练录像槽，默认23，文件名唯一决定plan中的槽号；准备复制之前和启动之前都会拒绝覆盖已有目标Replay。

新版 MOD 的每份输入都要显式传入一次 `--pac`，包括配套的 `Config.pac`。迁移自旧版的八机试玩目录使用 01、02、03、05。独立新构建可用透的全量 03 加 05，或完整 BHE 01 加透增量 03 和 05。单独验证 BHE 可以使用 01，历史差分另加 02。完整文件名和构建来源见[交付说明](../bfe_delivery/README.md)。

工具检查配置包中的包名表和文件名组合。03 是全量还是增量、05 是否属于同一构建链仍要按构建回执核对。私有副本保留原版 Update.pac、Update2.pac，跳过旧 Update3～7 及被替换的同名输入。原目录仍完整核对，不在原处改名。旧布局沿用原参数，两套命名不能混用。

`--actor`支持Tooru114、Genha115、Yagisawa116、Bachelor117、Quwon118、Ayane119、Tukina120、Leviathan121、Leviathan2 (122)、Shindou123、Kiyoka124、Hiyori125、Fau126、Akao103、Tsukuyomi104、Yuri105、Freja106、Nagi107、Misaki108、Naoto109、Katou110、Wilhelm111、Motoki112、Sou113，默认109。仅Naoto可省略`--equipment`，继续使用原14槽`[0,-1,-1,-1,-1,-1,-1,-1,-1,-1,20,1,-1,-1]`；其它角色必须显式传入完整14个整数。槽序为近距离A/B/C、搜索冲刺A/B/C、远距离A/B/C、普通冲刺A/B/C、FC、初始化器。每项只能为−1（空）或0～152，前12槽必须至少保留一件普通武装。FC和初始化器不能代替普通保护锚，也不能混装到普通槽；编号合法不代表该角色存在或能够装备该项，仍由实际正常UI与保存后完整回读验证。

```powershell
python -B tools/bhe_background_test/run.py prepare-template --case frida-background-naoto-template-01 --from-case <已验证的受管case> --exe <新构建EXE> --pac <新构建PAC>
python -B tools/bhe_background_test/run.py run --case frida-background-naoto-template-01

# Nagi：仅普通冲刺A装备22；使用源Save中的空024槽。
python -B tools/bhe_background_test/run.py prepare-template --case frida-background-nagi-template-01 --from-case <已验证的受管case> --actor 107 --replay 24 --equipment -1 -1 -1 -1 -1 -1 -1 -1 -1 22 -1 -1 -1 -1 --exe <新构建EXE> --pac <新构建PAC>
python -B tools/bhe_background_test/run.py run --case frida-background-nagi-template-01
```

流程沿用正常标题、Hell、训练入口及74系统菜单。选机由697..766按钮的实际actor字段寻找请求角色；装备以目标前12槽中的首个非空普通槽作为保护锚，先正常装备并回读该锚，再以普通C输入逐槽卸下其它装备，最后按武装按钮确认→槽按钮确认安装剩余目标。原Naoto布局仍先确保A0，再安装20/1。命令及focus只排入既有帧后原生队列；模板步骤及普通按键在原生7207F0返回到7AAB80且AL表示不忙之后执行，每真实帧最多推进一步。原生命令内部重入与UI32过渡期间等待，不改原生忙碌门或返回值，不发送OS输入。当前actor `86CD54`与14槽 `8757C4`仅读取，武装record/pending只用于观察正常UI执行结果。

武装列表按实际record-index向量定位；当前窗口只有20行及1～3列，目标不在窗口时走正常上下滚动。Replay列表按实际起点计算十个可见槽，允许12这样的非整十起点。保存确认框区分动画状态与逻辑种类：等state2/kind0，再以普通方向选择Yes、普通A确认；不直接调用665或写确认标志。

录制155后等待至少30个实际原生帧，输入保持中性，再走165保存。以当前`877500`页首计算请求Replay的行，普通确认后检查sys的绝对索引等于`plan.replay_slot-1`、相对索引等于实际行；确认框必须是保存类型kind0、动画state2且已选中Yes才发普通确认。若游戏设置`87954C=0`自动确认，则只等待文件，不调用665命令、不写确认结果。保存路径由Python限制到当前case私有Save；两次相同文件内容读值仅用于等待写入结束，不作为素材版本锁。随后正常167退出，三项Replay标志归零后退出进程。

运行结束后Python只读解析游戏实际写出的计划文件，核对文件名槽号、请求角色、完整14槽、至少30帧和全零普通输入，并报告实际敌机、地图和CPU值。默认校验`seed[6]`为0（停止）。工具不生成或改写Replay前三块中的任何数据，也不直接写actor、装备数组、pending、取消门、热量、伤害或当前游戏场景状态。离线测试中的合成Replay仅验证解析拒绝边界，不能作为合法实机模板。

反击、反射及受击中断专项可在单套 `prepare-template` 加 `--enemy 27 --enemy-cpu 3`。例如下列计划要求凪107对アイランナー27、敌行动CPU，普通冲刺A/B分别装备18和23。`--enemy` 省略时沿用训练场当前敌机，只指定敌机时选停止。菜单的四个动作值为0～3，其中3启用攻击AI。模板回读会将实际敌机和CPU与训练时读到的设置及请求对照，报告在 `template_opponent`。

```powershell
python -B tools/bhe_background_test/run.py prepare-template --case frida-background-nagi-defense-01 --from-case <已结束的源case> --actor 107 --enemy 27 --enemy-cpu 3 --replay 77 --equipment -1 -1 -1 -1 -1 -1 -1 -1 -1 18 23 -1 -1 -1
```

专项通过正常敌机选择153和敌行动156及其175～178选项完成配设。列表项缺失或私有存档锁定会在报告中记录。生成的主动敌模板可通过单录像 `prepare` 播放，`prepare-templates` 和 `prepare-batch` 继续使用停止靶。

`prepare-template`每次生成一个正常UI模板。完整验收还包括九角色54件新增、蒼213项，以及`docs/project-deep-dive/bhe-playable-rework/imported-original-weapon-coverage-20261110.md`所列164个原有入口（137普通、18FC、9初始化器）；100个Replay槽不等于验收项目数。FC、初始化器、SCRIPT和形态入口仍按其真实类别独立验收，不因模板限制删除或标为N/A。模板成功只证明该份UI选择和文件回读，不自动证明技能、连段或完整范围通过。

case39已完整通过：游戏正常写出937B的Replay023，实际回读31中性帧、109/敌0/map68/CPU0及目标14槽，随后167退出、三Replay标志归零、game与guard正常退出。61次Play静音预检/成功、558个前台采样own0；21条未分类system异常、无访问违例。28份5805718259B运行副本已回收，原Save/base/源文件未变；此case不可重启。小证据`src/test/resources/bhe-background-evidence-20261114/normal-ui-template.json`约4.5KB；失败case32..38另有清楚记录，不计通过。8项离线通过。模板通过不代表战斗或完整目标验收通过。

case49亦已完整通过非Naoto、非slot0锚及FC／初始化器安装：107／Replay028／14槽`[-1,-1,-1,-1,-1,-1,-1,-1,-1,22,20,19,16,17]`，942B、31中性帧、敌0/map68/CPU0。84次Play静音成功、580个前台采样own0，21system未分类无AV，正常退出与输入回收确认。小文本`multiactor-template.json`为6039B，详`docs/project-deep-dive/bhe-playable-rework/background-multiactor-template-20261114.md`。这些是实际普通UI配装保存证据，FC／初始化器和三件普通武装的出招／效果仍独立验收。

## 一次启动保存多套正常 UI 模板

`prepare-templates`接受仓库内的 JSON 文件。数组按保存顺序列出角色、完整14槽和一个尚未占用的录像槽号，允许同一角色连续换装。槽号可选1～100，每个槽只能出现一次。以下示例将两套 Yuri 装备依次保存到两个空槽。

```json
[
  {"actor": 105, "equipment": [-1,-1,-1,-1,-1,-1,-1,-1,-1,15,16,17,-1,-1], "replay": 53},
  {"actor": 105, "equipment": [-1,-1,-1,-1,-1,-1,-1,-1,-1,18,19,20,-1,-1], "replay": 54}
]
```

```powershell
python -B tools/bhe_background_test/run.py prepare-templates --case frida-background-templates-01 --from-case <已结束的源case> --plan target/bhe-tmp/templates.json
python -B tools/bhe_background_test/run.py run --case frida-background-templates-01
```

一份游戏副本依次执行每项的正常选机、配装、录制、保存和167退出。每次等录像标志归零、训练菜单恢复，宿主再读取实际文件，核对稳定文件哈希、角色、14槽、CPU0和中性输入。收到回读结果后才开始下一项。终态报告的 `template_readbacks` 按顺序保留通过的模板，失败原因记入 `template_error` 或 `background_error`。录像保存在该 case 的私有 Save 中。

## 同一进程按顺序验收多份已有 Replay

`prepare-batch`按命令行顺序播放同一私有Save中2～100个不同槽位的已有Replay。一个新case只准备一份游戏副本，每份录像独立执行`155 → load → 播放 → seal → 167`，最后一轮退出录像后才退出游戏并回收副本。各轮可以使用不同的角色、敌机、地图和14槽装备，每份录像都必须使用停止的敌方CPU（0）。已有两槽命令仍可使用。已终态case仍不可重启或删锁复用。

```powershell
python -B tools/bhe_background_test/run.py prepare-batch --case frida-background-multi-01 --from-case <含所列录像的已结束case> --replay 24 25 21 22 --exe <新构建EXE> --pac <新构建PAC>
python -B tools/bhe_background_test/run.py run --case frida-background-multi-01
```

每轮分别固定该录像实际文件、输入和seed身份。每次明确计划的原生load入口先只读核对私有文件并登记本轮slot/文件身份；实际加载输入/seed、角色/敌机/地图/装备/CPU则在原生`4492D0`完整初始化返回后核对，确认counter0且active1才arm新round。同图初始化可能在load仍开着文件时同步完成，因此初始化处不重开文件；异图load只启动切图，等待之后正常初始化回调，不要求此时NativeRunning为1。未计划、重复或旧轮初始化不能arm，也不由JS主动调用初始化。`874EFC`必须为默认1x的1，`874F04`及`870C9E`必须无自动循环或待重播；不符合时明确报错，不改设置。1x不保证墙钟每秒60帧：case45持续约18帧／秒而被旧25秒预算误终止。每轮现按10帧／秒加30秒安排有限墙钟预算，仍须消费全部真实帧并封存自然末态；训练、录制、载入和退出阶段也有独立有限超时，总预算及宿主等待覆盖全部计划轮次。旧失败case不重启或修改计划追认通过。

batch observer按round绑定player、consumer及固定tick−counter锚，并逐个核验真实输入消费counter。旧输入缓存不能归入新轮；计数回退、追平旧锚、actor/consumer替换、身份变化或观察缺口都会永久使本批失效。所有轮内事件带roundId及递增roundEventSeq，宿主核对完整序列和seal计数。普通单Replay及原Nagi条件观察器保持原流程，不能给旧条件epoch重新arm。

最后输入消费清active时尚不seal。只读NativeCallback由注入script内命名全局`__nexasBheBackgroundNativeCallbacks`强引用保活，随script卸载释放；仅IIFE局部数组不足以保活手工机器码调用的回调。该回调位于私有wrapper的原frame返回后、寄存器/flags已保存处；只有global tick确认末帧模拟已完成、原生命令与UI重入均结束时才seal，每frame最多一次。封存立即读取自然末态，然后才允许167；下一轮必须等三项Replay标志归零、训练就绪、原生任务队列空及对象清理完成。轮次之间保持此测试进程普通输入中性，active Replay时不覆盖输入；不发送系统按键。

`prepare-batch --compact` 用于减轻后台回放卡顿。每轮开始时完整核验玩家和机体，每帧核对已绑定的玩家、单位指针和实时机体编号，跳过未用于事件的完整角色快照和空连段读取。原生输入逐帧消费、发动、受击、热量、取消、语音、自然末态与退出检查仍然有效。每轮的计划中记为 `compact_observation: true`。省略开关时保留旧观测流程。

自然闭合要求双方active=-1、control=0、tama/script=0，heat仅记录，不以heat==0强迫通过。自然末态含位置、HP、热量、group/skill/block、slot71Clock、nextState及SD门/预算。默认严格模式在自然末态未闭合时保留该轮快照，正常167退出并清理后停止本批。每轮均发round_complete，严格模式在全部计划轮次有效封存、自然闭合并退出后才发全局complete。小报告包含独立background_rounds及事件/epoch核对信息；生命周期完成不自动证明目标连段或技能效果通过。

要收集部署类武装的驻留结果，可在 `prepare-batch` 命令上加 `--collect-all`。每轮完整播放并封存后，`naturalEnd` 保留退出前的真实末态。若该轮仍有对象或角色未恢复，`naturallyClosed` 为 false。167 正常退出、录像标志清零、训练恢复且角色和对象清理完成后，控制器才允许下一轮，`exitState` 记录这次清理读数。访问违例、异常退出、录像身份错误、观测缺口或清理失败会终止采集。

收集模式的 `run` 在所有录像采集完成且自然闭合时返回0，全部采集完成但有未闭合项时返回2，运行或证据失败时返回1。报告包含 `collection_complete`、`all_rounds_naturally_closed` 和 `unclosed_replay_slots`。若提前终止，则已完成轮次仍可查，整批自然闭合字段为 null。

历史case43已在同一进程完成两份直人录像，详见[双录像实测](../../docs/project-deep-dive/bhe-playable-rework/background-batch-replay-20261114.md)。多轮离线测试覆盖跨配装及角色、逐轮事件与最后一轮完成判定。

`probe_callback_lifetime.py`为独立无窗口GC对照，不启动游戏：两组先实际原生调用，移除临时root并显式GC，再用`Script.bindWeak`观察局部数组持有的回调已回收；该地址不再调用。命名全局root对照仍未回收，GC后原生调用再次成功并保留返回值。所有自有子进程确认退出，仅在`target/bhe-background-tests`留小JSON；64位宿主结果证明GC保活边界，不代替32位游戏ABI或batch实机验收。case42的裸`Map object expected`错误发生于boot，尚未通过调用已释放地址去复现其具体表现；本次修复的是已由对照证实的生命周期缺陷。

## 原生Hell共斗录制

`prepare-hell`用于原版Hell554（选关row6／rank16／map39）。它从已结束的受管case继承私有Save，使用显式指定的新构建EXE／PAC创建新case；空的`HellReplay003.dat`为默认保存槽。正常菜单选择3／32出击，经真实关卡脚本部署玩家蒼与友军，不通过训练模式或写入team／位置制造共斗。

```powershell
python -B tools/bhe_background_test/run.py prepare-hell --case <新frida-background-case> --from-case <已结束case> --exe <新构建EXE> --pac <新构建PAC> --replay 3
python -B tools/bhe_background_test/run.py run --case <同一新case>
```

`prepare-hell --scenario snow-pair`选择原版第2行「レイン達の挑戦」（地狱度8／地图57，敌机2与3）；`--scenario snow-group`选择第1行「種まき禁止区域」（地狱度6／地图27，八台敌机63）。省略选项或指定`hell554`时保留原554场景。两种雪月花场景默认要求私有Save在正常Hell菜单中已选择蒼113，14槽为`[-1,-1,-1,-1,-1,-1,-1,-1,-1,135,136,132,-1,-1]`；进入关卡前实读核对，菜单身份、装备或解锁条件不符时留存失败，不改存档字段或绕过原生菜单。

BFE 的双敌实战使用 `prepare-hell --scenario snow-pair --actor 114 --equipment <完整14槽>`，机体编号可换成 115～126。先以正常菜单保存配装，再从该场次的私有存档重启。入口核对请求机体、普通冲刺 A 槽及其余 13 槽，关卡内核对敌机 2 和 3。保存后的录像再次核对实际机体、关卡及所有装备。其他场景仍使用蒼。

BFE 双敌场景允许接近其中一台移动中的敌机。实际关卡和三台机体核验通过后，观察器按双方对象和机体编号记录伤害、原生录制输入和计数变化。与保存后的 HellReplay 逐帧比对时，只计 `combat_record_input` 给出的观测区间。出击动画期间未观测到的开头不计入输入覆盖。蒼的双敌场景仍按两名敌人的位置判断距离。

```powershell
python -B tools/bhe_background_test/run.py prepare-hell --case frida-background-snow-pair-01 --from-case <已结束且Hell配装已核的case> --scenario snow-pair --replay 3 --exe <候选EXE> --pac <候选PAC>
python -B tools/bhe_background_test/run.py run --case frida-background-snow-pair-01
```

同一row2可用`prepare-hell --scenario snow-pair --equipment <14个槽>`明确指定其它正常配装，观察武装从Dash A槽（索引9）读取；省略时旧135计划字节与行为不变。此选项暂不改变554或row1配置。134双敌计划的14槽为`[-1,-1,-1,-1,-1,-1,-1,-1,-1,134,63,1,-1,-1]`，仍走相同接近、A输入、逐敌HP／位置采样和原生退出，新增通用`background_hell_weapon_activation`／`observedWeaponActivations`记录实际134；135旧事件与报告字段保留。配装必须先由普通训练菜单保存，再以该私有Save进入Hell；Hell菜单仍实读核对完整14槽，不写存档字段。Dash B63只是配装项，134与63的独立候选资源包不得据此叠加。

`snow-pair`保留双敌入口：方向键接近最近两名异队活体，两者均在170内、高差不超过80且玩家空闲时，稳定6个counter后短按A；首次至少经过30个录制counter。每轮接近／就绪最多等待180，第二次尝试在第一次之后至少420个counter进行，随后保持中性等待原生结算。

`snow-group`用于观察一名明确移动中的近敌及范围外对照。它优先接近最近一名有位移见证且高差不超过80的敌人；没有移动见证时接近最近敌人并继续等待。只需该敌人在170内，不追踪双敌中点，也不以当时是否存在范围外敌人决定能否按A。远处可发送18个counter的普通D搜索冲刺，松开后至少60个counter才可再次搜索冲刺；近距时提前松D，再独立短按A。A要求玩家活着、无active武装且control为0，但不等待固定state0，也不因仍处于搜索冲刺恢复状态而永远不提供正常输入。D与A不会同时按下。

`snow-group`的移动见证要求同一敌人在最近15个counter内平面位移至少8单位，且当前与上一counter坐标不同；`movementWitness`保留对象身份、counter和坐标，玩家走近本身不算敌人移动。首次A至少经过30个counter；发送后4个counter松开。若未观察到135，原生state改变或control恢复可用后可重试；持续可用且state不变时至少间隔30个counter；未接受的A不消耗两次实际出招机会。观察到135后至少420个counter再寻找下一次机会，实见两次135后保持中性。每180个counter记录尚未满足条件，仍受原有总录制／运行预算约束。

每15个counter记录所有机体的实际HP、世界坐标、state/control及对象数量，并单独记录`active`进入计划武装（默认135，显式row2配装可为134）。报告保留输入请求、实际激活及尚未对应激活的请求数；发送A不算出招成功。输入时的320范围外计数仅供参考，真正范围内外对照、移动中断及伤害必须按实际命中时的敌人状态和释放场位置核查。录制、保存及退出成功但未观察到两次计划武装激活或group没有移动见证时，`run`返回2；入口条件通过仍不等于冻结验收。全场对象数包含敌方弹幕，不能直接当作雪月花残留。`snow-pair`和默认554策略不受group单敌及重试规则影响。

模式使用普通游戏输入，让原生录制器记录实际32位edge／held；工具只读解析游戏保存的100／3852头HellReplay，保留其高字节标志，不用训练录像生成器改写。观察器的`combat_record_input`与减热事件按实际counter关联；最终保存后还须逐帧比较观察span与文件，不能以计划输入代替游戏实际记录。

只在确实观察玩家HP0后允许globalPlayer变NULL。此后停止攻击，继续追踪原生录制counter及结算保存，不解引用离场玩家，也不绑定其它机体。正常死亡、保存与退出是生命周期验证，不表示关卡胜利；只有原生record标志归零后才封存最终counter。非死亡NULL、换玩家或场景身份变化仍报告失败。

case53有真实语音访问冲突；case54因工具的死亡处理失败，均保留失败记录，不可重开或追认为通过。语音补丁须经新构建和新case复验，旧41fb包不因源码修改自动变安全。被动`voice.js`仅记录原请求、门禁返回、表查询及NULL结果，不篡改返回或吞掉原生错误。完整范围仍包括54件新增、蒼213件及164个原有入口，单场共斗不能替代其验收。
