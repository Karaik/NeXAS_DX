# 2026-11-14 active：后台正常UI与直拳两轮真连已通过，继续完整目标

> 交接记录中的状态和操作约束对应当时的工作会话。　[下一次交接](checkpoint-20261114-paused.md) · [实施账本](progress.md) · [当前入口与证据](README.md)

用户已恢复目标，并要求专用测试目录、启动静音、后台操作不争用其OBS／主机操作。不要再默认要求前台，也不要在后台方案失败时自行切回鼠标。源码仍直接develop、中文提交、不push、不建分支／worktree；所有写删限本仓库，UTF8无BOM＋CRLF，不提交任何游戏／PAC／Save／Replay／截图／dump。

## 当前第13条边界

不以增加校验为由扩大范围；不把整图hash、完整时程或逐项旧参数作为素材门槛，不写只复述实现常量的测试。保留有引擎／格式依据的对象、索引、引用、容量和原生接口匹配检查。调参值可以变；已有多余检查逐处清理，不机械全删或借机重构。文件前后身份审计、输出回环和EXE接口匹配不等于锁定招式整图。

## 最新结果与工具

专用代码`tools/bhe_background_test/`；现有`tools/bhe_runtime_session.py`仅opt-in接入。报告`target/bhe-background-tests/`；运行实例仍在受管`target/bhe-playable-runtime/frida-background-*`，不要另复制到C盘或绕过既有消费者保护。

case31完整后台成功：从标题普通确认80，cmd789进Hell、14训练、155录像，加载Replay022、720帧，167退出录像，三录像标志归零，主线程PostQuitMessage正常exit0/failure null。两轮22→19各5击452、总904；连段中无恢复，197／467正常恢复。原输入SHA7e0816a8…与此前手动UI版本一致，私有Replay确经过NT文件重定向成功读取。

113次Play预检−10000且113原生成功返回，441为登记次数非唯一对象；1088前台采样own0，非连续WinEvent证明。21未分类system异常，无AV。所有原Save/base/源EXE-PAC/PNF/驱动核对未变。28份5805718180B运行输入已自动回收，case31/game为空，PID390120及guard已退出，不可重开。

详细说明background-frida-test-20261114.md；小文本证据src/test/resources/bhe-background-evidence-20261114/background-replay.json约33KB。离线5项、现有harness75项、native宿主探针通过；最后hook登记重试顺序修正未重复实机。case28/29超时、case30新frame入口AV均为失败，现场及边界保留在文字中，运行副本已回收。

关键机制：JS回调内NativeFunction会抑制本环境嵌套NT钩子，trapsall也无效；因此不能直接在那里调用加载／原Play。最终克隆私有App虚表frame项，原frame代码不重定位，返回后纯native消费命令队列，文件守卫才实际生效。Play改attach：预检后让原函数自然继续，失败在原Play前结束仅自有进程。QI仅Buffer/Buffer8，拒Notify；电影Play未支持则拒绝并失败。普通UI输入只在全局输入边界投标题确认，游戏actor/热/gate/伤害/脚本返回不写。

## 接下来优先做

