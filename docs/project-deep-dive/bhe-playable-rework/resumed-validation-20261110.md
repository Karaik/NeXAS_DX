# 2026-11-10 恢复实机验收

> 本页的通过项和待办对应文中所列构建。　[按时间回溯](progress.md) · [按角色查阅](README.md) · [后续交付对照](pipeline-performance-20261215.md)

用户已重新启动目标，11/06暂停交接保留为历史。完整十项目标不变，runtimeValidated=false。恢复HEAD ff82058a2，develop，七份旧跟踪WIP保留；不push、不建分支或worktree，所有写删限本仓库，不提交二进制。

## 本次会话

- 旧case13已确认stopped/failure=null/cleanup_pending=false，原游戏与launcher不存在后才新建case14。
- case：target/bhe-playable-runtime/nine-naoto-20261110-14；游戏PID141376，creation FILETIME134387618277972206；launcher session16816／PID143420。后续必须重新核实时进程，不凭本段宣称仍live。
- 仍使用run_20261105_193350_342_bd794139的EXE1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae／PAC8efe934e14fda0d7f9c429f9b8d703a710d3213d15bbfc5ec6fb9f41e40b4641，无重建。Naoto21／22／24三处简介仍待下次构建封入。
- 私有seed取已结束case13的docs/GIGA/BALDRSKY_DIVEX/Save，真实Save为只读保护基线。初始菜单→地狱设置→训练→录像载入均实际正常显示，有机体和敌人；不把初始画面当全部武装验收。
- 035继承843字节，SHA1e827650d74bd7998400e1a6564dea213ec146e01cee186a45d6c8e9c5bceec1。UI已定位，采样器审查前停在LOAD确认，尚未播放。
- 036新生成876字节，SHAe13340c182ec39b60b6ca531a49c885abdfcf8dd327ee7aab16cb18431e6c6eb。1250帧，A30/C68/B156、D420、A600/C638/B726，各短按4帧；同028头和前两块798字节／SHA2b3472578d65f1ff3cba085a04e2d3fc446018b355f3557639f0148906226ae9。正常fixture只替换第三输入块，当前未运行；D是两轮之间重新接近，不预记SD取消。

## 验证工具

旧functions.store临时采样器已丢失；新增tools/bhe_runtime_sampler.py，基于已证地址、固定Replay对象、原进程身份及只读RPM。正式代码不写入target。独立测试／review与实机观察结果后续补记；工具complete只表示采样会话到达目标尾部，不代表全武装通过，也不保证每个counter都有样本。

## 后续范围

先长按24与23→25→延后24复用，再补各招落空、搜索取消／专用SD区别及受击中断；其它八角色六招、Sou153当前包覆盖、133剩余条件、资源重载／关卡推进、乱码及手册仍未完成。Sou34只读调查正在纠正LENGTH_Z消费者解释，未经审查不实施全局替换。

## case14 状态文件占用导致的启动器失败

035仍未确认播放。第一次采样输出naoto24-held-sampling.json为process_error／0样本：它确认原进程已按E0000001退出。launcher session16816最终exit1，case14 status=failed，failure=PermissionError13；events明确记录launcher_error→terminating_owned_process→process-terminated，无skill崩溃认定。owned/guard清理完成、cleanup_pending=false，28份5,805,717,300字节运行副本自动清理；原Save/base/source保全通过，外写计数0、guard违例空。不得复用此case/lock/PID。

根在target/sampler-state-lock-probe-20261110独立复现：普通读句柄保持state.json打开时，write_json的temporary.replace(path)报WinError5／errno13；原target仍generation0，关闭句柄后同函数成功写generation2。采样器每5ms读取case状态与launcher每秒原子替换相遇，暴露Windows共享删除权限限制。原launcher日志无栈，独立复现栈指向bhe_runtime_session.py的replace；保留此证据边界，不伪造原栈。将增加只针对Windows5/32/33的有界replace重试，持续失败仍传播；未重启游戏，待回归和复审。

小型失败证据：src/test/resources/bhe-runtime-evidence-20261110/case14-state-sharing-failure.json；包含事件原行、采样失败及独立复现，未保存二进制。

