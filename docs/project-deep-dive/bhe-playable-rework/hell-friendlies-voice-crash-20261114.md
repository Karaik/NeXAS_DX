# 共斗语音访问冲突调查与新包复验（2026-11-14）

> 历史故障与兼容性记录。复查时先核对 EXE、资源批次和触发条件。　[隔离会话](runtime-harness.md) · [后台验证](../../../tools/bhe_background_test/README.md) · [当前构建对照](pipeline-performance-20261215.md)

case52已通过正常789→3→实际row6/id157进入原版Hell554，但控制器要求30帧前验证初始机体，实际约182帧才可操作，因此按工具失败结束。世界坐标getter42CE90／42CE80／42CDE0直接返回A0/A4/A8整数，接近阈值原多乘1024也已先RED后修正。之后输入时序改从真实可操作counter起算，既不重置原counter，也不修改actor／seed。

case53真实进入stage6/rank16/map39，原生部署7台不同CMeka：Sou113及5名team1友军，另有team2甲。可操作counter181、完整14槽Dash A133/B0/C2。正常录制counter0..2578连续，共2579条真实4C2820输入；本轮159匹配调用的自身训练记录不混入本次704个冷却源匹配调用。原生MidDeploy继续增援，因此指针可能被释放后复用，身份必须结合unit／meka／slot／team。

本轮最终FAILED：tick3071／counter2578发生AV，PC65C03E读取0x4，EAX=0；ESI334445D0为slot5/team1/Meka27，EDI=−1，EBX068A78A8。此前最后事件是该NPC自然冷却621780(−400)正常完成4000→3600；同一NPC最后一次新冷却stub调用在tick2251，不能仅据先后关系归因新减热。完整异常与必要事件固定在sou-friendlies-case53-av.json（7993字节）；无dump或二进制副本。game／guard已退出并回收输入。

控制器当时注入SHA与源码重建一致。战斗期间没有菜单命令或系统菜单位，最后非零输入counter2134为C，随后444个录制帧全0，包括AV帧。机体链和排序仅读，不能据此证明全部内存完好，但没有直接改NPC或误发菜单的证据。

直接崩溃机制为65C020调用65B920查询本地语音表返回NULL，随后65C03E执行mov ecx,[eax+4]。610960在帧更新中消费actor1558的延迟语音请求；NPC27对应原生Zako021a，原版与最终MEK语音区均为12字节(−1,0,0)，且到2139的前缀一致。原60CC20会拒绝这种表；旧1ac和当前41fb均有20C2CD全局旁路，会忽略原拒绝并继续送入表驱动队列。静态61B640可提交固定序号请求，符合本PC所在分支；实际caller／参数仍待被动探针闭合。

机器码回归已实际复现：以真实profile应用到只读713原EXE的内存副本，原60CC20返回0；旧profile却把无声NPC的表驱动请求写入pending。原版正对照不入队，direct/global AT路径仍能入队。初次JSON命令行参数受Windows引号影响，改用受控ASCII site元数据后才得到有效RED，不能把先前参数解析失败当功能回归。

当前源码已把同一活动V2链的JINKI V2、Tsukuyomi和Followup三处20C2CD目标恢复为原生84C07506，输入若为旧9090EB06会修复，原生基线则保留；direct20C1FD路径未改。相应notes更新，未动废弃旧入口。三层profile的真实机器码回归及相关Sou检查通过；这不表示旧41fb运行包已经改变，也不表示实机崩溃已关闭。

新增voice.js只在本场景被动记录60CEC0请求／60CC20原AL／65C020表边界与caller／65B920实际NULL，不改返回、队列或游戏控制流，不在65C03E吞错。case54仍使用原41fb包采集自然请求链，结果如下；修复包的正常关卡及保存仍须另验。当前任何多人减热局部结果均不计整场通过，runtimeValidated=false。

## case54：原门禁拒绝仍入队与正常死亡

本轮没有访问冲突，但因测试工具将玩家死亡后globalPlayer变NULL误报为身份漂移而失败，状态为FAILED_CONTROLLER_LIFECYCLE。实际录制counter0..3076；此前已观察玩家HP0，不能把合法死亡当内存损坏，也不能将本轮改记为胜利或整场通过。game／guard均已退出，输入副本已回收，旧case不可重启。

被动探针确认27次60CC20原AL=0后，旧补丁仍将请求写入pending。实际无声Meka27／29的defaultGroup为−1；Meka4保留原有语音资格。Sou113虽有defaultGroup40及14行本地表，原资格函数也因MekaID超出0..26而返回0。因此仅恢复表驱动门禁会使新角色自动语音全部被拒绝，还须有界适配新角色，不能用静默换取不崩。

本轮Sou的一次实际row12/category0随机请求可正常进入dispatcher；另核row10/category0的四个ordinal189..192属于COMBOEND，不是热恢复语音。未在本轮抓到53相同的固定序号NULL查询，所以53的完整动态caller链仍未闭合。必要小文本证据为`src/test/resources/bhe-runtime-evidence-20261114/hell-voice-gate-case54.json`（15317字节），不保留二进制副本。

拟保留60CC20的资源、defaultGroup、voiceChoice、模式与场景检查，仅将原默认拒绝分支中已审计的新MekaID103..126引向原场景检查；旧0..26仍走原跳表及偏好，27..102和127以上仍拒绝。新增角色没有原角色偏好映射，使用ESI=−1跳过该映射，不借用其它角色的偏好索引。20字节helper使用现有.text padding，且不得覆盖已经实测的Cool Gain stub或改变其返回地址。实现须先经真实机器码正反例验证，再构建新包实测；此处记录方案不表示已经交付。

## 源码与离线验证

