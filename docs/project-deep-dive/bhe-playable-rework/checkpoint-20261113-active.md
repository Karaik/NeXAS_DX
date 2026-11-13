# 2026-11-13 active：转移突刺修后首轮真连已验证，继续其余验收

完整目标active；用户最新第11条允许适当优化既有非Sou BHE招式，偏强、高机动、低热、避免全做当身。第12条要求Sou所有已放入技能不闪退且效果接近原BHE，旧单目标安全降级不能自动算保真完成。只develop中文提交，不push，不建分支/工作树，写删只在本仓库，源码src/tools，文档docs，产物target；UTF-8无BOM+CRLF。保留原七个tracked WIP，不git add .，不提交游戏/PAC/Save/Replay/截图/大原始采样。

## 当前源码/构建

HEAD4bc1cd3f9修Nagi21私有子体；之前189f50653/33ddc4c9b/cfe02913d为低热四速/增伤位移/缩恢复，5c4f16c82修构建根退役范围，1e85e267d记录首包实测。最新角色回归19类166项全绿；构建管理33项全绿。独立Astra审查发现并已复核修正helper清尾遗漏、缺caller槽时读函数写原输入、P1无条件NEXT漏guard。新source evidence为nagi21-private-child-source.json（9KB）。

新包run=target/bhe-combat-builds/run_20261113_150527_272_d82b745a，asset=sou/sou_assets_20261113_150723_881，EXE=sou/BaldrSky_20261113_150754_340.exe，EXE SHA1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae，PAC0b311ebc9ee7503773b28590412892149d82ed6d50068944caa9f182a2e993be。完整构建exit0/1test/0失败错误，真实旧pending跨根退役意图已正确撤销，旧combat包bcab已正常回收；用户case24和其默认根源包保留。

29项最终资源逐字节hash比对只有Nagi.waz/WazaGroup.grp不同，所有受比对MEK、其它角色WAZ、8公共WAZ含Tama05均相同；Sou.waz/Sou.mek不变。旧hash清单与比较在case25/pre-nagi21-asset-identities.json及nagi21-fixed-build-resource-comparison.json。最终Nagi读回在case26/nagi21-final-resource-readback.json：24装备/36技能，helper114/35，首caller114/35、第二视觉5/311；四suffix及三direct-parent NULL均正确。不是整包runtimeValidated通过。

## case26历史窗口（已正常退出，不可重开）

case26=target/bhe-playable-runtime/nine-nagi-projectile-fixed-20261113-26；launch exec session41161，PID235092。CUA窗口id1313960，变量combatGame26。新鲜inventory绑定后才操作，旧combatGame25已关闭失效。当前已播放完Nagi Replay007并STOP，角色Nagi107/敌Kou0/map68，CPU停止。Nagi这段CUA已completion_summary；后续可开始Motoki新段，首次compaction后必须先cua.rewriteDocumentation，再fresh inventory。

seed取case25/docs/GIGA/BALDRSKY_DIVEX/Save。case25已正常退出且28份5805717162B输入受管回收，不能重启；其文本/Save/Replay留在target。原Save C:/Users/30250/Documents/GIGA/BALDRSKY_DIVEX/Save只读。case26 source/private inputs未手改，--observe-gameplay --observe-combat正常开启。case26现已正常关闭并回收输入，后续需新case27；源新run仍供后续验证。

## Nagi修后native（同一006/007逐份SHA与case25一致）

natural-fixed RPM完整，600/601行缺5/45拒读，epoch51656；native30/300各START21，53/325各伤150，共300、敌HP5700，热峰800。TAMA归零RPM85/357，热0在122/392。

early-cancel-fixed RPM完整，597/601行缺5/49/59/320、35拒读，epoch73897。native30 START21、47在P0clock16取消并START19；TAMA114/35跨换招保留，53伤150、57伤180；后击前control30，首轮2Hit330真连。第二轮300/317两招都START，但只有323伤150，上斩落空；最后敌HP5520，总480。不可声称两轮均330。第二轮19接近至328入P1，Hit7时敌被推远（敌x2519、我2356）。热峰1400，TAMA归零97/355、热0在229/400、第二轮落地state0在417。

两文件500..600各101行完整，双方地面/Vz0/G51200/倍率100、甲/控制/热0，TAMA/SCRIPT0、玩家HP2000。RPM tick/counter有1步偏差，不能混作native帧；未验父实体消失/受击/其它目标距离。原始文件case26/nagi21-{natural-fixed,early-cancel-fixed}-rpm.json、events.jsonl，独立Astra核对完毕。还需把这批修后结果做小文本证据、更新manual/进度并提交；当前只提交了源码和首包失败证据，没有新runtime evidence。

