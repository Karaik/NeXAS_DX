# 2026-11-14 active：后台静音回放已跑通，继续角色与保真目标

用户已恢复目标，并要求专用测试目录、启动静音、后台操作不争用其OBS／主机操作。不要再默认要求前台，也不要在后台方案失败时自行切回鼠标。源码仍直接develop、中文提交、不push、不建分支／worktree；所有写删限本仓库，UTF8无BOM＋CRLF，不提交任何游戏／PAC／Save／Replay／截图／dump。

## 当前第13条边界

不以增加校验为由扩大范围；不把整图hash、完整时程或逐项旧参数作为素材门槛，不写只复述实现常量的测试。保留有引擎／格式依据的对象、索引、引用、容量和原生接口匹配检查。调参值可以变；已有多余检查逐处清理，不机械全删或借机重构。文件前后身份审计、输出回环和EXE接口匹配不等于锁定招式整图。

## 最新结果与工具

专用代码`tools/bhe_background_test/`；现有`tools/bhe_runtime_session.py`仅opt-in接入。报告`target/bhe-background-tests/`；运行实例仍在受管`target/bhe-playable-runtime/frida-background-*`，不要另复制到C盘或绕过既有消费者保护。

case31完整后台成功：从标题普通确认80，cmd789进Hell、14训练、155录像，加载Replay022、720帧，167退出录像，三录像标志归零，主线程PostQuitMessage正常exit0/failure null。两轮22→19各5击452、总904；连段中无恢复，197／467正常恢复。原输入SHA7e0816a8…与此前手动UI版本一致，私有Replay确经过NT文件重定向成功读取。

113次Play预检−10000且113原生成功返回，441为登记次数非唯一对象；1088前台采样own0，非连续WinEvent证明。21未分类system异常，无AV。所有原Save/base/源EXE-PAC/PNF/驱动核对未变。28份5805718180B运行输入已自动回收，case31/game为空，PID390120及guard已退出，不可重开。

详细说明background-frida-test-20261114.md；小文本证据src/test/resources/bhe-background-evidence-20261114/background-replay.json约33KB。离线5项、现有harness75项、native宿主探针通过；最后hook登记重试顺序修正未重复实机。case28/29超时、case30新frame入口AV均为失败，现场及边界保留在文字中，运行副本已回收。

关键机制：JS回调内NativeFunction会抑制本环境嵌套NT钩子，trapsall也无效；因此不能直接在那里调用加载／原Play。最终克隆私有App虚表frame项，原frame代码不重定位，返回后纯native消费命令队列，文件守卫才实际生效。Play改attach：预检后让原函数自然继续，失败在原Play前结束仅自有进程。QI仅Buffer/Buffer8，拒Notify；电影Play未支持则拒绝并失败。普通UI输入只在全局输入边界投标题确认，游戏actor/热/gate/伤害/脚本返回不写。

## 接下来优先做

1. 后台工具已提交e9bed23d7（不push）；原直拳编辑提交a5de633ad。第13条清理已去掉冻结素材校验及镜像测试，保留功能、格式／索引／引用／容量边界；不能回头恢复whole-skill SHA或原时程表。本批源码与证据即将窄范围提交。
2. 当前清理版已通过28类99项行为检查：追加、源不变、引用隔离、重绑、幂等、真实二进制回读及必要结构边界。范围包括九角色、六个Sou修复器、共享追加器和SilverBell，未新增冻结数值校验测试。详细结果见revised13-cleanup-20261114.md。
3. 清理构建`run_20261114_031940_290_22df90c6`已exit0／COMPLETE，147项waz/mek/grp/dat与清理前完全一致，EXE/PAC也相同。最后Katou/Tsukuyomi只读定位与unused helper清理另补定向回归。这只作本次验证，不能加入生产素材锁定。
4. 后台工具新增正常UI选Naoto109、配置A0／普通DashB20／C1并保存Replay023模式，8项离线与独立ABI／路径／写入范围审查通过，尚待实机。case32正在准备，必须继续观察其真实进程／state，不因轮询超时重启。后续可在同一case按原生录像生命周期排队多份已核录像以减少完整复制次数。不能改前两块伪造装备或强写actor，不要每个武装都造一份完整游戏目录。
5. Sou继续六项保真差异：CoolGain实际Hit确认扣热（首0f初始化顺序已静态闭合，victim/root友军与回调早退边界未闭）；冰片父channel快照差异；34噩梦运动缺失；呪装刀／雪月花／Flare多目标安全降级。未实施未验完，不恢复999对象爆炸，不把Counter计数器当反击。

## 构建与保留

当前未实机的直拳构建为`target/bhe-combat-builds/run_20261114_031940_290_22df90c6`，EXE`sou/BaldrSky_20261114_032217_506.exe`、PAC`sou/Update3.pac`。EXE仍1ac677…、PAC3a6872…，源EXE只读ida-reverse/BaldrSky.exe SHA713cf…，禁止用bsdx_game旧宽屏EXE。旧包已由受管构建退役，不能按旧文档路径启动；新模板prepare应显式给新EXE/PAC。

完整目标active，runtimeValidated=false。用户`target/bhe-playable-runtime/user-validation-20261113-24/game`仍是旧18fdc37手验包，必须保留，不用一次性launcher启动或覆盖。其它已退出case的game为空且不可重开，只保留文字／Save种子。

七项既有WIP保留：AGENT.md、sou-menu-bank-20261028.md、Clarias README/MekaGroupGrp三个Java、src/test/java/AGENT.md。另保留所有旧untracked资产/脚本。禁止git add .。