## 工具修复通过离线验证与独立复审

- 新采样器17项测试通过，覆盖错身份/路径/只读权限、固定Replay对象、环表异常/瞬态、输出界限、超时/失败保全。独立review发现的计数先读与快照不同步P2已用两条先RED后GREEN测试修正，spec/quality复审通过。
- write_json只写一次临时文件，对Windows错误5/32/33的replace操作最多重试40次，间隔不超过25ms且总期限约1秒。永久失败仍抛原异常并保留原target/临时文件；其它错误立即失败。真实Windows读句柄夹具复现旧WinError5，补4项回归后完整session测试70项通过，独立spec/quality复审通过。未改变游戏资源或引擎异常处理。
- 启动器与采样器正式代码均位于tools；此批不构建游戏包。下一实机需新case15、独立身份及输出，不复用已失败case14。70/17离线通过不作为实际技能通过。
- Sou34条件消费者解释已纠正，native供体与局部近似候选固定在sou-nightmare-motion-options-20261110.md；生产实现尚未开始，先证明首击触发再推进。

## 新会话case15

工具修复已提交519fcc963后，从case14私有Save重新准备唯一新case。case为target/bhe-playable-runtime/nine-naoto-20261110-15，游戏PID152620／creation FILETIME134387632535477302，launcher session85485／PID149256；EXE/PAC仍同封存包。模板028及035～039种子已重新hash；036～039此前仅生成而未播放，载入新会话不改变其输入。单一UI操作者准备035，root独占采样、审查与提交。

## 035首轮实测与采样器读侧冲突

case15保持运行，035已通过正常UI播放至STOP00:08.00。原生日志frame0为tick17493；输入frame30按B、31保持、200松开；唯一START seq1/weapon24为tick17523，三击7/6/6、敌HP6000→5993→5987→5981。tick17606在W36 P2clock33正常释放，heat1400、TAMA/SCRIPT0；tick17636 RESET active-1/heat1400。对应新首轮native窗口490～513，未与任何重播拼接。

本次RPM输出在播放前因读取state.json的Errno13退出，started=false、0rows；这次是工具读侧失败，launcher与游戏仍live，writer重试避免了上次主动结束。不能由native release/RESET补造完整热曲线、三弹对象片段或末尾物理样本。UI截图未落盘，STOP8秒和3HIT19DAM来自唯一UI操作者观察。将修正采样器高频读状态的耦合后单独重播035，保留此首轮与失败输出。

根裁定：每次采样的真实生存性与身份应由一个已绑定的内核进程句柄、PID/创建时间/完整映像路径和exitcode确认，不能用状态文件代替。删除循环内每5ms读state.json；仅初始和结束验证case元数据，读文件对Windows短暂OPEN拒绝做有界重试，持续拒绝/无效JSON/终态仍失败。原输出路径边界和不可覆盖保护保留。避免扩展未证的共享文件读原生子系统；writer有界重试修复仍保留。

旧029基线原始对象13672/13674/13676也为7/6/6，本次没有57→19伤害差异。矩阵中“每击19”是根代理整理摘要时的误写，现按原始记录纠正为合计19；旧原样JSON保持不动。

## 035第二轮：长按、三段弹体和真实尾部

读侧修正经23项离线测试与独立spec/quality复审后，同case15正常再次LOAD035。新采样naoto24-held-second-sampling.json为complete，480接受行，counter0～480只缺1；35次拒读包含加载过渡的18次空指针、4次旧meka113以及13次一致性变化，均保留。未把拒读旧机体接纳为Naoto行。原生第二窗口536～548独立于首轮，没有原生frame0事件，不用RPM counter0补造BEGIN。

第二轮仍唯一START seq2/24，原生tick64883；三击7/6/6及HP5981，原生context113释放W36P2clock33，143context RESET。B在frame200才松开，未重启。1/105三个观测段为67～73、71～77、75～81，对应本体P1clock0/4/8，第一与第三复用同一地址且74缺席后lifetime0重现；parent/root都为玩家，不能把两个唯一地址计为两发，也不宣称完整spawn审计或逐Hitowner。

