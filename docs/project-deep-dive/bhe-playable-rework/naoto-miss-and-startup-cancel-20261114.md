# 直人一二拳落空与直拳起手取消（2026-11-14）

> 海東直翔的输入、受击和连段记录。　[动作清单](naoto-six-runtime-20261106.md) · [同批实现](mnk-six-variants-implementation-20261030.md) · [当前配装](玩家指南.md)

case44使用052601构建，一次启动顺序加载Replay026／027。两份均来自case39正常UI保存的Replay023，只替换普通输入；角色109、敌0、地图68、CPU停止，装备近A0／普通Dash B20／C1。EXE与PAC身份沿用当前构建，不重打包，也不操作系统鼠标键盘。

Replay026先向上移动0..59帧，再于90..93按B。实际START20在frame90，整轮没有敌伤害或受击反应；frame128仍以W31／clock37自然结束，没有误跳第二拳。单独零伤不足以证明没有误派生，本结论同时依据实际执行图与释放事件。360帧末双方待机、控制0、弹体／脚本0、热量0。

Replay027在30..33按C、34..37按D。frame30实际START1；frame34进入原生6206E0时，W12／clock3、普通门与D门均1，SD预算4。该函数原样执行后，active从1变为−1、D门归0、预算变3，前后位置不变；整轮无伤害。这证明起手专用取消成立，不冒认为本次已经进入有位移的state3搜索冲刺。360帧末同样自然闭合。

被动观察器为6206E0增加entry／leave成对记录，保存本次玩家指针和cancelSeq，不依赖原生调用后可能被覆盖的ECX，不读取或改写返回值。只观察当前玩家和fresh Replay输入；最终输入帧active已经清0时仍可记录，须在原frame完成后才能封存。读取失败会使本轮证据无效，不伪造取消结果或修改游戏状态。

本轮复核166项离线检查通过，包含19项后台计划／正常UI策略、42项runtime observer、30项条件观察器及75项隔离生命周期检查。case44实际日志与小证据中的state／events SHA逐一核实一致，两个round各12条事件、各360个输入帧且valid=true。28次Play均预检静音并原生成功，1091个前台采样own0；21条未分类system异常保留，无AV。正常167退出后exit0，game／guard退出确认，external_write_count=0，原Save／base／源EXE-PAC核对未变，5805718259字节运行输入已回收。

固定小文本证据为`src/test/resources/bhe-runtime-evidence-20261114/naoto-miss-startup-cancel.json`，11604字节，不包含游戏、PAC、存档、Replay、图片、dump或编码二进制副本。原始事件仍在仓库target，仅固定必要结果与来源身份。

此结论仅关闭所测一二拳远距落空不派生、原直拳命中前专用D取消和两轮自然收尾。护甲来袭的独立收益、实际搜索冲刺位移、空中、其它体型及其余角色／Sou完整范围仍未完成；整包runtimeValidated=false。
