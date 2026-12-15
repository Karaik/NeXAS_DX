# Katou新二連打的普通跨武装连段实测

> カトウ的独立训练与连段记录。　[六招实现](mnk-six-variants-implementation-20261030.md) · [变体设计](nagi-katou-report.md) · [当前配装](玩家指南.md)

本次已在固定甲靶、两种输入时序及同一录像内第二轮重起中，观察到三个独立武装10→20→6形成连续伤害；中等时序保留新20两次命中，第二轮同样完成307伤害。结论限本记录的包、出装、地图和目标，不代表CPU、矮小目标、墙边、受击／取消中断或九角色整体已验收。

## 产物与证据身份

运行包为`C:/NeXAS_DX_runs/builds/run_20261029_095154_853/build.json`，隔离case为`C:/NeXAS_DX_runs/runtime/motoki-flight-suffix-20261029-02`。这个case名称沿此前Motoki测试，但本节实际玩家为Katou机体110、目标甲ID0、地图68，不能凭case名误归角色。

- EXE SHA256：`1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae`。
- PAC SHA256：`196bcd21d0645240a392dd9bf0cde8516fb8861e93e54a902804a4da36934ae3`。
- 当前最终Katou.mek：62514字节，SHA256 `596ae3256affc4e4aa78ea71c6a6458a5cf031080b9b29d3adc1e7c497a68c35`。
- katou.waz：197579字节，SHA256 `7a8f8458f9936a4199029ed33862409884bae0c0785b16a8bcce666c1c2574ce`。

根代理执行正常UI、录像回放与只读CDB观察；本报告作者在case结束后只读闭合日志、录像、receipt和state并独立复核数值。闭合原日志、state、manifest、Replay050..054、四份生成receipt及输入JSON均已逐字节复制到`target/bhe-audit-20261026/katou-combo-runtime-20261029/`，source/copy hash、提取事件和交叉检查在该目录`verification.json`。不删除或覆盖原证据，不向源码提交游戏／私有存档文件。

## 实际出装与普通输入

正常UI装备并由游戏保存空模板`Replay050.dat`，SHA256 `eb843e97740bd01fd0309061b8bc36c582b82a631058365edc78320ff140201d`，2736帧全零输入。独立解析完整三块并核EOF，玩家110、敌0、地图68；14槽为：

```text
[10, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 6, -1, -1]
```

因此实际为**近距A武装10「トンファーアッパー」、普通Dash B武装20「トンファー・二連打」、普通Dash C武装6「トンファーエルボー」**，其余槽空；没有把最初计划的三个最低行槽当作实际出装。游戏在按键及距离状态下仍会正常回退查装备，不能以输入A/B/C代替真实START证明。

`609090`原生USE记录的内部结果索引为0/7/11，与模板DAT槽0/10/11的编号规则不同：`61E310`给A/B/C分组0/4/8，`61BF20`在该按钮分组内按state回退；B的普通Dash是4+3=7，而DAT按3*state+button为10。两者不能混称，也不表示装备被暗改到第7格。

`tools/bhe_replay_input_fixture.py`保留模板header和前两块原压缩字节，只生成第三块普通edge/held；051..054都独立读回确认初始两块与050相同，receipt模板hash与输出hash匹配。未写武装START、actor、敌受击或强制取消。菜单列出的时间仍可沿用模板元数据，实际播放长度由第三块帧数决定。

| 录像 | 输入区间[start,end) | 实际范围 |
| --- | --- | --- |
| 051 early，420帧 | A30..34，B58..62，C90..94 | 已执行 |
| 052 middle，420帧 | A30..34，B64..68，C98..102 | 已执行 |
| 053 late，420帧 | A30..34，B70..74，C106..110 | 只生成，**未执行，不计通过** |
| 054 repeat，840帧 | middle原三段，再在450..454／484..488／518..522各按A/B/C | 已执行同一初始状态中的两轮；后半整体偏移420帧 |

模板和各录像SHA256见target verification。没有将前面的静态候选或生成receipt里的`runtime_validated=false`改写成整包通过标志。

## 051：较早取消，三个独立武装共278伤害

| 事件 | 实际帧 | 数值 |
| --- | --- | --- |
| START/USE10 | 30 | 玩家110、weapon10；used/chain此前0/0 |
| DAMAGE10 | 57 | 225，目标HP6000→5775；初次命中前control0 |
| START/USE20 | 61 | B输入edge在58，实际等到61才启动weapon20；此前1/1 |
| DAMAGE20 | 77 | 31，HP5775→5744；命中前control13、state8、Z62 |
| START/USE6 | 90 | weapon6；此前2/2 |
| DAMAGE6 | 97 | 22，HP5744→5722；命中前control40、state8、Z75 |
| RESET | 252 | 三次伤害后清链，used3/chain3 |

