# 九个移植角色原有武装覆盖范围（2026-11-10，只读核查）

当前封存资产除九角色54个追加普通武装外，另有**164个原有MEK入口：普通137、FC18、initializer9**。它们不能从全武装无崩覆盖目标中消失，也不能因新副本通过而勾选原招。这个164是逐条解析存在标志、类别、隐藏标志并结合原生菜单消费者得到的候选全集，不是拿原始MEK条目数冒充已看到的菜单数量。

依据为[六招规格第220行](../../superpowers/specs/2026-10-30-six-variants-misaki-naoto-katou.md)：全部新旧菜单武装须独立建立无崩矩阵。原计划的54新增行为／连段验收、Sou153项、重载／关卡、乱码及说明书要求仍保留；本页补回原有入口的独立覆盖维度，不把每个原招扩大成必须复测全部新招连段合同。

机器可读清单见[164项原武装清单](../../../src/test/resources/bhe-runtime-evidence-20261110/imported-original-weapon-inventory.json)：包含九份成品MEK的字节数/SHA256、实际Meka/WAZ组、54项明确排除映射及164个唯一入口。menuObserved/equipmentObserved全部保持unknown；仅Naoto0/1链接已核当前直接START的有限证据，其余runtimeEvidence为unknown，未把任何未知项记为failed或菜单通过。

## 本轮实际核查与边界

只读输入固定为`target/bhe-playable-builds/run_20261105_193350_342_bd794139/sou/sou_assets_20261105_193550_582`的九份MEK，以及保全的`src/test/resources/bhe-runtime-evidence-20261030/records/audits/nine-six-variants-130704-v2/audit.json.json`。EXE/PAC身份沿[当前验收矩阵](acceptance-matrix-20261106.md)的1ac677／8efe记录；本轮未重hash大型二进制/PAC、未构建、未运行测试、未操作UI/进程、未改资源或提交。

按`MekParser.java`协议直接读每份成品头的sequence3～sequence4武装块：计数、逐项flag、三个CP932字符串、19个int字段。九份读取均恰好停在sequence4，逐项存在flag均为1，数量与独立审计finalWeapons吻合。字段7为weaponCategory、字段17为weaponIdentifier；没有把weaponType与category混用。依据审计54个明确变体ID排除新增项后得到下表。

**不能用旧审计oldWeapons直接求原招数。** 该字段合计171，包含当时已存在的7个首批DX变体；当前六招名单总54，最后九份MEK共218，正确原有入口是218−54=164。私有W33 Rise等没有独立MEK行，不加入武装数。

## 静态候选全集：按实际ID精确闭界

下表ID均为各角色MEK武装号；“原有”指不属于当前54个DX变体身份的保留入口。每个范围包括所有整数，不跳过`SCRIPT:`、形态开始/持続/終了或无直接伤害项。

| 角色 / Meka / 主WAZ组 | 原普通ID（数量） | 原FC ID及名称（各2项） | initializer ID（各1项） | 原有合计 | 新增ID |
| --- | --- | --- | --- | ---: | --- |
| Tsukuyomi / 104 / 111 | 0～12、15～17（16） | 13 穿心；14 煉撃 | 18 | 19 | 19～24 |
| Yuri / 105 / 112 | 0～10、13（12） | 11 リベリオンホーク；12 エクサマイン | 14 | 15 | 15～20 |
| Freja / 106 / 113 | 0～10、13～15（14） | 11 叛天轟瀑斧；12 武幻剛乱舞 | 16 | 17 | 17～22 |
| Nagi / 107 / 114 | 0～14（15） | 15 シールド：ＥＸディフレクト；16 エクスカリバー | 17 | 18 | 18～23 |
| Misaki / 108 / 115 | 0～17（18） | 18 運命の赤い糸；19 永遠の愛の誓い | 20 | 21 | 21～26 |
| Naoto / 109 / 116 | 0～16（17） | 17 グラウンドトリッカー；18 ネイルバイティング | 19 | 20 | 20～25 |
| Katou / 110 / 117 | 0～16（17） | 17 マッドハンドブレイク；18 グランドスラム | 19 | 20 | 20～25 |
| Wilhelm / 111 / 118 | 0～13（14） | 14 瀧本流導弾格闘術；15 ミサイルサブマリン | 16 | 17 | 17～22 |
| Motoki / 112 / 119 | 0～13（14） | 14 飛行形態：タイラントクラッシュ；15 竜巻 | 16 | 17 | 17～22 |
| 合计 | **137** | **18** | **9** | **164** | **54** |

九个initializer的日文名均为`イニシャライザ`，但属于九个独立角色/MEK入口，不能只测一个便覆盖九个。

