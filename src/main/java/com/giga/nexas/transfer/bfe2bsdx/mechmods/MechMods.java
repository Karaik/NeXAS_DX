package com.giga.nexas.transfer.bfe2bsdx.mechmods;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bfe2bsdx.voice.LeviathanVoice;
import com.giga.nexas.transfer.bfe2bsdx.voice.TooruVoiceInstaller;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.PadBaselineMekMaterialStep;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.util.InitializerRadialLines;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;

import static com.giga.nexas.transfer.bfe2bsdx.mechmods.V3Files.check;

/** 只更新本项目已有的机体。原作、JINKI、BHE、旧配装及两套透语音的编号都不动。 */
public final class MechMods {
    private MechMods() {}

    /** Defaults for fresh saves. Existing SET rows are never read or overwritten by the pipeline. */
    public static void installDefaults(Path assets, Path tooru, WazaGroupGrp groups) throws IOException {
        var files = new V3Files(Path.of("target/bfe-mechmods-input"), assets, tooru);
        Moribito.install(files, groups);
        var gear = files.inherited("WeaponEquip.dat", Dat.class);
        row(files, gear, 103, "Akao", 0, 1, 5, 2, 3, 6, 4, 7, 10, 11, 12, 13, 18, 21);
        row(files, gear, 114, "Tooru", 0, 1, 2, 3, 4, 8, 10, 12, 18, 19, 32, 39, 66, 87);
        row(files, gear, 115, "Genha", 0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 11, 12, 17, 24);
        // 玲佳以幻代替憐的糸。两套默认装备均按原有物理位置登记。
        row(files, gear, 121, "Leviathan", 0, 1, 2, 3, 5, 6, 7, 8, 9, 10, 14, 4, 12, 16);
        row(files, gear, 122, "Leviathan2", 0, 1, 2, 3, 5, 6, 7, 8, 9, 15, 16, 4, 12, 18);
        files.write("WeaponEquip.dat", gear);
    }

    private static void row(V3Files files, Dat gear, int id, String name, Integer... slots) throws IOException {
        var weapons = files.inherited(name + ".mek", Mek.class).getMekWeaponInfoMap();
        check(slots.length == 14 && Set.of(slots).size() == 14, "bad equipment " + name);
        for (int i = 0; i < slots.length; i++) {
            var weapon = weapons.get(slots[i]);
            check(weapon != null && weapon.getWeaponCategory() == Math.max(0, i - 11)
                    && (weapon.getWeaponIdentifier() & 2) == 0, "invalid " + name + " slot " + i);
        }
        gear.getData().set(id, new ArrayList<>(List.of(slots)));
    }

