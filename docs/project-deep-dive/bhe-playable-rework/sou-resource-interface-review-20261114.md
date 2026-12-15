# Sou原效果：资源运动表达与BIN入口复核（2026-11-14，只读）

> 蒼的历史验收范围以本页记录的版本为准。　[菜单上限](sou-menu-bank-20261028.md) · [预览过程](sou-preview-progress-20261030.md) · [当前玩法](玩家指南.md)

继续第12条，检验能否用原DX已有资源接口恢复Sou34三维运动及CoolGain逐victim扣热。未实现近似或EXE补丁，不因Java能生成字节就认为原生支持。

## 运动数值work

713cf605…原EXE的6342F0/60A6E0均按固定WazaBlock表862558选择类型，slot18/19都是type3；顶层资源没有另选类型的tag。111份原DX JSON/BIN中18有3094条、19有1224条，4318条完整32B载荷与记录间距均核一致，全部type3；整个语料顶层type32为0。

type3创建38h字节work，60FE29/60FEF9从work+20h读取double。type32的CWorkAt仅14h字节、整数结果在+10h，647AC0只取typeList首值0时的paramList首整数，不调用通用算式求值；因此不能将CEventTerm直接写进18/19当动态数值。原通用参数type11经64DB20/669A80/60C810，仅固定属性与两对象属性差，没有递归乘除/开方表达式；PARAM_POS/LENGTH2实际为二维`H(ΔX,ΔY−ΔcenterZ)`，既不是XYZ欧氏距离，也不同于条件LENGTH_Z。

而BHE6EB6F0先按当前/目标三维向量夹角及叉积轴限转，再由7355A0归一化乘scalar；即使能拼瞬时XY/Z速度，也不能据此恢复原三维限转。DX内部5F97C0有三维归一化，只能证明内部函数存在，未证明WAZ可调用。当前没有证据足够的更忠实纯资源候选，不直接实施旧XY+Height近似。

## 已注册BIN命令边界

BIN确有机体运动API：44D000的561/0x231经CScriptMeka虚表+32至671F00，设置平面方向/标量与可选Vz，并有固定重力/倍率副作用。真实Tutorial100指令943、偏移7552的六参为`561(0,270,100,1,0,100)`。559/0x22F经671E60按场地机体编号设目标，560可清目标；真实06飞び出せ！バルスカ学園有`559(0,8,-1)`及`559(3,8,-1)`，不只支持玩家0。

阻碍是上下文和调用边：673F90查已登记CScriptMeka，不接受普通CTama指针；所谓InitDeployTama(515)实际建CMapObject2，所谓MapObject速度函数635..637查CScriptEffect/CEffectMaker，不能凭自动名称当弹体API。572/0x23C写+1934而非即时热量+1910，不能代替621780(victim,-100)。所核166份原BIN中559有51次、561有1次、572有121次，560无样本但原生实现存在。

原72槽没有SCRIPT事件，66A090的Change只处理TURN/WAZA/ALG/MEKAWAZA/END；所核Effect创建路径没有将当前CTama/真实victim传给BIN VM。因此尚未闭合“私有WAZ→BIN→当前弹体或受击者”的标准入口。Operand.java部分自动名称已证实会误导，本轮未改其注册表，也未穷尽全部builtin语义，不宣称任意资源组合绝无其他可能。

来源为当前真实原WAZ/GRP/BIN、原EXE指令及对应decompile，全部只读；7项用户WIP未变。本记录只固定能力边界，Sou六项原效果差异仍未关闭，不能以安全单目标/激活减热或数学近似当完整恢复。