## 当前马上继续

1. 把Nagi修后/新build身份保存小文本，保持全目标和runtimeValidated=false。更新使用说明当前包为0b311，明确bcab近22正确/21取消失败属于前包，修后21首轮330和第二轮19落空精确分开。
2. 继续同case26测Motoki短光束END55对最后一发/命中/回收的影响，随后其他缩恢复/54新武装矩阵。正常UI退出回放（右击→full menu底F5），再主菜单“機体選択”。网格10列，Motoki112是第4行第4列x690/y370；此前x615/y370选到Wilhelm111（第4行第3列）。选择会回setup，点練習再进入。先新模板正常UI保存，不改模板前两块。
3. Replay001为Nagi22空模板（935B），002近/004远。005正常UI新存A22/B21/C19空模板；006 B30/B300自然；007加C47/C317。008为Wilhelm111/shortA17/normalB0模板，009 A30/A330；首轮两发/288正常，第二A330因距离616未START，不算reuse通过。slot010尚空，可给Motoki新模板，然后生成011。所有生成器需--output .json basename，-B避免pycache；不要错拿HellReplay开头的文件作训练Replay。

## 新目标只读审查（尚未实施）

原技能最明确候选：Freja原Spear fixed24→12（旧Customizer把native0..20约10抬到24）；Yuri原Assassin fixed28→16（native0..40约20）、原SideStep fixed12→6（native0..10约5）；Naoto原Straight0..15→0..10且slot18f17..22 type3 20/8→28/12，保留23..37停速/Hit17..30/END57；Wilhelm原MainSalvo0..30→0..24。原炮缩准备43→30属次选，会冲撞新交互炮供体guard，不能直接改。只读审查见buff_mnk_readonly_20261113消息，需root读源/写RED后实施与native。

源码编码清点：1012文本/975Java严格UTF8全部通过，U+FFFD/PUA/C1/NUL/异常C0与典型错码特征均0，未发现七WIP外真实待修候选；这是特征清点，不等于逐句语义/游戏资源乱码全审。

Sou保真：Astra6 ultra新代理astra6_ultra_sou_fidelity_20261113（含只读子审）确认6差异：CoolGain实体激活扣热取代原命中victim扣热；冰片channel4改PARENT_TURN导致晚到回收差异；Sou34 slot23运动仍丢弃；呪装刀多目标/无锁分流、雪月花群冻、Flare多虫被安全单目标降级。这些均未修、未验完，不能称Sou原效果通过。HumanCannonCounter是计数器协议非反击，0..4档静态保留，只L0历史native。

CoolGain候选已由原EXE核：原cooling Hit0..0/count1/interval0/targetmask6/flags64/power0/heat-100。DXremaining1→0不依赖damage>0；CTama先6115A0查Change、初始化610300 current Hit、外层5E5230跑62C480碰撞，下一更新0f仍可确认。可在现有private cooling P0首加有效0f MEKAHIT==0→INPUT1；原P0 NEXT必须改显式END（否则加phase后无条件扣热）；新P1仅slot40[0,0,0,-100]0f与0fNEXT，无Hit/Effect/FF/回边，root随同actor保留。不是计时扣热；每实体一次需native被动观测。原mask6允许友军，BHE扣实际victim而新slot40扣root，仍有边界；不能擅改mask掩盖。原HitEffect type3 root=NULL，直接/二级发热helper都不能继承玩家root，已撤回；不存在已证父当前phase==1/2 DX Term，冰片信号不能猜改。详见Astra最终消息与native路径64C3D0/64AB80/6115A0/610300/66B0F0等。所有Sou实施要在root掌舵下TDD与native，不恢复999循环导致对象爆炸。

Sou34已有设计docs/sou-nightmare-motion-options-20261110.md：三caller恢复ROCK方向突进64及减速，私有batP2 root XY方向+slot18 32→16/16→10速度+DX CEventHeight跟踪root中心，保留Hit/原FF/121退出，具体高度增分须native调。只是DX近似，不称3D轨迹等价。

## 保留与完整边界

user-validation-20261113-24/game为用户未完成的旧手验包18fdc37，绝不能launch一次回收工具、覆盖或删除；旧默认源run_20261113_101044_989_087ad924仍被它pin。新包用户可打开目录最终仍需另行准备，不可把case26退出后自动清理的game当成常驻手验包。

全目标54追加/九角色、Sou153和原164候选、Sou34、真实连段/空中/SD/受击/多目标/关卡重载/日文说明/中文手册等继续；不以源码GREEN或几轮native标complete。普通测试CPU停止，来袭只用于真正反击专项；禁止改actor/位置/热/gate/返回值制造通过。暂停时正常关游戏并确认guard退出。


