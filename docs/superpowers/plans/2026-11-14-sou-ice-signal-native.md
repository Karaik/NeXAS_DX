# 蒼冰片原父信号适配实施计划

> 蒼的历史实机实施计划。　[共斗语音复核](../../project-deep-dive/bhe-playable-rework/hell-friendlies-voice-crash-20261114.md) · [受击者实测](../../project-deep-dive/bhe-playable-rework/sou-coolgain-victim-runtime-20261114.md) · [后台测试入口](../../../tools/bhe_background_test/README.md)

2026-11-25 更新：冰片阶段信号已采用私有 WAZ 的有符号预算实现。下方保留 11 月 14 日的 EXE 候选方案作为调查历史。[现行实现与验证范围](../../project-deep-dive/bhe-playable-rework/cool-gain-ice-channel-review-20261114.md)

> **For agentic workers:** 按 superpowers:subagent-driven-development 分配实现与独立审查，root串行Maven、构建、实机和中文提交；已授权的完整目标持续执行，不另建分支／工作树。

**Goal:** 让当前Cool Gain私有冰片P5／P6精确响应原父第4通道的1／2，修复晚到漏报及错过P1误报，保留其它条件原逻辑。

**Architecture:** 资源变化仍在Sou现有Customizer中完成；SouGraftPipeline在共享流程返回、runner生成receipt之前，仅对本轮输出EXE追加一节RX并回读。共用ExePatchSite、verifier和主流水线接口保持原样。

**Tech Stack:** 现有Java ByteBuffer／Files、JUnit真实资源回环、Python PE／Capstone／Unicorn；不增加构建依赖。

**Spec:** `docs/project-deep-dive/bhe-playable-rework/cool-gain-ice-channel-review-20261114.md`；活动目标1／2／6／12／13。该文的DX提交／冻结／suffix与来源布局已经独立复核，实机仍未完成。

## 全局约束

- 写删只在D:\Code\NeXAS_DX，UTF8无BOM＋CRLF；测试临时目录、缓存、日志均限仓库target，Python -B。
- develop中文提交、不push、不建分支／worktree；保留七项旧WIP及旧untracked，不git add .。
- 不改已COMPLETE构建、旧case、原EXE或原游戏；后台静音，不抢前台／鼠标／键盘。不上传二进制或编码副本。
- 资源伤害、热量和帧数允许正常调整；只验证此适配实际依赖的图结构、引用、类型和原生ABI，不锁整图或旧时间表。
- 原Cool Gain130B减热stub、20B语音stub及现有原生异常链保留。不能借碎片小洞、未知字段或原scalar冒充独立通道。

## Task 1：资源绑定与可执行反例

**Files:** 修改`SouCoolGainReturnProtocolTest.java`；新增同包`SouCoolGainIceSignalExePatchTest.java`。必要的真实输入fixture复用只放测试侧。

**Interface:** 同包`SouCoolGainReturnProtocolFixer.IceSignalBinding`为四个动态整数`bodyGroup/bodySkill/iceGroup/iceSkill`；`bindIceSignal(FollowupMekaContext)`只读解析。新叶子类提供`patchImage(byte[], IceSignalBinding)`，返回新数组，不修改入参。

- [ ] 先在既有fixture写资源行为反例：P5、P6 signal均需`typeList=[2,8,7]`、空参数、self `[0,0]`且非否定；NULL-first顺序、目标入口、源事件时序保留。原代码P6仍是scalar，应得到实际断言失败。
- [ ] 新native测试先定义上述API；仅为编译增加返回输入副本的最小identity实现，再让root串行执行真实66B230。identity是RED阶段，不接入生产调用链或提交为完成。
- [ ] 首个真实语义RED：P5父entry1／snapshot1应返回2；P5父entry2／snapshot0应返回0；P6只有父entry2返回2。原函数会错，不能用缺类／脚本参数错误冒充RED。
- [ ] 非目标反例逐个与未适配原函数比较：owner／selected／条件指针不匹配、NULL-first条件、WorkList回指错误、非单条件、错误ICE/BODY G/S、entry/block不一致、非P5/P6、父type非1、anchor非NULL。NULL selected原返回3、NULL parent原返回2；case0..9与原父状态后置规则保持。
- [ ] 对实际执行核ESP、EBX／EBP／ESI／EDI及非栈内存不变；snapshot、scalar、时钟变化不能改变命中语义。binding用两组不同测试G/S复验，不硬编码生产尾号。

## Task 2：Sou局部资源与RX适配

