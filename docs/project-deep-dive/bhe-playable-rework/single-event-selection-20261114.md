# 唯一事件允许合法改帧（2026-11-14）

> 公共转换记录。对照实际消费者和目标索引时可沿以下路径查找。　[条件与辅助字段](../pipeline-fixes/03-aux-consumers.md) · [Term 转换](../../../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/bhecommon/term/README.md) · [索引语义](../../protocol-notes/index.md)

第13条首批清理后，部分槽内只有一个目标类型事件，仍因旧帧定位而拒绝合法改帧。这里仅处理已按真实原WAZ确认的最小集合，不使用“找不到旧帧就随便取一个”的fallback。

`ProtectedCharacterEdits.singleEvent`不接收帧参数，与原`event`共用槽/类型读取，并严格要求一个候选；零个或多个仍拒绝。多事件的`event`继续按其帧键消歧。Freja/Yuri先改原招、再复制追加的同一Hit调用成对调整，避免上游放开后又被下游旧窗拒绝。

共21处调用、12个生产文件和3个测试文件，实际setter/复制/路由均保留。覆盖Freja/Yuri唯一Hit，Katou/Misaki/Wilhelm唯一exit，Nagi唯一cancel/Hit，月詠唯一speed/Hit/exit，以及Naoto私有Rise和Motoki已确认唯一的节点。未把Naoto Rise两击、Motoki双拳、Katou循环/结束、护甲开关等多事件合并。

特别保留Katou P3/P5的loop(3f)与end(40f)区分：缺少loop必须拒绝，不能把剩余end同时绑定为loop后删掉。新增回归验证真实源节点合法改帧仍能编辑、唯一目标出现第二个候选时拒绝，以及多事件缺项不会误绑定。

先红4项中3失败/0错误，修订后4项通过；显式串行20类74项全部通过、exit0。明细为`target/bhe-tmp/selector-verification-20261114.json`及selector-red/green/regression日志。源码UTF8无BOM/CRLF，7项用户WIP前后SHA未变。

完整构建`run_20261114_052601_388_15e8e63b`已exit0、COMPLETE。最终147项WAZ/MEK/GRP/DAT与清理前完全一致，EXE仍1ac677…、PAC仍3a6872…，没有增删/内容差异。比较只作为本次清理审计，记录于`target/bhe-tmp/single-event-output-comparison-20261114.json`，不成为生产素材锁。实测Naoto所用EXE/PAC与新包逐字节身份相同，其他技能的实机与Sou保真仍未完成。
