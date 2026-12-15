package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiConvertedBundle;

/** Real beam and gunpod donors with relocated final file and resource indices. */
final class MotokiCommonFixture {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void attach(FollowupMekaContext context) throws Exception {
        var baseline = new TsukuyomiBsdxBaselineBundle();
        baseline.setWazaGroupGrp(new WazaGroupGrp());
        var plan = new BheCommonProjectileAppendPlan();
        attachHost(context, baseline, plan, 4, "tama04", 13, 48, "◆礎：直進ビーム");
        attachHost(context, baseline, plan, 1, "tama01", 11, 33, "◆礎：ガンポッド");
        var converted = new TsukuyomiConvertedBundle();
        converted.setCommonProjectileAppendPlan(plan);
        converted.setPreparedBaselineBundle(baseline);
        context.setConvertedBundle(converted);
        context.setBaseline(baseline);
    }

    private static void attachHost(FollowupMekaContext context, TsukuyomiBsdxBaselineBundle baseline,
                                   BheCommonProjectileAppendPlan plan, int sourceGroup, String code,
                                   int targetGroup, int base, String japanese) throws Exception {
        String file = code + ".waz";
        var raw = (com.giga.nexas.dto.bhe.waz.Waz) new BheBinService().parse(
                "src/main/resources/game/bhe/waz/" + file, "windows-31j").getData();
        Waz common = new BheToBsdxWazConverter().convert(raw);
        var source = common.getSkillList().stream().filter(s -> japanese.equals(s.getSkillNameJapanese()))
                .findFirst().orElseThrow();
        Waz single = new Waz();
        single.getSkillList().add(source);
        new BheInfoCollectionObjectGraphRewriter().rewrite(single, "MotokiCommonFixture");
        JsonNode finalTree = JSON.valueToTree(source);
        relocate(finalTree);
        common.getSkillList().set(common.getSkillList().indexOf(source), JSON.treeToValue(finalTree, Waz.Skill.class));
        Waz host = new Waz();
        for (int i = 0; i < base; i++) host.getSkillList().add(new Waz.Skill());
        host.getSkillList().addAll(common.getSkillList());
        baseline.getWazByFileName().put(file, host);
        var rows = baseline.getWazaGroupGrp().getWazaList();
        while (rows.size() <= targetGroup) rows.add(new WazaGroupGrp.WazaGroupEntry());
        var row = rows.get(targetGroup);
        row.setExistFlag(1); row.setWazaCodeName(code); row.setWazaName(code); row.setWazaDisplayName(code);
        row.setParam(host.getSkillList().size());
        plan.getSourceWazIndexToTargetIndex().put(sourceGroup, targetGroup);
        plan.getSourceWazIndexToTargetFileName().put(sourceGroup, file);
        plan.getSourceWazIndexToTargetSkillBase().put(sourceGroup, base);
        plan.getSourceWazIndexToTargetSkillCount().put(sourceGroup, common.getSkillList().size());
        for (var skill : context.getReboundWaz().getSkillList()) if (skill != null)
            for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection())
                for (var value : unit.getSkillInfoObjectList()) if (value instanceof CEventEffect effect)
                    for (var sub : effect.getCeventEffectUnitList()) if (sub.getData() instanceof CEventWazaSelect ref
                            && Integer.valueOf(sourceGroup).equals(ref.getWazFileNo())) {
                        ref.setWazFileNo(targetGroup); ref.setWazSequenceNo(base + ref.getWazSequenceNo());
                    }
    }

    private static void relocate(JsonNode node) {
        if (node instanceof ObjectNode object) {
            if (object.has("spmFileSequence") && object.path("spmFileSequence").asInt() >= 0) {
                object.put("spmFileSequence", object.path("spmFileSequence").asInt() + 17);
                object.put("actionGroupNumber", object.path("actionGroupNumber").asInt() + 800);
            }
            if (object.has("wazFileNo") && object.path("wazFileNo").asInt() >= 0) {
                int group = object.path("wazFileNo").asInt();
                object.put("wazFileNo", group == 4 ? 13 : group + 20);
                object.put("wazSequenceNo", object.path("wazSequenceNo").asInt() + (group == 4 ? 48 : 1000));
            }
        }
        node.forEach(MotokiCommonFixture::relocate);
    }
}
