# BSDX 隔离运行工具

[后台操作和实机验收](../../../tools/bhe_background_test/README.md) · [本地构建与交付](../../../tools/bfe_delivery/README.md) · [玩家指南](玩家指南.md)

[会话管理器](../../../tools/bhe_runtime_session.py)负责输入和原存档保护、进程生命周期、隔离目录与文本观测。后台控制器在这个基础上执行静音预览和训练回放。它们共享受管工作区和退出检查。下方保留早期九角色阶段的单独使用说明，案例数据只能用于对应版本。

## 准备与输出范围

输出固定为本仓库`target/bhe-playable-runtime/<case>`，不接受C盘或其它runtime_root。case是直系子目录，名称只允许ASCII字母、数字、下划线、连字符。拒绝已有目录、symlink/junction、输入输出重叠及Windows设备名；路径验证先于mkdir和复制。

```powershell
C:\Python313\python.exe -B tools\bhe_runtime_session.py prepare --case checked-01 --base src\main\resources\bsdx_game --exe <本轮EXE路径> --pac <本轮Update3.pac路径> --save-dir C:\Users\30250\Documents\GIGA\BALDRSKY_DIVEX\Save
C:\Python313\python.exe -B tools\bhe_runtime_session.py launch --case checked-01
```

需要被动出招观测时，在launch后加`--observe-gameplay`。该模式只接受已验证的`1ac677...`完整EXE身份，创建进程前生成并校验观察脚本，四个挂点内存签名全部符合后安装。菜单REQUEST、真实START与原生READY严格按同一请求关联；对象未清、身份变化、读取失败、越界或新请求替代旧请求都不能补记通过。只读寄存器/内存并记录离散事件，不调用出招、不改动作、返回值或异常处理。

同时加`--observe-combat`可记录七处已有原生战斗/录像观测点；它要求`--observe-gameplay`，默认仍只有四挂点。记录真实扣血、反应应用、恢复入口、状态切换、武装消耗与清链，不能把RESET当目标恢复。录像消费者的active字节`+159D`由固定EXE指令确认，inactive不读取输入。普通事件的`lastReplayFrame/lastReplayConsumer/replayReadTick`仅为最后读取快照；只有录像输入事件本身携带`frame`，避免把停止后的旧帧拼入新预览。普通/SD门与SD预算只记原始字段，不据单个标志判定取消可用或连段通过。

START/READY/DAMAGE/REACTION位于原生函数中间，必须使用Frida的直接函数InstructionProbe回调；其它入口使用`{onEnter}`。旧函数对象形式在中间挂点会触发原生leave返回槽处理，已通过同包READY单挂点对照复现访问违例；修正后case06多轮闭环。不得恢复旧形式，也不能把离线Node模型通过当成实际inline hook无影响的证明。

`--pac`与`--vanilla`二选一，PAC只允许明确选择的Update3–7；未选择的旧overlay阻断准备。原版对照明确使用只读`ida-reverse/BaldrSky.exe`，基底目录的旧宽屏EXE不作为参考。

准备把基底和本轮EXE/PAC复制到新game。真实`--save-dir`始终只读并受写保护；默认复制到私有`docs/GIGA/BALDRSKY_DIVEX/Save`。`--fresh-save`与`--save-seed-dir`互斥，分别建立空私有Save或复制明确独立seed。显式`--app-manifest`只复制用户提供文件，不生成locale设置。输入、种子、原Save及副本独立记录长度和SHA256，不回写原件。

## 临时目录与使用锁

launch验证case后，在导入Frida前把TEMP/TMP/TMPDIR及Python临时根设置到case/tmp，子进程继承。Python bytecode写入关闭；退出后恢复父进程原环境，不修改系统环境设置。

受管build有`.bhe-playable-owned.json`和既有一字节`.artifact-use.lock`。prepare首次读取受管输入前取共享锁，至复制核验完成；launch重新取共享锁，至退出、审计和副本清理完成。只打开仓库内既有锁，不在外部只读输入旁创建文件。

prepare与launch是两个CLI进程，共享锁不会跨进程保留。两者间由Java构建保留器扫描固定runtime根下prepared/未结束case的manifest及state，保护其EXE/PAC、base和seed等来源。游戏已经复制不等于来源已无消费者。