以下7个名称尤其不能遗漏：Tsukuyomi15 `SCRIPT:納刀`→W28、16 `SCRIPT:唐竹`→W29、17 `SCRIPT:切返`→W30；Yuri13 `SCRIPT:バスターブリッジ`→W25；Freja13 `SCRIPT:踏み付け`→W28、14 `SCRIPT:叩き付け`→W29、15 `SCRIPT:スイング`→W30。它们在当前成品均category0、identifier0。Sou自己的SCRIPT过滤规则没有自动应用到这九角；默认装备表测试只禁止把SCRIPT放进默认14槽，不是菜单隐藏规则。本轮不据其名字删行、改flag或先判不可装备。

普通入口中还包含Nagi的盾开始/持続/終了、Naoto的クロー中/収納、Katou的構え中/収納、Wilhelm的履带形态、Motoki的飞行开始/終了。新的自动收盾/收爪/收刀经过同一内部WAZ，只能证明那次内部执行，不能代替对应原MEK入口的外部START/菜单预览。

## 原生菜单与装备规则：可证明到哪里

主要依据均在`src/main/resources/ida-reverse/bsdx/export-for-ai/decompile`：

- `4BEFF0.c:79～112`逐武装枚举，先检查identifier的掩码2。164项全部`identifier & 2 == 0`，且武装号均≤20（九角全部新旧号≤26），没有超153玩家bank问题。identifier值1不等于隐藏；例如部分FC、Katou10等保留1。
- 同函数还按全局配置屏蔽category1/2：FC条件涉及`8750FC/875100 & 8`，initializer涉及`875110 & 8`。因此“所有164在当前UI同时可见”不能只凭MEK保证。
- `4BEB20.c`及`4BC3A0.c`会按当前选中装备槽/CHANGE模式筛类别：12个普通槽只接category0，两个FC类槽接非0类别。当前默认表槽12=category1 FC、槽13=category2 initializer是本包布局约定，**不是引擎强制槽13只能initializer**；旧Freja047/048已经正常UI装备两项FC并分别START，是历史操作例证。
- 对这些Meka104～112，`4BEFF0`中Kou特有的`4BEA30`武装解锁过滤不是同一入口；但模式/类别/全局配置仍需正常UI记录。不能把Kou或Sou的菜单范围规则移植套用。
- 默认14槽只固定每角色6个新增普通、6个原普通、1个FC、1个initializer，共72个原有默认位置；它既不是164项原武装全集，也不是当前私有Save的实际装备。已加载Save可保留其它出装。

因此本页将164项全部保留为“当前资产可枚举、无隐藏位、按适当类别/配置应核实的原入口”。实际菜单可见、可CHANGE装入正确类别槽、正常START与无崩收尾是四个不同证据层。发现某项受正常配置屏蔽，应记录配置与未展示原因，不能偷偷从总目标删掉；若遇SCRIPT/形态入口不能正常结束，保留其真实行为/失败，不自动把它标N/A。

## 当前包原入口证据与缺口

本轮直接检查固定JSON中的原样`gameplay_start`，未将内部WAZ跳转当作新MEK起手：

- `src/test/resources/bhe-runtime-evidence-20261106/naoto20-combo-repeat.json`含meka109/weapon0在tick111574、111994，以及weapon1在tick111622、112042的真实START；报告记录原Jab与原Straight的命中、后继控制和所述闭环。
- `naoto21-straight-repeat.json`另有原1在tick378147、378567的START；`naoto23-22-cancel-and-repeat.json`有原0在tick771205的START，但这一后继没有命中，按本轮落空事实保留。
- 这给Naoto原0、1提供当前包有限训练入口/运行证据，不等于已经为它们完成独立菜单预览全流程，也不等于其它18个原入口通过。20内部到W12、22/23内部到W18不计为原1/7的额外独立START。

| 角色 | 当前8efe可直接归属的原武装运行证据（本轮查阅范围） | 当前原入口待补 |
| --- | --- | --- |
| Tsukuyomi | 未找到可归属当前包的原入口逐项验收记录 | 原19项的独立菜单/运行覆盖仍需建立 |
| Yuri | 同上 | 原15项 |
| Freja | 同上 | 原17项，含两FC与initializer |
| Nagi | 同上；新18空防不能代替原12/15 | 原18项 |
| Misaki | 同上；新21～26不替代各原子手/抓取入口 | 原21项 |
| Naoto | 原0、1的实际外部START及有限训练记录 | 其余原2～19共18项没有本页可签认的独立入口记录；原0/1菜单专项状态仍单列 |
| Katou | 未找到可归属当前包的原入口逐项验收记录 | 原20项 |
| Wilhelm | 同上 | 原17项 |
| Motoki | 同上 | 原17项 |

