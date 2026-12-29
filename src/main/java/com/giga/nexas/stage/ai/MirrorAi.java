package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.io.MekProfileWriter;
import com.giga.nexas.stage.ai.tactics.ImportedPilot;

import cn.hutool.core.bean.BeanUtil;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;

/** 镜像关专用末表。关卡必须显式选用 HELL_EX，原关卡继续引用原编号。 */
public final class MirrorAi {
    private static final String PROFILE = "HELL_EX";

    private record Pilot(String file, String name, int waz, int sprite, List<String> stock,
                         ImportedPilot guest) {}

    private static Pilot stock(String basename, String name, int waz, int sprite, String... profiles) {
        return new Pilot(basename + ".mek", name, waz, sprite, List.of(profiles), null);
    }

    private static Pilot guest(ImportedPilot pilot, int waz, int sprite) {
        return new Pilot(HellPilotAi.fileName(pilot.id()), pilot.name(), waz, sprite,
                List.of("DEFAULT", "TAKKLE_ONLY"), pilot);
    }

    // DX 1.08 MekaGroup、MEK 内部名、动作组、图组与原 CPU 表顺序。空和黑空共用动作组，
    // 仅看英文名无法区分。アーチャン原有第 0 表的代码确实是 0001。
    private static final Map<Integer, Pilot> PILOTS = Map.ofEntries(
            entry(1, stock("masa", "SHADOW WOLF \"GAI\"", 10, 10, "DEFAULT", "SCHOOL")),
            entry(2, stock("rain_past", "AIGIS", 13, 13, "DEFAULT", "ATTACK")),
            entry(3, stock("rain", "AIGIS GUARD", 14, 14, "DEFAULT", "YUME", "LIGHT")),
            entry(4, stock("nanoha", "NIRUNNER", 15, 57, "DEFAULT", "TRIAL")),
            entry(5, stock("chinatsu1", "SHADOW WOLF \"RIN\"", 11, 11, "DEFAULT", "WEAK")),
            entry(6, stock("chinatsu2", "CRIMSON LOTUS", 12, 12, "DEFAULT", "LIGHT")),
            entry(7, stock("aki", "SILPHA", 16, 38, "DEFAULT", "ESCAPE")),
            entry(8, stock("makoto", "NEIGE-AILE", 17, 15, "DEFAULT", "LIGHT")),
            entry(9, stock("sora", "SHADOW WOLF \"SAE\"", 26, 24, "DEFAULT")),
            entry(10, stock("sora2", "SHADOW WOLF \"SAE\"", 26, 25, "DEFAULT")),
            entry(11, stock("gilberto", "NOBLE VERTU", 18, 16, "DEFAULT", "WEAK", "ESCAPE", "SCHOOL")),
            entry(12, stock("naoki", "MIRAGE WOLF", 19, 17, "DEFAULT", "SCHOOL")),
            entry(13, stock("sidsel", "HRAESVELGR", 20, 18, "DEFAULT", "LIGHT")),
            entry(14, stock("mohawk", "MEGINGJORD", 21, 19, "DEFAULT", "LIGHT")),
            entry(15, stock("eizi", "NIDHOGG", 22, 20, "DEFAULT", "LIGHT")),
            entry(16, stock("isao", "TYRANT GIGAS", 23, 21, "DEFAULT")),
            entry(17, stock("gregory", "BAPTIZEIN", 24, 22, "DEFAULT", "WEAK")),
            entry(21, stock("noi", "IMU KUN", 28, 27, "DEFAULT", "TRIAL")),
            entry(22, stock("chris", "GRIMBAPHOMET", 29, 30, "DEFAULT")),
            entry(24, stock("sizuka", "SIZUKA IZUMI", 31, 28, "DEFAULT")),
            entry(25, stock("yukie", "YUKIE MAYUZUMI", 32, 29, "DEFAULT")),
            entry(50, stock("zako127a", "MIRAGE", 81, 90, "DEFAULT")),
            entry(54, stock("zako203a", "URCHIN", 86, 95, "0001")),
            entry(91, stock("zako015b", "HANOMAG TWO", 103, 52, "DEFAULT")),
            entry(123, guest(ImportedPilot.SHINDOU, 130, 161)),
            entry(124, guest(ImportedPilot.KIYOKA, 131, 162)),
            entry(125, guest(ImportedPilot.HIYORI, 132, 163)),
            entry(126, guest(ImportedPilot.FAU, 133, 164)));

    private MirrorAi() {}