**Files:** 修改`SouCoolGainReturnProtocolFixer.java`、`SouCustomizer.java`、`SouGraftPipeline.java`；新增`sou/SouCoolGainIceSignalExePatch.java`。不得改共享patch架构。

**Interfaces:** 叶子类另提供`validateBeforeWrite(FollowupMekaContext)`与`apply(SouGraftRequest, SouGraftResult)`。前者在Customizer现有`createExePatchSites`入口校验binding和`request.resolveTargetExePath()`，后者从最终result重建只读context，在wrapper返回前写本轮`plan.outputExePath`。singleton上不缓存binding。

- [ ] 将P5、P6 signal统一送原case7；NULL条件仍第一，signal第二；保留原目标与帧值。绑定检查只覆盖已核的BODY三entry／ICE八entry、type1出生、无anchor接口和当前两条signal条件；合法伤害／热／帧调参可继续处理，旧snapshot/scalar安装不能静默冒充新协议。
- [ ] 替换VA66B37B／file26A77B的`3B91E0150000`为`E9 rel32 90`。新stub先PUSHAD；ctx=`[86CDFC]`，要求`ctx+50==ctx+54==ECX`，ICE动态G/S、type1，entry/block同为5或6。parent=`[ECX+14AC]`，要求BODY动态G/S、type1、anchorNULL及entry/block符合0..2已核suffix。
- [ ] 来源链严格匹配：WorkList=`ECX+1444`，owner回指`+40`、slot`+38==71`，begin/end在`+0C/+10`且两个Work；第二Work的`+8`回指该list，`+4`指source Change，Change`+8`指条件组，组`+10/+14`只一个条件，取出的条件指针等于ctx`+4C`。指针非NULL，signal否定字段`+68==0`。
- [ ] 命中时仅按P5父entry==1／P6父entry==2产生2或0，改PUSHAD保存区EAX后POPAD，直达66B437 epilogue；不能把false送回66B3F2。未命中POPAD，重放原CMP，回66B381。代码含注释说明ABI及每个绑定立即数用途，不引入通用汇编框架。
- [ ] 从实际PE头计算`.souice` RX节，属性60000020；本基线核对值header2C8/raw492600/RVA8E1000/VA CE1000，对齐200／1000。更新NumberOfSections、SizeOfCode、SizeOfImage；拒绝实际影响安全写出的错误头、空间不足、重叠／溢出、未知overlay／签名、错hook或同名异内容节。
- [ ] 新镜像在内存完成并由PE重新映射验证；同绑定重复应用应字节幂等。源不改，输出不得等于或硬链接source／request输入；使用本轮输出目录内临时文件，回读后原子替换。原五节与两个stub在允许的header／hook之外逐字节保全。
- [ ] 共享流程早退、无EXE结果时沿原返回合同。正常wrapper中使用以下顺序；plan.targetOffsets／notes记录header、hook、append raw/RVA/长度、binding、stub hash及新装／已装状态，不能声称已保存被公共PatchExeStep丢弃的audit对象。

```java
SouGraftResult result = followupGraftPipeline.execute(request, SouGraftResult::new, SouCustomizer.INSTANCE);
SouCoolGainIceSignalExePatch.apply(request, result);
return result;
```

## Task 3：串行验证与新包

- [ ] root跑`tools/Invoke-BheChecks.ps1 -Test 'SouCoolGainReturnProtocolTest,SouCoolGainIceSignalExePatchTest,ExePatchProfileTest'`，确认Task1的真实RED变GREEN；再跑受影响的Sou三体／回收回归，失败才扩查。
- [ ] 独立审查目标与非目标路径、PE映射、前缀保全、文件发布和动态binding；修复审查中的实质问题，固定中文源码提交。
- [ ] 在没有活动消费者时正式构建：`tools/Invoke-BheChecks.ps1 -Test 'TestBheByJinkiRunner#testRunNineCharacterRework' -BuildRoot target/bhe-combat-builds`。不得再从默认根误排case24的旧包退休。
- [ ] 核真实新EXE／PAC／source身份及receipt／inventory，登记实际新image后才启动新case；不改旧COMPLETE包或用预期hash冒充构建结果。
- [ ] 新受管case用正常UI／Replay验证冰片晚到P5、错过P1、P6、父NULL与自然回收。必要观测仅读真实条件owner／selected／parent entry／结果及对象生命周期，不写actor／阶段／seed／门造通过；没有实际触发的分支仍开放。
- [ ] 小文本证据与说明书／检查点同步，只按实际范围标记通过；54新增／Sou153／164原入口及其它保真差异保持完整目标。
