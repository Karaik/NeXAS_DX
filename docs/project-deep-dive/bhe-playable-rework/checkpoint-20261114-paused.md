# 2026-11-14 用户暂停：凪复用、FC与冰片适配

> 交接记录中的状态和操作约束对应当时的工作会话。　[下一次交接](checkpoint-20261125-active.md) · [实施账本](progress.md) · [当前入口与证据](README.md)

目标已由用户设为paused。本次停止时游戏、guard、Maven均已退出，Astra实现agent已中断；不得自行继续运行或构建。完整目标及此前结果仍见checkpoint-20261114-active.md，不缩减54新增／Sou153／164原入口及保真范围。

## 已确认并保留

- 先前已提交HEAD为3af4063d4，使用develop，无push。当前真实复验包仍为target/bhe-playable-builds/run_20261114_170006_377_beea1fda，EXE bc7e33c9…／PAC dd8f7418…；未另构建RX修复包。
- FC预算只读观测已完成：observer actor与后台initial/naturalEnd增加fcRaw（actor+1934），不改任何状态。两项root行为检查通过；实现agent分别跑observer72及后台51通过，现有0x1940可读范围已覆盖，无新增hook。真实case58/59初态均20000，原UI模板Seed[5]=1启用原生回复；不能以Seed[8]的48冒充现场预算。
- case58两份900/600帧Replay已正常封存、退出。首份22→20实际START30/90、360/420，两轮各726，期间只有320..325普通right接近；第二份B30..329长按，只有一次START20，三次命中30/27/24合81，自然结束。当前原始state/events/Replay均在58私有目录，尚未整理新小文本归档或更新说明书。
- case59原FC16实际START30，11次命中合764并自然收尾；原init17实际START30、USE时fcRaw10000、80帧释放，初态20000。它只证明idle入口与收尾，不能替代“已用武装恢复”的功能验收。
- case60为初始化器实际作用对照：Replay35普通A30/B90/B130；Replay36只额外加B+C110..113，均900帧。游戏及guard已正常exit0，background_complete=true，但用户暂停时尚未逐事件比对，不能标记恢复武装功能通过。恢复后先读该现成记录，不重开旧case。
- 58/59/60均owned_process_exit_confirmed=true、guard_cleanup_complete=true、cleanup_pending=false、game目录空，运行输入均已自动回收；不删除锁或重启终态case。用户手验case24完整保留。

## 冰片原信号：未完成WIP

- 计划已写docs/superpowers/plans/2026-11-14-sou-ice-signal-native.md；沿Sou包装层、正式receipt之前追加局部RX，保持共享patch架构和两段既有stub。此前只读协议证据在cool-gain-ice-channel-review-20261114.md。
- root已实际执行Invoke-BheChecks的SouCoolGainReturnProtocolTest/SouCoolGainIceSignalExePatchTest：11项、3个预期FAIL、0 ERROR、exit1。日志target/bhe-tmp/sou-ice-native-red-20261114.log。真实P5 parent1/snapshot1返回0而非2，P6资源仍scalar而非case7；并非编译失败或脚本错误。
- 四个Java文件仍为未提交WIP：Fixer仅增加IceSignalBinding四int record；既有ReturnProtocolTest增加资源反例；新IceSignalExePatchTest约14KB；新leaf仅381B identity patchImage=input.clone()，没有接入生产。identity只是RED类型壳，绝不能视为修复或交付。
- Astra已获授权做最小实现，但暂停时尚未写入完整实现。最后正在核CEventEffect出生entry默认0的精确原生参数来源；不能把未知header int5/6/7猜作entry。恢复时先接续该agent与计划，不削弱完整来源guard。
- 迁移hostGroup的既有测试fixture需要同步私有三caller→BODY、BODY→ICE/COOLING引用；root已批准仅修此fixture一致性，保留heat=-37验证，不动公共prefix/source。尚未据此重跑GREEN。

## 恢复顺序与边界

1. 先审现成case60，固定58/59/60必要小文本并更新原FC/init与复用说明；无需再复制游戏来重演已结束实例。
2. 接续冰片完整guard／RX实现，root串行真实GREEN、独立审查，再固定代码；当前WIP有预期失败，不能报告整个测试套件全绿。
3. 新正式构建必须显式-BuildRoot target/bhe-combat-builds，避免再次误排case24旧包清理。新产物必须真实身份核验，后台实机另用新case，不改COMPLETE目录。

七项原有WIP已再核SHA一致；不git add .，不提交二进制，不写删仓库外，不push，不建分支／worktree。暂停只保存本记录及已验证FC只读观测，不继续实验。