## 进程与文件隔离

以CreateProcessW的挂起模式创建自有进程，保留句柄并核PID、创建FILETIME和映像路径。只针对该PID安装现有隔离，hook_ready后才恢复。超时/错误时通过原句柄终止并确认退出，不按名称查杀其它进程；原生CRT和异常处理链保持原样。

Documents重定向只作用于已验证sub_764FA0调用，返回RVA为0x364FBF/0x364FD3，注入前核指令。文件后备alias只覆盖原Save的准确目录边界，保留DOS/NT与RootDirectory相对路径处理，不改系统Documents或注册表。

NVIDIA Drs默认复制并alias到case/driver-cache/Drs，复制前后核原树与副本。`--native-driver-state`只保留为显式报错参数，不能再准备或启动不隔离全局驱动状态的case；旧native记录属于历史版本。

原Drs属于系统可变状态，prepare后可能被其它进程更新。launch继续严格校验私有副本，但原树漂移仅作只读审计，不重写准备清单或替换私有副本。创建进程前记录准备基线、当时原树及差异；退出分别记录准备→退出、启动前→退出两段差异，归因为未知且可能有外部写入者。真实Save、独立种子、游戏输入、源EXE/PAC的变化仍阻断启动。

2026-11-03实机启动观察到`C:/ProgramData/NVIDIA Corporation/ShadowPlay/CaptureCore.log`写入请求。仅此完整文件名精确alias到case内新建的空日志；不读取或复制原C日志，不放行ShadowPlay目录、同名前后缀/ADS、兄弟文件或其它NVIDIA路径。prepare记录精确映射，launch前核私有日志仍为空且映射未变；所有实际写入继续经过case守卫。旧case没有此准备信息时拒绝重用，须建立新case。

2026-11-04又观察到当前用户LocalLow下`Microsoft/CryptnetUrlCache/MetaData/329B6147266C1E26CD774EA22B79EC2E`缓存写入。仅该完整MetaData文件alias到case内同名私有路径；不读取或复制原缓存。prepare只建私有MetaData/Content空目录，preflight核映射、空树和无重解析点。Content文件、其它32位名称、ADS、路径前后缀/层级伪装和其它Microsoft目录仍拒绝外部写入；原缓存root列为受保护输入，不通过目录白名单绕过。

目标进程磁盘写入只允许本case；原Save、原输入、仓库其它路径及普通外部路径均拒绝。NtCreate/NtOpen的内联检查与NtWrite/NtDelete/metadata修改一致。外部请求记录为blocked，不能记作已允许。既有目录只读metadata、准确HID/MMCSS设备及IPC例外不是普通磁盘写白名单。

守卫约束目标进程的文件请求，不把驱动服务或操作系统自身行为声称为已由这些hook全面拦截。新策略的运行兼容性仍需实测。

## 退出与输入副本清理

case只能启动一次，launch.lock不删。Ctrl+C、timeout或本轮STOP只终止自有进程。guard保留至进程确认退出、installer结束及Frida释放。原Save审计与基底、源输入、驱动审计分别执行并保留错误，不能因一项失败跳过其它审计。