热量counter34=1200，67=1400（只见一次额外200）；145～148自然降1000/600/200/0，按住B也不延迟这次冷却。82起接受样本TAMA0，SCRIPT全0。counter480为inactive/active-1/heat0/TAMA0/SCRIPT0、Z0/Vz0/G51200、倍率100、装甲贡献/保护0、敌HP5981。只证明当前固定场景的长按和自然收尾；SD/搜索取消、受击中断、其它目标条件仍分别验。

## 036复用：第二次近距A未启动，射击两件可再次使用

036正常播放1250帧，首段28击414逐击重现旧034；仍仅重击起24击302为观测连续控制主段，末1点有control0空窗。D420发生在恢复365/RESET366/热归零385之后，实际state3到484回0，仅为重新接近；结束位置差244/115、水平距离约269.74。A600/601/604输入存在，但第二次23没有START/USE/热量增加，不能写成“23落空”或整条路线复用通过。静态61C3B0/61BF20有近距类别及向后查槽，A仅在近距装备23，与本次距离差异相符；未直接采到内部距离与目标倍率，不补造精确拒绝阈值。

25在context638和24在726正常再次启动且普通取消，第二段伤害22+20+7+6+6=61，precontrol均0，不认真连。全播放33击475、同敌末HP5525；UI末表5Hit61只对应第二段。24/25本条件同场再用成立，完整三招复用另验。第二段热量3200→4400→4600，852降0但TAMA仍1，857才全部回收；不能把热归零与对象归零混写。

采样1235行、缺16counter、105拒读保留；190/262/777的TAMA组/技能4294967295原值未解释，不凭环闭合宣称全部对象均已识别。尾1250为inactive/active-1、热对象0、地面物理正常。精简证据naoto23-25-24-repeat-gap.json保留必要原对象、33击事实表和完整遗漏区间hash；040在普通输入中增加D510接近，仍保留028前两块，待实测。

## 037／038：闲置D与第三发后的搜索冲刺取消

037仅D30：原生输入后出现state0→3请求，active始终-1；RPM31～94为state3/budget3，95回0、97预算4。无武装START/命中，heat全0，TAMA全0、SCRIPT最多2且49起零。480行缺counter5，48拒读保留；尾480物理正常。该项仅作输入映射/搜索冲刺基线。

038为B30/D76：先实际三击7+6+6=19，D76在24仍active、W36P1clock9、normalGate1/sdGate0/budget4时触发搜索冲刺。原生事件顺序为752输入、753 motion0→3（仍active24）、754 release；不人为调换成先release再motion。RPM76仍active24，77已active-1/state3/budget3；77～149保持state3，150回0并RESET，尾热对象及地面状态正常。实际取消早于自然113/P2clock33释放，已证普通门允许的搜索冲刺取消；没有专用sdGate释放回state0路径的证明，也无后继武装START，不能把回0说成后继同链。

038采样478行缺69/73/152、46拒读；152缺样不补热1000，153/154/155实际为600/200/0。TAMA最后非零90、SCRIPT104，均不同于玩家取消时刻。三地址8750E8/F4/F8接受样本均raw38。039另验开门前D，不提前填预期。

## 039：开门前D未取消，不缓存成晚取消通过

039为B30/D70；D70实际输入时接受样本在W36P1clock3/normalGate2/sdGate0/budget4，70～75仍门2，77已门1但76缺样，不补造本次76的开门观测。未出现搜索冲刺请求、接受样本state3或预算消耗，机枪仍三击7/6/6，并在原context113/P2clock33自然释放、143 RESET，尾部正常。与038的D76/clock9真实提前取消构成有限前门/后门对照；不声称所有更早输入时机或方向+D都已覆盖。

039采样477行，缺4/5/32/76，52拒读保留。结合037闲置D基线，确认本次早D未执行，不把未采到的瞬态默认为0；专用SD门与受击中断仍另验。

## 040：补一次接近后的三件同场复用