    public static Set<Integer> mekaIds() { return PILOTS.keySet(); }
    public static boolean supports(int id) { return PILOTS.containsKey(id); }
    public static String fileName(int id) { return pilot(id).file(); }
    public static int profileIndex(int id) { return pilot(id).stock().size(); }

    private static Pilot pilot(int id) {
        var pilot = PILOTS.get(id);
        if (pilot == null) throw new IllegalArgumentException("No mirror AI for unit " + id);
        return pilot;
    }

    public static byte[] patch(int id, byte[] original) throws IOException {
        var pilot = pilot(id);
        var mek = new MekParser().parse(original, pilot.file(), "windows-31j");
        var info = mek.getMekBasicInfo();
        var legacy = mek.getMekAiInfoList();
        var profiles = new ArrayList<>(legacy);
        int slot = pilot.stock().size();
        if (profiles.size() == slot + 1 && PROFILE.equals(profiles.get(slot).getAiTypeEnglish())) {
            profiles.remove(slot);
        }
        if (!pilot.name().equals(info.getMekNameEnglish()) || info.getWazFileSequence() != pilot.waz()
                || info.getSpmFileSequence() != pilot.sprite()
                || !pilot.stock().equals(profiles.stream().map(Mek.MekAiInfo::getAiTypeEnglish).toList())) {
            throw new IOException("Unexpected unit or original CPU profiles in " + pilot.file());
        }
        var extra = new Mek.MekAiInfo();
        extra.setAiTypeJapanese("地獄");
        extra.setAiTypeEnglish(PROFILE);
        extra.setCpuEventList(tactics(pilot, mek));
        profiles.add(extra);
        mek.setMekAiInfoList(profiles);
        return MekProfileWriter.writeLast(original, mek, legacy, slot);
    }

    private static List<CCpuEvent> tactics(Pilot pilot, Mek mek) throws IOException {
        // PS2 四人已有按招式名解析的 campaign 战术。原版按原生事件复用各自距离、
        // 高度、反应目标、热量、FC 门槛与移动路线，不能按同类武器号跨角色借招。
        boolean guest = pilot.guest() != null;
        var source = guest ? pilot.guest().events(mek, true)
                : mek.getMekAiInfoList().get(0).getCpuEventList();
        var events = new ArrayList<CCpuEvent>();
        boolean canOpen = false;
        for (var event : source) {
            CCpuEvent copy;
            if (event instanceof CCpuEventAttack attack) {
                int slot = attack.getMekWeaponInfoMapNo();
                var weapon = mek.getMekWeaponInfoMap().get(slot);
                if (weapon == null || slot < 0 || slot >= mek.getMekMaterialBlock().getTrailingEntries().size()
                        || weapon.getWazSequence() < 0) {
                    throw new IOException("Missing attack or material " + pilot.file() + "/" + slot);
                }
                if ((weapon.getWeaponIdentifier() & 2) != 0 || weapon.getWeaponCategory() < 0
                        || weapon.getWeaponCategory() > 1 || weapon.getWeaponName().startsWith("SCRIPT")
                        || weapon.getWeaponSequence().startsWith("SCR_")) continue;
                copy = new CCpuEventAttack();
                BeanUtil.copyProperties(attack, copy);
                // 万分比。仅当原触发条件限定为目标受击状态时，额外提高追击率。
                boolean follow = (attack.getInt26() & 0xC0) != 0 && (attack.getInt26() & 0x3F) == 0;
                copy.setActivationProbability(boost(attack.getActivationProbability(), guest ? 8 : follow ? 6 : 4));
                canOpen |= weapon.getWeaponCategory() == 0 && copy.getActivationProbability() > 0
                        && (copy.getInt25() & 0x2000) != 0 && (copy.getInt26() & 0x3F) != 0;
            } else if (event instanceof CCpuEventMove move) {
                copy = new CCpuEventMove();
                BeanUtil.copyProperties(move, copy);
                // 搜索冲刺、接近至指定距离时更积极。绕障、后撤、散热等其它移动仍按原概率。
                if (!guest && (move.getMoveType() == 4 || move.getInt20() > 0)) {
                    copy.setActivationProbability(boost(move.getActivationProbability(), 2));
                }
            } else {
                throw new IOException("Unknown mirror CPU event in " + pilot.file());
            }
            copy.setActivationProbabilityWhenCounter(boost(event.getActivationProbabilityWhenCounter(), 4));
            events.add(copy);
        }
        if (!canOpen) throw new IOException("No ordinary opening attack in " + pilot.file());
        return events;
    }

    private static int boost(int probability, int factor) {
        return probability <= 0 ? probability : (int) Math.min(10_000L, (long) probability * factor);
    }
}
