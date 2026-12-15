# Naoto 普通输入连段实机验收（2026-10-29）

> 海東直翔的输入、受击和连段记录。　[动作清单](naoto-six-runtime-20261106.md) · [同批实现](mnk-six-variants-implementation-20261030.md) · [当前配装](玩家指南.md)

本记录绑定`run_20261029_130952_143`：输出EXE SHA256为`1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae`，PAC为`a94c6c3550e498fb03cda5c949e06cb93e8b48ce576fbcacd0c5fca3501297b4`。隔离case为`C:/NeXAS_DX_runs/runtime/motoki-target-drop-20261029-03`；本次独立审计重新计算case中实际EXE/PAC hash并匹配receipt／session manifest。

结论：已通过当前固定CPU甲、map68、地面近距配置下的**ジャブ0→ワンツー・コンファーム20完整两击→ストレートパンチ1**三武装连段：076早接一轮、079中接同回合两轮，每轮137伤害，第二轮在正常恢复／清链后重新起手。这个结论依据实际不同武装START、20内部两次伤害、目标受击控制连续及恢复出口，不能外推全部敌人、距离、移动靶、落空／打断／CPU多敌或全九角色交付已完成。整包`runtimeValidated`保持false。

## 原生UI模板与输入保全

根代理通过正常UI配置机体109，A的near槽装0，B／C的普通Dash槽分别装20／1，其余普通槽空；目标为CPU甲ID0，map68，训练玩家HP2000、敌HP6000。UI保存的零输入模板为Replay075，1559帧，SHA256：`3b4d6d9ebff8f95cffd6a1c36abcf4f79dc1d61a2228cea1408d50b6ce1ae956`。

真实模板装备14值为`[0,-1,-1,-1,-1,-1,-1,-1,-1,-1,20,1,-1,-1]`。不能把静态准备时“清前三行、三个都装Dash”的建议当成当前实际出装；本次A0确为near，B20／C1依原生同按钮向后回退选到Dash槽。

Replay076保留075的header及前两块编码字节，仅以普通A/B/C的held／edge第三块安排`A30..34、B42..46、C74..78`，共420帧、tail120。区间均[start,end)，没有方向、D、武装编号请求、actor参数或函数调用。根代理由正常LOAD／PLAY运行，独立审计逐字节核第三块与输入JSON一致。076 SHA256为`c389bf345dd38e98b331928812e846bff3d847a84c57758210c4393372da6989`。

## Replay076实际链

| Replay帧 | 武装／动作 | 同一CPU目标伤害与反应 |
| --- | --- | --- |
| 30 | 外部START0、USE前chain0 | 普通A起手；当前W11 |
| 41 | weapon0／W11、clock11 | 30伤害，HP5970；反应应用control15 |
| 42 | 正常释放0，外部START20、USE前chain1 | 普通B接入，当前W31 |
| 53 | weapon20／W31、clock11 | 27伤害，命中前control5，反应应用后20 |
| 71 | **仍weapon20**／内部W12、clock17 | 40伤害，命中前control4，反应应用后25 |
| 74 | 释放20，外部START1、USE前chain2 | 普通C接入；此时内部Straight已经造成伤害 |
| 91 | weapon1／W12、clock17 | 40伤害，命中前control7，反应应用后25；HP5863 |
| 119 | 目标ACTOR_RECOVERY、motion7→0 | 第一处恢复，晚于全部四次伤害 |
| 132 | 原Straight57f自然释放 | active1结束、Z0，G51200，jump／fall100 |
| 162 | 玩家COMBO_RESET | used3／chain3；发生于整个链完成后 |

四击共137伤害，后继三次命中前的真实控制分别5／4／7，均为正，同一目标actor216223D0。41至91之间没有目标61E760恢复入口，也没有玩家6097D0清链；不是只靠HUD Hit计数判定。

20的内部派生只把W31跳到W12，仍保留active weapon20和同一B槽；日志在53、71之间没有额外START1或USE。74才出现外部START1及第三个槽使用。因此既证明新20完整执行了Jab→Straight两击，也证明它之后能用正常普通C接另一个独立武装；没有把内部自动派生冒充第三武装。

