# 蒼クールゲイン：逐受击者减热适配（2026-11-14）

> 蒼的热量与状态回收实验。　[冰片通道复核](cool-gain-ice-channel-review-20261114.md) · [效果复查](sou-fidelity-review-20261113.md) · [现行配装](玩家指南.md)

本批恢复BHE冷却体在实际受击回调中对每个victim扣热的语义，去除旧DX私有图在生成时无条件给root减热的slot40近似。沿用角色Customizer、现有补丁列表和Apply审计，不新建补丁框架，不改变其它蒼技能或冰片回收条件。当前只有源码及指令执行检查通过，完整构建、封包和游戏验收尚未完成。

原生6238E6处ESI为实际victim，EBX为当前CEventHit。完整5字节CMP跳至现有.text尾部7D9F60，先解析当前资源根86CDF8及最终group／skill／P0／唯一slot41事件；指针等于EBX时才调用DX原有621780(ECX=victim, delta)。group和skill来自当前common plan及双名私有图定位，delta来自实际BHE源Hit.int10，当前−100，不依赖root当前武装，也不设置每实体一次的标记。原碰撞、友军、自身、无敌、间隔及早退过滤仍决定是否抵达该入口；不把remaining耗尽当作单victim。

Stub为130字节，保存通用寄存器与ESP，调用后恢复并重放原CMP，返回6238EB的原JLE；正常零伤仍沿原零伤分支。资源根、group、skill、phase或唯一事件缺失时不调用减热。621780自身处理即时热量、reserve截断和归零状态，不直接写actor热量。

三处补丁复用现有ExePatchSite：文件208将.text VirtualSize从3D8F52扩至已有raw size 3D9000；3D9360填入stub；222CE6安装跳转。原文件不加长、不增节、不改权限或SizeOfImage；160字节可用填充内仍有30字节余量。适用的原版及当前前序EXE固定ImageBase400000、无重定位/ASLR，接口与原字节匹配检查属于必要ABI边界，不锁定招式参数。

Sou在任何本轮fixer执行之前拒绝禁用EXE补丁的配置。最终定制和容量同步后、资源落盘前收集动态位点，再在既有PatchExeStep的profile副本中追加；其它角色的默认扩展返回空列表，原profile不被污染。旧含激活slot40的私有图明确拒绝，须由公共源重建，不静默保留近似功能。

两项行为回归首先实跑RED：旧激活脉冲仍存在、false配置未拒绝，2失败／0错误。暂停留下的context提前引用和测试泛型类型错误随后修正。Sou七类31项GREEN，包含真实源保护、动态尾号／宿主、源减热参数可变、追加幂等、二进制回读，以及从实际生成EXE中取stub后用已安装Capstone／Unicorn执行匹配、多victim、非匹配、缺失资源、寄存器／栈／flags和正负／零伤原分支。模拟只替换原heat API为ABI观察器，不冒充实际碰撞或真实热量效果。

额外ExePatchProfileTest暴露旧测试仍要求512武装扩容及原生范围检查旁路，与当前153格玩家bank和保留错误处理的要求冲突。生产profile未改；测试改为对实际基线应用机体profile后检查原玩家容量／范围位点未变，2项通过。本批共8类33项通过，零失败／错误／跳过。独立只读审查核对了原生资源容器与事件身份、承载空间、接口和落盘顺序，未发现确定阻断问题。

小文本证据见`src/test/resources/bhe-runtime-evidence-20261114/sou-coolgain-victim-native-source.json`，只有源码／报告身份及检查结果，不含EXE、PAC、存档、录像或其编码副本。下一步一次完整构建后，须真实测正常零伤、未碰撞、低余热、无敌、多victim／友军、root换招／取消及重载；冰片父channel差异、Sou34三维运动和三多目标降级仍开放。完整54新增、Sou153及164原入口目标不变，runtimeValidated=false。