1. 后台工具基础e9bed23d7、原直拳a5de633ad、第13条首批f480a52f2、Sou逐victim候选记录b8e650015、唯一事件选择7860430e5、后台正常UI8fd621f9c（均不push）。保留功能、格式／索引／引用／容量边界；不恢复whole-skill SHA或原时程表。首批28类99项与末尾3类7项通过；唯一事件补丁21处调用，4项先红3失败后全绿，最终20类74项通过，不给多事件加fallback。
2. 当前清理版已通过28类99项行为检查：追加、源不变、引用隔离、重绑、幂等、真实二进制回读及必要结构边界。范围包括九角色、六个Sou修复器、共享追加器和SilverBell，未新增冻结数值校验测试。详细结果见revised13-cleanup-20261114.md。
3. 唯一事件修订后的新构建`run_20261114_052601_388_15e8e63b`已exit0／COMPLETE，147项waz/mek/grp/dat与清理前完全一致，EXE/PAC也相同。详single-event-selection-20261114.md与target/bhe-tmp/single-event-output-comparison-20261114.json。这只作本次验证，不加入生产素材锁定。旧031940已受管退役。
4. 正常UI模板case39已完整通过：109／A0／普通DashB20／C1，游戏写Replay023为937B，实际31中性帧、enemy0/map68/CPU0。正常167退出、三标志归零、exit0/guard结束；61次Play静音、558前台采样own0、21条system未分类/无AV，原文件未变。28份5805718259B运行副本回收，case39不可重开。8离线通过；失败case32..38均退出/回收不计通过。小证据normal-ui-template.json为4452B，细节background-template-ui-20261114.md。
5. case40/41均已正常终态/回收。Replay024/025只改普通输入、保留真实23头和前两块。024的A30/B44/C70形成0→20→1四击219；025同场330/344/370再做一次219，总438、HP6000→5562，后三击控制3/13/13且各轮中途无恢复。106/406敌自然恢复，119/419原直拳clock48释放，149/449清链；180/480热已0，最终待机/heat/tama/script0。case41音频74成功静音、1088采样own0、21system无AV、原文件未变。小证据naoto-straight-runtime.json约12KB；不是旧137/190继承。新包与实测包EXE/PAC逐字节身份相同。
6. Sou六项保真差异仍未完成。CoolGain是逐victim扣热，count1不等于单victim；normal0伤仍可能扣热，不能以remaining耗尽/root一次脉冲结案。6238E6调用621780(victim,源int10)的局部源码适配现已完成33项检查，见12，但尚未新包实机，不标为保真通过。冰片父channel差异、34噩梦运动与三多目标降级仍开放；见sou-fidelity-review-20261113.md。不要恢复999对象爆炸或把Counter当反击。
7. 同进程batch的case43已完整通过，源码交回root：一次prepare/launch，024独立epoch362→722/360帧/31事件/219伤害，025新epoch727→1447/720帧/61事件/438伤害，各自自然闭合后167，两份结束才globalcomplete/exit0。105次Play静音、1451前台采样own0、21system无AV、原文件未变，28份5805718259B回收。小证据batch-replay.json为9467B，细节background-batch-replay-20261114.md。156项离线通过。condition observer仍是另一模块/Nagi专用，未冒用。
8. case42此前boot出现Map object expected失败，已终态/回收不可重开。真实无窗口Frida/QJS/x64 GC对照证明IIFE局部数组不能保活手工native调用的Callback；局部组bindWeak确认回收后不再调用，全局root组GC后仍可调用并保留123返回。最终仅全局root保活原callbacks，未改封存调度，case43才是x86集成证明。异图load的4492D0最终初始化后arm也已修，但本次43只实际验map68，不声称异图实机通过。
9. case44已完成Naoto026/027两轮实机：026实际START20、无伤／受击反应、release仍W31/clock37，远距落空没有误派生；027的C30→D34在W12/clock3调用6206E0，active1→−1、预算4→3、位置不变，是原生专用起手取消，不冒认有位移的state3搜索冲刺。两轮各360帧／12事件／valid，自然收尾后167、exit0/guard结束，28次静音成功、1091采样own0、21system无AV，5805718259B回收，原文件未变。被动取消探针及完整166项离线复核通过。小证据naoto-miss-startup-cancel.json为11604B，详naoto-miss-and-startup-cancel-20261114.md；护甲来袭与其它体型仍开放，普通测试仍CPU0。
10. 新只读能力边界记录sou-resource-interface-review-20261114.md：DX18/19固定type3，type32 CWorkAt非通用数值，不可写Term冒充速度；标准BIN虽有Meka运动API，未闭合WAZ→BIN→当前CTama/真实victim链。没有实施XY+Height近似、没有新增EXE适配。源码文本审计3aad96949：977 tracked Java及21 tracked脚本无确定乱码，保留正常半角JP与协议转义，不扩散格式改写。
11. case46当前包Nagi22后台近远对照通过：近距A30，frame50/70两击450+180=630、第二击前control49，frame108 W30/block1/clock32释放；远距先left0..199/A250，零伤，frame301 W18/clock9正常收盾。两轮600/800真实帧、18/12事件、独立valid且自然闭合，再167退出。110静音成功/4038采样own0，21system无AV，原文件未变/外写0/5805718259B回收。小证据nagi22-background-ground.json为17835B，详同名文档；未使用条件探针，不替代最后Hit帧、空中、受击中断或跨武装验收。case45旧25s墙钟预算误终止已单列失败，修复只调有限时间预算，旧case均不重启。
12. Sou逐victim减热源码适配已通过8类33项：去私有冷却slot40，按当前最终G/S/P0唯一Hit身份在6238E6调用原621780，130B stub位于既有160B text padding，3个现有ExePatchSite；保留非匹配、缺失资源、原CMP/JLE与寄存器/ESP，不改公共Hit/多victim过滤。false配置落盘前拒绝。实际生成EXE的Unicorn执行、源保护/幂等/回读/动态G/S/源delta均通过，独立只读审查无确定阻断。旧512/范围旁路测试改为保护实际原位点，生产profile未改。小证据sou-coolgain-victim-native-source.json为8043B，详同名文档；完整构建和真实碰撞仍待，不把模拟当实机。暂停残留context提前引用和test泛型编译错误均已修正。
13. 上述源码已提交a69c7b404（不push），完整新包构建日志target/bhe-tmp/sou-victim-native-full-build-20261114.log；未经新构建实机不得沿用旧冷却数值。后台参数化case49已完整通过正常UI：107、Replay028、普通Dash A22/B20/C19、FC16/init17，其余−1；slot9保护锚，942B/31中性帧/CPU0。84次静音成功/580采样own0、21system无AV，正常167/exit0/guard结束/原文件未变/外写0，5805718259B回收。6039B小证据multiactor-template.json，详background-multiactor-template-20261114.md。47为boot超时失败，48为用户暂停STOP，均零虚拟标题pulse；诊断selected=null后补齐普通/原始键鼠私有输入隔离，21项先RED再GREEN及49实机。不能把这次模板通过替代技能出招或连段。
14. bc2bc74a8固定后台模板与Nagi复验。完整新包121809已COMPLETE/exit0、1项构建测试通过及PAC解包字节校验；EXE41fb6a7c…/PACdd8f7418…。仅内存还原3site后EXE精确回旧1ac677…，源713cf…未变，G5/S544/P0/41/delta−100。147份数据摘要20566B留target，小build证据3048B已固定，旧052601受管退役、手验24保留；详sou-coolgain-victim-build-20261114.md。case50仅prepare新包Sou113／Replay029／普通Dash A133/B0/C2，尚未启动；不删锁重用47/48/49。新observer仅在新精确image+combat+Sou fresh Replay增加621780被动entry/leave，根任务正在复核，未算实机通过。
15. case50已正常保存Sou029：929B/31中性帧/113/敌0/map68/CPU0，装备Dash A133/B0/C2，183次静音成功/791采样own0，21system未分类，4次preview request空指针缺口单列不作预览通过。正常exit0/guard/原文件未变/外写0及输入回收，2742B小证据sou-victim-template.json。case51一次启动30(600f)/31(1200f，同场两轮)，原生输入消费valid且340/680顺序事件；380个heat entry/leave全配对，159个sourceHit匹配G5/S544/cave的−100调用，首2300→2200。各次133有53次，30次真减热/23次0→0；两轮复用106次。单一实际victim，不能当159实体或多友军通过。换招后继续，双方自然待机/heat/control/tama/script0，再167/exit0/guard结束。109静音成功/2171采样own0、17system无AV，无observer/background error，原文件未变/外写0/5805718259B回收。44218B小证据sou-coolgain-victim-native-runtime.json，详同名文档。179离线后，pre-Replay不读actor子场景先RED再53 GREEN，active轮询隔离先RED再21 GREEN；真实4C2600稍后覆盖录像输入。冰片/多友军/无敌/正余热<100/不同蓄力/重载及其它Sou差异继续，runtimeValidated=false。
16. 当前HEAD4b29edbee，计划docs/superpowers/plans/2026-11-14-sou-friendlies-recording.md执行中。normal Hell测试入口已在工作树扩展prepare-hell，独立hell.js，原生4C2820只读provenance；不借训练104头改Hell100或高byte。源65+条件30根任务复核95通过；后台＋来源＋session合203项通过，随后真实ready181相对anchor修复新增RED→后台34 GREEN；voice被动探针再8 GREEN，后台42 GREEN。52工具时序失败已退出；53实际7机体、5友军、多冷却704调用，但tick3071/counter2578在65C03E读NULL+4真实AV，FAILED。7993B失败证据sou-friendlies-case53-av.json，详hell-friendlies-voice-crash-20261114.md；旧实例均已退出回收不得重开。已静态定位空本地voice表＋全局表门禁旁路强候选；原生机器码有效RED证旧profile仍把被拒绝的请求入队。源码活动V2三层20C2CD已恢复原生门禁（保留direct），三层profile＋Sou回归通过，但尚未新包实机。case54从51准备原41fb诊断probe，按当前state确认是否已launch；voice.js只读四点不吞错、不改返回、不提前退出。其余7项旧WIP哈希仍与protected快照完全一致，禁止git add .。
17. case54已终态/回收，无AV；native counter0..3076记录后，玩家HP0→globalPlayer NULL被观察器/控制器误报identity变更，正常死亡生命周期修复由generic负责（仅hell/observer及tests）。15317B hell-voice-gate-case54.json固定真实NPC gate AL0/defaultGroup−1却pending写入；本轮没捕获fixed NULL，不追认为53崩溃已关闭。Sou113有效table40/14row但AL0（原硬编码Meka0..26），不能只恢复门禁后静默全部auto voice；row10/category0实际4个combo-end(非热恢复)ordinal均有效。安全有界兼容设计：仅60CC7A的JA默认分支→7D9FE4，20B helper(sub ID103,cmp24;范围外原false;ESI−1→原60CD07全局检查)，不动0..26/无声早拒/ColdStub130或7D9FD7，三profile复用叶子utility；另一agent先写113等positive RED，root证实后才实现。原生门禁恢复当前3profile机器码+Sou共34项GREEN，代码未提交、未新构建，运行包仍41fb。冰片第4通道有界分析见cool-gain-ice-channel-review-20261114.md，未实施phase粗放替代。