    public static void install(Path donor, Path assets, Path tooru, Path audio,
                               TsukuyomiBsdxBaselineBundle groups) throws IOException {
        var files = new V3Files(donor, assets, tooru);
        var media = new V3Media(files, groups);
        var actions = new V3Actions(files, media, groups.getWazaGroupGrp());
        var original = files.read("WazaGroup.grp", WazaGroupGrp.class).getWazaList();
        var destination = groups.getWazaGroupGrp().getWazaList();
        var pad = new PadBaselineMekMaterialStep();
        for (var pilot : V3Pilot.values()) {
            var previous = files.inherited(pilot.file + ".mek", Mek.class);
            var mek = files.read(pilot.source + ".mek", Mek.class);
            var waz = files.read(pilot.source + ".waz", Waz.class);
            var incoming = mek.getMekBasicInfo();
            var installed = previous.getMekBasicInfo();
            int slots = 12 + pilot.sourceWeapons();
            check(pilot.file.equalsIgnoreCase(groups.getMekaGroupGrp().getMekaList().get(pilot.id).getMekaName())
                    && installed.getWazFileSequence() == pilot.action && installed.getSpmFileSequence() == pilot.body
                    && media.sprite(pilot, incoming.getSpmFileSequence()) == pilot.body
                    && registered(original.get(incoming.getWazFileSequence()), pilot.source, slots)
                    && registered(destination.get(pilot.action), pilot.file, 12 + pilot.weapons)
                    && waz.getSkillList().size() == slots, "actor or action identity " + pilot.file);
            incoming.setWazFileSequence(pilot.action);
            incoming.setSpmFileSequence(pilot.body);
            incoming.setMekName(installed.getMekName());
            incoming.setMekNameEnglish(installed.getMekNameEnglish());
            incoming.setPilotNameKanji(installed.getPilotNameKanji());
            incoming.setPilotNameRoma(installed.getPilotNameRoma());

            if (pilot == V3Pilot.REIKA) {
                for (var skill : waz.getSkillList()) for (var phase : skill.getPhasesInfo()) {
                    phase.getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 53);
                }
            }
            for (var skill : waz.getSkillList()) actions.bind(skill, pilot);
            media.rebind(pilot, mek, previous);
            preserveEquipment(pilot, mek, waz, previous);
            if (pilot == V3Pilot.TOORU) {
                // The public Tooru build is silent. Install the same PS2 cues on the updated motion timeline.
                TooruVoiceInstaller.install(mek, waz, groups.getBatVoiceGrp(),
                        Path.of("src/main/resources/game/bfe/ps2"), audio);
            }
            if (pilot == V3Pilot.REIKA) LeviathanVoice.restoreReika(mek, waz);
            InitializerRadialLines.addMissing(pilot.file + ".waz", waz);
            pad.padMaterialBlock(mek, groups);
            files.write(pilot.file + ".mek", mek);
            files.write(pilot.file + ".waz", waz);
        }
    }

    private static boolean registered(WazaGroupGrp.WazaGroupEntry entry, String name, int count) {
        return name.equalsIgnoreCase(entry.getWazaDisplayName()) && entry.getParam() == count;
    }

    /** 将装备、技能本体、预载和两张 CPU 表一起按本项目顺序重排。绝不能只挪菜单行。 */
    private static void preserveEquipment(V3Pilot pilot, Mek mek, Waz waz, Mek previous) throws IOException {
        var source = mek.getMekWeaponInfoMap();
        var before = previous.getMekWeaponInfoMap();
        var material = mek.getMekMaterialBlock();
        var moves = new ArrayList<>(waz.getSkillList().subList(0, 12 + pilot.weapons));
        var preloads = new ArrayList<>(material.getTrailingEntries().subList(0, pilot.weapons));
        check(source.size() == pilot.sourceWeapons() && before.size() == pilot.weapons
                && material.getTrailingEntries().size() == pilot.sourceWeapons(), "equipment count " + pilot.file);
        var remapped = new Mek.MekWeaponInfo[pilot.weapons];
        for (int i = 0; i < pilot.sourceWeapons(); i++) {
            int target = pilot.slot(i);
            if (target < 0) {
                String excluded = i == 9 ? "糸" : "永遠の世界";
                check(pilot == V3Pilot.REIKA && excluded.equals(source.get(i).getWeaponName()), "unexpected exclusion");
                continue;
            }
            var original = before.get(target);
            var weapon = source.get(i);
            var skill = waz.getSkillList().get(12 + i);
            check(remapped[target] == null && weapon.getWazSequence() == 12 + i
                    && original.getWazSequence() == 12 + target
                    && weapon.getWeaponSequence().equals(skill.getSkillNameEnglish())
                    && original.getWeaponName().equals(weapon.getWeaponName())
                    && original.getWeaponCategory().equals(weapon.getWeaponCategory())
                    && (original.getWeaponIdentifier() & 2) == (weapon.getWeaponIdentifier() & 2),
                    "equipment identity " + pilot.file + "/" + i + " -> " + target);
            weapon.setWeaponSequence(original.getWeaponSequence());
            weapon.setWazSequence(12 + target);
            skill.setSkillNameEnglish(original.getWeaponSequence());
            remapped[target] = weapon;
            moves.set(12 + target, skill);
            preloads.set(target, material.getTrailingEntries().get(i));
        }
        var ordered = new LinkedHashMap<Integer, Mek.MekWeaponInfo>();
        for (int i = 0; i < remapped.length; i++) ordered.put(i, remapped[i]);
        mek.setMekWeaponInfoMap(ordered);
        waz.setSkillList(moves);
        material.setTrailingEntries(preloads);
        var all = new ArrayList<>(material.getRegularEntries());
        all.addAll(preloads);
        material.setEntries(all);
        var profiles = mek.getMekAiInfoList();
        check(profiles.size() == 2 && "DEFAULT".equals(profiles.get(0).getAiTypeEnglish())
                && "TAKKLE_ONLY".equals(profiles.get(1).getAiTypeEnglish()), "CPU profiles " + pilot.file);
        for (var table : profiles) {
            var events = table.getCpuEventList().iterator();
            while (events.hasNext()) {
                if (events.next() instanceof CCpuEventAttack attack) {
                    int target = pilot.slot(attack.getMekWeaponInfoMapNo());
                    if (target < 0) events.remove();
                    else attack.setMekWeaponInfoMapNo(target);
                }
            }
        }
    }
}
