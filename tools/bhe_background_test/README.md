# BSDX后台静音测试

用户授权Frida后台实操后新增的专用测试工具。专用控制器与测试源码在此目录，`tools/bhe_runtime_session.py`仅增加显式opt-in接入；运行实例使用`target/bhe-playable-runtime/frida-background-*`，继续接受现有输入保护、使用锁、生命周期及退出回收。小报告独立写入`target/bhe-background-tests`。不复制或修改仓库外内容，不提交游戏/PAC/存档/Replay。

默认对测试进程静音，创建窗口时加NOACTIVATE；不发送系统鼠标或键盘输入，不更改OBS或系统音量，不抢前台、不限制或隐藏用户光标。Frida在主线程恢复前安装。所有次级音频Play必须先SetVolume(-10000)且GetVolume核实，否则不播放并报告失败。专用测试进程的窗口激活与光标修改调用被隔离。

静音覆盖引擎BGM／SE／Voice；训练专用模式若走到CMCI或DirectShow电影Play，会在播放入口拒绝并中止测试，不播放未覆盖音轨。原生错误框请求也会记录失败并中止。前台采样只能证明采样点未激活，不能冒充连续系统事件监测。

游戏必须由私有配置允许窗口后台更新；工具只读核验，不伪造active，不改原frame代码或后台更新门。主消息泵初始化后，验证App虚表frame入口，再以该表的私有副本接入帧后调度；原frame返回后才执行排队的正常命令，保留原返回值、寄存器和标志。通过原生命令进入训练、开启录像生命周期，按原生加载函数读取正常UI种子及普通输入；不会直接改角色坐标、热量、伤害、取消门或战斗返回值。载入返回值不是通过证据，仍看真实输入消费、START、命中、控制与回收。

标题先在正常选择器选中对象80且可见／启用时，在游戏输入轮询后投一帧普通确认0x100；系统鼠标和键盘不动。等模式按钮789真实可用且未锁定后进入Hell，再走训练14/43。这一输入只作用于游戏全局普通输入边界，不修改脚本返回、模式锁或训练就绪门。

```powershell
python -B tools/bhe_background_test/run.py prepare --case frida-background-check-01 --from-case nine-mobile-beam-20261113-27 --replay 22
python -B tools/bhe_background_test/run.py run --case frida-background-check-01
```

启动一次即结束；不得删除launch.lock重用。正常退出由主线程PostQuitMessage走原生清理、保存私有配置；异常/超时仍由原guard终止仅自有进程并回收一致输入副本。用户旧手验case24不使用本工具启动。

离线测试：`python -B -m unittest discover -s tools/bhe_background_test -p 'test_*.py'`。JavaScript语法检查可用`node --check tools/bhe_background_test/native.js`。离线检查不等于失焦实机通过；初次全程后台启动、静音与前台记录必须实际验证。

2026-11-14 case31已完成一次全程后台回放：720帧、两轮各五击452，正常退出录像并exit0。113次Play预检均为−10000且113次原生成功返回；详细逐条Play日志仅记前12次。1088个前台采样点own0，不能宣称连续事件监测或所有场景永不激活。441为buffer登记次数（含别名和重用），不是441个唯一对象。21条未分类system异常保留，无访问违例。最后的安装失败重试登记顺序修正由离线反例验证，未为此重复复制完整游戏。

`probe_traps.py`只启动一个自有无窗口Python子进程，证明JS回调内NativeFunction文件调用的观测缺口，与native wrapper调用能够到达NT钩子的差异。所有临时文件仍在仓库target；不启动游戏、不操作桌面。该探针的64位宿主结果不能代替32位游戏ABI验证，case31实际加载私有Replay与完整回放才是集成证据。
