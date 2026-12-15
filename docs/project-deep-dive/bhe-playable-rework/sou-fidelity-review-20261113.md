# Sou原效果保真复查（2026-11-13，只读调查）

> 蒼的历史验收范围以本页记录的版本为准。　[菜单上限](sou-menu-bank-20261028.md) · [预览过程](sou-preview-progress-20261030.md) · [当前玩法](玩家指南.md)

用户新增第12条要求Sou所有放入技能不闪退且效果几乎与原始一致。以下均为明确未关闭的差异，不把安全降级或菜单一次不崩等同保真。Astra6 ultra完成原BIN/当前源码/原EXE只读复查，root尚未实现这些候选，不重复构建或启动游戏。

## 优先差异

1. CoolGain：BHE tama05[377]/0346 P0 slot46真实Hit0..0/count1/interval0/targetMask6/flags64/power0/heat−100（偏移1910191，完整1350B签名与现有Fixer一致）。SouCoolGainReturnProtocolFixer.buildCooling现加slot40在实体0f无条件对root减100，原BHE为实际victim受击后减热，触发条件改变；专题cool-gain-heat-20261105.md已明记。实体生效热曲线不能证明命中保真。
2. CoolGain冰片：tama05[376] P5原父channel4==1（1905875）、P6==2（1907879）；buildIce现P5改PARENT_TURN快照。若冰片晚到P5时父已P1，原立即回收，新需等P2，存在延迟。完整DX Term30组270项与消费者未找到父当前phase/entry谓词；ACTION_WAZA拒弹体且只group/skill，WAZACOUNT为时钟，不能凭phase内存存在猜Term或用预算/计时冒充原channel。
3. Sou34：主caller P1源slot23速度15f64、21..28减至0；蝙蝠P2 0..55的32→16、56..120的16→10均丢弃，偏移1142456/1142488/1869969/1870001真实BIN已核。SlotMap仍−1，SouCustomizer无Nightmare fixer。现有sou-nightmare-motion-options-20261110.md推荐局部私有图：caller ROCK方向突进与减速；bat root XY方向＋DXslot18曲线＋原生CEventHeight跟踪root中心，保留Hit/FF/121出口。只属DX近似，需真实高低差/回收，不宣称三维等价。
4. 呪装刀：sou[231]/JUSOUTOU03 P0 50f和P1 7f原MULTILOCK剩余>0，偏移2178819/2184007。SingleTargetFixer删P1逐目标回边，且P0已无条件入口（validateTarget约126..130当作合同），无有效锁也可能提前攻击；单目标降级非保真。先调查有限目标门/消费，不能恢复999挂起，ROCK非NULL不等于原多锁范围。
5. 雪月花：Fixer约293清多锁位并把准备/解放/功能体数量限制1及改时点；原Lv3准备23..155/999、解放末值999，六原BIN完整签名已核。群体冻结协议未恢复，不能按单目标伤害/视觉通过结案。
6. Flare：Fixer约321载体P2原1..30/999/flags36改0f/1/flags4，三caller共用私有Lv3，八原BIN完整签名已核。实际可装备本来Lv3，隐藏等级差异次要，多目标虫分配仍缺；不得直接恢复999发射。

HumanCannonCounter中的Counter是计数器协议，当前0..4→16..20编码及飞行分流静态保持，未发现新保真缺陷；历史仅L0实机，L1..4和中断未知。这不是反击技能验收。

## CoolGain可验证的局部命中扣热候选

命中特效路线已否决：64C210固定建type3，614EF0的root=NULL；它再用普通Effect发type1也只经62C230继承parent.root，不递归祖先找玩家。直接/二层helper的slot40不能扣玩家热，不应实现。

原EXE与64A600/64AB10核Hit剩余初始化1；64C3D0在筛选/碰撞/间隔通过后调用受击回调，不管回调返回0/1/2/3均记workHit+192；64AB80据此将remaining1→0，无damage>0门。slot38无敌入口过滤会跳过。66B0F0只有有效current Hit刷新cache，窗外可能旧cache误真。CTama普通610FB0→6115A0先查slot71，再6111E0推进；初始化610300先current Hit，外层5E5230→62C480碰撞，下一更新仍可在0f确认。6110C0末尾实际是slot48 Effect，非Change；不因此延Hit到1f。

候选仅改现有private cooling：移除P0无条件slot40；P0保留原Hit/视觉/HitEffect，0f先self MEKAHIT==0（root0/types[2,6,0,0]/params[0]/aux[0,0]）→INPUT1，后0f无条件显式END；新增P1仅0fslot40[0,0,0,−100]＋0fNEXT，无Hit/Effect/FF/回边。P0原NEXT不能保留，否则加P1后未命中也会扣热。same actor换phase保留root；610300按current−previous贡献，不应重复扣，但实际每实体调用仍要观测。本体packet数量1/interval字段3/0..107/预算原样，不把字段3直接当实测3f发射。