“未找到”限本轮复查的已归档审计、当前矩阵、运行专项文档与上列固定JSON，不宣称已遍历所有历史原始日志。不能把它写成162项已测失败，也不能把2/164写成整套原菜单无崩通过率；正确状态是**有2项当前直接运行证据，164项独立菜单覆盖矩阵尚未闭合**。

## 老包证据只保留历史身份

以下是已命名历史记录中可定位的原入口；它们可指导当前测试，不能凭主MEK/WAZ相同就自动升级为当前8efe通过，尤其公共弹体/入口条件仍可能变化。

| 角色 | 历史原入口及实际范围 | 来源 |
| --- | --- | --- |
| Tsukuyomi | c266预览0抜刀、11銀鈴、FC13穿心（木桩零伤但结束）；a94c训练8一威→新19→2袈裟 | [旧预览（归档）](../../../src/test/resources/bhe-runtime-evidence-20261030/records/delivery-candidates/BHE_DX_032001_development_20261030_032838/runtime-variants-20261028.md.json)、[月詠训练](tsukuyomi-combo-runtime-20261029.md) |
| Yuri | c266预览1/4；a94c训练1→0、3→4及重复使用，另有后继落空 | [旧预览（归档）](../../../src/test/resources/bhe-runtime-evidence-20261030/records/delivery-candidates/BHE_DX_032001_development_20261030_032838/runtime-variants-20261028.md.json)、[Yuri训练](yuri-combo-runtime-20261029.md)、[重复](yuri-repeat-runtime-20261030.md) |
| Freja | c266预览4及FC12；a94c实际START4/5/10、FC11/12，预算分支与落空/结束各自有限 | [预算](freja-fc-budget-runtime-20261030.md)、[高预算](freja-fc-high-runtime-20261030.md) |
| Nagi | 已命名旧记录主要为新增18木桩解除；不是原12/15通过 | [旧预览（归档）](../../../src/test/resources/bhe-runtime-evidence-20261030/records/delivery-candidates/BHE_DX_032001_development_20261030_032838/runtime-variants-20261028.md.json) |
| Misaki | 已命名旧记录主要为新增21；不是原4～9/原抓取通过 | 同上 |
| Naoto | a94c原0→新20→原1；当前0/1证据应另用上一节 | [旧训练](naoto-combo-runtime-20261029.md) |
| Katou | 196b原10→新20→原6，早取消与完整两击/重复各自记录 | [Katou训练](katou-combo-runtime-20261029.md) |
| Wilhelm | 已命名旧记录主要为新增17；内部四足恢复不覆盖原6～10的独立武装入口 | [旧预览（归档）](../../../src/test/resources/bhe-runtime-evidence-20261030/records/delivery-candidates/BHE_DX_032001_development_20261030_032838/runtime-variants-20261028.md.json) |
| Motoki | a94c原11→新17；原12有实际START但无伤害，不补造成攻击成功；新17自主起飞不覆盖原9/10 | [Motoki训练](motoki-target-combo-runtime-20261029.md) |

本轮没有找到九个initializer逐角色正常START/收尾的已命名运行证据。配置默认14槽及静态回环均不替代这一项。旧预览脚本记过1357请求/1345配对闭界、15个武装键；请求次数不是164个原入口覆盖数，缺少逐角色武装映射/包身份时不得展开凑数。

## 建议的矩阵接入方式（待根执行，不改变已记事实）

在现有54新增效果矩阵旁添加原入口无崩表，键为`包身份 + MekaID + weaponID + category`，枚举本页164项；列至少含日英身份/目标WAZ、正常UI展示与分类槽、实际预览或START、退出/仍驻留原因、异常、子对象/物理恢复观察、证据引用与未覆盖说明。FC和initializer单列，非伤害/持続形态允许按其真实用途验结束或正常退出，不能强制要求每项都对木桩造成伤害。

新武装内部调用的源WAZ、默认装备存在、重编译/二进制回环、日志某时点无异常，以及新副本成功，均不能自动勾原入口。新旧共享同一入口的证据可复用分析，但必须有该原MEK身份的正常起手事实。

数量上，本轮九角色菜单候选为218（164原有＋54新增），再加独立的Sou153即371个角色/武装入口；371只是当前这两部分的索引规模，不代表当前UI全可见、371项已验，也不扩成整个DX所有角色/敌机。每个原入口无崩覆盖与54新招玩法验收、Sou既定项目、存档重载/关卡、图片非fatal审计和最终说明仍各自完成，不能将总目标收缩为“54＋153跑完即可”。