共享`BattleVoiceEligibilityPatches`现已接入三层活动profile。helper位于VA7D9FE4／文件3D93E4，末尾7D9FF8；与Cool Gain的130字节stub相隔2字节，保留7D9FD7返回序列。两者共享.text VirtualSize目标3D9000，利用既有raw padding，不增加文件长度或节。表驱动caller恢复原门禁，direct AT／FC入口保持既有兼容路径。

合法Sou113正例先实际失败（1项1失败／0错误，AL0且pending空），最小实现后root串行四类15项通过、exit0，包括三profile真实机器码、全部实际源ordinal、拒绝和旧角色偏好、减热补丁、机体加载及异常处理保护。Astra另在内存核验完整新旧ID范围和两段补丁双顺序叠加，没有发现阻断项。测试不固定整份Sou素材或其旧语音三元组。

死亡／离场处理经root统一六模块225项工具回归通过、exit0。仅已提交的原生HP0授权随后NULL，离场后不读旧actor／unit、不绑定其它机体；普通零输入仍保留原场景与录制检查。最终counter在原生record标志归零时封存，保存结果明确记录死亡，不能计作胜利。以上均为源码／离线层结果；新包实机与HellReplay文件逐帧核对仍未完成，53的AV不能据此结案。

## 新包与case55实测

源码9ed86a824的真实新产物为`target/bhe-playable-builds/run_20261114_170006_377_beea1fda`，EXE`sou/BaldrSky_20261114_170251_571.exe`，SHA256为`bc7e33c962a697c30d4c6f2684350c8a9a0a6fac16066a55dd1a1e1b2bc24ce9`。PAC仍为dd8f7418…；与旧41fb包相比EXE长度相同，仅三个计划位点的26个实际字节不同，130字节减热stub完整不变。真实新图像先被旧观察器白名单拒绝，登记后六项profile行为验证及真实PE／stub读取通过；删除了只复述旧hash的数值断言，没有新增一条锁定新hash的镜像测试。

本次构建漏传原有专用BuildRoot，进入默认构建目录。构建器完成封包校验、封存COMPLETE owner／inventory／receipt并更新latest后，准备清理被case24保留的旧run时阻断。因此Maven仍是exit1／1 error，不写成全链exit0；新产物的receipt、inventory文件身份和EXE／PAC已独立重核。取得项目构建互斥锁，核准唯一待清理条目确为这次误排的旧手验包且partial字面false后，仅把待清理日志原子改名为cancelled证据，保留其原字节与SHA256（43a251cf…）；两包、case24及所有锁均未修改。后续构建须显式使用`-BuildRoot target/bhe-combat-builds`。

case55正常菜单出击，原生脚本实际部署蒼、五友军和敌甲。实际3707条4C2820记录counter0..3706连续，逐条edge／held与正常保存的1161字节HellReplay003完全相同，包含死亡后的51条无玩家输入；本次高字节均为0，不冒称验证了非零Hell标志。玩家3348帧被控制器观察为HP0，3656帧起globalPlayer为NULL，继续原生结算，3707帧停止录制，再正常保存、退出。此项为死亡结算生命周期通过，不是关卡胜利。

无声Meka27／29共39次门禁拒绝均返回NULL且pending前后不变；蒼19次有效门禁返回1，旧Meka4仍正常放行。实际15次表驱动dispatcher调用没有AV；本轮没有固定序号65B920调用，所以53的精确动态caller链仍未复现，不能声称覆盖了它的每一个触发条件。

113个来源匹配的621780完整pair均指向实际G5／S544／P0 Hit：自身54次（28次实际减热、26次0→0），三个实际友军身份共59次。身份以actor／unit／meka区分，不能只认可能复用的地址。全部后值等于原生max(0,before−100)；本轮59次友军调用都在热量0时发生，只证明正确友军回调与钳零，正余热友军下降仍须另测。不要将正常冷却路径中恰好−100的调用计入此数。

没有observer／controller缺口或AV；21条system异常仍保留为未分类。2514次Play均静音且原生成功，4410个前台采样own0，仅证明采样点。game及guard已退出，exit0，外写0，原Save／base／源EXE-PAC未变，5805718253字节运行副本已回收。小文本证据`sou-friendlies-voice-recording-runtime.json`为12238字节，不含游戏、录像或其它二进制副本。整包runtimeValidated=false。

## case57：提前起手与正常受击中断

只调整测试的普通输入日程：首个600相对帧仅0..23靠近、30..74按A133、其余中立，600后恢复原周期；没有改EXE／PAC、角色／位置／热量／seed或门。新增反例先实际失败（首轮30输出B而非A），最小修改后root后台50项回归通过。原case55的输入和证据保持其原版本，不追认成新日程。

新实例实际211帧START133，214帧原生增加2000热，219帧受伤120并进入control16／pendingReaction1，220帧在caller449/P0/clock8触发release/cancel，此时TAMA／script0。A一直保持至255，不能解释为提前松键。独立读取原BHE与最终DX caller二进制，两者均在15f生成本体；因此这是发射前正常受击中断，不是由START时heat0推断的“没有充能”，也没有到本体预算或冷却碰撞阶段。预算scalar的+7／−1也不等于玩家heat。

后续正常使用产生325个来源匹配冷却pair：自身145次（84次实际降低），六个友军身份共180次仍全部0→0。首个匹配回调在916帧，不能把第一次START211当成已发生冷却。4113条原生输入与游戏保存逐帧32位全等，正常死亡结算／保存／exit0；game／guard确认退出，外写0、原件未变、5805718253B已回收。2288次静音原生成功、4816采样own0、21system未分类、无AV或观测缺口。8158B小文本`sou-early-cooling-runtime.json`固定过程；友军正余热下降仍是未覆盖项，停止依靠同一热窗盲目重试，继续其它武装与已闭合的保真修复。
