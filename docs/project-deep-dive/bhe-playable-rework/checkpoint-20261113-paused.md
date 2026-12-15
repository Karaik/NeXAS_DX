# 2026-11-13 用户暂停：新包与条件观察器草稿

> 交接记录中的状态和操作约束对应当时的工作会话。　[下一次交接](checkpoint-20261114-active.md) · [实施账本](progress.md) · [当前入口与证据](README.md)

用户再次将目标设paused。本轮所有构建／准备调用均已结束；进程查询没有BaldrSky.exe或java.exe。case20只prepared，未启动游戏、未附加新条件探针，未实际重播。本轮不继续修复观察器或技能。

## 构建和准备已完成

恢复时target已无旧构建／case19运行目录，Git中的源码、文档和小文本证据仍在。通过tools/Invoke-BheChecks.ps1重新执行TestBheByJinkiRunner#testRunNineCharacterRework，退出0且JUnit无failure/error。

新buildRoot为target/bhe-playable-builds/run_20261112_235107_815_6d1b9ec5；assetRoot=sou/sou_assets_20261112_235328_530，EXE=sou/BaldrSky_20261112_235359_587.exe，PAC=sou/Update3.pac。EXE SHA256仍1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae；PAC新SHA256为3d1651054985a1244eedaecf71e96def1df970ad7a5ec3d07c99208fc01c0cd2。Nagi.mek 67379B/825aad…c00a、nagi.waz 163105B/bbdc7d…9532仍与旧失败基线逐字节一致；不能据此把整包旧实机验收转记为新包通过，runtimeValidated=false。

准备的新case为target/bhe-playable-runtime/nine-nagi-condition-20261113-20，只此一个。它保留28份输入副本5805717326B（约5.8GB），还未进入owned进程退出后的自动清理阶段；没有为清副本而启动游戏或强改state。恢复时先复核当前prepared的manifest／输入，能用则直接launch，不重复prepare或复制第二份。

私有种子位于target/bhe-private-save-seeds/nagi-condition-20261113-20/GIGA/BALDRSKY_DIVEX/Save，78个文件，只沿现有工具映射26个已批准显示标题；原C盘Save未变，不改解锁或进度。旧case19的模板DAT已随target消失，后续必须正常UI重新建立107／Kou0／map68／CPU停止／仅普通DashA22的模板，不能从旧JSON hash捏造seed或复用不存在的099/081。

## 观察器草稿及明确失败项

正式源码仅新增tools/bhe_condition_observer.py及tools/test_bhe_condition_observer.py，尚未用于实机。探针固定三函数入口签名，保存thiscall入口ECX/ESP+4、返回值副本；Hit指针从slot41/42 vector解引用，source原次数在+0x18（十进制24），不调用游戏函数或写游戏状态。

离线先RED后GREEN：新工具此前17项通过，复用的旧观察器35项通过。独立复核修正了owner绑定、零target不能complete、卸载/detach全程case TEMP、arg1实读slot42四项问题。

随后增加第18项test_old_replay_calls_cannot_satisfy_the_next_replay_epoch，已单独运行并明确RED：旧run产生6条调用，而期望0。原因是JS从load起累计，Python却等counter<=5才确认起点；旧调用可能满足下一段零target回放的统计。此项尚未修复，完整18项没有再跑，不能写“全部通过”。草稿首部已标DRAFT，恢复前禁止实机附加。

恢复后优先实现仅观察器自身的arm/reset/epoch：在本次fresh replay起点绑定epoch，所有调用／前史／成对统计归本epoch，旧run数据不能借用；补counter回退、入口与返回跨epoch等验证。不要为此写游戏cache／寄存器或改变返回值。通过离线测试和代码复核后，才在case20正常UI重播收求值瞬间证据；先确认Nagi22误派生根因，再定资源图修复。

## 保留边界

Nagi22仍为FAILED_BASELINE：旧包近距盾打300＋上斩90、远距HP6000却进入W30；整体22未通过且未修复。此次新包尚无实机结果。原九角色／Sou153／原164候选／连段／日文说明与中文手册等范围不缩减。

构建、prepared清单身份、草稿hash和准确验证状态保存在src/test/resources/bhe-runtime-evidence-20261113/observer-draft-paused.json，仅文本。二进制、Save、PAC和原始采样不提交。所有修改仍在develop，不push，原七个无关WIP保留；旧case17不作任何删除尝试。