## Replay079中接与同回合第二轮

Replay079经正常UI实际回放至STOP15.00：900帧、tail240，输入为第一轮A30／B44／C78和第二轮A450／B464／C498。其前两块仍与同一075模板逐字节一致，SHA256为`d8d8b346233d0f6168947d1406d9936f5960519ea4c82c5dbac8eaa69f701f6b`。独立审计重新核case副本与证据副本一致、第三块逐字节匹配该普通ABC安排。

| 项目 | 079第一轮 | 同回合第二轮 |
| --- | --- | --- |
| 外部START 0→20→1 | 30／44／78 | 450／464／498 |
| 实际Hit：0／20 Jab／20内部Straight／外部1 | 41／55／73／95 | 461／475／493／515 |
| 伤害 | 30＋27＋40＋40＝137 | 30＋27＋40＋40＝137 |
| 三个后继命中前control | 3／4／5，均为正 | 3／4／5，均为正 |
| 目标HP | 6000→5863 | 5863→5726 |
| 目标实际恢复入口 | 123 | 543 |
| 玩家正常清链 | 166，used3／chain3 | 586，used3／chain3 |

两轮都以同一玩家actor23F85630、同一CPU目标22490050完成；每轮四击之间没有目标恢复或玩家RESET。第二轮首击的control0是已经正常恢复后的新起手，三个后继均在目标受击控制未清时命中，不把两轮强行合称一条不断的长连。

本次079结束后的独立最终读回明确为：meka109、active=-1、group116／skill0／entry0／block0、Z0、Vz0、Graw51200（原生重力50）、jump／fall100、heat0、TAMA0、SCRIPT0。这是079自己的收尾证据，不借用其它角色或前一录像的query。

077中接单轮、078最小提前取消候选仅生成，未实际播放。079包含中接两轮，不能将它额外记成077也播放过；本次实际已测输入档位为076早接、079中接。

076与079来自同一原生UI模板／初始seed；079两轮通过仍不是独立RNG种子的两次验收。当前Naoto没有依赖散布弹体，但这仍是应保留的证据边界。

## 证据和限制

独立证据目录：`target/bhe-audit-20261026/naoto-runtime-audit-20261029/`，含075／076／079保全副本、`runtime-early-v1.snapshot.log`、`audit-early-v1.json`及最后的`runtime-final-v1.snapshot.log`／`audit-final-v1.json`。最终快照155052字节，SHA256为`e540fbb99ac53464cd6e679a064689565f5c70969472c9c2344985454f26a773`。

输入字节补证：079的`naoto-repeat-middle-input-20261029.json`在生成后统一为CRLF，当前SHA因此不同于旧receipt中的LF输入SHA。匹配旧SHA的原LF字节以同名`*.recorded-json-bytes.bin`排他保存在`target/bhe-audit-20261026/input-newline-evidence-20261029/`；独立复核确认其JSON值与当前CRLF相同，两者经`fixture.compile_inputs`均逐字节匹配真实079第三块，079整文件仍匹配旧receipt。七件对应校验见`target/bhe-audit-20261026/input-newline-independent-review-20261029.json`；旧receipt与Replay保留，本补证不改变上述连段结论及其限制。

审计从日志实际`NAOTO_REPLAY_TRIALS_BEGIN`之后开始，明确排除了此前装备菜单预览中重复的frame1079记录。每次已计划的连段到C输入之后首个正常RESET为止，后续菜单预览即使复用录像最后帧号也不计为额外命中；原始事件仍完整保留。

读取器为`target/bhe-audit-20261026/audit_naoto_runtime_20261029.py`，只读取文件和写新target证据，不触碰游戏进程、原Save或生产逻辑。实际UI配置和原生回放由根代理执行；独立审计没有运行UI、Maven、CDB命令或Frida。

尚未完成：20落空时不自动Straight、移动／小型／空中敌人、不同起手距离、受击／取消中断及多敌实战。单条固定CPU连段通过不能替代这些项目。未修改Naoto任何逻辑来迎合本次输入。
