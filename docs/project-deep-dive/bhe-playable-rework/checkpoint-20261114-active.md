# 2026-11-14 active：后台静音回放已跑通，继续角色与保真目标

用户已恢复目标，并要求专用测试目录、启动静音、后台操作不争用其OBS／主机操作。不要再默认要求前台，也不要在后台方案失败时自行切回鼠标。源码仍直接develop、中文提交、不push、不建分支／worktree；所有写删限本仓库，UTF8无BOM＋CRLF，不提交任何游戏／PAC／Save／Replay／截图／dump。

## 最新结果与工具

专用代码`tools/bhe_background_test/`；现有`tools/bhe_runtime_session.py`仅opt-in接入。报告`target/bhe-background-tests/`；运行实例仍在受管`target/bhe-playable-runtime/frida-background-*`，不要另复制到C盘或绕过既有消费者保护。

case31完整后台成功：从标题普通确认80，cmd789进Hell、14训练、155录像，加载Replay022、720帧，167退出录像，三录像标志归零，主线程PostQuitMessage正常exit0/failure null。两轮22→19各5击452、总904；连段中无恢复，197／467正常恢复。原输入SHA7e0816a8…与此前手动UI版本一致，私有Replay确经过NT文件重定向成功读取。

113次Play预检−10000且113原生成功返回，441为登记次数非唯一对象；1088前台采样own0，非连续WinEvent证明。21未分类system异常，无AV。所有原Save/base/源EXE-PAC/PNF/驱动核对未变。28份5805718180B运行输入已自动回收，case31/game为空，PID390120及guard已退出，不可重开。

详细说明background-frida-test-20261114.md；小文本证据src/test/resources/bhe-background-evidence-20261114/background-replay.json约33KB。离线5项、现有harness75项、native宿主探针通过；最后hook登记重试顺序修正未重复实机。case28/29超时、case30新frame入口AV均为失败，现场及边界保留在文字中，运行副本已回收。

关键机制：JS回调内NativeFunction会抑制本环境嵌套NT钩子，trapsall也无效；因此不能直接在那里调用加载／原Play。最终克隆私有App虚表frame项，原frame代码不重定位，返回后纯native消费命令队列，文件守卫才实际生效。Play改attach：预检后让原函数自然继续，失败在原Play前结束仅自有进程。QI仅Buffer/Buffer8，拒Notify；电影Play未支持则拒绝并失败。普通UI输入只在全局输入边界投标题确认，游戏actor/热/gate/伤害/脚本返回不写。

## 接下来优先做

1. 后台工具已提交e9bed23d7（不push）。直拳本批源码已关闭payload校验缺口，应单独中文提交后构建；保留七项用户tracked WIP，不混入其它资产。
2. Naoto原Straight已加入本角色局部固定original/target完整canonical SHA及资源快照，精确归一化重绑字段；原始和target各六类反例有效RED18项12失败0错误，三类33GREEN、广20类188GREEN。公共SPM/WAZ/SE/Voice资源号迁移正例及真实二进制回读后再prepare通过，缺口已关闭。源证据naoto-straight-source.json约6KB，详细文档naoto-straight-rework-20261114.md。
3. 下一步构建一次新包并回读Naoto资源，再用后台静音实测；当前仍未打包／实机。直拳目标：Hit17..30→8..21、power30→60；踏入28/12、刹停保留相对当前速度到0；END48；SE14→7／47→38、voice12→6、CPU4..21；Effect内部0..13不变；entry move/fall/jump100/G50、甲4至8、普通门0／专用SD1..47；成本0..10。原Skill／weapon对象及索引保留，一二拳仍跳同一原Straight。独立RED6/4fail0error后GREEN6、三类20GREEN，后续仍需广回归、中文提交、构建和后台native。
4. 后台工具目前一次case跑一份已有模板录像。新角色装备仍须通过正常游戏流程/正确UI种子建立，不能改前两块伪造装备或强写actor；后续可在同一case按原生录像生命周期排队多份已核录像以减少完整复制次数。不要每个武装都造一份完整游戏目录。
5. Sou继续六项保真差异：CoolGain实际Hit确认扣热（首0f初始化顺序已静态闭合，victim/root友军与回调早退边界未闭）；冰片父channel快照差异；34噩梦运动缺失；呪装刀／雪月花／Flare多目标安全降级。未实施未验完，不恢复999对象爆炸，不把Counter计数器当反击。

## 构建与保留

当前包仍`target/bhe-combat-builds/run_20261113_172636_149_f9303472`，assets`sou/sou_assets_20261113_172829_721`，EXE`sou/BaldrSky_20261113_172856_648.exe`。EXE SHA1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae，PACa551dc80925fc59ef5366429f1b38cd4ffcb785d25d2cb1ede1c44c6a3634310；源EXE只读ida-reverse/BaldrSky.exe SHA713cf…，禁止用bsdx_game旧宽屏EXE。

current包有Motoki移动光束和三原主动技16/6/12降热，没有工作区直拳改动；整包runtimeValidated=false。用户`target/bhe-playable-runtime/user-validation-20261113-24/game`仍是旧18fdc37手验包，必须保留，不用一次性launcher启动或覆盖。其它已退出case的game为空且不可重开，只保留文字／Save种子。

七项既有WIP保留：AGENT.md、sou-menu-bank-20261028.md、Clarias README/MekaGroupGrp三个Java、src/test/java/AGENT.md。另保留所有旧untracked资产/脚本。禁止git add .。
