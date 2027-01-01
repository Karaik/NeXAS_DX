package com.giga.nexas.transfer.bfe2bsdx.mechmods;

import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSe;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventStatus;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.giga.nexas.transfer.bfe2bsdx.mechmods.V3Files.check;

/** Map each shared action once before visiting cross-file chains, including the on-hit effects. */
final class V3Actions {
    private record Tail(String name, int first, int end, int target) {}

    private final Map<Integer, Tail> tails = new LinkedHashMap<>();
    private final V3Media media;
    private static final int SHELL = 259;
    private int reikaShell;

    V3Actions(V3Files files, V3Media media, WazaGroupGrp target) throws IOException {
        this.media = media;
        var source = files.read("WazaGroup.grp", WazaGroupGrp.class).getWazaList();
        var groups = target.getWazaList();
        // Both games use the DX shared prefix. All previous BHE and PS2 actions must keep their IDs.
        for (int id : List.of(2, 4, 6)) {
            int first = switch (id) { case 2 -> 98; case 4 -> 109; default -> 185; };
            var row = source.get(id);
            String name = row.getWazaDisplayName();
            check(name.equalsIgnoreCase(groups.get(id).getWazaDisplayName()) && row.getParam() > first,
                    "bad projectile registration " + id);
            tails.put(id, new Tail(name, first, row.getParam(), groups.get(id).getParam()));
        }
        for (var entry : tails.entrySet()) {
            int id = entry.getKey();
            var tail = entry.getValue();
            String file = tail.name + ".waz";
            var assembled = files.inherited(file, Waz.class);
            var donor = files.read(file, Waz.class).getSkillList();
            var out = assembled.getSkillList();
            check(out.size() == tail.target && donor.size() == tail.end, "action count " + file);
            for (var skill : donor.subList(tail.first, tail.end)) {
                bind(skill, null);
                out.add(skill);
            }
            if (id == 4) {
                // 殻の破裂 is the only shared projectile drawing a Leviathan body. Its
                // copy must use Reika's own preloaded pages even when Renn is absent.
                var shell = files.read(file, Waz.class).getSkillList().get(SHELL);
                check(shell.getSkillNameJapanese().startsWith("殻の破裂"), "wrong shell projectile");
                bind(shell, V3Pilot.REIKA);
                reikaShell = out.size();
                out.add(shell);
            }
            groups.get(id).setParam(out.size());
            files.write(file, assembled);
        }
        landingDust(files);
    }

    /** Effect 104 is invoked directly by DX. The extra branch is guarded by the v3 boss's 257/256 marker. */
    private static void landingDust(V3Files files) throws IOException {
        var effect = files.inherited("Effect.waz", Waz.class);
        var original = effect.getSkillList().get(104);
        var dust = files.read("Effect.waz", Waz.class).getSkillList().get(104);
        check(original.getPhaseQuantity() == 1 && dust.getPhaseQuantity() == 2
                && "地面属性（大）総合".equals(original.getSkillNameJapanese())
                && original.getSkillNameJapanese().equals(dust.getSkillNameJapanese()), "landing dust layout");
        var turn = (CEventChange) dust.getPhasesInfo().get(0).getSkillUnitCollection().get(0)
                .getSkillInfoObjectList().get(0);
        var marker = turn.getBsdxInfoCollectionList1().get(0);
        check(marker.getTypeList().equals(List.of(2, 3, 12, 0)) && marker.getParamList().equals(List.of(257)),
                "unexpected dust trigger");
        effect.getSkillList().set(104, dust);
        files.write("Effect.waz", effect);
    }

    void bind(Waz.Skill skill, V3Pilot pilot) throws IOException {
        if (skill == null) return;
        for (var phase : skill.getPhasesInfo()) for (var row : phase.getSkillUnitCollection()) {
            for (var event : row.getSkillInfoObjectList()) bindEvent(event, pilot);
        }
    }

    private void bindEvent(SkillInfoObject event, V3Pilot pilot) throws IOException {
        if (event instanceof CEventWazaSelect ref) {
            int group = ref.getWazFileNo();
            int number = ref.getWazSequenceNo();
            var tail = tails.get(group);
            if (tail == null) {
                // In this release the remaining calls address the original common effects.
                check(group == 0 && number >= 0 && number < 146, "unexpected link " + group + "/" + number);
            } else {
                check(number >= 0 && number < tail.end, "out-of-range link " + group + "/" + number);
                if (group == 4 && number == SHELL && pilot == V3Pilot.REIKA) {
                    check(reikaShell > 0, "recursive shell dispatch");
                    ref.setWazSequenceNo(reikaShell);
                } else if (number >= tail.first) ref.setWazSequenceNo(tail.target + number - tail.first);
            }
        } else if (event instanceof CEventEffect effect) {
            for (var part : effect.getCeventEffectUnitList()) bindEvent(part.getData(), pilot);
        } else if (event instanceof CEventHit hit) {
            for (var part : hit.getCeventHitUnitList()) bindEvent(part.getData(), pilot);
        } else if (event instanceof CEventStatus status) {
            for (var part : status.getCeventStatusUnitList()) bindEvent(part.getData(), pilot);
        } else if (event instanceof CEventSprite sprite) {
            sprite.setSpmFileSequence(media.sprite(pilot, sprite.getSpmFileSequence()));
        } else if (event instanceof CEventSe se) {
            for (var bytes : se.getByteDataList()) {
                var clip = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                clip.putInt(4, media.sound(clip.getInt(0), clip.getInt(4)));
            }
        } else if (event instanceof CEventVoice voice) {
            check(pilot != null && pilot != V3Pilot.TOORU, "unexpected shared voice");
            for (var bytes : voice.getByteDataList()) {
                var clip = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                clip.putInt(4, media.voice(pilot, clip.getInt(0), clip.getInt(4)));
                clip.putInt(0, pilot.voice);
            }
        }
    }
}
