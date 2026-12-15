# Nagi22：条件求值根因及最后Hit帧修复（2026-11-13）

> 凪的动作与命中条件记录。　[验证范围](nagi-runtime-scope-20261106.md) · [同批实现](nwm-six-variants-implementation-20261030.md) · [当前配装](玩家指南.md)

旧包故障已在函数入口/返回现场确认；源码已将确认窗8..9改为7..7，单测和回环通过。本页保存11/13根因现场及当时待验计划；11/14当前包已另行完成近距与远距后台复验，见[当前包近远对照](nagi22-background-ground-20261114.md)。其它条件和整包验收仍未完成。

## 正常UI模板和新包隔离启动

case22复用11/12新包（EXE1ac677、PAC3d165），五PNF私有重定向80次全部成功、external_write_count0、guard_violations空，正常进入主菜单→地狱→训练。root正常UI选择Nagi107，先将盾打22装普通冲刺A，再移除原唯一近距武装；正常保存空槽Replay001，935B、SHA25620e0dc765e1952350b8fb5f8382ca67617c3fe6b29d90ae761947a1611ecc3a7。

回读seed9=[2397876,107,0,68,0,1,0,100,786442]，玩家107/敌0/地图68/行为停止0，14装备槽仅index9=22，其余−1。原模板5095帧全部普通输入为0。只替换输入块生成Replay002（600f、A[30,34)）与004（800f、left[0,200)、A[250,254)），正常LOAD/PLAY。完整头和前两编码块保留，prefix SHA256 baf82821b993d59228ad9fd18b05b70517dcbc386b65699e9cfcf3f8a9cffa93，不改seed、actor、位置、热量、控制门或返回值。

## 近距与远距同轮证据

近距成功条件捕获epoch55070..55670：native frame50/tick55120实际伤300，frame68/tick55138再伤90，frame104自然释放内部W30。tick55130/counter61，W33P3clock8，当前Hit的slot41索引−1；66B0F0入出均no_current、共享cacheValue/cacheMaximum=0/0且返回2，66B480后继比较也返回2。它没有当前Hit，因此不能写“当前Hit剩余次数为0”。更早近距RPM45937..46537作为独立回放保留，不拼成此轮条件采样。

远距成功条件与RPM同属epoch77850..78650：native frame250/tick78100唯一START/USE22；epoch内无native damage或reaction，769个接受RPM样本目标HP全为6000。counter275/tick78124仍W33P3clock8；下一counter276/tick78125已经W30P0clock0。同tick的条件探针先看到W33P3clock8、slot41索引−1/no_current、cache0/0不变，66B0F0与66B480均返回2；随后实际误派生。native frame300/tick78150以W30P0clock24释放，frame330 RESET。故障是Hit窗外查询未更新共享缓存，旧0仍满足剩余数等零比较，不能因远距W30没有造成伤害判为命中确认正确。

两份成功探针均三个hook各1完整pair、11条消息到达、drop/error/pending均0，epoch/终点匹配且封存。history各次只保留64条，近距此前截去374/375条、远距858/859条；最终环形累计淘汰数2168/1616不等于输出溢出，也不证明追溯了全部cache写入。远距RPM缺32个counter、35次拒读均保留；700..800尾仅98接受行，不称连续101行完整稳定尾。

## 修复与验证

原生789910先更新对象再统一碰撞：clock6更新推进到7并激活Hit7，碰撞可消耗次数；下一轮先执行Change7，再推进8和撤销Hit。Hitstop路径同时冻结Change和clock推进。原版Kou121 P1的Hit3..7/确认7..7亦为先例。Astra只读审查已核完整顺序；实际新包仍需证明此窗口。

NagiAdditionalVariants仅把确认改为7..7；条件/对象/NOT/内部上斩目标/Hit4..7/门及24帧W18出口保留。不是累计HITCOUNT>0，不用跨普通START不清零的WAZAHITCOUNT替代。未命中预期7帧查询remaining/cache=1，比较失败，24帧收盾；命中预期当前Hit存在且remaining/cache=0，再派生上斩。两项预期均待新包实测，首次接触恰在Hit7还须单独验证。

回归先RED：NagiSixVariantsTest#newVariantsHaveLiteralTimingConditionalFollowupsAndFiniteRecovery要求7..7，旧实现实际0条；再改实现并运行完整NagiSixVariantsTest，9项通过/0失败/0错误，含生成→重读→字节回环后的行为断言。新增唯一Hit、恰两条Change及确认整个区间等于Hit末帧断言。独立代码审查无blocker。当前设计文档改正旧“8..9/HITCOUNT>0”，历史失败文档保持原样。

观察器第一次近距及第一次远距均明确失败，未舍弃；远距详细错误确认原生LOAD可先active1/counter0但player仍0。Python修为等待player非0再arm，保留严格起点/epoch/终点规则；相应反例先RED后GREEN，新旧观察器合65项通过。诊断错误现在保留请求与实际tick/counter/player，方便区分起点变化。

## 正常退出和保留范围

root正常UI退出并确认，case22 exited/exit0/failure null，进程及guard退出确认，cleanup_pending=false。原Save/base/封存输入和五PNF runtime前后核对未变；原Drs运行前后亦未变，仅按各审计范围报告。28份5805717326B仍可重建的输入副本自动回收，Save/Replay/采样/日志保留。全会话85条unclassified_observed_exception原始对象保存在证据内，exit0不等于零异常，也未自行判为无害。

小型文本nagi22-condition-root-cause.json为147970B，SHA2561d1e5f02e7cabf4d56f05db34c382817f443a4a05d445e3455245fde1a70e1d0；保留12个原样条件调用、对应epoch原生对象、远距关键RPM与缺样/拒读、85个异常及来源身份。原始约5.5MB采样仍只在target，不提交二进制或大原始采样。下一步从正常退出后的case22私有Save作seed，仅构建一次修复包，重验近距、远距、最后Hit帧接触，再扩取消/再用/连段。完整九角色/Sou153/原164候选/关卡/说明书目标不缩减，runtimeValidated及终态验收仍false。