18. 恢复后原生正例实际RED：`ExePatchProfileTest#importedBattleVoiceEligibilityPreservesNativeSafetyAndLegacyContracts`为1项1失败／0错误，合法Sou113仍AL0且pending空，日志`target/bhe-tmp/imported-voice-gate-red-20261114.log`。新增共享20B语音helper及三profile接入后，root串行`ExePatchProfileTest,SouCoolGainReturnProtocolTest,MekaLoaderPatchApplicationTest,NativeErrorHandlerPreservationTest`共15项全部通过、exit0（green日志同目录）；只解析并使用实际Sou语音ordinal，不固定旧素材值。Astra独立内存执行审查通过新旧ID、场景／偏好、ABI及与CoolGain双顺序叠加；helper末尾7D9FF8，header与CoolGain一致3D9000，无覆盖或文件长度增加。死亡／离场修复已交回，工具统一回归及新构建／新case仍待root验证，当前运行包仍41fb，不据此追认53或54通过。

19. root统一工具回归已exit0：后台controller／Hell／voice、runtime observer／condition／session共225项通过，日志`target/bhe-tmp/hell-voice-tools-regression-20261114.log`。合法死亡仅以已提交原生HP0授权NULL；离场不读旧actor/unit、不重新绑定，neutral分支仍核场景与录制身份；recordFlag0才封存counter。代码、离线结果和53／54小失败证据将先固定提交；完整新包及新case另验，不修改旧终态case或用户case24。

