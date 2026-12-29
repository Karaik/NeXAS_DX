# クールゲイン冰片第4通道复核（2026-11-14，只读结论）

> 引用的反编译文件仅保留文件名和原行号。本机证据位于 `src/main/resources/ida-reverse/`，没有随仓库发布。

## 2026-11-25 资源实现

BHE 冰片在 P5 检查父对象第 4 通道是否为 1，在 P6 检查是否为 2。DX 的私有本体现把阶段和剩余预算放进同一个有符号计数。P0 正常蓄力。P1 入口只加一次偏置 `−2³⁰`，以后按素材原有速度扣减，耗尽阈值也平移相同的量。P2 入口写零。冰片先检查父对象是否已移除，再分别以父计数小于零和等于零决定回收。因此冰片在 P1 开始之后才进入 P5，仍能立即响应。在 P1 刚耗尽、父对象仍未进 P2 时，冰片也能分清这两个阶段。原 BHE 通道读取（`71BEB0.c`） · [资源实现](../../../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/actions/SouCoolGainReturnProtocolFixer.java)

该编码的蓄力预算范围是 `0 ≤ B < 2³⁰`。原素材每次加 7，达到边界需要累计 153,391,690 次加算。源数据能给出三档正常蓄力的时程，任意长冻结下的累计上界尚未证明。私有旧三体图的迁移只改信号、预算原点和比较阈值，原有增减量和其他调参得以保留。回归用生成后重读的 WAZ 验证了晚到 P5、跳过 P1、预算耗尽与父对象消失，并覆盖调整阈值和重复执行。[行为测试](../../../src/test/java/com/giga/nexas/transfer/bhe2bsdx/meka/sou/actions/SouCoolGainReturnProtocolTest.java)

11 月 25 日正式包的 1200 帧训练录像中，蒼两次按正常输入使用 133。只读采样取得 1123 个不同录像计数。第 737 帧一枚冰片已在 P5，且记录的父阶段快照也是 P1。第 738 帧它已进入 P6，直接父对象仍在 P1。第 978 帧另有 16 枚冰片在预算耗尽时仍为 P6，第 979 帧随父进入 P2 而转入 P7。本轮没有观测到冰片在 P5 错过整个 P1，该分支目前由资源回读回归覆盖。[构建及采样摘要](../../../src/test/resources/bhe-runtime-evidence-20261125/sou-cool-gain-ice.json)

## 11 月 14 日调查记录

原tama05[375]/0344本体与[376]/0345冰片存在尚未修复的信号差异。当前buildIce以PARENT_TURN快照／父scalar预算代替原父第4通道，不能据自身减热实测关闭这一差异。本轮只读核原BIN、原BHE执行器和DX消费者，没有修改私有图或EXE。

在现三caller产生、保持当前源图的本体family中，冰片实际求值时，父已提交entry/block1、2与第4通道值1、2有有界对应。这里“第4通道”是人类编号，BHE FreeParam unitSlotNum为3，不能与Flare的其它通道编号混淆。

原BIN suffix在1897141为三项(0,0)/(1,0)/(2,0)，三caller实际只从默认entry0产生该本体。P1的第4通道0f写1在1892337，P2写2在1896597。P1 1f的第1通道减1不会把第4通道清0：731C20首次激活调用731630 case0x25，7319FA..731A2F先把actor四通道seed到新Work缓存，737710只覆盖启用的通道，再整体写回。只看7377C0构造默认0会得出错误结论。

冻帧曾有候选反例：有anchor的actor可在跳过FreeParam的帧先切phase，导致phase2而通道仍1。但本family不满足其前提。三caller没有Effect unit25／37，761090清work332及508..520，761520传入的anchor和四通道初值0；6F0290得到body+4860=NULL。原POS字典20/[0]是BEFORE，不是SELF，7630F0→73EE70只沿既有anchor而不创建引用；本体P0/P1只有BEFORE，P2无新anchor写。因此6EE650 flags4分支所需anchor非NULL不成立，本体不会在跳过通道更新时先切phase。正常Change／事件消费连续完成，孩子不在父更新中途求值。

这不是“任意三phase技能都能以phase代通道”的规则。初始Effect、suffix、通道写入、anchor和冻结条件任一改变，须重新核本地接口；伤害、热量、移动或帧数本身不应被整图哈希锁死。

DX已核最小消费者为66B230 case7：66B36B取direct parent+14AC，66B375读父entry+15C0，66B37B的6字节CMP与孩子快照+15E0比较，再回原分支。P6资源predicate也须转到同一局部路径，NULL→P7仍优先。ECX是当前条件选择的object1，未必就是条件owner，不能只以G/S粗放改动公共查询。

当前CoolStub占现有填充130字节。单凭理论剩余30＋前14字节，尚未闭合包含完整来源／私有G/S／P5/P6／原逻辑回放的安全适配；没有实施不完整守卫或借未知字段储存信号。后续还需核DX的提交／冻结时点、承载空间及真实晚到P5／P6路径，当前冰片保真继续开放。

## 后续DX时点与来源复核（只读，未实施）

Astra独立核实际DX：610FB0在同次对象更新中先走6115A0，再走6110C0；60EA41提交entry，60E130重建block，610300随后消费该对象参数。冻结路径611793经60F020必须有anchor+14E8才提交Change。当前三caller没有Effect25，6485F0→648A00→614EF0保持本体anchor为NULL，BEFORE不创建引用。因此在此family中，父已提交entry1／2可精确承载原channel4的1／2，不存在全局先切阶段再统一消费参数的窗口。

60E130会在孩子每次进入block时重做parent entry→child+15E0快照。以原66B230实际机器码作只读模拟，父entry1／快照1返回0（晚到P5漏报）；父entry2／快照0返回2（P5不应触发却误报）；NULL parent返回2。故目标必须为P5父entry==1、P6父entry==2，不使用“不相等”“已变化”或>=；原NULL→P7仍须先判断。

当前条件上下文的实际来源为6685D0写[86CDFC]+4C条件／+50 owner，66EA50经668D70写+54 selected object1。拟局部替换VA66B37B／文件26A77B的6字节CMP时，不能只检查ECX私有G/S：应同时要求当前owner==selected object1==ECX，孩子是动态分配的ICE G/S及P5/P6，direct parent为动态BODY G/S、type1、anchor NULL；还须比对当前条件指针与该owner当前slot71中signal的实际条件记录，避免误改同family的其它条件。WorkList/Change/条件组布局依据60A6E0、63A610、6481A0、66A730。

命中守卫后应直接产生原条件的2／0结果并走原epilogue；仅改变CMP的ZF再回原逻辑不够，66B3F2后续的父类型／状态规则可能把false再次变true。未命中须恢复寄存器、重放原CMP，回66B381；栈和非易失寄存器均须真实机器码正反例验证。

资源侧尚无父当前entry读口。唯一scalar已承担预算，CWorkVal只提供绝对／加法／插值，不能凭空复制第4通道；借其它字段或新建信号对象也未闭合。语音修复后原.text剩前14字节、间隙2字节、尾8字节，不能容纳完整守卫。可审查的承载候选为局部追加RX节：原PE有312字节header余量，候选RVA8E1000／VA CE1000／raw492600，按实际FileAlignment200、SectionAlignment1000处理。它只是候选，需要先审既有写出链与节追加边界，再汇编、回放原路径和实机验证；不能据此称已完成冰片保真。
