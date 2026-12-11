package com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventNokezori;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;

import java.io.IOException;

/** Give a private projectile the owner's ordinary standing hit reaction. */
public final class PrivateProjectileReaction {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private PrivateProjectileReaction() { }

    public static Waz.Skill source(FollowupMekaContext context, CEventWazaSelect reference) {
        var baseline = context.getBaseline();
        String file = baseline.getWazaGroupGrp().getWazaList().get(reference.getWazFileNo()).getWazaDisplayName() + ".waz";
        var host = baseline.getWazByFileName().entrySet().stream()
                .filter(entry -> file.equalsIgnoreCase(entry.getKey())).findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing projectile host " + file));
        return host.getValue().getSkillList().get(reference.getWazSequenceNo());
    }

    public static Waz.Skill copy(FollowupMekaContext context, CEventWazaSelect reboundProjectile,
                                 CEventHit reactionDonor, String japanese, String english, int... standingSlots) {
        var projectile = duplicate(source(context, reboundProjectile), Waz.Skill.class);
        projectile.setSkillNameJapanese(japanese);
        projectile.setSkillNameEnglish(english);
        CEventNokezori donor = (CEventNokezori) reactionSlot(reactionDonor, 17).getData();
        int[] slots = standingSlots.length == 0 ? new int[]{17} : standingSlots;
        for (var phase : projectile.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection()) {
            if (unit.getUnitQuantity() != 41) continue;
            for (var event : unit.getSkillInfoObjectList()) {
                // A grounded target uses slot 19 when the incoming projectile is airborne.
                for (int slot : slots) {
                    var ground = reactionSlot((CEventHit)event, slot);
                    var reaction = duplicate(donor, CEventNokezori.class);
                    reaction.setStartFrame(ground.getData().getStartFrame());
                    reaction.setEndFrame(ground.getData().getEndFrame());
                    reaction.setInt3(18); // standing and already-staggered hitback windows
                    reaction.setInt4(20);
                    reaction.setInt8(2);  // leave the target near the next melee attack
                    reaction.setInt10(0);
                    ground.setData(reaction);
                }
            }
        }
        return projectile;
    }

    private static CEventHit.CEventHitUnit reactionSlot(CEventHit hit, int slot) {
        return hit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == slot && u.getBuffer() != 0
                        && u.getData() instanceof CEventNokezori).findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing standing hit reaction"));
    }

    private static <T> T duplicate(T value, Class<T> type) {
        try {
            return JSON.readValue(JSON.writeValueAsBytes(value), type);
        } catch (IOException error) {
            throw new IllegalStateException("Could not copy private projectile data", error);
        }
    }
}
