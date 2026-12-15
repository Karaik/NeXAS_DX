# case20启动被外写守卫拦截及三PNF隔离（2026-11-13）

> 测试机环境与文件隔离记录。　[当前会话边界](runtime-harness.md) · [后台测试](../../../tools/bhe_background_test/README.md)

观察器隔离修复e935e889e后复用prepared case20实际launch。自有游戏PID45468在建立窗口前被守卫终止；终态failed/guard_violation，退出码3758096385，owned_process_exit_confirmed与guard_cleanup_complete均true，cleanup_pending=false。没有运行任何Nagi录像，条件观察器未附加；不得记作技能崩溃，也不得记作技能通过。

日志中实际有三种完整外部缓存请求：C:\Windows\INF\input.PNF、keyboard.PNF、msmouse.PNF，均NtCreateFile/access0x40100080/options0x60/disposition5，caller0x7592fecf。守卫拒绝外部写请求，随后主动终止自有进程。此处只确认日志给出的caller地址与路径，没有据此确认所属模块。原PNF在case20未采集启动前hash，不能追认其内容未变。原Save、base与封存源EXE/PAC核对未变；源驱动状态变化按unknown归因原样保留。

受管清理只移除28份仍与原输入一致的game副本，共5805717326B，retained_changed_or_unique及errors均空。Save、日志保留，不重试旧case，不把其终态或manifest改成prepared。case20已无可启动EXE/PAC；后续必须按同一源包和私有种子新prepare单个case21，不重建游戏包、不积累多个大副本。

## 精确隔离修复

沿原隔离器加入三完整源文件的case/driver-cache/SetupAPI私有副本，逐文件copy2并核原前/原后/副本三方字节一致。manifest固定source、relative_path、仅三文件集合及内容记录；缺映射的旧manifest、缺文件/变内容/额外文件/错误source或目标均拒绝。仅对三个完整DOS/native路径及标准命名空间前缀作严格相等映射，拒绝dot/dotdot、NUL、尾斜杠、ADS、兄弟文件/目录；Windows/INF原写权限没有开放。游戏读取的INF仍是原路径，PNF读写重定向到私有副本，不改游戏actor、控制门、热量或技能返回值。

重定向使用克隆OBJECT_ATTRIBUTES，原请求对象不改，单独报告setupapi_cache_redirected及真实成功/失败状态。原PNF在准备复制前后、紧邻启动前及退出后只读采hash；退出审计独立于Save检查，缺起始快照记unknown，源变化不自行归因游戏。允许文件仅三项，不按整个INF目录泛化。

先RED确认私有副本和别名缺失，再实施。最终运行 `python -B -m unittest discover -s tools -p test_bhe_runtime_session.py`，75项全部通过，含三文件复制/漂移拒绝、旧manifest/路径篡改拒绝、完整路径拒绝边界、克隆路由，以及Save审计异常仍产出原PNF退出审计。独立只读代码复核无剩余blocker。此结论只证明工具离线契约，需新case启动验证。

失败原始日志/state身份、精确guard对象、自动回收与源码hash保存在src/test/resources/bhe-runtime-evidence-20261113/pnf-guard-failure-and-offline-fix.json，仅小型文本；不提交缓存二进制、EXE、PAC、Save、录像、截图或原始大采样。完整九角色/Sou目标active，Nagi22仍FAILED_BASELINE、runtimeValidated=false。

## case21实际重试及白名单增至五个完整文件

cb1f3c5ad后新prepare/launch单个case21，没有重建游戏包。PID536同样在窗口出现前被守卫主动终止；failed/guard_violation、退出码3758096385，不算技能自然崩溃。前三个PNF已实际重定向49次，49次全部返回成功；其原文件before/after hash相同。该范围只证明三文件隔离实际生效，没有运行录像或附加条件探针。

新增被拒外写为oem31.PNF和mtconfig.PNF，仍是完整Windows/INF路径、NtCreateFile/access0x40100080/options0x60/disposition5。依据真实请求仅将这两项追加到固定常量、fixture及五文件路由测试；不使用PNF后缀通配、不放开目录。两项尚未在新会话验证，case21没有其启动前hash不追认。原三项继续有准确before/after；原Save/base/封存输入未变。当前75项离线测试通过。

case21进程与guard确认结束，cleanup_pending=false；28份5805717326B游戏输入副本再次自动回收，retained_changed_or_unique和errors均空。旧case20/21均不可直接launch，不修改终态。当前无游戏；下一次只准备一个case22，沿同一封包/私有种子验证五文件隔离后建立Nagi停止靶模板。小证据pnf-private-retry-case21.json保留49次统计、每文件首个原样事件、原三PNF before/after与两项guard原对象。没有技能通过结论，完整目标保持active。
