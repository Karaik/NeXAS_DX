# Freja FC 高预算实机审计：044／045／048

> フレイア的热量和动作研究。　[同批实现](tyf-six-variants-implementation-20261030.md) · [后续调校](combat-tuning-20261113.md) · [当前玩法](玩家指南.md)

2026-10-30。root通过正常训练UI Load并完整播放三份Replay，STOP截图均为20.00／20.00。本报告独立读取case07活日志与实际Replay，对新增裸marker段、费用／Charge／命中归属、文件hash和前两块保全进行复核。审计代理未运行UI、CDB、Maven或Java，未改任何日志、Replay、Save、资源或src。旧041／042审计、旧准备稿和费用调查报告均保留。

**048已实际取得160入口预算，跨过entry4末尾的40门并到entry7自然释放；目标FC自身为20 Hit／285伤害。** 044实际110，045实际134。三者仍运行旧131244包；结果不覆盖新增54武装或九角色全量验收。

## 运行包、输入和实际结果

case07为 `C:/NeXAS_DX_runs/runtime/combo-capture-recover-20261030-07`，manifest仍指向 `run_20261029_130952_143/131244`：EXE SHA256 `1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae`，PAC `a94c6c3550e498fb03cda5c949e06cb93e8b48ce576fbcacd0c5fca3501297b4`。

| Replay | 普通输入起帧 | 实际START | 实际热费／入口预算 | 命中与结束 |
| --- | --- | --- | --- | --- |
| 044 | A30，B54，C99，AB105 | 10@30、5@54、12@105 | +1500@33、+1500@57、+8000@108；110 | Swing 1 Hit／375；FC 0 Hit；FC在309以entry2／clock75释放，RESET339 |
| 045 | A30，B54，C107，AB113 | 10@30、5@54、4@107、12@113 | +1500@33、+1500@57、+2400@110、+8000@116；134 | Swing 375，FC 31 Hit／465，总32 Hit／840；FC entry4在453释放，RESET500 |
| 048 | BC30..34，AB36..40 | 11@30、12@36 | +8000@33、+8000@39；160 | 11无Hit；12的20 Hit均为W26，共285；671以entry7／block7／clock111自然释放，RESET1025 |

区间采用[start,end)。044的C99输入真实存在，却没有START4；不能用receipt的四个按键边沿代替四次武装启动。045四次START均成功，但两招max30各实扣15，因此它也不是准备稿名义的164。min0半max回退及正常训练费用分支的独立调查见 `target/freja-fc-runtime-20261030/heat-cost-investigation.md`；旧准备稿不覆盖。

**旧费用调查报告勘误：** 其045段曾把早期简写“31Hit465”误读成“frame465的一次31伤害”，应为本次逐事件审计确定的“31次FC命中、合计465伤害”。旧文件按保留要求不改，新报告和审计JSON为准确口径。

## 044：110预算，有前缀命中但FC全落空

裸段中只有10→5→12三次START。Swing在98命中375，目标HP6000→5625，随后没有任何属于FC12的HIT记录；截图同样显示FC 0 Hit／0伤害，总1 Hit／375。FC四次2000调用发生在158／183／208／233；实际free读取依次90／70／50／30，热为11000。末free30不足40，未进入后半。

目标在271恢复；FC在309自然释放，339清链。FINAL为active=-1、Z0、Vz0、Graw51200（G50）、jump／fall100、heat0、used0、FC20000、TAMA0、SCRIPT0。这里证明预算及自然结束，没有FC命中或跨武装真连成果。

## 045：134预算进入entry4，但整个前缀不是连续受击链

Swing在98命中375；目标在271已经恢复。FC前四刀没有HIT，首个FC实际命中在283，晚于这次恢复，因此不能把Swing→Spear→FC写成完整真连。

FC四次2000后，266实读free54，足够进入后半。entry4实际十次400调用在281、290、299、308、317、326、335、344、353、362；counter对应1..10，usedBefore从8000到11600。395／396实读heat13400、used12000、free14，未满足后续40门，故止于entry4。31条FC HIT全部属于group113／skill26／player_weapon12，发生283..371，合465；加Swing375为840，HP6000→5160。图上显示32 Hit／840，与日志相符。

FC在453、entry4／block4／clock72自然释放；目标499恢复，RESET500。FINAL全部恢复为active=-1、Z0、Vz0、G50、jump／fall100、heat／used0、FC20000、TAMA／SCRIPT0。这是中预算分支和FC内部命中记录，不能扩为整个普通前缀的真连。

## 048：正常双FC输入实际取得160，并走到后半终结

047来自root正常UI新保存的全零模板，实际解析装备为：

`[10,5,4,-1,-1,-1,-1,-1,-1,-1,-1,-1,12,11]`

前三普通装备用于维持已知UI配置，本次输入没有A／B／C单键普通攻击。第二FC槽11「叛天轟瀑斧」由BC30启动；第一FC槽12「武幻剛乱舞」由AB36启动。11在33实加8000，取消时clock5尚无Hit，12在39再实加8000。第一Charge89时直接记录heat16000、usedBefore0，所需入口预算由原生读数成立，并非只把两个MEK费用相加。