20. 新实际构建为`target/bhe-playable-builds/run_20261114_170006_377_beea1fda`，EXE`sou/BaldrSky_20261114_170251_571.exe`=bc7e33c962a697c30d4c6f2684350c8a9a0a6fac16066a55dd1a1e1b2bc24ce9，PAC仍dd8f7418…。root漏传原专用BuildRoot；owner/inventory/receipt/latest已真实COMPLETE发布，清理旧手验包被case24正确阻断，Maven最终exit1而非全绿。已独立核产物身份、源未变、26个计划内EXE字节及ColdGain stub保全。持项目build锁后仅原子改名唯一误排的pending日志为target/bhe-tmp/bhe-playable-retirement-cancelled-20261114-170006.json（原hash43a251cf…），取消本次清理意图，未改两包/case24/锁。之后构建明确传`-BuildRoot target/bhe-combat-builds`，不要再次从默认根触发旧手验包退休。
21. 新case55已正常死亡结算→保存HellReplay003→exit0/guard退出/输入回收。3707条原生输入与1161B游戏保存逐帧32位完全一致；globalPlayer NULL后51帧仍记录，未重绑。无声27/29共39次AL0且pending不变，Sou19次AL1，15次实际dispatcher无AV；没有65B920固定序号调用，53精确caller仍未复现。来源匹配冷却113pair：自身54（28实降）、三个友军59均0→0，正余热友军下降未验。2514静音成功/4410采样own0/21system未分类/0AV与观察缺口/外写0/原件未变，5805718253B已回收。12238B小文本证据sou-friendlies-voice-recording-runtime.json，具体限制见hell-friendlies-voice-crash-20261114.md。旧case均不重开；当前无游戏进程。

