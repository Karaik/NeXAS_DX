# BSDX 资源索引与素材预载

[文档索引](../README.md) · [GRP 目录](../../src/main/java/com/giga/nexas/dto/bsdx/grp/BsdxGrpCatalog.notes.md) · [ProgramMaterial 详细关系](../../src/main/java/com/giga/nexas/dto/bsdx/grp/groupmap/ProgramMaterialGrp.notes.md)

## ProgramMaterial.grp

三个外层数组分别按精灵、音效和语音的**组号**索引。机体编号属于 `MekaGroup.grp`，不能拿来决定这三张表的长度。表中的数字取自仓库原版 BSDX 样本，新增角色后应重新读取当前组表。

| 外层位置 | 组表及原版长度 | `values` 中的值 |
| --- | --- | --- |
| `array1[i]` | `SpriteGroup.spriteList[i]`，138 | 原版样本关联 `MapGroup.groupList[value]`。 |
| `array2[i]` | `SeGroup.seList[i]`，38 | 对应音效组内的 `seItems[value]`。 |
| `array3[i]` | `BatVoice.voiceList[i]`，30 | 外层关系已确认。原版样本缺少非空内层值，组内 `voices[value]` 的解释仍需样本佐证。 |

例如，新增一个 SpriteGroup 后需要扩展 `array1`，已有的旧组号仍然有效。若改变条目顺序，应逐项重绑引用。请结合 [TestProgramMaterialRelations](../../src/test/java/com/giga/nexas/bsdx/TestProgramMaterialRelations.java) 和 [SyncProgramMaterialStep](../../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/followup/graft/SyncProgramMaterialStep.java) 阅读。

## MEK 尾部的 MekMaterialBlock

每个 `PluginEntry` 分别维护 `spriteGroups`、`seGroups`、`voiceGroups`，每段要能容纳当前组表的下标范围。扩展组表会影响基线机体和新增机体，需一起处理。已存在的更宽预留槽应保留。

- 精灵条目使用该组 SPM 的图片序号，动作所需的方向页也应计入。参见 [SpmAnimationPages](../../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/shared/SpmAnimationPages.java)。
- 音效和语音条目使用各自组内的序号。追加装备时要维护与武装表同位的尾表记录，详见[初始器的素材预载](../../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/initializer/initializer-usage.md)。
- [PadBaselineMekMaterialStep](../../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/followup/graft/PadBaselineMekMaterialStep.java) 处理普通表、尾表与展平表的容量。[AssetDeliveryValidator](../../src/main/java/com/giga/nexas/transfer/bhe2bsdx/meka/shared/AssetDeliveryValidator.java) 从落盘字节检查实际可用的索引与引用。

## MapGroup.grp

对启用的地图条目，`array1`、`array2`、`array3` 的容量同样分别对应 SpriteGroup、SeGroup、BatVoice。原版 BSDX 的 372 个条目和 138／38／30 组数是特定版本的数据。组合版允许更宽的继承数组，例如部分 BHE 地图已有 208 个精灵槽。扩宽时保留原有前缀，不要将它们截到本轮组数。

组合结果可用 [EightPlayerIntegrationTest](../../src/test/java/com/giga/nexas/transfer/bfe2bsdx/batch/EightPlayerIntegrationTest.java) 核对机体、地图、素材表和独立声组。八机版的声组数为 51。相馬透使用第 41 组，其他八台使用 42～49 组。第 50 组 `TOORU2` 单独登记，机体对应素材槽留空。该测试依赖已完成的[四段构建](../../tools/bfe_delivery/README.md)。

## 图片缺失与结构错误

SPM 中保留的历史图名可能没有对应图片。解析器和移植验收要区分缺图记录、索引越界及必需音频缺失。前者保留图名并写入 `unresolvedImageReferences`。后两项按实际引用条件校验，参见[缺图兼容记录](../project-deep-dive/pipeline-fixes/04-missing-image-compatibility.md)。
