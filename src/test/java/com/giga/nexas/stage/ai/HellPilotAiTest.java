package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.stage.ai.io.MekProfileWriter;
import com.giga.nexas.stage.ai.tactics.ImportedPilot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HellPilotAiTest {
    private static final String CHARSET = "windows-31j";

    @Test
    void scriptIndicesLeaveExistingTablesInTheirOriginalSlots() {
        assertEquals(Set.of(103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113,
                114, 115, 116, 117, 118, 119, 120, 121, 122), HellPilotAi.mekaIds());
        assertFalse(HellPilotAi.supports(-1));
        assertFalse(HellPilotAi.supports(0));
        assertThrows(IllegalArgumentException.class, () -> HellPilotAi.profileIndex(0));
        assertEquals(1, HellPilotAi.profileIndex(103));
        assertEquals(2, HellPilotAi.profileIndex(114));
        assertEquals(3, HellPilotAi.profileIndex(113));
    }

    @Test
    void resolvesMekRowsByActionNotByEquipmentSlotOrWazIndex() {
        Mek mek = quwon();
        var legacy = List.copyOf(mek.getMekAiInfoList());
        int index = HellPilotAi.apply(118, mek);
        assertEquals(2, index);
        assertEquals(index, HellPilotAi.apply(118, mek));
        assertEquals(3, mek.getMekAiInfoList().size());
        assertSame(legacy.get(0), mek.getMekAiInfoList().get(0));
        assertSame(legacy.get(1), mek.getMekAiInfoList().get(1));
        var attacks = attacks(mek.getMekAiInfoList().get(index));
        assertTrue(attacks.stream().anyMatch(a -> a.getMekWeaponInfoMapNo() == 13));
        assertTrue(attacks.stream().allMatch(a -> mek.getMekWeaponInfoMap().containsKey(a.getMekWeaponInfoMapNo())));
        assertTrue(attacks.stream().noneMatch(a -> a.getMekWeaponInfoMapNo() == 0));
        checkConditions(mek.getMekAiInfoList().get(index), mek.getFileName());
        checkOrdinaryAttackCoverage(mek, mek.getMekAiInfoList().get(index), mek.getFileName());
    }

    @Test
    void neverReplacesAnUnknownTableOrPublishesPartialData() {
        Mek mek = quwon();
        var other = new Mek.MekAiInfo();
        other.setAiTypeEnglish("OTHER");
        mek.getMekAiInfoList().add(other);
        assertThrows(IllegalArgumentException.class, () -> HellPilotAi.apply(118, mek));
        assertSame(other, mek.getMekAiInfoList().remove(2));
        mek.getMekWeaponInfoMap().get(13).setWeaponCategory(2);
        assertThrows(IllegalArgumentException.class, () -> HellPilotAi.apply(118, mek));
        assertEquals(2, mek.getMekAiInfoList().size());
    }

    // 从一开始打乱 MEK 和 WAZ 编号，0 是初始化器。构建过程中不能借用装备栏编号。
    private static Mek quwon() {
        var mek = new Mek();
        mek.setFileName("quwon.mek");
        mek.getMekBasicInfo().setMekNameEnglish("QUWON");
        for (String code : List.of("DEFAULT", "TAKKLE_ONLY")) {
            var profile = new Mek.MekAiInfo();
            profile.setAiTypeEnglish(code);
            mek.getMekAiInfoList().add(profile);
        }
        String[] names = {"イニシャライザ", "体当たり", "弾き飛ばし", "薙刀", "火槍", "刀神舞闘斬", "火龍砲",
                "双龍砲", "炎の雨", "大型ニ連誘導弾", "リサーチミサイル", "グラウンドナパーム", "火炎陣",
                "膝蹴り", "太極波"};
        for (int i = 0; i < names.length; i++) {
            var row = new Mek.MekWeaponInfo();
            row.setWeaponName(names[i]);
            row.setWeaponCategory(i == 0 ? 2 : i == 5 || i == 14 ? 1 : 0);
            row.setWeaponIdentifier(0);
            row.setWeaponType(i >= 6 && i <= 12 || i == 14 ? 1 : 0);
            row.setWazSequence(i + 20);
            mek.getMekWeaponInfoMap().put(i, row);
        }
        return mek;
    }

    @Test
    void allTwentyFourDefaultProfilesUseRealWeaponsAndLeaveOtherTablesIntact() throws Exception {
        Path receipt = Path.of("target/bfe-neko-builds/latest.json");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(receipt), "Build Neko to test the real MEKs");
        Path root = Path.of(new com.fasterxml.jackson.databind.ObjectMapper().readTree(receipt.toFile())
                .required("assetRoot").asText());
        var parser = new MekParser();
        assertEquals(24, HellPilotAi.allIds().size());
        for (int id = 103; id <= 126; id++) {
            var name = HellPilotAi.fileName(id);
            byte[] data = Files.readAllBytes(root.resolve(name));
            assertArrayEquals(data, HellPilotAi.patchDefault(id, data), name);
            var mek = parser.parse(data, name, CHARSET);
            var profile = mek.getMekAiInfoList().get(0);
            assertEquals("DEFAULT", profile.getAiTypeEnglish(), name);
            boolean imported = Set.of(114, 115, 121, 122).contains(id);
            if (imported) {
                checkImportedDefault(id, mek, data, name);
            } else {
                checkConditions(profile, name);
                checkOrdinaryAttackCoverage(mek, profile, name);
            }
            for (var attack : attacks(profile)) {
                var weapon = mek.getMekWeaponInfoMap().get(attack.getMekWeaponInfoMapNo());
                assertNotNull(weapon, name);
                assertEquals(0, weapon.getWeaponIdentifier() & 2, name);
                assertTrue(weapon.getWazSequence() >= 0 && !weapon.getWeaponName().startsWith("SCRIPT:"), name);
                if (!imported) {
                    assertTrue(attack.getActivationProbability() <= 350, name);
                    assertTrue(attack.getActivationProbabilityWhenCounter() <= 1350, name);
                }
            }
            if (id >= 123) {
                assertEquals(0, HellPilotAi.profileIndex(id), name);
                assertEquals(86, mek.getMekWeaponInfoMap().size(), name);
                assertEquals(51 + id - 123, mek.getMekVoiceInfo().getVersion(), name);
                assertEquals(161 + id - 123, mek.getMekBasicInfo().getSpmFileSequence(), name);
                assertEquals(130 + id - 123, mek.getMekBasicInfo().getWazFileSequence(), name);
            } else {
                byte[] overlay = Files.readAllBytes(root.getParent().resolve("overdrive").resolve(name));
                boolean ps2 = parser.parse(overlay, name, CHARSET).getMekAiInfoList().stream()
                        .anyMatch(p -> CampaignProfiles.BFE_PROFILE.equals(p.getAiTypeEnglish()));
                assertArrayEquals(overlay, CampaignProfiles.patch(id, data, ps2), name);
                assertArrayEquals(overlay, HellPilotAi.patchDefault(id, overlay), name);
                var extra = parser.parse(overlay, name, CHARSET).getMekAiInfoList().get(HellPilotAi.profileIndex(id));
                checkConditions(extra, name);
                checkOrdinaryAttackCoverage(mek, extra, name);
                // The four v3 DEFAULT lists have independent order, movement and probabilities.
                // Compare their HELL_EX against the unscaled local tactics, just like all other pilots.
                var normal = attacks(profile);
                if (imported) {
                    var pilot = ImportedPilot.valueOf(name.substring(0, name.indexOf('.')).toUpperCase(java.util.Locale.ROOT));
                    normal = pilot.events(mek, false).stream().filter(CCpuEventAttack.class::isInstance)
                            .map(CCpuEventAttack.class::cast).toList();
                }
                var hard = attacks(extra);
                assertEquals(normal.size(), hard.size(), name);
                for (int i = 0; i < normal.size(); i++) {
                    var ordinary = normal.get(i);
                    var nightmare = hard.get(i);
                    assertEquals(ordinary.getMekWeaponInfoMapNo(), nightmare.getMekWeaponInfoMapNo(), name);
                    assertTrue(nightmare.getActivationProbability() >= ordinary.getActivationProbability() * 5, name);
                    assertTrue(nightmare.getActivationProbabilityWhenCounter() >= ordinary.getActivationProbabilityWhenCounter() * 3, name);
                    assertTrue(nightmare.getActivationProbability() <= 3600
                            && nightmare.getActivationProbabilityWhenCounter() <= 7200, name);
                }
            }
        }
    }

    /** Rebind the published CPU independently by move name, including combo and counter events.
     * Byte equality proves that no other condition, ordering, movement or probability was lost. */
    private static void checkImportedDefault(int id, Mek actual, byte[] input, String name) throws Exception {
        String source = id == 122 ? "Leviathan.mek" : name;
        var donor = new MekParser().parse(Files.readAllBytes(Path.of("target/bfe-mechmods-input", source)), source, CHARSET);
        var expected = donor.getMekAiInfoList().get(0);
        var events = expected.getCpuEventList().iterator();
        while (events.hasNext()) {
            if (!(events.next() instanceof CCpuEventAttack attack)) continue;
            var weapon = donor.getMekWeaponInfoMap().get(attack.getMekWeaponInfoMapNo());
            var target = actual.getMekWeaponInfoMap().entrySet().stream()
                    .filter(row -> row.getValue().getWeaponName().equals(weapon.getWeaponName()))
                    .filter(row -> (row.getValue().getWeaponIdentifier() & 2) == 0).toList();
            if (target.isEmpty()) {
                assertTrue(id == 121 && Set.of("糸", "永遠の世界").contains(weapon.getWeaponName()), name);
                events.remove();
            } else {
                assertEquals(1, target.size(), weapon.getWeaponName());
                attack.setMekWeaponInfoMapNo(target.get(0).getKey());
            }
        }
        int count = switch (id) {
            case 114 -> 95;
            case 115 -> 50;
            case 121 -> 57;
            case 122 -> 60;
            default -> throw new AssertionError(id);
        };
        assertEquals(count, expected.getCpuEventList().size(), name);
        assertArrayEquals(input, MekProfileWriter.replaceDefault(input, actual, expected), name);
    }

    private static List<CCpuEventAttack> attacks(Mek.MekAiInfo profile) {
        return profile.getCpuEventList().stream().filter(CCpuEventAttack.class::isInstance)
                .map(CCpuEventAttack.class::cast).toList();
    }

    /** -Dstage.ai.mekDir=... 指向按 01、02、03、05 覆盖顺序提取的平铺 MEK / 同名 WAZ。 */
    @Test
    @EnabledIfSystemProperty(named = "stage.ai.mekDir", matches = ".+")
    void validatesEveryReleasedPilotAndPreservesOriginalBytes() throws Exception {
        Path dir = Path.of(System.getProperty("stage.ai.mekDir"));
        var parser = new MekParser();
        for (int id : HellPilotAi.mekaIds()) {
            String file = HellPilotAi.fileName(id);
            byte[] original = Files.readAllBytes(dir.resolve(file));
            byte[] before = original.clone();
            Mek source = parser.parse(original, file, CHARSET);
            byte[] patched = HellPilotAi.patch(id, original);
            assertArrayEquals(before, original, file);
            assertArrayEquals(patched, HellPilotAi.patch(id, patched), file);
            Mek result = parser.parse(patched, file, CHARSET);
            int index = HellPilotAi.profileIndex(id);
            assertEquals(index, source.getMekAiInfoList().size(), file);
            assertEquals(index + 1, result.getMekAiInfoList().size(), file);
            var head = source.getMekHead();
            var updated = result.getMekHead();
            // 只允许序列 5、6、AI 表数量及追加位置发生变化。
            assertArrayEquals(Arrays.copyOfRange(before, 0, 16), Arrays.copyOfRange(patched, 0, 16), file);
            assertArrayEquals(Arrays.copyOfRange(before, 24, head.getSequence4()),
                    Arrays.copyOfRange(patched, 24, updated.getSequence4()), file);
            assertArrayEquals(Arrays.copyOfRange(before, head.getSequence4() + 4, head.getSequence5()),
                    Arrays.copyOfRange(patched, updated.getSequence4() + 4, head.getSequence5()), file);
            assertArrayEquals(Arrays.copyOfRange(before, head.getSequence5(), before.length),
                    Arrays.copyOfRange(patched, updated.getSequence5(), patched.length), file);
            assertEquals(head.getSequence6() + patched.length - original.length, updated.getSequence6(), file);
            String wazName = file.replace(".mek", ".waz");
            var skills = new WazParser().parse(Files.readAllBytes(dir.resolve(wazName)), wazName, CHARSET).getSkillList();
            var profile = result.getMekAiInfoList().get(index);
            assertEquals("HELL_EX", profile.getAiTypeEnglish(), file);
            checkConditions(profile, file);
            checkOrdinaryAttackCoverage(result, profile, file);
            var categories = new HashSet<Integer>();
            for (var attack : attacks(profile)) {
                var action = result.getMekWeaponInfoMap().get(attack.getMekWeaponInfoMapNo());
                assertNotNull(action, file);
                assertEquals(0, action.getWeaponIdentifier() & 2, file + " " + action.getWeaponName());
                assertFalse(action.getWeaponName().startsWith("SCRIPT:"), file);
                categories.add(action.getWeaponCategory());
                var skill = skills.get(action.getWazSequence());
                assertTrue(skill.getPhaseQuantity() > 0, file + " " + action.getWeaponName());
            }
            assertEquals(Set.of(0, 1), categories, file);
        }
    }

    // 6614B0 排除正在执行的同一招。满血、无 FC、目标未受击时，也要有另一种主动攻击可选。
    private static void checkOrdinaryAttackCoverage(Mek mek, Mek.MekAiInfo profile, String file) {
        var openers = attacks(profile).stream()
                .filter(e -> mek.getMekWeaponInfoMap().get(e.getMekWeaponInfoMapNo()).getWeaponCategory() == 0)
                .filter(e -> e.getActivationProbability() > 0 && e.getActivationDurabilityMaxPercentage() == -999)
                .filter(e -> (e.getInt25() & 1) != 0 && (e.getInt26() & 1) != 0)
                .filter(e -> e.getActivationAngleRangeMin() <= 0
                        && (e.getActivationAngleRangeMax() == -999 || e.getActivationAngleRangeMax() >= 0))
                .toList();
        for (int distance = 0; distance <= 600; distance++) {
            var available = new HashSet<Integer>();
            for (var event : openers) {
                if (event.getActivationRangeMin() <= distance && event.getActivationRangeMax() >= distance) {
                    available.add(event.getMekWeaponInfoMapNo());
                }
            }
            assertTrue(available.size() >= 2, file + " 距离 " + distance + " 的主动攻击不足 " + available);
        }
    }

    private static void checkConditions(Mek.MekAiInfo profile, String file) {
        var moves = new ArrayList<CCpuEventMove>();
        var normal = new ArrayList<CCpuEventAttack>();
        for (CCpuEvent event : profile.getCpuEventList()) {
            assertEquals(event.getType(), event.getShort1(), file);
            assertTrue(event.getInt2() <= 10, file);
            assertTrue(event.getActivationProbability() >= 0 && event.getActivationProbability() <= 10_000, file);
            assertTrue(event.getActivationProbability() > 0
                    || event.getActivationProbabilityWhenCounter() > 0 && event.getShort4() != 0, file);
            assertTrue(event.getInt5() > 0, file);
            assertTrue(event.getActivationRangeMax() == -999
                    || event.getActivationRangeMin() <= event.getActivationRangeMax(), file);
            if (event instanceof CCpuEventMove move) {
                assertEquals(100, move.getAttackProbabilityCorrection(), file);
                moves.add(move);
            }
            if (event instanceof CCpuEventAttack attack && attack.getActivationProbability() > 0
                    && (attack.getInt26() & 1) != 0 && (attack.getInt25() & 1) != 0) normal.add(attack);
        }
        assertTrue(moves.stream().anyMatch(e -> e.getActivationRangeMax() == -999
                && e.getActivationProbability() > 0 && e.getMoveTargetAngleCorrection() == 0), file);
        assertTrue(moves.stream().anyMatch(e -> e.getActivationProbabilityWhenCounter() > 0), file);
        assertTrue(attacks(profile).stream().anyMatch(e -> e.getActivationProbabilityWhenCounter() > 0), file);
        assertTrue(normal.stream().anyMatch(e -> e.getActivationRangeMin() == 0), file);
        assertTrue(normal.stream().anyMatch(e -> e.getActivationRangeMax() >= 600), file);
    }
}
