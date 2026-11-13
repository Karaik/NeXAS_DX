# 2026-11-13 接续：强化包首测完成，Nagi21提前取消截断待修

用户要求继续、可偏强、更高机动、更低热；完整目标继续执行，尚未完成。目标跟踪器现已由用户恢复active，不能擅自标complete。

## 当前已提交源码

189f50653 / 33ddc4c9b / cfe02913d分别为低热与九四速、增伤位移/三处内热归零、提前取消/缩恢复。19类162项最后全绿，独立审查无静态blocker。5c4f16c82随后修构建目录退役边界，33项全绿；没有push。

## 新包与窗口

run=target/bhe-combat-builds/run_20261113_133419_794_7b754c0f；最终sou_assets_20261113_133627_905；EXE sou/BaldrSky_20261113_133657_423.exe SHA1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae；PAC bcab192cb1f8b3fc5d2cfae223b211a77fe7dbcaf809255feb3e655e624a0ac6。整链封包/解包与receipt完成，但命令exit1是后置清理被旧case24阻断；不得改记构建命令成功。5c4修复在下次正常构建启动可恢复真实旧pending，无需手改或删journal。该包强化参数已全9组最终回读。

case25=target/bhe-playable-runtime/nine-combat-strength-20261113-25，已正常UI关闭，exit0/failure null、owned_process_exit_confirmed/guard_cleanup_complete true、cleanup_pending false，28份5805717162B输入已回收，不能重开case25。无自有游戏/guard仍需下次开前廉价复查。原Save/base/源EXE/PAC/五PNF核对未变；67条exception保留，不称零异常。

## 首轮native结果

见combat-tuning-20261113.md第四批及小证据src/test/resources/bhe-runtime-evidence-20261113/combat-tuning-first-runtime.json（约129KB，尚未提交）。near22 epoch10335正Hit7 remaining0/cache0/1、W30、630、热10；far22 epoch18375 remaining1/cache1/1、比较0、W18、无伤无W30。只这两个静止靶样本正确，最后Hit帧首次接触等未覆盖。

Nagi21自然006（B30/B300）每次150。早取消007（加C47/C317）实际在P0clock16换招19，已发子体立即消失，21无伤、19为180；必须修，不能延门掩盖或把下一招启动当通过。

Wilhelm009第一轮准备20后P1clock0/8两发创建，90+198=288、热14、正常回四足，尾101counter稳定。第二A330无START；距离616且仅short A，需正常接近或调装备再测；不算复用通过。Motokibeam尚未测。

## 马上继续的源码修复

NagiAdditionalVariants目前appendAll(Mek,Waz)，完整staged复制/发布；removeNewBatch假设最后五skill，extraSkills==added。必须一起升级为context+私有helper七skill/六weapon，完整安装识别/重建/幂等、原前缀/公共子体保护。

实际caller首Effect指向commonPlan中BHE tama05[322]，双名◆凪：転移剣：横/0271，4phase/4suffix[(0,0),(1,0),(2,0),(3,0)]，当前group5/474但不得硬编码最终组/号。应从context.baseline已最终重绑图深复制到nagi.waz尾部，helper独立双名；仅新21首个Unit3改到实际Nagi组/helperindex，第二视觉5/311保持。

原child三predicate完全相同：root0/types[2,8,9]/params[]/aux3[0,0]/aux4[]/NOT0；P0 0..5 END[0,2]、P1 1..1 END、P2 0..24 NEXT。只替为direct parent NULL：root0/types[2,1,0]/params[]/aux3[2,0]/aux4[]/NOT0，保留窗口、目标、顺序、flag。有限后备6/1/25/8；Hit P2 6..9 damage100不变。无FF loop，无spm=-1、waz=-1、绝对ACTION_WAZA、Voice；Sprite显式SPM组与Effect/HitEffect/SE皆用最终DTO值，不回raw重复重绑。原始源图不得改。

原生66B230 case9对父group/skill/entry/block变化与NULL均真；648A00 spawn固定caller parent，无Effect开关已证可用，故置NULL或仅改caller参数不解决。具体子体退场边没有函数现场，不扩大已验证范围。

回归先RED：新helper被创建、三边只改NULL、有限出口/所有其他payload保全、已重绑Sprite/嵌套引用不漂移、原公共/本体前缀不变、Material数仍+6、skill+7、同批幂等、坏common计划与漂移拒绝零发布、真实二进制读回。现有NagiSixVariantsTest/NagiVariantTest/NineCharacterMobilityTest需真实common上下文；MisakiSixVariantsTest.fixture有现成commonPlan/baseline fixture模式可参考。不要让缺context静默跳过修复。

修复后19类角色回归及相关common/引用检查串行；正常关闭状态已满足后只构建一次combat根新包，自动恢复旧跨根pending并保留case24。prepare新case26，seed=case25/docs/GIGA/BALDRSKY_DIVEX/Save，先Nagi006/007，再Motokibeam/其它矩阵。case25原始Nagi公共child回读nagi21-public-child-readback.json可作只读身份对照；新包要核公共原图字节未改。

## 保留用户手验包与范围

用户手验target/bhe-playable-runtime/user-validation-20261113-24/game及KEEP_FOR_USER.txt仍完整，旧默认构建run_20261113_101044_989_087ad924被它pin；不launch一回收工具、不覆盖不删除。它不含11/13强化。所有写/删仅仓库，源码src/tools，doc在docs，产物target；UTF-8无BOM+CRLF，develop中文commit、不push，不git add .，原七tracked WIP保留，不提交游戏/PAC/Save/Replay/截图/转储/大采样二进制。

完整目标九角色≥6追加、Sou153/原164候选/Sou34、空中/SD/受击/多目标/关卡重载/日文及乱码/中文手册等不缩减。普通测试CPU停止，来袭只用于反击专项，禁改actor/热/gate或返回值制造通过。

## 第五批：转移突刺私有子体源码修复

NagiAdditionalVariants沿现有context读取commonPlan及最终公共322供体，只复制已重绑DTO到自身WAZ；只把三PARENT_ALL改direct-parent NULL，换招后可继续原有限攻击，父实体消失仍沿原退场边。21首caller改指自身组/helper动态index，视觉与公共子图不改。原16/17门、Hit6..9/100值、suffix与6/1/25/8后备保留；六装备/七skill在同一staged批次发布与重建，Material仍仅六行。

正式RED三类33项6失败/0错误。第一次GREEN尝试25项0失败/3错误，幂等抓住旧helper只清五项的遗漏，修为完整六skill尾。补P1有限出口guard反例1项1失败；独立复核又发现原caller缺slot48时read helper会创建空槽，联合反例13项2失败/0错误。已改严格只读查找与P1完整NEXT guard；同时覆盖缺/错common、SPM/WAZ相对引用和已装helper缺失/重复/漂移、公共host全树不变、最终资源引用、幂等及二进制回环。最终19类166项零失败/错误/跳过，Astra最终只读复核无静态blocker。9KB文本nagi21-private-child-source.json记录全部步骤与源码hash。

游戏当前已退出，case25不能重启；此为源码GREEN，尚未生成含helper的新包，不将旧case25当修后通过。接下来同combat根单次构建，再用case25私有seed新建case26，正常UI重播006自然与007最早取消。目标跟踪器已由用户恢复active，完整目标不缩减、不标complete。
