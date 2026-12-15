# 后台静音测试与case31结果（2026-11-14）

> 后台验证记录，结论限于文中标注的回放和版本。　[当前后台工具](../../../tools/bhe_background_test/README.md) · [隔离与清理](runtime-harness.md) · [实测索引](README.md)

用户要求独立测试目录、启动静音、继续完整目标，并通过Frida减少桌面争用。专用控制器及测试放在`tools/bhe_background_test`；`tools/bhe_runtime_session.py`仅新增显式`background_plan`接入。默认隔离启动不改变。运行实例使用现有受管root下的`frida-background-*`独立目录，小报告另放`target/bhe-background-tests`。现有使用锁、输入核验、私有Save、文件守卫与退出后输入回收继续生效，不另建游戏资源仓库。

## 实际通过范围

case31为`target/bhe-playable-runtime/frida-background-20261114-31`，复用a551包和此前正常UI保存/生成的Replay022，输入720帧。完整包源码仍344165db0，本轮未加入工作区内尚未完成的直拳改造；EXE仍`1ac67799…`、PAC`a551dc80…`。整包仍`runtimeValidated=false`。

本次从标题开始，无系统鼠标／键盘输入：标题普通确认对象80→原生模式命令789进入Hell→训练14→录像155→原生Replay022加载→720帧完成→录像退出167→三项录像标志归零→主线程PostQuitMessage→exit0。文件钩子真实记录Replay022被重定向到私有Save并成功打开；载入后的普通输入哈希与原fixture一致。

四次真实START为22@30→19@55、22@300→19@325。同一甲靶各受90＋88＋86＋62＋126=452伤害，两轮总904、HP6000→5096。后续每击命中前control都为正；连段过程中无恢复。197／467帧有正常恢复，不能称全录像无恢复。结果采集后有两帧录像模式零输入与一帧普通训练，期间没有额外伤害或新回放；循环回放开启的通用情况仍需单独验证。

音频113次Play预检均实际SetVolume／GetVolume读回−10000，113次原生Play成功返回。详细逐条日志只记前12次，累计计数覆盖113次。441是buffer登记次数，含QI别名与地址复用，不等于441个唯一对象。1088个前台采样点没有测试进程；这不是连续系统事件监测，也不泛化到任何场景绝不激活。

会话21条异常均为未分类system，无访问违例或控制器错误，不宣称零异常。原Save、基底、源EXE/PAC、五PNF及原驱动树核对未变，guard观测外部写0。owned process和guard均确认退出、cleanup_pending=false；28份5,805,718,180B可重建运行输入已回收，game为空。用户旧手验case24未触碰。

小证据：`src/test/resources/bhe-background-evidence-20261114/background-replay.json`，约33KB；包含原始events/state哈希及必要事件，不包含游戏、PAC、Save、Replay、截图或转储。

## 控制与静音边界

启动仍先创建挂起进程，再装文件隔离、被动观测、窗口与音频策略；两项ready后才恢复。测试进程窗口采用NOACTIVATE，隔离其焦点、置前、光标显示／限制／移动调用；不改变OBS或系统混音设置。后台更新设置仅核验，不伪造active或强改游戏更新门。

标题使用正常选择器及一帧普通确认输入；模式／训练按钮按实际可见、启用和场景门检查，Hell锁不修改。原生函数调用不从JS回调直接执行：独立小型宿主实测发现，这样会抑制嵌套NT文件观测，导致Replay尝试读原Save。`traps:all`在本环境同样未恢复该观测。native wrapper对照可以观察到NT调用。

最终在正常消息泵初始化后，验证App的虚表frame入口为6FDD00，为该对象克隆私有虚表，只替换帧入口。原frame代码不重定位；真实帧返回后，以原生调度执行排队的命令／加载／退出，保留返回值、寄存器和标志。32位command为stdcall(sys,command)，加载为thiscall(sys,slot)，未直接修改角色坐标、热量、伤害、取消门、Hit结果或脚本选择返回值。

DirectSoundCreate8、CreateSoundBuffer、Duplicate与Buffer／Buffer8 QI均登记；Notify／IUnknown不能按Buffer解释，地址重用重新核表。次级Play以attach预检，成功后沿原生路径继续，避免JS再次调用Play造成观测缺口。静音验证失败在原Play前终止仅此自有测试进程；注册失败清输出、返回失败并释放COM引用。CMCI／DirectShow电影Play暂不支持测试，入口提前拒绝并标失败，不能发出未覆盖音轨。原生错误框请求也会失败退出。

## 失败尝试与修正

- case28：错误地先打开通用菜单74，挡住标题选择器；超时失败并回收。没有战斗通过证据。旧wrapper又误把launcher整数返回值当state对象，汇总报错，现已改读取终态JSON。
- case29：标题→Hell→训练→录像成功，但JS嵌套调用的文件观测缺口使加载失败，超时。原生退出链验证exit0，但完整回放失败，不能当通过。
- case30：直接替换frame入口时发生0xC0000005，未到首Play，样本不合格；改为私有App虚表调度后case31完成。
- 三个失败case也均确认进程／guard结束并回收运行输入，不保留成堆完整游戏副本。不能将失败样本的预检数与成功case混算。

离线计划／格式、COM接口筛选、标题输入边界和安装失败可重试共5项通过。现有隔离工具75项回归通过。原生宿主探针通过。最后一项hook登记顺序硬化在case31后增加，已由失败／通过反例验证，未为此重复复制完整游戏。完整54追加、Sou153、其它体型／空中／重载及全部原效果保真仍未完成。
