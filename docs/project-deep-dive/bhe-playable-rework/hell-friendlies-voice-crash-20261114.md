# 共斗访问冲突：语音请求调查（2026-11-14，未结案）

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
