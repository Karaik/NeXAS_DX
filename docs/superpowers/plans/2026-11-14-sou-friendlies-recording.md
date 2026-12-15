# 蒼共斗减热验收实施计划

> 蒼的历史实机实施计划。　[共斗语音复核](../../project-deep-dive/bhe-playable-rework/hell-friendlies-voice-crash-20261114.md) · [受击者实测](../../project-deep-dive/bhe-playable-rework/sou-coolgain-victim-runtime-20261114.md) · [后台测试入口](../../../tools/bhe_background_test/README.md)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. 根任务审查、实机和中文提交；子代理仅按文件所有权实现与离线检查。

**Goal:** 在原版Hell554中通过正常菜单与普通按键，让游戏生成真实友军，记录实际输入、友军身份和减热调用，并正常保存原生HellReplay。

**Architecture:** 扩展现有后台测试入口，菜单／按键代码放在专用目录的hell.js，继续复用native.js的静音、输入隔离、正常UI和主线程命令队列。观察器只读取4C2820的实际录制输入，为621780事件提供同帧来源；不改变游戏种子、actor、team、位置、热量、门或录制数据。

**Tech Stack:** 现有Python／Node离线测试、Frida x86观察、原生Hell菜单／脚本／Movie录制器。

**Spec:** 活动目标第1／2／6／8／12／13条；已核原生路径见本计划事实节，已验证自身回热见docs/project-deep-dive/bhe-playable-rework/sou-coolgain-victim-runtime-20261114.md。

## 全局约束

- 所有写删仅在D:\Code\NeXAS_DX，UTF-8无BOM＋CRLF；Python使用-B，TEMP／TMP／TMPDIR在target/bhe-tmp。
- 直接develop，中文提交，不push、不新分支／工作树；七项旧WIP、原存档／源输入和手验case24保留。
- 游戏后台静音；不调用系统鼠标键盘，不把前台交给游戏。只启动新受管case，结束确认game／guard退出并自动回收一致输入。
- Hell554原生553负责部署；不能改team／坐标／seed或伪装训练录像头。
- HellReplay头100/3852，训练头104/3852；Hell高字节876F44由游戏记录，工具只读验证，普通输入生成器仍拒绝生成Hell录像。
- 本任务仅验证该场景，不代替54新增、Sou153、164原入口或其它原效果差异。

## 已核事实

- 789进入Hell设置；3／32是正常出击，14／43是训练，不能混用。
- CSelectHellStage扫描668..675，button+1B8是真实row、+1C0为解锁ID；row6对应157，正常453B30结果0才直接开始，1购买、2锁定，不能绕过。
- 接受后CA7538=6、CA7540=16；16为rank，不是脚本文件号554。原Hell554 entry1002用map39，玩家slot0/team1/meka−1，友军slot1..5/team1/meka27,29,4,29,27，敌slot6/team2/meka0。
- 不同CMeka指针及slot+1590／team+1594／unit(+158)+2C是实机身份依据；原生机体链86CE58／86CE6C须按实际容器解析。
- Hell自动录制链为entry6→2BF→6FF350→446140(1)→4C2930。5FA990使用固定对象86F700，通过4C2820记录或4C2600播放；record+159C、play+159D、counter+15A0。
- 战后插件305允许且结果有效时，kind13询问保存；普通Yes后menu8000，按8776E8页首选空HellReplay槽，再kind0确认，44F5D0写文件。正常加载15／44、menu10000、kind1确认、44B450恢复stage；seed[666]为stage row。

## Task 1：原生Hell录制输入的被动来源

**Files:** tools/bhe_runtime_observer.py；tools/test_bhe_runtime_observer.py。不改session／UI代码。

**Interface:** 新精确已知image＋combat中增加4C2820入口／返回观察；原训练和Playback合同保持。仅实际Hell自动录制且当前玩家Sou113时，输出combat_record_input，包含inputSource=hell_recording、recordingEpoch、stageRow／stageRank、实际player指针、counterBefore／counterAfter、32位原始edge／held、tick。后续combat_heat带相同来源信息，旧Replay来源仍可区分。

