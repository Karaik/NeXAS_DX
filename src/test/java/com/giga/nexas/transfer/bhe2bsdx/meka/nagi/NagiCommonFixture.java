package com.giga.nexas.transfer.bhe2bsdx.meka.nagi;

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

/** Real common donor with deliberately different final indices; never reads generated target output. */
final class NagiCommonFixture {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void attach(FollowupMekaContext context) throws Exception {
        var raw = (com.giga.nexas.dto.bhe.waz.Waz) new BheBinService().parse(
                "src/main/resources/game/bhe/waz/tama05.waz", "windows-31j").getData();
        Waz convertedCommon = new BheToBsdxWazConverter().convert(raw);
        Waz single = new Waz(); single.getSkillList().add(convertedCommon.getSkillList().get(322));
        new BheInfoCollectionObjectGraphRewriter().rewrite(single, "NagiCommonFixture");
        JsonNode finalTree = JSON.valueToTree(single.getSkillList().get(0));
        relocate(finalTree);
        convertedCommon.getSkillList().set(322, JSON.treeToValue(finalTree, Waz.Skill.class));
        Waz host = new Waz();
        for (int i = 0; i < 32; i++) host.getSkillList().add(new Waz.Skill());
        host.getSkillList().addAll(convertedCommon.getSkillList());
        var baseline = new TsukuyomiBsdxBaselineBundle(); baseline.getWazByFileName().put("tama05.waz", host);
        var plan = new BheCommonProjectileAppendPlan();
        plan.getSourceWazIndexToTargetIndex().put(5, 9);
        plan.getSourceWazIndexToTargetFileName().put(5, "tama05.waz");
        plan.getSourceWazIndexToTargetSkillBase().put(5, 32);
        plan.getSourceWazIndexToTargetSkillCount().put(5, convertedCommon.getSkillList().size());
        var converted = new TsukuyomiConvertedBundle(); converted.setCommonProjectileAppendPlan(plan);
        converted.setPreparedBaselineBundle(baseline);
        context.setConvertedBundle(converted); context.setBaseline(baseline);
        for (var skill : context.getReboundWaz().getSkillList()) if (skill != null)
            for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection())
                for (var value : unit.getSkillInfoObjectList()) if (value instanceof CEventEffect effect)
                    for (var sub : effect.getCeventEffectUnitList()) if (sub.getData() instanceof CEventWazaSelect reference
                            && Integer.valueOf(5).equals(reference.getWazFileNo())) {
                        reference.setWazFileNo(9); reference.setWazSequenceNo(32 + reference.getWazSequenceNo());
                    }
    }

    private static void relocate(JsonNode node) {
        if (node instanceof ObjectNode object) {
            if (object.has("spmFileSequence") && object.path("spmFileSequence").asInt() == 0) {
                object.put("spmFileSequence", 17);
                object.put("actionGroupNumber", object.path("actionGroupNumber").asInt() + 800);
            }
            if (object.has("wazFileNo")) {
                int group = object.path("wazFileNo").asInt();
                if (group == 5 || group == 0) {
                    object.put("wazFileNo", group == 5 ? 9 : 2);
                    object.put("wazSequenceNo", object.path("wazSequenceNo").asInt() + (group == 5 ? 32 : 100));
                }
            }
        }
        node.forEach(NagiCommonFixture::relocate);
    }
}
