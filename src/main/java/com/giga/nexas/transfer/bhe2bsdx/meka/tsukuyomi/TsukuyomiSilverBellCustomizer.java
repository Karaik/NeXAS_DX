package com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoUnknown;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;

import java.io.IOException;
import java.util.Objects;

/** 只修本轮公共追加段中月詠BIT44的两个不可达射击窗口；必须在cross重绑完成后调用。 */
public final class TsukuyomiSilverBellCustomizer {
    private static final int SOURCE_TAMA03 = 3;
    private static final String JAPANESE = "◆月詠：銀鈴";
    private static final String ENGLISH = "BIT44";
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private TsukuyomiSilverBellCustomizer() { }

    public static void customizeAppended(TsukuyomiBsdxBaselineBundle baseline,
                                         BheCommonProjectileAppendPlan plan) {
        if (plan == null || plan.getSourceWazIndexToTargetIndex().get(SOURCE_TAMA03) == null) return;
        String hostName = plan.getSourceWazIndexToTargetFileName().get(SOURCE_TAMA03);
        Integer base = plan.getSourceWazIndexToTargetSkillBase().get(SOURCE_TAMA03);
        Integer count = plan.getSourceWazIndexToTargetSkillCount().get(SOURCE_TAMA03);
        if (baseline == null || baseline.getWazByFileName() == null || hostName == null
                || base == null || count == null || base < 0 || count < 0) {
            throw invalid("缺少源Tama03的宿主或本轮追加范围");
        }
        var hosts = baseline.getWazByFileName().entrySet().stream()
                .filter(entry -> hostName.equalsIgnoreCase(entry.getKey())).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null
                || hosts.get(0).getValue().getSkillList() == null) {
            throw invalid("公共宿主不存在或身份不唯一: " + hostName);
        }
        Waz host = hosts.get(0).getValue();
        if ((long) base + count > host.getSkillList().size()) throw invalid("本轮追加范围越界");
        int targetIndex = -1;
        for (int index = base; index < base + count; index++) {
            Waz.Skill candidate = host.getSkillList().get(index);
            if (candidate == null) continue;
            boolean japanese = JAPANESE.equals(candidate.getSkillNameJapanese());
            boolean english = ENGLISH.equals(candidate.getSkillNameEnglish());
            if (!japanese && !english) continue;
            if (!japanese || !english || targetIndex >= 0) throw invalid("本轮BIT44双名不一致或不唯一");
            targetIndex = index;
        }
        if (targetIndex < 0) return;
        Waz.Skill original = host.getSkillList().get(targetIndex);
        if (original.getPhasesInfo() == null || original.getPhasesInfo().size() < 2
                || !Objects.equals(original.getPhaseQuantity(), original.getPhasesInfo().size()))
            throw invalid("BIT44的phase表不完整");

        // addAll后的宿主与convertedBundle共享Skill；只替换独立深副本，保留源视图和原DX前缀。
        Waz.Skill copy;
        try {
            copy = JSON.readValue(JSON.writeValueAsBytes(original), Waz.Skill.class);
        } catch (IOException error) {
            throw new IllegalStateException("月詠銀鈴DTO深复制失败", error);
        }
        for (int phase = 0; phase < 2; phase++) {
            SkillUnit slot = changeSlot(copy, phase);
            if (slot.getSkillInfoUnknownList().isEmpty()) continue;
            CEventChange firing = firingChange(slot);
            SkillInfoUnknown loop = slot.getSkillInfoUnknownList().get(0);
            firing.setStartFrame(loop.getStartFrame());
            firing.setEndFrame(loop.getEndFrame());
        }
        host.getSkillList().set(targetIndex, copy);
    }

    private static CEventChange firingChange(SkillUnit slot) {
        var changes = slot.getSkillInfoObjectList().stream().filter(CEventChange.class::isInstance).map(CEventChange.class::cast).toList();
        if (changes.size() < 2) throw invalid("射击Change节点缺失");
        return changes.get(1);
    }

    private static SkillUnit changeSlot(Waz.Skill skill, int phase) {
        var data = skill.getPhasesInfo().get(phase);
        if (data == null || data.getSkillUnitCollection() == null) throw invalid("phase" + phase + "为空");
        var slots = data.getSkillUnitCollection().stream()
                .filter(unit -> unit != null && Integer.valueOf(71).equals(unit.getUnitQuantity())).toList();
        if (slots.size() != 1) throw invalid("phase" + phase + "的Change槽不唯一");
        return slots.get(0);
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException("月詠銀鈴拒绝: " + message);
    }
}