边界仍在：mask6在BHE73A3B0与DX63FA60都可命中同阵营非自身；原扣victim，slot40扣root，友军重叠未等价。受击回调早退也可能消耗remaining，而原BHE扣热在回调后段，因此不能签全条件等价或擅改mask掩盖。

实测须被动记录cooling actor/root、current Hit/remaining、实际victim/受击返回、P0→P1或END、621780(root,−100)实际调用和回收；正常零伤、无敌未确认、低余热、取消/中断、友军重叠分开。每实体最多一次扣热才是免重复证据，不修改游戏返回值/门/热或强制actor制造通过。

### 首次Hit初始化顺序复核（同日Astra6 ultra，只读）

对普通type1新建路径，首0f条件读旧共享cache误跳的疑虑已静态排除。648A00:1029..1048经62C230新建CTama，再5E5E80(...,1)写actor+0x159C=2及group/skill/entry。CTama虚表7F163C的D8=6115A0、DC=6110C0、E0=611820；第一次6115A0因pending非零，由611731跳61175E，跳过61174A的slot71和611779的时钟推进，先611400→611390→610F40→60F510→60E9C0→60E130安装P0，slot currentIndex=-1、clock0。随后610FB0→6110C0→610300，在610586/61058C消费+0xC4C的slot41并建立current Hit；611177是slot48 Effect，未再次消费Change。下一更新才首次评估P0的0f条件，仍先于推进，66B0F0因此读到有效current Hit。64AB80:212..214在真实碰撞后remaining1→0；63A7D0首个成功Change停止扫描，命中条件必须先于END。

这个结论限于当前cooling源槽[0,7,8,15,41,51,70,71]及普通新建路径；无slot11/12特殊分支，不能推广到任意换phase或窗外MEKAHIT。TAMAENDCHECK2不适合作纯命中确认：66EB40 case6始终OR自身HP<=0、slot41或slot42耗尽，参数低五位仅筛碰撞；mask0不能关掉HP和slot42分支，虽不读共享cache也不等价。它是终结谓词，不附数值==1比较。当前尚未实施候选，友军victim/root与回调早退差异仍开放；不能因此称保真已完成。

## 2026-11-14补充：CoolGain逐victim语义与原生候选（未实施）

只读复核确认count1不等于只处理一个victim：DX64C3D0在victim回调后继续遍历整个机体链，62C480在整轮碰撞后才经64AB80消耗remaining。因此同一实体可能有多个实际victim，BHE每个victim回调都可独立扣热；单次root脉冲会错对象并丢次数。mask6允许同阵营非自身，不能改mask4来掩盖差异。

BHE6FE150唯一直接早退为attacker继承weaponIndex<0且root非空；正常零伤仍抵达772..776的victim即时扣热。DX622B20有同型早退，remaining耗尽不能证明抵达等价扣热位置。Status只有自然冷却倍率，没有即时heatRaw；HitEffect/Status附属Effect的type3仍无root，不能借二层helper扣实际victim。

子代理已只读核原版713cf605…实际指令，提出原生候选：DX622B20的0x6238E6、damage<=0判断之前，对本构建动态定位的私有`DX_SOU_COOL_GAIN_COOLING` P0 slot41事件调用原生621780(victim,-100)。该点ESI=victim，EDI为attacker引用包装，EBX为CEventHit，[ESP+0x1F0]为workHit，workHit+4为事件；621780使用ECX=victim及一个栈参/ret4。位置在受击通知和609F00记账后，与BHE扣热段相近，可自然保留早退、零伤和每victim调用语义。

这只是未实施的可行性建议，尚未决定增加EXE逻辑适配。不能硬编码旧私有技能号，不能以root当前技能替代发射事件身份；若将来实施还须撤掉现有无条件slot40，防止双扣。原mask、发射与预算、公共源应保留。根代理仍需独立复核接口及实机，不将两phase的root近似方案计为完整保真恢复。

## 非Sou原主动技与源码编码清点

同轮只读建议Freja原Spear fixed24→12、Yuri原Assassin28→16/SideStep12→6，先保动作特色。Naoto原Straight0..15→0..10且前进17..22的20/8→28/12保留23..37停速/Hit17..30/END57；Wilhelm原MainSalvo0..30→0..24为后续候选，缩准备43→30会冲撞新增供体guard，需分开设计与实测。根agent决定实施和验收，不由代理随意扩改。

src/main/java及src/test/java共1012文本（975Java）严格UTF8通过，U+FFFD/PUA/C1/NUL/异常C0及典型中日错码特征未发现七无关WIP外新候选。旧Clarias四行已正常且属于用户WIP，未修改。此为解码/特征扫描，不是逐句语义或游戏资源/UI乱码全审。