[装备预览](../../../tools/bhe_background_test/README.md#装备预览与断点续测)、关卡、训练回放、普通生存和购买验收共用以下保护。它们只作用于测试宿主和自有游戏进程，保留原版图形、时钟、游戏帧计数、用户电源计划与驱动设置。

| 阶段 | 保护与核验 |
| --- | --- |
| 准备和校验 | 批量入口按 1 MiB 分块，游戏副本复制的读写合计与文件哈希读取按 128 MiB/s 节流。仍对全部字节计算 SHA-256。该值约束单个准备线程，不代表磁盘总吞吐量。 |
| 启动前 | 独立线程采集 8 次桌面合成响应、整机 CPU 和可用内存。探测失败或余量不足时不创建游戏。 |
| 恢复游戏之前 | 挂起进程加入匿名 Windows 作业对象。核验对象成员、整机 CPU 4% 硬上限、低于正常的进程优先级和最后一个作业句柄关闭时退出。宿主意外终止时也能回收测试进程。 |
| 游戏运行时 | 首次进度上限 10 秒，正常运行间隔上限 4 秒。非预览模式下，原生进关、同步资源加载和切换回放可等到上次真实采样后 10 秒。重复事件不能延长时限，迟到的采样不会恢复已经超时的会话。桌面监测不变。输入采样和主循环计数只作诊断，不当作实际显示帧率。 |
| 桌面变慢时 | 单次 DwmFlush 达 600 ms，连续两次达 200 ms，或监测停顿达 1 秒，均中止。连续 8 次整机 CPU 达到 90%、连续 3 次可用内存低于 3 GiB 或单次低于 1 GiB 也中止。 |
| 切换供电时 | 笔记本在监测期间从外接电源切到电池或反向切换时中止。仅读取供电状态，不修改电源策略。无法提供电池信息的设备仍执行桌面和进度检查。 |

本轮在同时有视频编码任务时出现过一次桌面响应延迟。测试主机可在启动脚本前设置 `$env:NEXAS_TEST_GPU_IDLE='1'`。此时只在创建游戏进程前调用系统目录中的 `nvidia-smi`，每轮查询 GPU 0 并采样 0.75 秒的整机 CPU，轮次之间等待 5 秒。连续三次满足 GPU 使用率不高于 65%、编码不高于 30%、可用显存至少 3,072 MiB、整机 CPU 不高于 80% 后，再执行原有桌面预检。等待中可通过本次目录的 `STOP` 取消。这个选项默认关闭，只用于有对应工具的测试电脑，不会调整驱动或其他进程。测试结束后可在本次 PowerShell 会话执行 `Remove-Item Env:NEXAS_TEST_GPU_IDLE`。

`state.json` 的 `resource_budget` 和 `events.jsonl` 记录预算核验与峰值。单进程多机体模式在运行中每秒只更新精简状态，`preview_progress` 提供已完成数量和最近一项。完整事件照常流式记录，退出或中断时再写完整武装链。`checking_inputs` 表示游戏已退出，宿主仍在核对输入。桌面合成响应只能反映部分卡顿，不构成显卡负载上限。系统或驱动已停止调度时，用户态监测不能保证及时执行。

清理时只向持有的进程句柄发一次终止请求。Windows 受理请求与句柄确认退出之间可能存在间隔。此时保留隔离和句柄，写出一次待清理状态，按 1、2、4、8、16、30 秒的间隔复查，最长间隔为 30 秒。未确认退出时不切换下一台机体、不转移或删除该份游戏副本。终止失败、句柄迟迟未就绪等路径使用离线模拟，不以制造整机卡死来测试。

只有当前launcher确认owned_process_exit_confirmed、guard_cleanup_complete均true且cleanup_pending为false后，才处理game输入副本。原始相对名称先拒绝空组件、dot/dotdot、冒号/ADS、drive-relative及绝对路径；再拒重解析并检查case/game边界。当前副本和仍存在的原输入都必须匹配manifest长度及SHA，删除前再次核验。

只移除这些仍可重建的副本。改变/新增文件、原件缺失的唯一副本、私有Save及文本证据保留；清理错误明确写state并失败。结束目录可能不再含完整可运行game，不能删锁复用。不递归清原输入、未知case，也不清理C盘旧目录。

## 装备预览的桌面响应实测

三次受限会话都使用同一份机体、武装和存档种子。下表从各自的 [原生事件与会话记录摘要](../../../src/test/resources/bhe-runtime-evidence-nx1/final-previews.json) 取数。只统计已验证的武装，每次开菜单自动播放的默认动作不另计。

| 会话 | 已完成 | 最长 DwmFlush 等待 | 作业提交内存峰值 | 游戏占前台采样 / 总采样 | 结果 |
| --- | ---: | ---: | ---: | ---: | --- |
| 115、116 首招 | 2 | 10.03 ms | 935.87 MiB | 0 / 616 | 正常退出 |
| 115～123 | 278 | 943.65 ms | 988.34 MiB | 0 / 47,642 | 触发桌面告警，宿主中止 |
| 123 第 75 号起，至 126 | 269 | 6.57 ms | 1,140.27 MiB | 0 / 64,299 | 正常退出 |

第二次会话在约 13 分钟时出现了 1,197.62 ms 的探测间隔。宿主仅发出一次退出请求，213.354 ms 后收到进程已终止的通知。Windows 系统日志中的 Kernel-Power 105 在告警后约 95 ms 记录了外接电源断开，3.81 秒后记录恢复。时间接近，无法单凭这一点确定卡顿原因，也不能用它解释更早一次整机异常重启。随后加入供电切换监测，未改动显示驱动或供电策略。

告警时最后一项是机体 123 的 75 号武装。宿主重读原始日志，逐项核对中止前的选择、请求、START、READY 和确认后的装备回读，保留 278 项完整记录。该次会话没有从机体 123 的菜单正常退出。恢复时从 75 号重新开始，记录到第 490 个计数发动，第 667 个计数回到待机。之后四次离开装备界面都已确认回到训练菜单。各次的音频与前台计数以最后收到的状态为准。三份临时游戏副本均在核实退出及输入哈希后回收。

计入武装结果的 15 次进程中有 14 次正常退出，另一次由监测主动停止。每次都记录到一次 `KERNELBASE.dll + 0x16d6b4` 的 `system` 事件，日志未将其归为武装错误。共 228,978 次前台采样，游戏占前台 0 次。记录到的 32,486 次播放均静音。最初 115 启动失败的进程没有计入这些数值。

离线复核使用以下三组测试，分别通过 109、161、216 项。包括桌面阻塞、供电变化、作业对象关闭、异常退出、持久物件跨菜单隔离和续测范围。它们不包含游戏内的 1,028 项。

```powershell
python -B -m unittest discover -s tools/bfe_delivery
python -B -m unittest discover -s tools/bhe_background_test
python -B -m unittest discover -s tools -p 'test_bhe_runtime*.py'
```

## 验证边界

离线测试源码为`tools/test_bhe_runtime_session.py`，fixture临时根同样在仓库target内，覆盖输入保护、原Save、进程归属、晚installer、日志失败、路径、使用锁、临时目录、副本清理及外部写入拒绝。它们不等于实机验收。

2026-10-31阶段只作AST、源码及格式静态检查。2026-11-04当前`test_bhe_*.py`联合回归为113项通过，包含harness、被动observer及私有种子工具；旧结果不转记为当前通过。新包已整链构建并核对身份，实际运行范围见`resumed-validation-20261103.md`。Sou153项和追加54武装的命中/落空、跨武装连段、取消、中断及关卡推进仍需最终新包逐项验收。

## 2026-11-13 构建目录之间的保留边界

强化包使用独立target/bhe-combat-builds，用户手验case24仍引用默认bhe-playable-builds。旧实现虽接受BuildRoot，complete仍把全局latest指向的另一目录加入退役，因此本轮封包/解包验证及receipt完成后，因case24的prepared保护报错。新包owner为COMPLETE、EXE/PAC身份有效；这是后置退役失败，保留原失败日志，不重建或把命令改记成功。

现在只将当前构建目录内的旧run加入退役。恢复旧pending时，以已验证replacement所属目录划界；已存在且owner完整/COMPLETE、partial为字面布尔false的跨目录条目只撤销退役意图并写warning，原run和case不改。partial未知类型、true、未知owner和latest不匹配仍拒绝；同目录的消费者、lease、清单/hash及锁保护原样执行。项目级互斥锁和全局latest/pending仍保留，没有新registry。

正式RED为30项3失败/0错误，证明不同目录会误回收或被保留case阻断；首次断言写法直接读已删除路径，产生3错误，已改为行为断言后再记录RED。基础修复30项GREEN；独立复核发现partial字符串/数值可能被Jackson转换为false，补回归后33项1失败/0错误，再收紧isBoolean检查，最终33项零失败/错误/跳过。另覆盖第三目录恢复混合队列时先持久化跨目录保留、仍阻断replacement同目录活动消费者，以及未知/FAILED/BUILDING owner保留。均为仓库target内文本fixture，没有运行完整构建或游戏替代验收。