040与036完整1250组普通输入只有510～513四对不同，即增加D[510,514)，首两块及其余1246对完全相同。第二次接近后A600前水平距离约131.52，实际START seq13/23，随后seq14/25、seq15/24；整轮共有23/25/24/23/25/24六次START，两轮USE均0/0→1/1→2/2。两次D都发生在active-1，预算4→3→4，属于移动，不追加技能取消计数。

第一段28击414与036逐击相同；第二段26击407，全播放54击821，同敌末HP5179。只认可第一重击起24击302、第二重击context636～794的22击294控制主段；第二段后继native最小precontrol10，RPM638～794的154接受行最小control11。后续823～832连续10接受样本state8/control0，833才state10/control50；末2点context850虽然precontrol38，也不能抹掉此前空窗。因此本条件三件同场复用成立，整414／407／821都不称稳定真连。

第二次恢复923、RESET950仍heat7000；TAMA862起归零，热在952～970降至0，二者不混用。尾1250为inactive/active-1、heat/TAMA/SCRIPT0、Z/Vz0、G51200、倍率100、装甲贡献和保护0。采样1235行，16个缺counter及110拒读保留；210/262/264的TAMA组/技能4294967295原值未解释。窗口829～994无原生frame0事件；166原对象由必要原样对象与遗漏连续窗口hash完整绑定，详见naoto23-25-24-repeat-approach.json。

## 本批验证与下一步

读侧改造最终23项离线测试和独立spec/quality复审通过；原writer70项通过记录保留。游戏实际035第二轮、036～040采样均正常完成，未重启case15；它们只证明各自观察范围。root独立复核五份新JSON的日志前缀hash、147个原样native对象及036/040所有遗漏区间覆盖。新证据合计186178字节，均为文本，不含截图/Replay/其它二进制。

041～045已从现成正常UI模板生成但尚未播放：041源015 A30/B44/D78验20；042源017 A30/D66验21；043源022 A30/B68/D164验22完整Rise后；044源028 A30/D68验23重击后；045源028 C30/D74验25第二批后。全部短按4帧，043为600帧，其余480帧；前两块保留，源/输出/input/receipt都在case15。下一个动作是正常LOAD041并在新采样启动后PLAY，必须先核活进程身份；游戏暂留同一会话，目标继续active，未要求用户重新许可。

未完成项仍含其余五招的D取消、所有六招落空/受击中断与多目标条件、其它八角色新增武装、Sou153当前包稳定性与34机制、重载/关卡推进、最终乱码审计和整包说明文字。不能据本批把runtimeValidated改true。

## 041～045取消补齐及真实落空准备

沿同case15继续041～045，各自已有普通输入、正确active武装释放、搜索state3/预算变化和实际尾部。新专项naoto-search-cancel-20261110.md保留：20两拳后取消时fall41逐步恢复；21跳过回撤；22/23跳过収納且22玩家全程地面；25父释放后的18击291与后续回收。联合JSON84047字节，62个必要原样事件及所有遗漏区间hash已由根独立重核。按原规格“普通或SD门确实工作”，六招的D搜索冲刺记录有效；本六招未开放slot47=3，不能增加每招6206E0必须成功的额外门，也不因此放过其它实际开放专用门的技能。

另建立164原入口候选清单（137普通/18FC/9initializer）及覆盖报告，补足原规格全部新旧菜单无崩矩阵的范围。它不是164项已实际展示或通过；仅Naoto原0/1附当前有限START证据。根核164唯一键、54新项不混入、九份MEK真实hash、分类与原样START引用；不把默认14槽、SCRIPT名字或新副本执行代替原入口验收。

## 046～048：正常R布局、移动校准与23真实落空

退出Replay后普通Practice先恢复Sou，随后正常UI重新选择直翔，并把近距A23移到普通Dash A；正常保存046。root及独立审计读回109/敌0/map68/seed6=0、14槽[-1×9,23,24,25,-1,-1]，2946对输入全0；046933字节，SHA3981e1bd1353f68935394b1b9b2796e9ccccef5e985dacdf469b95ea5e94b00e。新头和前两编码块长879字节／SHA9ca6396d6134b6a2fe98f225ee1672a58c2509d9081ef2a1c16f74e68c8b7f86，不借旧模板的798。

