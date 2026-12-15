# 逐受击者减热新包构建（2026-11-14）

> 蒼的热量与状态回收实验。　[冰片通道复核](cool-gain-ice-channel-review-20261114.md) · [效果复查](sou-fidelity-review-20261113.md) · [现行配装](玩家指南.md)

源码a69c7b404、后台工具bc2bc74a8。受控入口TestBheByJinkiRunner#testRunNineCharacterRework以仓库内临时目录／依赖缓存完成一次完整JINKI V2→Tsukuyomi→Followup链，1项构建测试／0失败／0错误／0跳过，402.259秒，进程exit0。受管run为target/bhe-combat-builds/run_20261114_121809_614_39dba998，状态COMPLETE；旧052601受管构建已正常退役，不改用户手验case24。

最终EXE为sou/BaldrSky_20261114_122052_192.exe，4793856字节，SHA256为41fb6a7c2acb32e5dc05c265676032916f8c036137e763d8bd345082cc186327。PAC为sou/Update3.pac，1460560768字节，SHA256为dd8f74186243be3f9c9336687f8e688cc6ea0e9cfd5fa18b5bac9e58349507f3。原始只读EXE仍为713cf605360a55a863f87bfbdea5453aaeeb2a33983ad4a005c9297e3a86e757。

实际读取新EXE，仅在内存中把VirtualSize、130字节stub及原CMP三处还原后，SHA256精确回到旧包1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae，证明其余EXE字节不变。没有另写一份还原EXE。当前实际binding为group5／skill544／P0／slot41，delta−100，与本次最终私有冷却体对应。

最终147份MEK／WAZ／GRP／DAT的大小及SHA摘要保存在target/bhe-tmp/sou-coolgain-native-build-assets-20261114.json，20566字节，只是文件身份记录，不作为后续调参的生产门槛。可用的较旧172636重点资源基线共31份，其中仅Naoto.mek、naoto.waz和tama05.waz变化；该基线早于直拳重做，不能称本次只改了一个资源或147份全部相同。

最终封包已走现有PackUpdatePacStep中的PacDeliveryVerifier.verify(sourceFolder,pacNew)，构建receipt要求isPacked成立后才可COMPLETE。小文本src/test/resources/bhe-runtime-evidence-20261114/sou-coolgain-victim-native-build.json为3048字节，固定receipt、测试报告身份、三处差异证明及源未变，不含资源、EXE、PAC、存档、Replay或编码副本。

新包保留九个重做角色与Sou，runtimeValidated=false。接下来仍需通过正常UI创建Sou113模板，再以普通输入验证实际冷却Hit及621780的victim／热量前后值；完整目标还包括54新增、Sou153、164原入口、其它保真差异及重载／关卡。源码和封包通过不能替代这些实机证据。
