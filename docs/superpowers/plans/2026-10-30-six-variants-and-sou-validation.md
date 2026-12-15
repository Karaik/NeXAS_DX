# 九角色各六追加武装与Sou列出技能验收

> 历史实施计划。以下任务、包名和路径用于追溯当时的实现。　[阶段账本](../../project-deep-dive/bhe-playable-rework/progress.md) · [后续测试](../../project-deep-dive/bhe-playable-rework/README.md) · [现行玩法](../../project-deep-dive/bhe-playable-rework/玩家指南.md)

> **For agentic workers:** 复用既有SDD和角色定制流程；root把控设计、编辑权、串行Maven／整链／UI／CDB及中文提交。直接develop，不建分支／工作树，不push。

> **2026-11-06当前约束与状态：** 目标已恢复active，允许仓库内构建、测试和实机验收；构建、运行及临时产物只写本仓库`target`，仓库外不写删，不上传二进制。正式源码、工具、文档和固定文本证据仍放既定`src`／`tools`／`docs`位置。最新193350构建已成功，PAC8efe…保留九角色54招，并加入Sou冷却、冲刺及资源修复；旧123342退役阶段exit1不改写。case12已证133主动减热、正常取消、同场复用和采样回收，正常exit0；受击中断等仍待验，旧包菜单结果不跨包累加。当前恢复点见[实施账本末尾](../../project-deep-dive/bhe-playable-rework/progress.md)、[当前验收矩阵](../../project-deep-dive/bhe-playable-rework/acceptance-matrix-20261106.md)及[冷却实测](../../project-deep-dive/bhe-playable-rework/cool-gain-heat-20261105.md)。
>
> 下列032001／131244／原7项计数及未勾选清单保留2026-10-30的计划起点，不表示当前只有7项追加、仍使用那些运行包或目标仍暂停；54招设计与验收条件保持原计划。

**Goal:** 按用户2026-10-30新增第8至10项，在原七项目标之上完成九角色每人至少六个有独立用途、可装备且能连段的追加武装，并验证Sou已列菜单技能不因选装／使用而闪退；每批成果提交、记录并固定独立产物。

**Architecture:** 保持JINKI V2→Tsukuyomi→Followup、既有DTO、Customizer、CharacterWeaponVariants.append、Import／Pack。新增内容在角色专属扩展点与私有WAZ执行图内，不建立新脚本语言或重写流水线。

**Tech Stack:** Java17、Maven／JUnit5、既有二进制读写与PAC验证、原生训练Replay、Windows正常UI及只读软件断点。

**Spec:** 本对话更新后的用户十项目标；原2026-10-26计划仍适用，下面是追加范围和验收口径。

## 数量和身份

- [ ] 从最新完整构建032001重解析每角色武装、私有WAZ、菜单和Material，固定当前计数与有效玩家0..152余量。
- [ ] 九个角色分别至少六个独立可装备追加武装；原招保留。initializer、私有router／execution内部阶段、只改原武装参数不计入六个。
- [ ] 现有追加初步为月詠19、Nagi18、Misaki21、Naoto20、Katou20、Wilhelm17、Motoki17各一；Yuri／Freja零，共7。目标至少54，至少还须47；最终以真实字节盘点为准。
- [ ] 每招有明确角色用途、日文名／简介、具名前技及后继或终结收尾、可解释取消／命中／目标状态条件。不能用六个仅换名字的副本凑数。

## 设计与实现批次

- [ ] 月詠／Yuri／Freja：围绕拔纳刀、机动近战／射击、热预算收益设计；读取具体供体与取消事件，不照搬BHE编号。
- [ ] Misaki／Naoto／Katou：围绕召唤／抓取、轻拳确认／隐藏臂、架势／短打循环设计；子弹Hit标志不能冒认父体门。
- [ ] Nagi／Wilhelm／Motoki：围绕防反／盾、四足／履带炮击、离陆／空袭／落地设计；普通、取消和受击中断都要收尾。
- [ ] root逐组审设计，确认供体签名／Material并集、独立副本与0..152边界后分配实现；子代理不得自行提交、运行Maven或控制游戏。
- [ ] 每批真实失败回归与必要既有回归由root串行执行；结构或编码通过不替代游戏。无行为变动的小文案不写镜像测试。
- [ ] 通过受控入口完整构建到本仓库`target/bhe-playable-builds`，试跑仅在`target/bhe-playable-runtime`；核源不变、最终MEK／WAZ／Material／GRP引用及PAC解包一致，固定receipt和SHA。旧受管副本仅按所有权、哈希和活动消费者规则清理，保留必要失败文本证据，不向C盘另建构建目录。

## 实际运行与Sou

- [ ] 当前case07仍131244；032001只改三处说明且未新实机，不能按latest误认运行包。画面恢复后先保存既有Yuri039两轮成果。
- [ ] 每个新增武装至少一条真实跨武装连接，记录普通输入、真实START／Hit／目标恢复边界、热量／弹体／状态及自然收尾。稳定短连、终结收尾和正常再起分别证明。
- [ ] 每角色覆盖修改武装命中／落空、普通／SD取消、受击中断及典型距离／体型／高度，实际加载和关卡推进仍为原硬门。
- [ ] Sou最终已列菜单逐项清单，按有效0..152实际存在项执行预览、选装／训练出招和结束；不以隐藏其它高号替代已列项验收。出现异常先冻结武装／输入／包身份与原生栈，再修确证原因。
- [ ] 缺图只记unresolvedImageReferences；不造假图、不吞CRT、不用强写actor／位置／门取得通过。

## 固定成果

- [ ] 每批完成后明确路径暂存、中文commit，不push；原Clarias六文件53行WIP和其它原未跟踪成果保持。
- [ ] 更新中文说明书、数量／运行矩阵、产物receipt和可恢复交付目录；未验项目明确标未验，最终runtimeValidated只能在完整证据满足后改变。
- [ ] 保留全部源资源、存档、case、Replay、失败记录和旧交付；所有文本UTF-8无BOM／CRLF，游戏日文严格CP932往返。
