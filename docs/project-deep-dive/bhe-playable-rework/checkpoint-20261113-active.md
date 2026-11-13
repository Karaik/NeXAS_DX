# 2026-11-13 active接续：Nagi22根因已确认，源码7..7待构建实机

完整目标保持active，不暂停、不标complete。当前游戏已正常退出，未开始新包构建。前次case20/21系统缓存守卫问题已在case22验证：五PNF80次路由均成功、0外写/无guard；旧历史与85条未分类异常均准确保留。

## 本次成果

Nagi22近/远成功条件样本均clock8无当前Hit，查询保留cache0，比较成功。远距epoch77850..78650敌HP恒6000却实际进入W30；同轮769 RPM行/32缺counter/35拒读保留，不拼入另一次近距RPM。近距epoch55070..55670有native300+90伤害。详情/来源hash/所有限制在nagi22-condition-root-cause-20261113.md与src/test/resources/bhe-runtime-evidence-20261113/nagi22-condition-root-cause.json（147970B）。

源码NagiAdditionalVariants只改确认8..9→7..7；测试约束唯一Hit、两Change、确认整个区间等于Hit末帧。单项RED后完整NagiSixVariantsTest9项GREEN，含生成重读/字节回环；Astra原生调度与代码审查无blocker。新包实机还未验证，尤其近距、完整空挥走W18及首次接触恰在Hit7；不可登记Nagi22通过。观察器第一次近距/远距失败保留，已修Python等待player非0再arm并补详细错误；新旧观察器65项通过。

## 现有产物/进程

case22=target/bhe-playable-runtime/nine-nagi-condition-20261113-22；正常UI退出，state exited/exit0/failure null、owned_process_exit_confirmed和guard_cleanup_complete true、cleanup_pending false。28份5805717326B游戏输入副本受管回收，不能重启此case。Save/Replay/采样/日志仍在。原Save/base/封存EXE/PAC/五PNF/运行前后Drs核对未变（仅按监测范围），全会话85条未分类异常原样保留。

旧源包仍target/bhe-playable-builds/run_20261112_235107_815_6d1b9ec5，sou/Update3.pac=3d165…，EXE1ac677…。该包Nagi仍8..9，必须新构建；不得把源码变更当已入旧PAC。旧包后续若受管清理，不保留多份大副本。

## 下一个实际动作

1. 已提交本次成果后，用tools/Invoke-BheChecks.ps1 -Test TestBheByJinkiRunner#testRunNineCharacterRework只构建一次新包，不直接mvn，不写仓库外。构建/受管清理需等case22上述终态，现已满足。读取新build.json的真实EXE/PAC/asset路径及hash，不复用旧SHA。
2. 新prepare单个case23；base=src/main/resources/bsdx_game，exe/pac取新build。--save-dir仍原C:/Users/30250/Documents/GIGA/BALDRSKY_DIVEX/Save只读，--save-seed-dir取case22/docs/GIGA/BALDRSKY_DIVEX/Save。该seed的Replay001是正常UI新存Nagi107/0/68/action0/onlyDashA22，002/004为其完整前缀生成的近/远输入，可直接正常UILOAD。保留原003及091..098，不覆盖。
3. launch --observe-gameplay --observe-combat，用新观察器+RPM从新鲜回放起点采同轮。正常LOAD确认即自动PLAY，须先启动采集；仅正常菜单/F2即可重播。实测主训练完整菜单（右击打开）底F2 x150/y869、F4 x349/y869，battlefield下鼠标点功能行不会执行同样操作；始终刷新截图。关闭游戏的原生确认框可能有两个ScreenshotRegion，AX8不可用时用新截图的modal region坐标，不复用旧句柄。
4. 先新包近距/远距条件remaining/cache及图转移；再正常输入创造首次接触在Hit7的样本，不能改actor位置或计数制造通过。随后取消、同场再用、跨武装连段及其余Nagi五件继续。

## 不变约束

所有写/删仅D:/Code/NeXAS_DX；源码src/tools、docs记录、target产物；UTF-8无BOM+CRLF。只develop中文commit、不push、不另建分支/工作树，原七个tracked无关WIP保留，不git add .。不提交任何游戏/PAC/Save/Replay/截图/转储/原始大采样二进制。基础测试静止敌CPU关，真实来袭专项另测。九角色每角至少六追加、保留Sou153/原164候选/Sou34、空中/SD/中断/多目标/关卡重载/日文说明/乱码/中文手册等原完整十项不缩减，runtimeValidated/terminalAcceptance仍false。