047仅left[30,430)，600帧；601接受行完整，实际state2普通方向移动、未用D/攻击，起距100到尾约2100.52。玩家先沿Y1808移动，counter156首次Y变化，末(392,2418)，不指认具体碰撞原因。G在144降25600，431恢复51200，Z/Vz0；不能说普通移动全程G50。此项只校准几何，不计武装落空。

048把left止于140，并A[200,400)长按。实际唯一START23／USE slot3，发招距离870，前移后距710；W35clock31～35与36～37全部接受样本无敌伤害/反应，敌HP6000/control0，是真正空挥。W35clock55→W18clock0，W18clock23自然释放context280，310 RESET；保持A到400未重启。901行无缺、34拒读保留；热312～317归0、SCRIPT230起零、TAMA全0，尾900正常。此轮同时证明该条件下23完整落空/自然収納及长按有限结束，不替代玩家空中/受击验证。046/047/048精简文本证据32932字节。

## 049／050：远距仍命中，不能填成落空通过

两次沿048相同移动前缀，改B或C[200,400)，父图均自然收尾且没有长按重启。049三条1/105均观察到，仍命中一次7点；一条P0后P1结束，另两条P0到clock23后消失，不能强配逐Hitowner。901行完整，42拒读，269起对象0、318热0、尾900正常。

050两条1/215分别counter235/243出现，各完整P0至49、P1至119、P2至5/lifetime173，最后410/418；父context294已释放、324 RESET，五次伤害却在342/385/394/400/403发生，共96。热333已归0，TAMA419才归0，尾1000正常。1001行完整、58拒读保留；不把父结束/RESET/热0当成弹体结束，也不把有限自然流程等同整体miss。联合反例JSON45014字节。

现在停止增加距离参数，按已核的正常训练跳跃模式建立独立模板，先观测敌高度周期再做一次高段射击。051将由正常UI设置敌行为value2并新存，尚未验证保存；不修改seed/header/actor。现有R静止模板046保持，后续M布局20/21/22及主动弱敌受击测试仍待。完整目标active，未重建游戏包、未push、未提交二进制。

## 051～054：正常跳跃基线与两射击招完整落空

固定联合文本证据见[naoto-ranged-jump-misses.json](../../../src/test/resources/bhe-runtime-evidence-20261110/naoto-ranged-jump-misses.json)，52744字节；根已独立复核27个原样事件、完整三个窗口及所有遗漏/排除区间hash。

051由正常UI把Kou敌行为切到ジャンプ/value2后另存，未修改seed。读回109/0/map68、R布局、4406全零输入；883字节／SHA5c553f1d72bc19c35456170ee1790334ddd09ef3466e7bd8d04131c6d18e55eb。新头/前两编码块为818字节／SHAa4f85c8282fc378a41fd82d963378a4af7d14f5db53a47e71269c3e1d2beca47，不借用046的879。子代理完成保存后root接手独占UI；当前窗口49548900，运行进程仍case15同152620，没有重启。

052为360帧全零输入基线，361接受行无缺、20拒读。敌跳跃每107counter一轮，峰Z140在41～44/148～151/255～258；state5从1/108/215/322，Z>0从10/117/224/331，落地state6从77/184/291。敌在空中也常为state0，不能以state0判落地。两方HP及敌control/pending/reaction不变，TAMA/SCRIPT0；尾360敌Z139仍按正常设置跳跃，不是假称双方稳定地面。

053只B[111,115)，600帧。真实START24seq70；三1/105在counter148/152/156出现，父P1clock0/4/8，敌本次实测Z140/139/135；三条均P0clock/lifetime0～23，末171/175/179，180起TAMA0、SCRIPT全0。无native damage/reaction，敌HP6000和control等不变；本次前361条敌运动字段与052逐项一致。父context194在P2clock33自然释放、224 RESET仍heat1400；226～229自然冷却0，尾600玩家正常，敌继续跳跃。601行无缺、34拒读。由真实启动、发射/寿命和无伤证据认可此条件24落空，不由“预计高段”或UI0伤单独签认。