FC连携条件为原有状态：045 FINAL已读 `fcChainFlags=126`，048 FINAL仍为126，含掩码0x4。三个冻结段内的显式CDB命令只有g、读取指针到伪寄存器、printf与echo，没有actor热量／flag写入或强制START。root正常UI保存模板和加载播放的过程，与普通Replay边沿相符；本审计未另行发送输入。

目标FC消费的直接记录：

| 阶段 | 记录 |
| --- | --- |
| entry1／2 | 89、115、141、167各调用2000；对应free读取140、120、100、80，热始终16000 |
| entry4 | 208、217、226、235、244、253、262、271、280、289共十次400；counter1..10；free逐步76→44 |
| 后半门 | 321、entry4／block4，实际返回free40，heat16000、used12000、counter10、pending ticks0 |
| entry5 | 同一321帧记录4000 Charge调用，usedBefore12000；340在entry5／block5／clock13命中14 |
| 最终退出 | 671直接记录entry7／block7／clock111、active12自然释放；此刻Z0、Vz0、Graw20480（G20）、jump／fall100 |

Charge日志记录的是61B270入口；前14次的used增长同时有后续660960返回佐证。最后4000调用后未另有一次660960返回记录，不伪称另实读了“消费后free0”。已直接观察到40门、entry5消费／命中及最终entry7退出。

20条HIT均为同一目标 `257891e8`、player_weapon12、group113／skill26，没有bit或前缀11伤害混入：

| 实际block | Hit数 | 伤害 |
| --- | --- | --- |
| 1 | 2 | 76 |
| 2 | 2 | 78 |
| 4 | 15 | 117 |
| 5 | 1 | 14 |
| 合计 | 20 | 285 |

首次命中96，末次340，HP6000→5715；目标直到1024才恢复，RESET1025，内部这20次命中之间没有恢复／清链记录。截图为武幻剛乱舞20 Hit／285，总数亦相同。不能搬用041／042的四刀312，也不能把20 Hit称为20次Charge。

此次日志直接带出目标FC的entry0、1、2、4、5、7；没有对3和6分别安装进入断点。原图后半结构、entry5实际执行和entry7自然释放已有证据，但不能写成“八个入口逐点断点记录齐全”。

048 FINAL为active=-1、skill0、Z0、Vz0、Graw51200（G50）、jump／fall100、heat0、used0、FC20000、TAMA0、SCRIPT0。必须同时保留671释放时G20与最终G50两个事实，不能把最终状态倒填到释放瞬间。

## 独立冻结、二次读与Replay保全

本轮新增 `target/freja-fc-runtime-20261030/high-runtime-audit.json`。完整裸marker指真正独占一行的BEGIN到END，包含END行尾，不是调试器回显的.echo命令行：

| 段 | 活日志字节范围 [start,end) | 字节数 | SHA256 |
| --- | --- | --- | --- |
| 044_HIGH | [145258,149222) | 3964 | `57aafe209b3d7b6dd539633f3b85e6131164ab728f0ca92b4179b3ddb2d3ece2` |
| 045_MID | [149636,165974) | 16338 | `3e72a5a6a11f88dc9957464ea85f8c67ad579f1c9825d6e61df8f02631e0d12c` |
| 048_TWO_FC | [240017,251878) | 11861 | `4d4f29acb065e3e858adcaaaa8f953bed0624bede0afef58d79d28310b7c1243` |

分别保存为 `freja-044_high-segment.recorded-bytes.bin`、`freja-045_mid-segment.recorded-bytes.bin`、`freja-048_two_fc-segment.recorded-bytes.bin`。另保存截至048 END的251878字节前缀，SHA256为 `55a74c7a6f3539d735d47046cd82ed761db6212d8333296b5a3a35cb1d10fcd0`。第一次源读取251888字节；二次读取确认该已读前缀逐字节不变。活日志仍可增长，不能称整个日志关闭。

原041／042记录的105221字节前缀仍完全匹配当前源开头，旧审计JSON、两份旧段、旧前缀及三份旧报告hash在本轮前后相同。本轮没有覆盖它们。

实际Save下043／044／045／046／047／048均只读，六份小Replay另复制到本target目录；二次读原路径逐字节一致。完整SHA256、每块encoded／decoded hash、四份receipt与input JSON hash均收入新审计：

- 043模板全零、2140帧；044／045／046的header及前两块与043逐字节一致，保留前缀830字节。三个实际第三块分别等于各input JSON经现有编译函数在内存生成的普通输入。
- 047模板全零、8515帧；048的header及前两块与047逐字节一致，保留前缀754字节；048第三块精确等于BC30..34、AB36..40的1200帧输入。
- 六份实际文件hash与receipt中的template／output身份相符；046仅做文件保全，本报告不为它增加运行验收。
- 三张STOP图逐张只读查看并记录hash：`high-044-stop.png`、`mid-045-stop.png`、`high-twofc-048-stop.png`。

此成果证明旧131244在所测训练场／目标／装备下的110、134、160预算差异及160后半终结。移动目标、其它体型／距离／墙边、受击中断、全武装菜单／关卡、新54武装及整包runtimeValidated仍须独立验收。
