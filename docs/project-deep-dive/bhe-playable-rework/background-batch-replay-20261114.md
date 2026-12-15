# 同进程两份Replay验收（2026-11-14，case43通过）

> 后台验证记录，结论限于文中标注的回放和版本。　[当前后台工具](../../../tools/bhe_background_test/README.md) · [隔离与清理](runtime-harness.md) · [实测索引](README.md)

为减少完整游戏复制，一份受管case只prepare/launch一次，顺序执行两份已有合法Replay，各自155进入录像、正常载入/播放、封存自然末态、167退出。第一份完成不发全局complete；第二份也退出后才结束游戏并回收输入。当前入口限定两份不同槽、同角色/敌机/地图/14槽且CPU0，不将示例024/025或角色109硬编码为通用门槛。

## 数据与生命周期

每份计划保留实际文件/input/seed身份。文件SHA在明确计划load入口核验，实际input/seed、角色/敌人/地图/装备/CPU在原生4492D0完整初始化返回后核验再arm；fresh active1/counter0、固定tick-counter锚不放宽。44B1F0同图会立即初始化，异图只启动换图后返回，不能在其返回时一概arm。异步分支已由源码与离线状态用例核验，本次case43实际是同图68，未将它冒称异图实机通过。

每份新建独立roundId/epoch，绑定player/consumer与固定锚，事件带连续序号；回退、漏帧、观察错误或自动循环会失效，不重设锚挽救。默认1x与自动循环关闭只读检查。完整原frame返回后才封存最后输入帧的模拟结果，再读取自然末态并排167；退出场景后变零不能替代技能自然收尾。热量完整记录但不强制0。

旧单次模式保留。condition observer的single-arm/seal属于另一模块，原Nagi专用focus没有拿来冒充Naoto条件证据。

## case42错误与回调保活

case42在进入战斗前发生Frida裸错误`TypeError: Map object expected`，guard按失败结束，仅boot/2个前台采样、无Play；原Save/base/源EXE-PAC未变，28份5805718259B输入回收。未删锁重启、不计通过。

新frame回调仅由机器码地址调用，IIFE内局部数组不构成GC根。`probe_callback_lifetime.py`使用两个自有无窗口Python宿主作真实Frida/QJS/x64对照：GC前两者原生调用均返回123；移去临时根并显式GC后，Script.bindWeak确认局部数组中的callback已回收，未再调用失效地址；命名全局根中的callback未回收且再次调用成功，原返回123保留。6项检查全真，两宿主exit0。此对照证明实际生命周期缺陷，不用UB复现Map错误，也不等于x86 ABI集成。

最终只在注入script内以命名全局根保活bgReplacements，不修改原frame代码、游戏字段或封存顺序；原生回调仍在寄存器/flags保存后只读执行。根随script卸载释放，guard持续到自有进程退出。

## case43实际结果

当前052601构建，EXE1ac677…/PAC3a6872…。只一次游戏启动，Replay024为round1，Replay025为round2：

- round1从tick362/counter0 arm，360帧，31条顺序事件，tick722/counter360/active0封存。0@30→20@44→1@70，四Hit219，HP6000→5781。
- round2从tick727/counter0新arm，720帧，61条顺序事件，tick1447/counter720/active0封存。同一份录像内两轮各四Hit219、共438，HP6000→5562。首份的219不能混入第二份或说成同一场657。
- 两份各自自然末态均待机/控制0、弹体0、脚本0，实际热量也0，再正常167；每份receipt与宿主事件数量/顺序一致，最后全局complete及exit0。

105次Play静音预检/原生成功，1451个前台采样own0（非连续事件监测），21条未分类system异常、无AV。原Save/base/EXE-PAC核对未变，外部写0，owned game/guard退出，cleanup_pending=false。28份5805718259B运行输入已回收，相比两次独立case少准备一份完整游戏；旧case均不可重新launch。

本轮13项专用工具、38项runtime observer、30项condition observer与75项隔离回归，共156项通过，JS/Python语法和UTF8无BOM/CRLF检查通过。一次主代理命令从错误模块目录执行导致import失败，已在tools目录修正并实际跑完143项，不把该调用错误当源码缺陷。

小文本证据`src/test/resources/bhe-background-evidence-20261114/batch-replay.json`为9467B，不含游戏/存档/录像/图像/dump或编码副本。它证明所测两份回放的数据隔离及自然闭合，不替代54追加、Sou153和原效果保真。完整目标active、整包runtimeValidated=false。