## 第七批：短光束自然收尾、复用与case26退出

Motoki112正常UI保存Replay010（shortA0/normalB22，Kou0/map68/CPU停止），011仅普通B30/B360，720f。epoch170685两次真实START22/USE，父W37clock55分别native86/416释放；父结束时TAMA3/4仍在，随后首轮还有三笔/次轮一笔伤害，未见父结束立即清掉全部光束。clock18/24/30/36/42均有4/311数量增加，支持至少五个子体/轮；无逐对象spawn清单，不扩作完整逐弹证明。TAMA归零RPM114/460，SCRIPT129/460，热峰1000，热0在215/533。721行无缺counter、33次拒读，末620..720完整正常。

首轮15+14+14+14+13=70，次轮15+14=29，敌末5901；第二起手距离约878.84，首100，不能把差值归因于END55或说与旧END77伤害等价。TAMAENDCHECK2(18)原生66EB40检查自身耐久、碰撞掩码与Hit剩余，18是0x12掩码，不是18帧计时或父动作检查。主动取消/受击/旧77同输入仍待；这轮威力偏低，后续实用性调优不能只以不崩收尾结案。小文本motoki22-short-recovery-runtime.json约34KB。

case26正常UI退出，exit0/failure null、进程及guard退出确认、cleanup_pending=false，28份5805717598B输入已受管回收，不可重开。原Save/base/源/五PNF运行前后核对未变；57条exception保留，不称零异常。Nagi修后证据已同步最终退出审计。下一步按用户第11/12条继续既有主动技优化、低威力光束和Sou原效果差异调查；全部矩阵仍开放。


## 第八批：三件既有主动技降热（源码）

按用户新增第11条，原Frejaスピア固定24→12，原Yuriアサシンダガー28→16、サイドステップキック12→6；保留全部动作/Hit/反应/条件/收尾/FC预算与54追加热耗，只修改三件原武装固定MEK成本。避免旧定制把原native 0..max成本大幅抬高，使原招难以与新增武装混用。没有新增架构或全局热量开关。

RED两类11项4失败0错误；初次广GREEN166项12错误来自已预装旧24/28/12的SixVariants fixture，被新guard正确拒绝。同步“已知原技重做”fixture后，19类166项零失败/错误/跳过，仍含所有原图保护、幂等与生成回读。小证据original-active-heat-source.json记录准确过程。当前未构建/未实机这三热耗，不把case26旧包成本改记；Naoto原Straight移动/成本及Wilhelm原主炮成本仅候选，尚未改。


## 第九批：短光束主动强化与移动/取消/护甲（源码）

按用户第11条加重要求，Motoki新短光束保留10热，将准备18→12、单次发射延至12..59，全部启用内层0..47同步；原数量1/间隔字段5/初速24/动态枪口不改，静态预计12/18/24/30/36/42/48/54八发，须native确认。入口移动倍率100/G50/fall/jump100，普通门0/D门1..66；启动护甲值4在12清0，60再次清理，67结束。护甲通常约400raw，非无敌/Deflect；外部普通/D会清实际甲和移动倍率，但内部WAZ跳转不保证，fall/G也非统一默认，故入口明确设物理。

新私有弹体从最终commonPlan tama04源200/◆礎：直進ビーム/0177复制，只有三处对机power10→60、12组反应基础control0→20/水平请求15→3和名字改变；已有受击control20、减速/垂直/所有slot42、四阶段suffix/FF/退出与资源引用保留。主发射仅改首caller Unit3到自身动态helper，公共图不改；六装备/八私有skill，旧空投router/execution仍在，整批staged、剥离五变体＋helper六技能后重建并幂等比较。没有新pipeline层。

RED43项7失败0错误，第一GREEN43全过。Astra复核发现公共源power60会被通用original/target guard接受，新增单项RED1失败0错误，先严格准10再改副本后，广GREEN19类169项零失败/错误/跳过。原源/Material/公共host保护、重绑资源、slot42/FF整树保全、坏source/helper零发布及二进制回环都保留。失败快照断言改bool摘要，避免重复输出完整大对象。初速疑点已核原EXE648A00→63A9F0→5E6AD0，Effect此处以倍率0选终点24，不按顶层线性规则拖慢。

当前仅源码成果，未构建/实机；不得把旧70/29或旧55帧退出转为新67帧/八发通过。控制还受受击状态/计数/保护吸收路径影响，不能写所有情况固定20帧或每步推3。小文本motoki-mobile-beam-source.json记录精确参数和所有边界。下一步构建一次并测自然/真连/准备及发弹后取消/移动射击/来袭护甲/回收，同时带入三原主动技新热耗。