054只C[111,115)，800帧。真实START25seq71；两1/215在counter146/154、父P1clock0/8出现，敌本次Z139/138；各完整P0至49、P1至119、P2至5/lifetime173，末321/329，330起TAMA0。父context205释放时仍TAMA4，235 RESET，热237～244归0，SCRIPT150起零，完整长尾内无native damage/reaction。801行无缺、49拒读；敌HP6000/control/pending/reaction不变，按mod107与基线十个运动/状态字段全801对相同。尾800玩家地面正常，敌Z131继续正常跳跃。本条件25落空成立，不能把父释放/热归零提前当对象清空。

Replay STOP仅表示输入播放结束；敌跳跃在其后仍可能继续产生motion事件，lastReplayFrame会停留旧值。固定证据须按实际回放tick窗口截止，排除STOP之后的持续NPC事件；不能将它们补为更多有效播放帧或新的受击/攻击结论。

本批另只读扫描817个已跟踪src/main/java及tools的Java/Python/PowerShell文件：UTF-8解码及U+FFFD/锟斤拷/烫烫烫/屯屯屯四类标记无发现。此扫描不等于所有语义乱码已审查，也不把已有未知???注释猜作已恢复原文。

下一步在普通Practice按正常UI设M布局（仅普通Dash A20/B21/C22，其余空），敌行为恢复停止/value0，保存新模板055（须先确认空位）。从正常模板生成三个独立远距长按样本，沿已测left[30,140)后停稳再启动；随后正常UI选择可选弱敌并设CPU/value3，另存对应模板，先做无攻击来袭基线再按实测时点试真实中断。不得借改seed/actor建立条件。原164候选、Sou153及其它八角/重载关卡/乱码/手册等全目标保持，不以Naoto局部结果结束目标。

当前恢复点：case15/PID152620/creation134387632535477302，launcher85485/PID149256。root接手后的Sky窗口49548900，停054的STOP13.33，无采样器运行；敌仍按Jump2活动，需fresh核身份/界面再操作。UI子代理已中断，不会并发输入。下一模板候选055需先核未占用，再由正常UI选择停止并设置M布局；不可借051修改seed。

## 2026-11-10 用户再次暂停

当前目标已paused，后续以[本日暂停交接](checkpoint-20261110-paused.md)为准。M布局055已正常UI保存，056～058已生成未播放；056载入确认处未点Yes。其采样等待因本次受管STOP结束，0行，不算技能失败。case15的游戏/launcher/guard均已收尾并清理约5.41GiB输入副本，源/原Save保全通过；完整精确状态和恢复入口已固定，不继续开发或测试直到用户重启目标。

## 暂停交接后的新case16

用户已重新active。旧case15终态和无残留进程均核实后，才从其私有Save准备case16。新游戏PID194168／creation FILETIME134387837381937292，launcher session45417／PID193976；旧case/lock不复用。EXE/PAC仍1ac677…/8efe…，manifest SHA2ff7a4affb3721c1ab20c9e507847e60b969f8bc55726bab1a724515c4124b56。055及056～058与暂停检查点保持逐字节身份一致，后续实测只登记新case16的日志与采样。root独占UI，审计代理只读复核；仍在develop、不push、不提交二进制。

## 056～058：M布局的自然落空与同场复用

本批在case16以正常UI LOAD后自动PLAY，三份均运行至STOP20.00／counter1200。独立审计重新核case15输入／receipt与case16录像逐字节一致；055完整前缀809字节、109／敌0／map68／行为0及M布局均保留。普通输入为left[30,140)、各自A/B/C[200,400)、同键[650,654)，不是写actor或修改seed。封存包仍1ac677…／8efe…，未构建、未修改逻辑。三份小型文本证据分别为`naoto20-far-held-repeat.json`、`naoto21-far-held-repeat.json`、`naoto22-far-held-repeat.json`，位于src/test/resources/bhe-runtime-evidence-20261110。