- [ ] 先读4C2820实际机器码／调用约定，写RED测试：真实native counter应增1，保留高字节，重复／丢counter／换actor／读取或发送失败不能形成有效来源。
- [ ] 最小实现记录：entry仅读本次ECX和实参，leave核真实counter并建立本帧来源，不能自行递增counter或写原录制向量。首次eligible counter若不为0，应明确记录缺少前缀而非造0。
- [ ] heat使用同一实际录制帧来源；读入时钟必须fresh，CMeka身份及原event匹配仍保留，原生返回不读不改；录制结束后不沿用缓存污染菜单或下一局。
- [ ] 重跑原53项＋新增行为测试，确认旧image和其它角色不新增记录；不运行游戏或Maven，由root审后提交。

参考伪码明确数据边界：

```python
before = native_counter()
edge, held = read_native_record_arguments()
# original 4C2820 runs unchanged
after = native_counter()
assert after == before + 1
emit_actual_input(before, after, edge, held, current_tick)
```

## Task 2：正常Hell共斗菜单、普通输入及保存

**Files:** tools/bhe_background_test/controller.py、run.py、native.js；新增同目录hell.js、test_hell.py。若必须读Hell文件，可局部扩展tools/bhe_replay_input_fixture.py及其对应测试；session仅允许为该mode选择HellReplay前缀的最小路径改动和必要回归，不重构隔离器。

**Interface:** make_hell_plan(save_root, replay_slot=3)产生mode=hell_friendlies计划，固定本任务场景row6/rank16及期望Sou113／14槽Dash133,0,2；save_slot须实际为空。prepare-hell沿原prepare_case复制一份受管输入，run仍使用原launch_case。script_for_case验证私有Save内实际HellReplay路径，条件加载hell.js；其它mode继续原流程。

- [ ] 写RED：空槽保护／header100只读解析／不改seed和高字节／真实row字段定位／不能把训练14当正常出击／同counter重复轮询不能丢普通edge。
- [ ] 复用标题789和UIready合同，正常3／32进入选关，按真实row字段寻找6并普通A；锁定或购买条件记录真实状态，禁止写解锁标志。
- [ ] 验实际stage6/rank16及不同指针的7台CMeka、slot／team／meka。只在真实record状态和可操作战斗中发普通方向／B／A／C；在同一native counter内缓存edge／held，等待游戏自然递增。
- [x] 为测试接触友军，方向只根据实际同team存活友军位置产生普通按键；不写位置或目标字段。case55使用原B30..33/A90..134/C150..153周期，来源匹配友军均已热0。下一轮首个600相对帧仅0..23接近、30..74普通A蓄力133，余时中立，避免先B暖场错过友军自然热窗；600后恢复原周期，后续普通射击帮助正常结束。所有实际输入最终以4C2820或游戏保存文件为准，不以计划代替执行证据；新开局须另行实机，不能追认55。
- [ ] 关卡正常结束后，只处理预期kind13保存询问、正确Hell保存菜单和kind0确认；不覆盖已有文件。不出现正常保存条件则明确失败，保留局部证据，按原受管生命周期退出。
- [ ] validate_hell_record(path, plan)只读检查100/3852、三块结构、实际player及stage[666]、装备／输入帧；Hell高字节原样保留。普通训练生成器不支持改写Hell输入。
- [ ] 离线检查通过后交root；不得启动游戏、运行Maven、操作Git或改七项WIP。

普通输入边界示意：

```javascript
// Only UI polling buffers are written, before the original recorder.
const counter = readNativeRecordingCounter();
const masks = masksCachedForCounter(counter, liveActors);
uiHeld.writeU32(masks.held);
uiEdge.writeU32(masks.edge);
// Native 5FA990 adds its Hell flags and 4C2820 records the actual pair.
```

## Task 3：root集成与实机

- [ ] 审查双方差异／接口，串行跑必要Python／Node回归；不能以修改“成功”常量让错误场景通过。
- [ ] 新case52从已终态case51继承当前121809 EXE/PAC和私有Save；先核空HellReplay003和无其它活动game／guard，不重用旧case或删锁。
- [ ] 正常UI进Hell554，实读slot/team与原生Record事件后再核同一冷却source下不同合法CMeka的调用；自身不能冒认友军，调用次数不能当实体数。
- [ ] 若关卡／友军／保存／来源验证失败，保留失败、只修已证实根因，不改actor／seed或恢复root激活脉冲，不切回抢前台。
- [ ] 对实际保存HellReplay逐条核观测到的输入span，包括高字节；是否覆盖全片按实际startCounter和帧数说明。固定小文本证据、更新当前检查点／说明书，中文提交，不push。尚未完成的全局目标保持active。
