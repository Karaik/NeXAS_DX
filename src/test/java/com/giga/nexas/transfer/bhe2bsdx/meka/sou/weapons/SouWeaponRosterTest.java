package com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.generator.MekGenerator;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SouWeaponRosterTest {
    private static final String ENCODING = "windows-31j";
    private static final Map<Integer, Integer> SWAPS = Map.of(
            138, 153, 144, 154, 145, 156, 149, 158, 152, 162,
            43, 163, 71, 164, 72, 168, 111, 170, 137, 172);

    private static Mek source() throws Exception {
        var source = (com.giga.nexas.dto.bhe.mek.Mek) new BheBinService()
                .parse("src/main/resources/game/bhe/mek/sou/sou.mek", ENCODING).getData();
        return new BheToBsdxMekConverter().convert(source);
    }

    private static void convert(Mek mek) {
        var context = new FollowupMekaContext();
        context.setReboundMek(mek);
        SouSkillGlitchFixer.INSTANCE.fix(context);
    }

    private static List<String> attacks(Mek mek) {
        var list = new ArrayList<String>();
        for (var profile : mek.getMekAiInfoList()) {
            for (var event : profile.getCpuEventList()) {
                if (event instanceof CCpuEventAttack attack && attack.getMekWeaponInfoMapNo() >= 0) {
                    var weapon = mek.getMekWeaponInfoMap().get(attack.getMekWeaponInfoMapNo());
                    list.add(profile.getAiTypeEnglish() + "/" + weapon.getWeaponSequence());
                }
            }
        }
        return list;
    }

    @Test
    void rankWithinEachGroupThenRestoreTheOriginalBheOrder() throws Exception {
        var mek = source();
        var rows = mek.getMekWeaponInfoMap();
        var candidates = rows.entrySet().stream().filter(e -> !SouSkillGlitchFixer.isDummyOrScriptWeapon(
                e.getValue().getWeaponName(), e.getValue().getWeaponSequence())).toList();
        var snapshot = Files.readAllLines(Path.of("src/main/resources/stage/sou-weapon-usage.tsv")).stream()
                .filter(s -> !s.startsWith("#")).map(s -> s.split("\t")).toList();
        assertEquals(298, snapshot.size());
        assertEquals(30_109_896L, snapshot.stream().mapToLong(r -> Long.parseLong(r[1])).sum());
        for (var entry : candidates) {
            var row = snapshot.get(entry.getKey());
            assertEquals(entry.getKey().toString(), row[0]);
            assertEquals(entry.getValue().getWeaponSequence(), row[2]);
            assertEquals(entry.getValue().getWeaponCategory().toString(), row[3]);
        }
        var expectedCodes = new ArrayList<String>();
        // Independently rank the original sparse source IDs within each category.
        for (int[] group : List.of(new int[]{0, 116}, new int[]{1, 20}, new int[]{2, 1}, new int[]{3, 16})) {
            candidates.stream().filter(e -> e.getValue().getWeaponCategory() == group[0])
                    .filter(e -> e.getKey() != 241 && e.getKey() != 260)
                    .sorted(Comparator.<Map.Entry<Integer, Mek.MekWeaponInfo>>comparingLong(
                            e -> -Long.parseLong(snapshot.get(e.getKey())[1])).thenComparingInt(Map.Entry::getKey))
                    .limit(group[1]).sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> expectedCodes.add(entry.getValue().getWeaponSequence()));
        }
        var previous = candidates.stream().map(e -> e.getValue().getWeaponSequence())
                .collect(Collectors.toCollection(ArrayList::new));
        SWAPS.forEach((low, high) -> java.util.Collections.swap(previous, low, high));
        convert(mek);
        var visible = mek.getMekWeaponInfoMap().values().stream().filter(w -> (w.getWeaponIdentifier() & 2) == 0).toList();
        assertEquals(153, visible.size());
        assertEquals(expectedCodes, visible.stream().map(Mek.MekWeaponInfo::getWeaponSequence).toList());
        assertEquals("T_HANDER", expectedCodes.get(34));
        assertEquals("L_MISSILE", expectedCodes.get(70));
        assertFalse(expectedCodes.contains("SP_BACKSTEP"));
        assertFalse(expectedCodes.contains("SP_LOCK"));
        assertEquals("EX_KICK", expectedCodes.get(116));
        assertEquals("EX_G_BIT", expectedCodes.get(135));
        assertEquals("INITIALIZER", expectedCodes.get(136));
        assertEquals("SP_TETUZANKOU", expectedCodes.get(137));
        assertEquals("SP_SHIELD_P", expectedCodes.get(152));
        assertEquals(211, mek.getMekWeaponInfoMap().size());
        for (int i = 0; i < 211; i++) {
            var after = mek.getMekWeaponInfoMap().get(i);
            assertEquals(i >= 153, (after.getWeaponIdentifier() & 2) != 0);
            if (i < 153) {
                assertEquals(i < 116 || i >= 137 ? 0 : i < 136 ? 1 : 2, after.getWeaponCategory());
                assertEquals(expectedCodes.indexOf(previous.get(i)), SouWeaponRoster.migrateSlot(i));
            }
            if (i >= 137 && i < 153) {
                assertEquals(0, after.getForceCrashAmount());
                assertEquals(0, after.getUpgradeExp());
                assertTrue(after.getWeaponType() >= 0 && after.getWeaponType() <= 2);
            }
        }
        var retained = java.util.stream.IntStream.range(0, 153)
                .filter(i -> SouWeaponRoster.migrateSlot(i) >= 0).count();
        assertEquals(136, retained);
        assertEquals(-1, SouWeaponRoster.migrateSlot(-1));
        assertThrows(IllegalArgumentException.class, () -> SouWeaponRoster.migrateSlot(153));
        assertThrows(IllegalArgumentException.class, () -> SouWeaponRoster.migrateSlot(-2));
    }

    @Test
    void binaryRoundTripKeepsMaterialWazAndSpecialCpuLinkedToTheSameAction(@TempDir Path temp) throws Exception {
        var mek = source();
        var oldAttacks = attacks(mek);
        var oldMaterials = SouWeaponMaterialSelection.select(mek, SouSkillGlitchFixer::isDummyOrScriptWeapon);
        var originals = mek.getMekWeaponInfoMap().values().stream()
                .filter(w -> !SouSkillGlitchFixer.isDummyOrScriptWeapon(w.getWeaponName(), w.getWeaponSequence()))
                .map(Mek.MekWeaponInfo::getWeaponSequence).toList();
        var fcWaz = mek.getMekWeaponInfoMap().values().stream().filter(w -> w.getWeaponCategory() == 1)
                .collect(Collectors.toMap(Mek.MekWeaponInfo::getWeaponSequence, Mek.MekWeaponInfo::getWazSequence));
        convert(mek);
        Path path = temp.resolve("Sou.mek");
        var encoder = new MekGenerator();
        encoder.generate(path.toString(), mek, ENCODING);
        byte[] binary = Files.readAllBytes(path);
        var decoded = new MekParser().parse(binary, "Sou.mek", ENCODING);
        assertEquals(oldAttacks, attacks(decoded));
        assertTrue(oldAttacks.contains("WARP/EX_WARP_P"));
        var loaded = decoded.getMekMaterialBlock().getTrailingEntries();
        for (int index = 0; index < 211; index++) {
            var weapon = decoded.getMekWeaponInfoMap().get(index);
            var code = weapon.getWeaponSequence();
            if (weapon.getWeaponCategory() == 1) assertEquals(fcWaz.get(code), weapon.getWazSequence());
            var expected = oldMaterials.get(originals.indexOf(code));
            var actual = loaded.get(index);
            assertTrue(Arrays.deepEquals(expected.getSpriteGroups().toArray(), actual.getSpriteGroups().toArray()), code);
            assertTrue(Arrays.deepEquals(expected.getVoiceGroups().toArray(), actual.getVoiceGroups().toArray()), code);
            assertTrue(Arrays.deepEquals(expected.getSeGroups().toArray(), actual.getSeGroups().toArray()), code);
        }
        SouWeaponRoster.install(decoded);
        encoder.generate(path.toString(), decoded, ENCODING);
        assertArrayEquals(binary, Files.readAllBytes(path));
        var active = HellPilotAi.patch(113, HellPilotAi.patchDefault(113, binary));
        var updated = new MekParser().parse(active, "Sou.mek", ENCODING);
        var revised = attacks(updated);
        for (String profile : List.of("DEFAULT", "HELL_EX")) {
            for (String code : List.of("TACKLE", "EX_HAMMER", "EX_CANNON", "L_MISSILE", "C_MISSILE")) {
                assertTrue(revised.contains(profile + "/" + code), code);
            }
            for (String code : List.of("LANCER_CHARGE", "EX_E_FIELD", "EX_EGGE", "E_MUSI")) {
                assertFalse(revised.contains(profile + "/" + code), code);
            }
        }
        assertTrue(revised.contains("WARP/EX_WARP_P"));
    }

    @Test
    void rejectsUnknownInputInsteadOfRenumberingTheWrongActions() throws Exception {
        var mek = source();
        convert(mek);
        var before = attacks(mek);
        var first = mek.getMekWeaponInfoMap().get(43);
        first.setWeaponSequence("UNRECOGNIZED_SOU_VERSION");
        assertThrows(IllegalStateException.class, () -> SouWeaponRoster.install(mek));
        assertSame(first, mek.getMekWeaponInfoMap().get(43));
        assertEquals(before, attacks(mek));
    }
}
