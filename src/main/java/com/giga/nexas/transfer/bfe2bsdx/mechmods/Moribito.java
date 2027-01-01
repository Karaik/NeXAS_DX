package com.giga.nexas.transfer.bfe2bsdx.mechmods;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.IntStream;

import static com.giga.nexas.transfer.bfe2bsdx.mechmods.V3Files.check;

/** v3 builds on our existing enhanced JINKI actions. Keep the two WAZ aliases in lockstep. */
final class Moribito {
    private static final String DESCRIPTION = "柊赤緒が操る人型兵器で、シュミクラムとは異なる機体です。"
            + "拳や蹴り、ロッドによる接近戦を軸に、アームガンや機銃砲、試作砲といった火器も使いこなします。";

    private Moribito() {}

    static void install(V3Files files, WazaGroupGrp groups) throws IOException {
        var mek = files.inherited("Akao.mek", Mek.class);
        var weapons = mek.getMekWeaponInfoMap();
        check(weapons.size() == 22 && "SHOOTINGSPEARE".equals(weapons.get(15).getWeaponSequence())
                && weapons.get(15).getWazSequence() == 26 && weapons.get(21).getWeaponCategory() == 2,
                "unexpected Moribito equipment");
        mek.getMekBasicInfo().setMekDescription(DESCRIPTION);
        for (int id = 0; id < 21; id++) weapons.get(id).setHeatMinConsumption(0);
        spear(files, groups, mek.getMekMaterialBlock().getTrailingEntries().get(15));
        files.write("Akao.mek", mek);
    }

    /**
     * The published v3 table lists one extra 225-point explosion (4% minimum).
     * Our air spear originally invoked a visual-only blast. Use DX's BOM01 on a private
     * copy of that shot. Neither shared Bomb 135 nor the original projectile is changed.
     */
    private static void spear(V3Files files, WazaGroupGrp groups, Mek.MekMaterialBlock.PluginEntry preload)
            throws IOException {
        var blast = files.inherited("Bomb.waz", Waz.class).getSkillList().get(0);
        var hit = blast.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 41).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventHit.class::cast).findFirst().orElseThrow();
        var damage = hit.getCeventHitUnitList().stream().filter(e -> e.getUnitSlotNum() == 6)
                .map(e -> (CEventTerm) e.getData()).findFirst().orElseThrow().getBsdxInfoCollectionList().get(0);
        check("BOM01".equals(blast.getSkillNameEnglish()) && hit.getHitCount() == 1 && hit.getMinDamage() == 10
                && damage.getTypeList().equals(List.of(0)) && damage.getParamList().equals(List.of(150)),
                "unexpected DX explosion");
        var missiles = files.inherited("Tama05.waz", Waz.class);
        var table = groups.getWazaList().get(5);
        var shots = missiles.getSkillList();
        var air = shots.get(151);
        check("Tama05".equalsIgnoreCase(table.getWazaDisplayName()) && table.getParam() == shots.size()
                && "空中シューティングスピア:赤緒".equals(air.getSkillNameJapanese()), "air spear layout");
        var copy = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .convertValue(air, Waz.Skill.class);
        copy.setSkillNameEnglish("AKAO_V3_AIR_SPEAR");
        launch(copy, 2, 7, 135).setWazSequenceNo(0);
        var main = files.inherited("Akao.waz", Waz.class);
        var spear = main.getSkillList().get(26);
        check("SHOOTINGSPEARE".equals(spear.getSkillNameEnglish()) && Files.mismatch(
                files.output().resolve("Akao.waz"), files.output().resolve("赤緒.waz")) == -1, "Akao aliases");
        launch(spear, 5, 5, 151).setWazSequenceNo(shots.size());
        shots.add(copy);
        table.setParam(shots.size());
        // BOM01 draws bomb.spm animation 0, emits Effect 2 (Smoke 12), and plays SE 0/3.
        include(preload.getSpriteGroups(), 1, 0, 1, 2);
        include(preload.getSpriteGroups(), 3, 11);
        include(preload.getSeGroups(), 0, 3);
        files.write("Tama05.waz", missiles);
        files.write("Akao.waz", main);
        files.write("赤緒.waz", main);
    }

    private static void include(List<int[]> groups, int id, int... additions) {
        groups.set(id, IntStream.concat(IntStream.of(groups.get(id)), IntStream.of(additions))
                .distinct().sorted().toArray());
    }

    private static CEventWazaSelect launch(Waz.Skill skill, int phase, int group, int index) throws IOException {
        var links = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 48).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventEffect.class::cast).flatMap(e -> e.getCeventEffectUnitList().stream())
                .map(e -> e.getData()).filter(CEventWazaSelect.class::isInstance).map(CEventWazaSelect.class::cast)
                .filter(r -> r.getWazFileNo() == group && r.getWazSequenceNo() == index).toList();
        check(links.size() == 1, "unexpected spear launch");
        return links.get(0);
    }
}
