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
        var baseline = new TsukuyomiBsdxBaselineBundle();
        var plan = new BheCommonProjectileAppendPlan();
        attachProjectile(baseline, plan, 5, "tama05.waz", "◆凪：転移剣：横", 9);
        attachProjectile(baseline, plan, 4, "tama04.waz", "◆凪：単発リフレクション", 8);
        var converted = new TsukuyomiConvertedBundle(); converted.setCommonProjectileAppendPlan(plan);
        converted.setPreparedBaselineBundle(baseline);
        context.setConvertedBundle(converted); context.setBaseline(baseline);
        for (var skill : context.getReboundWaz().getSkillList()) if (skill != null)
            for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection())
                for (var value : unit.getSkillInfoObjectList()) if (value instanceof CEventEffect effect)
                    for (var sub : effect.getCeventEffectUnitList()) if (sub.getData() instanceof CEventWazaSelect reference
                            && plan.getSourceWazIndexToTargetIndex().containsKey(reference.getWazFileNo())) {
                        int sourceGroup = reference.getWazFileNo();
                        reference.setWazFileNo(plan.getSourceWazIndexToTargetIndex().get(sourceGroup));
                        reference.setWazSequenceNo(plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup) + reference.getWazSequenceNo());
                    }
    }

    private static void attachProjectile(TsukuyomiBsdxBaselineBundle baseline, BheCommonProjectileAppendPlan plan,
                                         int sourceGroup, String file, String identity, int targetGroup) throws Exception {
        var raw = (com.giga.nexas.dto.bhe.waz.Waz) new BheBinService().parse(
                "src/main/resources/game/bhe/waz/" + file, "windows-31j").getData();
        Waz converted = new BheToBsdxWazConverter().convert(raw);
        Waz.Skill donor = converted.getSkillList().stream().filter(s -> s != null && identity.equals(s.getSkillNameJapanese()))
                .findFirst().orElseThrow();
        Waz single = new Waz();
        single.getSkillList().add(donor);
        new BheInfoCollectionObjectGraphRewriter().rewrite(single, "NagiCommonFixture");
        JsonNode tree = JSON.valueToTree(single.getSkillList().get(0));
        relocate(tree);
        converted.getSkillList().set(converted.getSkillList().indexOf(donor), JSON.treeToValue(tree, Waz.Skill.class));
        Waz host = new Waz();
        for (int i = 0; i < 32; i++) host.getSkillList().add(new Waz.Skill());
        plan.getSourceWazIndexToTargetSkillBase().put(sourceGroup, host.getSkillList().size());
        host.getSkillList().addAll(converted.getSkillList());
        baseline.getWazByFileName().put(file, host);
        plan.getSourceWazIndexToTargetIndex().put(sourceGroup, targetGroup);
        plan.getSourceWazIndexToTargetFileName().put(sourceGroup, file);
        plan.getSourceWazIndexToTargetSkillCount().put(sourceGroup, converted.getSkillList().size());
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