056：20在native input200／650真实START seq1／2，USE均0/0，长按没有重发。两轮W31 clock0～37完整，各11～16攻击窗均实际经过；不进入内部W12，context238／688自然释放。同敌actor0x35bdcaa0始终HP6000、state/control/pending/reaction0，无native damage/reaction。起手距离870／790，各前移80，最终710。热204／654加到2000，RESET268／718仍2000，270～274／720～724逐步到0；TAMA全0，SCRIPT最多2、最后非零667。1201接受行无缺、72拒读；玩家Z/Vz0、G51200、jump100，fall准备20起逐步至W31 clock37恢复100，不写成全程100。

057：21在input200／650真实START seq3／4，长按不重发；两轮W32 clock0～70完整，34～36攻击窗全覆盖且无命中。同敌actor0x23557018始终HP6000，state/control/pending/reaction0，无native damage/reaction。两轮clock40～47每步实际回撤12，共96，clock48停速并开normalGate1；准备段先前进344，因此整招净前进248，不能说整招后退96。context271／721在clock70自然释放，RESET301／751仍heat2200，303～308／753～758逐步归0。1201接受行无缺、87拒读；TAMA全0，SCRIPT最后非零698，最终地面物理、热及对象正常。

058：22首轮从距离870开始，两次均选择慢W34 P0（clock0～67完整）并进入私有W33；首轮W33 clock0～71全部72行，两段Hit18～22／23～33全覆盖且敌无伤，随后W18 clock0～23自然收纳，context364释放。首轮前进555使第二次起手距离变为315；input650真实再次START seq6后实际命中45＋45＋90共180，敌HP6000→5820，三个native precontrol均0，不称真连。第二轮W33 clock25／26缺样，保留为空缺；其clock71→W18及23出口完整，context814释放。两次长按／再用行为成立，但只认可第一轮完整落空，不写两次落空。

058共1198接受行，缺counter1／744／745，84拒读。所有接受样本玩家Z/Vz0、G51200、jump100；W33 clock23恢复fall100已观测，但Rise名称与敌被击飞不能代替玩家空中验证。热204／654到2600后，在W34展开过程中分次降到0（236／686），早于W33；不误归因于收招冷却或D取消。两次W18自然结束、最终active-1／热对象0／地面物理正常。完整原生窗口按采样tick界定，保留各自日志前缀hash和原样对象；不把STOP后的旧lastReplayFrame、case16启动前置的一条未分类异常或新UI事件混入本次攻击结论。

至此Naoto六件新增武装均有至少一个完整落空条件（20～23地面远距，24／25跳跃靶），与各自受击中断、玩家空中分支、不同敌人及阶段推进分别记账。当前整包runtimeValidated仍false；其他八角、Sou153和164原武装候选的独立覆盖继续执行。下一步通过正常UI建立主动敌模板，先测无攻击来袭基线，再核技能真正被敌打断后的恢复与再用。

## 059～065：主动敌基线与20起手中断

正常UI退出录像、重新选择Naoto后核装备仍M布局；敌列表实际可选アイランナー，选中并开启CPU后正常REC保存到空059。059为862B／SHA256 `c47c758e60b01b8e414e0268d22d59b080fa3574a3f72764006f2804f59b2bb6`，1687全零输入，seed玩家109／敌27／map68／行为3，完整前缀818B／`f2ec7e8465e674a83bc091a0a86749548fe2df4e7c0c58fa7ad28f1a271af9af`。060只把普通输入设360帧全零，正常LOAD/PLAY；361接受行无缺、20拒读。实际敌USE0/context126→G51/W8，首伤害context148为20，另212／281／346为16／12／8，玩家HP2000→1944；361行玩家state/control/pending/reaction全0，但有击退/fall变化，不能当完全免疫，也不能认武装中断。

独立源诊断查明W8/W9的基础control均0，已有硬直时为5；20／20是由攻击者描述位判据控制的补正，不是无条件基础硬直。反应函数即使control0仍可能推动闲置目标并改变fall，故060现象有原生依据。详见[反应诊断](naoto-eye-runner-reaction-diagnosis-20261110.md)。061曾生成仅A[142,146)的候选，得知此限制后未播放，保留为未执行；没有更改弱敌数据制造中断。

