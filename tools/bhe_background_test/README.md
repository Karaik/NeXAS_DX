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

单份Replay测试在退出167之前保存实际末态：角色/敌人HP、位置、active/state/control、热量与门、弹体及脚本数；另每60个Replay counter作稀疏只读采样。它用于区分技能自然收尾与退出场景后的清理，不作为连续热峰或每帧轨迹证明。`prepare`和`prepare-template`都可显式覆盖新EXE/PAC，私有Save仍继承指定源case。

## 正常 UI 创建 Naoto 109 模板

`prepare-template`复用指定受管case的构建输入及私有Save，创建新后台case。可用显式`--exe <新构建EXE> --pac <新构建PAC>`覆盖源case已退役的构建路径，多个PAC重复传入`--pac`，仍由现有`prepare_case`验证新资源；基底与Save继续继承源case。种子Save中必须没有`Replay023.dat`，已有文件会在复制游戏前被拒绝覆盖。此模式仅创建Naoto 109的正常训练模板，14槽目标为`[0,-1,-1,-1,-1,-1,-1,-1,-1,-1,20,1,-1,-1]`。

```powershell
python -B tools/bhe_background_test/run.py prepare-template --case frida-background-naoto-template-01 --from-case <已验证的受管case> --exe <新构建EXE> --pac <新构建PAC>
python -B tools/bhe_background_test/run.py run --case frida-background-naoto-template-01
```

流程沿用正常标题、Hell、训练入口及74系统菜单。选机由697..766按钮的实际actor字段寻找109；装备先确保A0，再以普通C输入逐槽卸下其余装备，按武装按钮确认→槽按钮确认安装20/1。命令及focus只排入既有帧后原生队列；模板步骤及普通按键在原生7207F0返回到7AAB80且AL表示不忙之后执行，每真实帧最多推进一步。原生命令内部重入与UI32过渡期间等待，不改原生忙碌门或返回值，不发送OS输入。当前actor `86CD54`与14槽 `8757C4`仅读取，武装record/pending只用于观察正常UI执行结果。

武装列表按实际record-index向量定位；当前窗口只有20行及1～3列，目标不在窗口时走正常上下滚动。Replay列表按实际起点计算十个可见槽，允许12这样的非整十起点。保存确认框区分动画状态与逻辑种类：等state2/kind0，再以普通方向选择Yes、普通A确认；不直接调用665或写确认标志。

录制155后等待至少30个实际原生帧，输入保持中性，再走165保存。以当前`877500`页首计算Replay023的行，普通确认后检查sys的实际绝对/相对槽索引；确认框必须是保存类型且已选中Yes才发普通确认。若游戏设置`87954C=0`自动确认，则只等待文件，不调用665命令、不写确认结果。保存路径由Python限制到当前case私有Save；两次相同文件内容读值仅用于等待写入结束，不作为素材版本锁。随后正常167退出，三项Replay标志归零后退出进程。

运行结束后Python只读解析游戏实际写出的Replay，验证Naoto 109、完整14槽、至少30帧、全零普通输入及`seed[6]`敌方CPU为0（停止），报告实际敌机、地图和CPU值。若CPU未停止则失败报告，绝不改写种子修正。工具不生成或改写Replay前三块中的任何数据，也不直接写actor、装备数组、热量、伤害或当前游戏场景状态。离线测试中的合成Replay仅验证解析拒绝边界，不能作为合法实机模板。

case39已完整通过：游戏正常写出937B的Replay023，实际回读31中性帧、109/敌0/map68/CPU0及目标14槽，随后167退出、三Replay标志归零、game与guard正常退出。61次Play静音预检/成功、558个前台采样own0；21条未分类system异常、无访问违例。28份5805718259B运行副本已回收，原Save/base/源文件未变；此case不可重启。小证据`src/test/resources/bhe-background-evidence-20261114/normal-ui-template.json`约4.5KB；失败case32..38另有清楚记录，不计通过。8项离线通过。模板通过不代表战斗或完整目标验收通过。