22. 新case56一次启动两份Nagi107独立Replay29／30各600帧，Dash A22/B20/C19/FC16/init17，正常UI028头与前两块保留，新private seed仅约4.25MB。22→20实际START30/90，五击450+180+35+32+29=726，目标224才恢复；19→20实际START30/52，三击180+21+18=219，目标174才恢复。后继命中前control全>0，两份自然末态/epoch/seal有效，源码与说明书区分22内部双击和两件装备武装。exit0/guard退出/外写0/原件未变/输入5805718253B回收，88次静音成功、1571采样own0、21system无AV。25947B小文本nagi-cross-weapon-runtime.json。未测同场再接近复用、长期按住20、FC/init及18/23成功分支；各原入口仍独立验。

23. 首轮普通输入提前133的两文件改动已先RED（relative30实际B／预期A）后root后台50 GREEN；case57真实START133在211，214加2000热，219受伤120/control16，220在caller449 P0 clock8正常受击取消、TAMA/script0，A仍持续至255。原BHE/最终DX均15f发本体，故是发射前中断，不能归因heat0或body预算。后续325个来源匹配pair：自身145（84实降），六友军180全0→0；不再盲重试同一热窗，正余热友军仍未覆盖。4113条原生输入与正常保存全等，死亡结算/exit0/guard结束/外写0/原件未变/输入5805718253B回收，2288静音成功/4816采样own0/21system无AV与缺口。8158B小文本sou-early-cooling-runtime.json。Nagi后续优先同场接近后复用、长按20及原FC16/init17（需只读记录真实FC预算，必要时正常UI回復，不写meter/seed），18/23成功防反仍独立验。冰片提交/冻结/来源及新RX候选见已固定cool-gain-ice-channel-review-20261114.md，未实施，全部目标仍active。

## 构建与保留

当前复验构建为`target/bhe-playable-builds/run_20261114_170006_377_beea1fda`，EXE`sou/BaldrSky_20261114_170251_571.exe`、PAC`sou/Update3.pac`。EXEbc7e33c9…、PACdd8f7418…；receipt为COMPLETE，但整条Maven因旧产物清理报错exit1，不能追认全链全绿。原121809包仍在combat-builds，尚未退役，不再用其41fb EXE实机。源EXE只读ida-reverse/BaldrSky.exe SHA713cf…，禁止用bsdx_game旧宽屏EXE。旧052601包已退役；旧case manifest的exe_source路径可能不存在，prepare/prepare-template都支持显式新--exe/--pac覆盖，不能改旧manifest迎合漂移。新package不得自动继承所有旧实机通过结论。

完整目标active，runtimeValidated=false。用户`target/bhe-playable-runtime/user-validation-20261113-24/game`仍是旧18fdc37手验包，必须保留，不用一次性launcher启动或覆盖。其它已退出case的game为空且不可重开，只保留文字／Save种子。

七项既有WIP保留：AGENT.md、sou-menu-bank-20261028.md、Clarias README/MekaGroupGrp三个Java、src/test/java/AGENT.md。另保留所有旧untracked资产/脚本。禁止git add .。