随后正常UI改敌为门倉甲/Kou0，CPU不变，重新REC存空062。062为861B／`3298eb8deaaa4a0bec632a69cd3aa02c74c1da2c4baf75ab61d8d456d8aa05e2`，2233全零输入，玩家109／敌0／map68／行为3与M装备；完整前缀813B／`18e98e9cfcb86251a2ed794c21add1d6c42336abbfdcecb566e46e4bf4e20a57`。063为360全零基线，361行无缺、20拒读。首敌USE weapon10/context16，实际G9/W44「ビームソードLv3」，不是原计划候选W15/W21；context33实际伤60，reaction control16/pending1，RPM35见state7。之后W101等继续攻击，5Hit300、玩家HP1700，尾玩家恢复地面但敌仍移动。本轮只证明正常AI可产生真实硬直，不是新增武装中断通过。

064仅在062原前缀下加入A[27,31)及A[56,60)，360帧。首20真实START seq7/context27；敌仍以W44来袭，context33伤67时玩家active20/W31clock6，reaction control16/pending1。context34先在clock6提前释放再请求state7，明确早于自然37及自身Hit11，且没有D/其它攻击输入，确认这次起手受击中断。玩家随后恢复state0，但第二A56虽实际输入，没有第二START/USE；本次RESET实际在66，不能把解除硬直等同武装已可再用。064共360接受行、缺76、26拒读；全窗玩家25Hit347，尾HP1653/state8/control100/Z106/Vz5120/fall20、TAMA1(group4/8)，仍在CPU后续攻击中，不认稳定尾部或武装泄漏。

065只把第二A移至[67,71)，首A27不变，同062前缀和360总帧。首20再次真实START seq8，clock6受67伤并早释，恢复53与RESET66均在本轮实际记录中存在；A67/68/71输入亦有原生记录，但仍没有第二START/USE。这否定了将前次再用失败仅归因于早于RESET的解释，启动拒绝原因须继续查明。355接受行、缺86／156／189／210／211／321，29拒读；全窗玩家39Hit244，尾HP1756/state7/control40/pending2/Z0但Vz5120/fall60、TAMA1，不能认稳定恢复。

四份新增文本证据为`naoto-eye-runner-idle-baseline.json`、`naoto-kou-idle-baseline.json`、`naoto20-kou-interrupt-reuse.json`、`naoto20-kou-interrupt-late-reuse.json`。根已逐项核原生对象/采样身份与关键状态，独立审计保留遗漏区间hash、真实缺样和拒读。所有原生窗口按各次实际tick截断，STOP后CPU继续攻击/死亡不能混入360帧结论。当前20只确认起手中断与首次硬直恢复；中断后的再用、稳定收尾尚不通过，其余五招受击中断待验。下一步先追普通出招门、冷却及使用记录与输入消费，不继续盲换时点或直接改技能。

## 065重播／066与11/11继续

新增四项只读诊断字段后原样重播065，再执行仅第二A后移一帧的066，完整对照见[复用门调查第五节](naoto-reuse-gates-20261110.md)。A67仍失败；066首20在clock6被真实打断后，native frame68实际再次START/USE，第二次W31顶着control0小伤自然走到clock37结束。其后CPU另一次硬直攻击与恢复分开记录，末尾玩家恢复正常但敌弹TAMA1仍在；不把稳定整场收尾或全部中断条件记通过。两份新采样各361行无缺，19／29拒读，旧065缺字段不回填。24项采样器离线测试通过，独立代码及证据复核无阻断问题。

11/11恢复时，case16已在11/10 13:34:01 UTC记为exited/exit0/failure=null，owned_process_exit_confirmed与guard_cleanup_complete为true、cleanup_pending=false；当前无BaldrSky残留进程。28份5,805,717,300字节未变输入副本已由受管清理回收，原Save/base/source检查未变；全会话55条未分类system异常保留，nvAppTimestamps外部漂移归因未知，不称系统全部不变。上轮在目标短暂停/恢复前已取得完整066证据，未重复执行它；本轮先固定代码与记录，下一步从case16私有Save建立新case17并继续21/22的真实受击中断。
