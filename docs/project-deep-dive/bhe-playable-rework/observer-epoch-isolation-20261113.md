# 条件观察器回放隔离修复（2026-11-13）

> 后台验证记录，结论限于文中标注的回放和版本。　[当前后台工具](../../../tools/bhe_background_test/README.md) · [隔离与清理](runtime-harness.md) · [实测索引](README.md)

目标已恢复active。本次修复观察器自身的证据隔离，不改技能图、EXE或封包；Nagi22仍为FAILED_BASELINE，不能把工具测试通过写成技能通过。

## 已修复及验证

312a2177d保留的第18项旧回放反例本轮重新复现：未arm时仍输出6个调用，期望0。修复后JS默认不采集，Python确认fresh active1/counter<=5后单次arm并核player；arm现场固定tick/counter/player，不允许覆盖或重置epoch。前史、成对计数及调用ID只属于该轮。entry/leave/最终封存校验单调、player及固定tick-counter锚，任何失败永久失效；不得通过滚动锚吸收漂移。

单调性本身不能拒绝“下一回放counter已追平”；本轮另复现此反例为RED，再加固定锚修复。默认1x下，4C2600.c:44–45先推进输入和counter，52–54清末帧active；6FDD00.c:129/132先模拟后推进global tick，故固定锚允许±1。真实Nagi近601行无offset异常，远801行仅终点800与799同tick/offset−1。789910.c:189–205另有半速、2x/4x，本工具明确只接受默认1x；其他速度不得伪称通过。

Python取得终点后立即seal：终点须符合固定锚及此前单调性，live counter/player/active0必须相符，liveTick相对终点仅允许0–5tick封存延迟。seal后停止采集，避免STOP后global tick继续增长污染结果。finalize必须核同epoch、seal、Python终点精确相符、真实目标三hook完整成对、无pending/错误/溢出/消息缺失。entry/leave跨回放、计数追平、累计漂移及失效后复活不能成功。该限制不是对游戏状态的写入。

最终命令：在tools目录执行 `python -B -m unittest test_bhe_condition_observer test_bhe_runtime_observer`，退出0，30项新观察器与35项旧观察器合计65项通过。独立只读代码复核未发现剩余blocker，未运行游戏或构建。只保留小型JSON证据observer-epoch-offline.json，不提交二进制、录像或采样。

## CPU核对与接续

按用户询问回源核对：Katou单招/连段/D取消/空挥/再用及Nagi22近远基线均停止靶action0；Naoto CPU3用于实际来袭中断和恢复。未找到近期这三角记录误开CPU的确证。持续追击确实再次打断Naoto第二次起手，这些窗口不能证明普通自然收尾；普通测试继续CPU关闭，受击/反击/反射再单列实际来袭条件。

暂停检查点作为历史保留。本次尚未启动case20、附加Frida或重新播放；prepared目录保留，不再prepare第二份。下一步复用target/bhe-playable-runtime/nine-nagi-condition-20261113-20，正常UI重建Nagi107/Kou0/map68/停止/仅普通DashA22模板，以新观察器核近远求值现场后才决定技能图修复。九角色、Sou153、原164候选、连段、关卡重载、日文说明与中文手册等完整目标不缩减，runtimeValidated与终态验收仍false。7个无关tracked WIP hash保持不变，develop提交，不push。
