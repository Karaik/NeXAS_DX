# 2026-11-13 active接续：观察器修复完成，实机启动待解锁

目标保持active，没有用户暂停。当前无BaldrSky.exe；两次launch均被外写守卫主动终止，不是技能自然崩溃。本轮属于具体进展：65项观察器验证、独立审查、两次真实启动证据及PNF隔离修复；完整目标未完成。

## 源码和验证

- develop提交e935e889e修复旧回放统计污染，单次arm、固定1x时钟锚±1、terminal seal、Python终点/actor核对；30新+35旧共65项离线通过，独立审查无blocker。tools/bhe_condition_observer.py不再DRAFT，但尚未实机附加；工具complete不代表技能通过。
- cb1f3c5ad增加前三PNF精确私有副本；case21实测49次重定向均成功，原三项before/after hash相同。随后仅将实际新增oem31.PNF/mtconfig.PNF追加为共五个完整路径，最终75项runtime_session离线测试通过。Windows/INF没有开放写权限，不使用通配。新两项尚未实机验证。
- 细节及小文本证据见observer-epoch-isolation-20261113.md、pnf-isolation-20261113.md及src/test/resources/bhe-runtime-evidence-20261113三份JSON。旧暂停记录与失败基线作为历史保留。

## 下一个实际动作

case20与case21均failed/guard_violation、exit3758096385、自有进程与guard退出确认、cleanup_pending=false；各自28份5805717326B未改输入副本已由受管清理回收。不能直接重启或改写旧manifest/state；Save和日志保留。不要重复构建。

只prepare一个nine-nagi-condition-20261113-22：base=src/main/resources/bsdx_game，EXE=target/bhe-playable-builds/run_20261112_235107_815_6d1b9ec5/sou/BaldrSky_20261112_235359_587.exe，PAC=同sou/Update3.pac，私有seed=target/bhe-private-save-seeds/nagi-condition-20261113-20/GIGA/BALDRSKY_DIVEX/Save，原Save=C:/Users/30250/Documents/GIGA/BALDRSKY_DIVEX/Save只读。prepare后launch --observe-gameplay --observe-combat。若还有guard，先从实际终态提取精确请求，禁止放宽外写；不把受管终止算作游戏崩溃。

窗口正常后使用cua正常UI重建Nagi107/Kou0/map68/敌停止action0/仅普通DashA22模板，再正常UI保存完整Replay模板。旧case19录像已消失，不能从JSON重造头。新观察器先核近远66EA50/66B0F0/66B480、Hit及cache现场，先证实根因再改资源图，不能强改游戏actor/cache/热量/返回值制造通过。

## 完整目标与边界

Nagi22仍FAILED_BASELINE：近盾打300+内部上斩90，远距HP6000却进W30而非W18。Nagi.mek/waz和EXE与旧失败基线一致，新整PAC与旧包不同，不能移记旧整包验收。Naoto/Katou只保留原文档的有界证据，其余七角/Sou153/原164候选/Sou34/空中/SD/中断/多目标/关卡重载/日文说明与中文手册等仍按原完整十项验收，不缩减、不标complete。

基础技能测试CPU关闭；Naoto CPU3只用于真实受击中断，不能借持续CPU的整场末端判技能泄漏或普通收尾通过。所有写删仅仓库内，src/tools源码、docs记录、target产物；UTF-8无BOM+CRLF；不提交游戏/PAC/Save/Replay/截图/转储或重复二进制；只develop中文提交、不push，原七个无关WIP保持。