三招实际启动与同一敌actor扣血闭合，总伤害`225+31+22=278`。这组在新20第二击前被后招取消，只计新20实际命中的一击；不能把它称作二連打完整两击验收。后两次命中前目标control均为正，不能仅凭HUD残留或A/B/C输入认定连段。

## 052：保留新20两击，共307伤害

| 事件 | 帧 | 伤害／HP／命中前控制 |
| --- | --- | --- |
| START/USE10 | 30 | weapon10，used/chain此前0/0 |
| DAMAGE10 | 57 | 225；6000→5775，control0 |
| START/USE20 | 64 | weapon20，此前1/1 |
| DAMAGE20第一击 | 80 | 31；5775→5744，control10、state8、Z64 |
| DAMAGE20第二击 | 95 | 29；5744→5715，control45、state8、Z80 |
| START/USE6 | 98 | weapon6，此前2/2 |
| DAMAGE6 | 105 | 22；5715→5693，control50、state8、Z74 |
| RESET | 260 | used3/chain3，在四次伤害和目标恢复之后清链 |

总伤害`225+31+29+22=307`。WAZ内部两击仍只属于MEK武装20；连段的独立武装数为3、实际伤害次数为4，不把内部phase或収納另算新武装。

## 054：清链后第二轮重起

同一840帧录像的首轮重现052：START30/64/98、伤害57/80/95/105，HP6000→5693，260帧清链。第二轮从输入450/484/518开始，实测：

| 事件 | 帧 | 数值 |
| --- | --- | --- |
| START/USE10 | 450 | used/chain已恢复0/0，三个装备槽可重新使用 |
| DAMAGE10 | 477 | 225；HP5693→5468，初次命中前control0 |
| START/USE20 | 484 | 此前1/1 |
| DAMAGE20第一击 | 500 | 31；5468→5437，命中前control10 |
| DAMAGE20第二击 | 515 | 29；5437→5408，命中前control45 |
| START/USE6 | 518 | 此前2/2 |
| DAMAGE6 | 525 | 22；5408→5386，命中前control50 |
| RESET | 680 | used3/chain3清链 |

第二轮同样307，两轮累计614；第二轮使用同一敌actor的剩余HP，未重新读模板或人工补血。第一次清链、三槽重新可用和第二次完整伤害共同证明这条已测路线可在正常结束后再次起手；不等价于任意敌人／随机seed稳定性测试。

## 受击与收尾证据

训练段的`REACTION_ENTRY/REACTION_APPLIED`在同一目标actor `2499c008`上记录真实控制：中等时序首次命中后control30；20两击分别将control回到60；6命中后control50。后招命中时已有control10/45/50，目标state8且Z64/80/74，支持同一未恢复受击链。

中等首轮还记录59帧0→8；直到239帧才见10→11、259帧11→0，随后260清链。重复第二轮对应479进入8、659从10→11、679回0，680清链。日志覆盖的这些控制值和转移证据与“每招之间已经恢复”相矛盾；不以旧字段名`motion_vt=00000001`推导状态。该字段实际读成小枚举却误标vtable，已排除出判断依据，原日志保留。

闭合前根代理独立读取玩家最终状态为：

```text
KATOU_FINAL meka=110 active=-1 group=117 skill=0 entry=0 block=0
Z=0 Vz=0 Graw=51200 jump=100 fall=100 heat=0 TAMA=0 SCRIPT=0
```

因此本次路线结束后回到本角色STAND、地面Z0、无残留active、原生重力标量50、倍率100、热量0、弹体／SCRIPT计数0。该读回支持正常收尾，不外推为被击中或任意取消中断都已安全。

原日志前半包含大量装备hover/预览事件，旧录像帧号419会在预览期间残留；它们没有被算进上述训练验收。target证据按最后三次“frame30、meka110、weapon10”的真实起手划分early/middle/repeat段，保留原始日志字符位置和原段副本，不能把预览的两击87伤害混入本次278/307。

## 退出保护与未完成项

case已由既有harness通过STOP结束：`status=stopped`、`stop_reason=STOP_file`、`failure=null`、`cleanup_pending=false`、`original_save_check.unchanged=true`。本报告再次将当前原Save完整清单与case manifest的启动前清单比较，结果仍unchanged，added/removed/changed均空。原Clarias六文件53行仍未改、未暂存或回滚；本次报告只新增本Markdown和target证据副本／JSON，没有执行提交。

已证明的范围是固定甲靶两种时序、新20完整两击的中等路线、同一录像内清链后再起及最终收尾。CPU主动攻击、矮小／大型目标、墙边／不同距离高度、普通取消／SD取消／受击中断与其它Katou武装还需独立实测。此记录不把Katou全部武装、其它八角色或总体目标标为完成，整包`runtimeValidated`继续保持false。
