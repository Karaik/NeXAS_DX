package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiConvertedBundle;

/** Real beam donor with relocated final indices, including its original FF payloads. */
final class MotokiCommonFixture {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void attach(FollowupMekaContext context) throws Exception {
        var raw = (com.giga.nexas.dto.bhe.waz.Waz) new BheBinService().parse(
                "src/main/resources/game/bhe/waz/tama04.waz", "windows-31j").getData();
        Waz common = new BheToBsdxWazConverter().convert(raw);
        Waz single = new Waz(); single.getSkillList().add(common.getSkillList().get(200));
        new BheInfoCollectionObjectGraphRewriter().rewrite(single, "MotokiCommonFixture");
        JsonNode finalTree = JSON.valueToTree(single.getSkillList().get(0)); relocate(finalTree);
        common.getSkillList().set(200, JSON.treeToValue(finalTree, Waz.Skill.class));
        Waz host = new Waz();
        for (int i = 0; i < 48; i++) host.getSkillList().add(new Waz.Skill());
        host.getSkillList().addAll(common.getSkillList());
        var baseline = new TsukuyomiBsdxBaselineBundle(); baseline.getWazByFileName().put("tama04.waz", host);
        var plan = new BheCommonProjectileAppendPlan();
        plan.getSourceWazIndexToTargetIndex().put(4, 13);
        plan.getSourceWazIndexToTargetFileName().put(4, "tama04.waz");
        plan.getSourceWazIndexToTargetSkillBase().put(4, 48);
        plan.getSourceWazIndexToTargetSkillCount().put(4, common.getSkillList().size());
        var converted = new TsukuyomiConvertedBundle(); converted.setCommonProjectileAppendPlan(plan);
        converted.setPreparedBaselineBundle(baseline);
        context.setConvertedBundle(converted); context.setBaseline(baseline);
        for (var skill : context.getReboundWaz().getSkillList()) if (skill != null)
            for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection())
                for (var value : unit.getSkillInfoObjectList()) if (value instanceof CEventEffect effect)
                    for (var sub : effect.getCeventEffectUnitList()) if (sub.getData() instanceof CEventWazaSelect reference
                            && Integer.valueOf(4).equals(reference.getWazFileNo())) {
                        reference.setWazFileNo(13); reference.setWazSequenceNo(48 + reference.getWazSequenceNo());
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
