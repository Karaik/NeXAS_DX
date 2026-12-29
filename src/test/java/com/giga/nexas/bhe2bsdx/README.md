# 组合移植的调度和测试入口

[桌面与项目概览](../../../../../../../README.md) · [主代码中的移植逻辑](../../../../../../main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [输入与交付](../../../../../../../tools/bfe_delivery/README.md)

## 现行入口

从仓库根目录执行 [Invoke-ModPipeline.ps1](../../../../../../../tools/Invoke-ModPipeline.ps1)。默认从 JINKI V2 开始。Maven 只编译主源码，随后 [ModPipeline](../../../../../../main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java) 在同一个 JVM 内依次运行各阶段。构建不依赖测试类或 JUnit。旧命令 [TestModPipeline#assemble](byJinki/TestModPipeline.java) 仍能调用同一个生产入口。

[按功能查代码与回归命令](../../../../../../../docs/mod-architecture.md) · [受管构建测试](../transfer/pipeline)

| 任务 | 入口 |
| --- | --- |
| 判定实际起点 | [ModPipelinePlan](../../../../../../main/java/com/giga/nexas/transfer/pipeline/ModPipelinePlan.java) 按现有回执查找最早缺少的前序批次 |
| JINKI、月詠与 Followup | [BheAssembly](../../../../../../main/java/com/giga/nexas/transfer/pipeline/bhe/BheAssembly.java) · [BheChain](../../../../../../main/java/com/giga/nexas/transfer/pipeline/bhe/BheChain.java) |
| 角色间的续接状态 | [BheCheckpoint](../../../../../../main/java/com/giga/nexas/transfer/pipeline/bhe/BheCheckpoint.java) 保存指定角色之前的交接点 |
| 接入透 | [TooruStage](../../../../../../main/java/com/giga/nexas/transfer/pipeline/bfe/TooruStage.java) |
| Trio、Second、Eight、Neko | [BfeStages](../../../../../../main/java/com/giga/nexas/transfer/pipeline/bfe/BfeStages.java) · [BatchHandoff](../../../../../../main/java/com/giga/nexas/transfer/pipeline/bfe/BatchHandoff.java) |
| 清单、占用与回收 | [BuildReceipt](../../../../../../main/java/com/giga/nexas/transfer/pipeline/build/BuildReceipt.java) · [ManagedPlayableBuild](../../../../../../main/java/com/giga/nexas/transfer/pipeline/build/ManagedPlayableBuild.java) · [InventoryDigests](../../../../../../main/java/com/giga/nexas/transfer/pipeline/build/InventoryDigests.java) |
| 已重绑机体局部检查 | [ActorUpdate](../../../../../../main/java/com/giga/nexas/transfer/pipeline/local/ActorUpdate.java) 复核动作、装备和精灵索引 |

```powershell
./tools/Invoke-ModPipeline.ps1 -VerifyInstalled
./tools/Invoke-ModPipeline.ps1 -From Misaki
./tools/Invoke-ModPipeline.ps1 -From Tooru
./tools/Invoke-ModPipeline.ps1 -From Eight
./tools/Invoke-ModPipeline.ps1 -From Neko
```

每一行都是独立示例。首次指定 BHE 起点时可能需要重新生成前序。更换外部媒体后要完整重建。`-VerifyInstalled` 用于让新构建与已安装成品保持一致，已确认的有意改动会被它报告为差异。参见[完整对照记录](../../../../../../../docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)。

`Eight` 处理两台利维坦和ゲンハ供体，`Neko` 读取 Eight 回执，接入 PS2 特典四人、分页、24 台默认 CPU、早期退场、四项付费扩张、NIGHTMARE 的 156 关、五张 PS2 场地、33 首新增配乐和普通生存轮换。交付读取 `target/bfe-neko-builds/latest.json`。实际测试同时使用本次的 EXE 和组装后的 05，见[后台实机说明](../../../../../../../tools/bhe_background_test/README.md)。

在候选目录运行 `StudioTest` 时可用 JVM 参数 `-Dstage.gameDir=...` 指向独立的 `game`。`HellPilotAiTest` 还可通过 `-Dstage.ai.mekDir=...` 读取按加载顺序整理、尚未追加 `HELL_EX` 的 MEK 和同名 WAZ，分别核对默认和追加 AI 表。

## 早期独立槽位实验

以下设计图、月詠与 Nanoha 的对应表及旧入口记录 `TransferTest` 当时的独立转译方式。现行多角色组合使用上面的串行入口。
### 旧流程架构

```mermaid
flowchart TB
    subgraph 入口["入口"]
        TEST["TransferTest.java<br/>testPipeline()"]
    end

    subgraph 流程["TransMekaPipeline 6步流程"]
        S1["Step1: BatVoice深拷贝<br/>BatVoiceConverter"]
        S2["Step2: GRP注册表替换<br/>GrpRegistryUpdater"]
        S3["Step3: SpriteIndexMap构建<br/>SpriteGroupIndexMapper"]
        S4["Step4: 资源转换<br/>MekConverter / WazConverter / SpmConverter"]
        S5["Step5: 索引回写<br/>alignMekIndex()"]
        S6["Step6: UI替换<br/>UiSpmReplacer"]
    end

    subgraph 输出["输出"]
        WRITER["TransMekaOutputWriter"]
        COPIER["StaticAssetCopier"]
        PAC["Update3_&lt;baseKey&gt;.pac"]
    end

    TEST --> S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> WRITER --> PAC
    S6 --> COPIER
```

---

## 文件关系

```mermaid
flowchart TB
    subgraph GRP["GRP 注册表"]
        MEKA["MekaGroup.grp"]
        WAZA["WazaGroup.grp"]
        SPRITE["SpriteGroup.grp"]
        VOICE["BatVoice.grp"]
    end

    subgraph MEK["mek 文件"]
        BASIC["MekBasicInfo<br/>wazFileSequence<br/>spmFileSequence"]
        MATERIAL["MekMaterialBlock<br/>spriteGroups[]"]
        VOICEINFO["MekVoiceInfo<br/>groupId"]
    end

    subgraph WAZ["waz 文件"]
        SPRITE_EV["CEventSprite<br/>spmFileSequence"]
    end

    BASIC -->|"索引"| WAZA
    BASIC -->|"索引"| SPRITE
    MATERIAL -->|"数组索引"| SPRITE
    VOICEINFO -->|"groupId"| VOICE
    SPRITE_EV -->|"索引"| SPRITE
```

---

## 索引映射 (Tsukuyomi → Nanoha)

```mermaid
flowchart LR
    subgraph BHE["BHE"]
        B1["mekagroup[2]"]
        B2["wazagroup[11]"]
        B3["spritegroup[13]"]
        B4["batvoice[1]"]
    end

    subgraph BSDX["BSDX (保留Nanoha key)"]
        D1["mekagroup[4]"]
        D2["wazagroup[15]"]
        D3["spritegroup[57]"]
        D4["batvoice[2]"]
    end

    B1 -->|"替换"| D1
    B2 -->|"替换"| D2
    B3 -->|"替换"| D3
    B4 -->|"替换"| D4
```

**输出文件名**: `nanoha.mek`, `nanoha.waz`, `zako_021a.spm` (沿用Nanoha槽位)

---

## WAZ 槽位映射 (83→72)

```mermaid
flowchart LR
    subgraph 丢弃["BHE独有槽位 (丢弃)"]
        X1["23: 速度XYZ"]
        X2["35: 標的"]
        X3["38: 技ツール"]
        X4["40: ハイパーアーマー"]
        X5["43: 死亡"]
        X6["52: CPU特殊"]
        X7["62: 属性"]
        X8["66-69: マルチロック"]
    end

    subgraph 特殊["特殊处理"]
        S37["BHE slot37: CEventFreeParam<br/>↓<br/>BSDX slot35: CEventVal<br/>取 buffer==0 的数据"]
    end

    style X1 fill:#f66
    style X2 fill:#f66
    style X3 fill:#f66
    style X4 fill:#f66
    style X5 fill:#f66
    style X6 fill:#f66
    style X7 fill:#f66
    style X8 fill:#f66
    style S37 fill:#ff9
```

**代码**: `WazConverter.java:271-384` (bheToBsdxSlotMap)

---

## MekMaterialBlock.spriteGroups 转换

```mermaid
flowchart LR
    BHE["BHE: [actionGroupNum, actionNum, ...]<br/>成对数据"]
    CONV["转换逻辑:<br/>1. spriteIndexMap重映射数组索引<br/>2. 取每对第一项"]
    BSDX["BSDX: [actionGroupNum, ...]<br/>单值列表"]

    BHE --> CONV --> BSDX
```

**代码**: `MekMaterialConverter.java:91-144`

---

## 代码位置

| 模块 | 文件 | 关键方法 |
|------|------|----------|
| 流程编排 | `TransMekaPipeline.java` | `execute()` |
| BatVoice | `BatVoiceConverter.java` | `convert()` |
| GRP更新 | `GrpRegistryUpdater.java` | `findXxxByCode()`, `replaceXxxAtIndex()` |
| Sprite映射 | `SpriteGroupIndexMapper.java` | `buildMapByName()` |
| Mek转换 | `MekConverter.java` | `convert()` |
| Mek AI | `MekAiConverter.java` | `convert()` |
| Mek Voice | `MekVoiceConverter.java` | `convert()` |
| Mek Material | `MekMaterialConverter.java` | `convert()`, `convertSpriteGroups()` |
| Waz转换 | `WazConverter.java` | `convert()`, `bheToBsdxSlotMap()` |
| Waz校验 | `WazSequenceSanitizer.java` | `sanitize()` |
| Spm转换 | `SpmConverter.java` | `convert()` |
| UI替换 | `UiSpmReplacer.java` | `replaceNanohaWithTsukuyomi()` |
| 输出 | `TransMekaOutputWriter.java` | `write()` |
| 资源复制 | `StaticAssetCopier.java` | `copy()` |

---

## AKAO 迁移分支

`AKAO / moribito_2` 不属于这套 README 上面描述的 `BHE -> BSDX` 转译主线。

它的正确口径是：

- `BSDX-compatible package graft`
- 也就是把同引擎、不同游戏的 BSDX 同构资源包，作为新角色 graft 到主 BSDX

因此它和 `Tsukuyomi -> Nanoha` 这种“覆盖目标槽位”的流程不同：

1. 它不是从 BHE 语义重编译过来
2. 它不是默认覆盖旧槽位
3. 它的目标是 **真追加一个新角色**

当前推荐把 `AKAO` 写成单独 pipeline：

```mermaid
flowchart TB
    A[DeserializePackage<br/>game/jinki] --> B[BuildDiffManifest<br/>reuse/import]
    B --> C[AppendGrpEntries<br/>Meka/Waza/Sprite/BatVoice]
    C --> D[SyncProgramMaterial]
    D --> E[RebindMekIndices]
    E --> F[RebindWazIndices]
    F --> G[ImportStaticAssets]
    G --> H[PatchMenuData]
    H --> I[PatchExeCapacities]
```

关键区别：

- `AppendGrpEntries` 不是覆盖旧槽位，而是追加 `AKAO` 和 `0001 -> moribito_2.spm`
- `RebindMekIndices / RebindWazIndices` 不是走 BHE slot map，而是走目标 BSDX 新索引回写
- `PatchExeCapacities` 第一优先不是 `153`，而是先验证 `103` 这一侧的机体运行时容量

详细方案见：

- `src/main/resources/research/06-akao-bsdx-graft-plan.md`

后续如果要把 `AKAO` 真的写进现有 pipeline 代码，建议新开一条：

- `AkaoGraftPipeline`

而不是把它硬塞进现有 `TransMekaPipeline.execute()` 里混着走。

---

## 已修复问题

| Bug | 文件:行号 | 问题 | 修复 |
|-----|-----------|------|------|
| #1 | `WazConverter.java:122` | slot37 buffer条件写反 | `buffer == 0` + break |
| #2 | `MekMaterialConverter.java:22` | CLEAR_MATERIAL_GROUPS=true | 改为 false |
| #3 | `MekVoiceConverter.java:15` | CLEAR_VOICE_TABLES=true | 改为 false |
| #4 | `MekMaterialConverter.java:91-144` | spriteIndexMap误用于actionGroupNum | 改为重映射数组索引 |
| #5 | 12个trans*方法 | `BeanUtil.copyProperties`覆盖typeId | 在copyProperties后恢复`inner.typeId = XXX_TYPES[i].getType()` |
| #6 | `WazConverter.java:120-124` | slot37→35时CEventVal字段为null | 添加默认值初始化 `int1=0,int2=0,int3=0,int4=0` |

### #5 typeId恢复 - 涉及文件

| 文件 | 行号 |
|------|------|
| `CEventHit.java` | 403 |
| `CEventNokezori.java` | 207 |
| `CEventCharge.java` | 140 |
| `CEventCamera.java` | 146 |
| `CEventHeight.java` | 148 |
| `CEventEscape.java` | 183 |
| `CEventStatus.java` | 210 |
| `CEventEffect.java` | 245 |
| `CEventRadialLine.java` | 199 |
| `CEventScreenLine.java` | 187 |
| `CEventScreenEffect.java` | 160 |
| `CEventCpuButton.java` | 181 |

---

## 待解决

- `MekVoiceInfo.groupId`: BHE范围6-62 > BSDX组数30
- `wazagroup.param`: BHE/BSDX同名参数不一致
- `segroup`: 已纳入映射流程，按 `seFileName` 映射并自动补齐到 BSDX `segroup[11]`；`CEventSe.byteDataList` 的 `(group,seq)` 引用会重写
- `skillInfoUnknownList`: 部分槽位被丢弃

---

## 运行旧实验

```bash
mvn "-Dtest=com.giga.nexas.bhe2bsdx.TransferTest#testPipeline" test
```

旧实验在 `src/main/resources/testBhe/` 下按源机体输出，封包文件名为 `Update3_<baseKey>.pac`。
