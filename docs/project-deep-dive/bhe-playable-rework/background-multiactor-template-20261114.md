# 后台多角色模板与真实输入隔离（2026-11-14）

> 后台验证记录，结论限于文中标注的回放和版本。　[当前后台工具](../../../tools/bhe_background_test/README.md) · [隔离与清理](runtime-harness.md) · [实测索引](README.md)

专用工具仍在tools/bhe_background_test，复用原受管session和原生菜单／录像流程。prepare-template现在接受actor104..113、完整14槽和空Replay001..100；非Naoto必须显式给出装备，不把默认109／023／近A0作为其它角色的门槛。装备先保留目标前12槽的首件普通武装作为保护锚，再正常卸装／安装；FC和初始化器不能替代普通锚。保存与回读以请求槽号核实际角色、全部14槽、CPU停止及中性输入，不改写Replay种子。

case47模板未进入标题确认，120秒后失败；case48由用户暂停而STOP，亦未通过。48的只读诊断显示CSelectButtonManager索引80但selected为空，随后进入Config菜单，工具没有发出虚拟标题确认，不能解释成确认被7207忙碌吞掉。原生7A36A0的标题消费者也不走7207。两case已结束并回收，保留原结果，不删锁重启。

根因调查确认了输入隔离缺口：旧工具仅batch清普通edge／held，模板启动会继续接收物理输入；728290还提供原始键盘数组、鼠标按键、滚轮与坐标。现在Replay非active时，在同一普通输入轮询边界将这些私有UI缓冲中性化，虚拟鼠标坐标置于画布之外；不移动系统鼠标、不改鼠标模式、选择器、场景、actor、热量或装备数据。之后合法标题pulse及7207后的正常模板pulse仍由原流程消费；active Replay的原生输入不动。两次回归先后实际失败于模板泄漏普通输入、原始输入未隔离，补齐后21项后台检查通过。

case49用当前052601包实测：正常标题确认80→Hell789→训练14→系统74→选机10，从直人改为Nagi107，再正常装备普通Dash A22／B20／C19、FC16、初始化器17；前九槽均空。保护锚为slot9，已通过非slot0路径；每次安装均读回真实装备数组，没有直接写数组／pending。正常录制155、保存165后，游戏实际写出Replay028.dat，942字节、31帧全中性输入；回读角色107、敌0、地图68、CPU0及全部14槽符合请求。然后正常退出录像167与游戏。

84次Play均静音预检并原生成功，580个前台采样own0，不能冒充连续监测；21条system异常保留为未分类，无AV。external_write_count=0，原Save／base／源EXE-PAC核对未变，owned game和guard退出确认，cleanup_pending=false，28份5805718259字节可重建运行输入已回收。该case不能重新launch；私有Save／正常UI模板保留供后续新case继承。

小文本证据为src/test/resources/bhe-background-evidence-20261114/multiactor-template.json，仅保留必要事件、回读和原始日志身份，不复制游戏、PAC、Save、Replay、截图、dump或编码二进制。准备／启动前仍拒绝覆盖已有Replay，保存后再核CPU；工具不会自动修正CPU种子或解锁配置。

本轮证明多角色／非slot0锚及FC／初始化器正常配装保存可行，不证明这些武装已出招、有实际效果或形成连段。其余角色模板、54新增、Sou153、164原入口及关卡／近原效果的完整验收继续，runtimeValidated=false。batch慢墙钟预算的独立修复与Nagi22近远实测见nagi22-background-ground-20261114.md；完整21+42+30+75=168项离线检查亦已通过，随后原始鼠标隔离改动补跑21项及case49实机。

随后case51把私有物理轮询隔离扩到active Replay期间；4C2600在轮询之后正常写录像输入，实际600／1200帧完整消费和出招已验证。当前工具行为与新包减热实测见sou-coolgain-victim-runtime-20261114.md，勿把本页较早的inactive限制继续套用。
