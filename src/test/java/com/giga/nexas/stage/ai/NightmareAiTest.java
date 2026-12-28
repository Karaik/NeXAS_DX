package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.function.IntPredicate;

import static org.junit.jupiter.api.Assertions.*;

class NightmareAiTest {
    private static final Path MEKS = Path.of("src/main/resources/game/bsdx/mek");
    private static final Map<Integer, String> NAMES = Map.of(0, "Kou", 26, "Muramasa", 18, "Tranquilizer", 19, "Neunzehn");

    @Test
    void keepsTheDefaultAndEveryStockSpecialProfileInPlace() throws Exception {
        assertEquals(NAMES.keySet(), NightmareAi.mekaIds());
        assertFalse(NightmareAi.supports(25));
        assertThrows(IllegalArgumentException.class, () -> NightmareAi.profileIndex(25));
        for (int id : NAMES.keySet()) {
            assertTrue(NightmareAi.supports(id));
            byte[] stock = Files.readAllBytes(MEKS.resolve(NAMES.get(id) + ".mek"));
            int slot = NightmareAi.profileIndex(id);
            var before = parse(id, stock);
            assertEquals(slot, before.getMekAiInfoList().size());
            var patch = NightmareAi.patch(id, stock);
            assertArrayEquals(stock, Files.readAllBytes(MEKS.resolve(NAMES.get(id) + ".mek")));
            assertArrayEquals(patch, NightmareAi.patch(id, patch));
            var after = parse(id, patch);
            var profiles = after.getMekAiInfoList();
            assertEquals(slot + 1, profiles.size());
            assertEquals("HELL_EX", profiles.get(slot).getAiTypeEnglish());

            // Reverse exactly one appended AI table. Every previous byte, including
            // the stock AI programs, equipment rows and material records, must survive.
            int delta = patch.length - stock.length;
            assertTrue(delta > 0);
            var head = before.getMekHead();
            assertEquals(head.getSequence5() + delta, after.getMekHead().getSequence5());
            assertEquals(head.getSequence6() + delta, after.getMekHead().getSequence6());
            var restored = ByteBuffer.allocate(stock.length).order(ByteOrder.LITTLE_ENDIAN);
            restored.put(patch, 0, head.getSequence5());
            restored.put(patch, head.getSequence5() + delta, stock.length - head.getSequence5());
            restored.putInt(16, head.getSequence5()).putInt(20, head.getSequence6());
            restored.putInt(head.getSequence4(), slot);
            assertArrayEquals(stock, restored.array());
        }
    }

    @Test
    void aggressiveChoicesUseOnlyRealWeaponsAndCoverUpCloseAndAtRange() throws Exception {
        for (int id : NAMES.keySet()) {
            var data = Files.readAllBytes(MEKS.resolve(NAMES.get(id) + ".mek"));
            var mek = parse(id, NightmareAi.patch(id, data));
            var events = mek.getMekAiInfoList().get(NightmareAi.profileIndex(id)).getCpuEventList();
            String file = NAMES.get(id) + ".waz";
            var skills = new WazParser().parse(Files.readAllBytes(MEKS.resolveSibling("waz").resolve(file)),
                    file, "windows-31j").getSkillList();
            int attacks = 0;
            boolean close = false, ranged = false, follow = false, counter = false, finisher = false;
            assertTrue(events.stream().anyMatch(e -> e instanceof CCpuEventMove && e.getActivationProbability() > 0));
            for (var event : events) {
                int chance = event.getActivationProbability();
                assertTrue(chance >= 0 && chance <= 10_000);
                assertTrue(event.getActivationProbabilityWhenCounter() >= 0 &&
                        event.getActivationProbabilityWhenCounter() <= 10_000);
                if (!(event instanceof CCpuEventAttack attack)) continue;
                attacks++;
                var weapon = mek.getMekWeaponInfoMap().get(attack.getMekWeaponInfoMapNo());
                assertNotNull(weapon);
                assertEquals(0, weapon.getWeaponIdentifier() & 2);
                assertTrue(weapon.getWazSequence() >= 0);
                assertTrue(skills.get(weapon.getWazSequence()).getPhaseQuantity() > 0, weapon.getWeaponName());
                assertTrue(weapon.getWeaponCategory() == 0 || weapon.getWeaponCategory() == 1);
                if (weapon.getWeaponCategory() == 1) {
                    finisher |= chance > 0;
                } else if (chance > 0 && attack.getInt26() == 0xc0) {
                    follow = true;
                } else if (chance > 0) {
                    close |= attack.getActivationRangeMin() == 0 && chance >= 500;
                    ranged |= attack.getActivationRangeMax() >= 700 && chance >= 200;
                }
                counter |= attack.getActivationProbabilityWhenCounter() >= 5000;
            }
            assertTrue(attacks >= 10 && close && ranged && follow && counter && finisher, NAMES.get(id));
        }
    }

    @Test
    void neunzehnKeepsTheStockDecoyButCannotSummonAFifthEnemyInNightmare() throws IOException {
        byte[] source = Files.readAllBytes(MEKS.resolve("Neunzehn.mek"));
        var mek = parse(19, NightmareAi.patch(19, source));
        var profiles = mek.getMekAiInfoList();
        // 第 194 关沿用原生 CPU。它能用 15 号武装生成独立的 20 号机体，
        // 因此在限制同屏四台的关卡中，强化 AI 的普通攻击和反击都不能选它。
        int decoy = 15;
        assertEquals("デコイ", mek.getMekWeaponInfoMap().get(decoy).getWeaponName());
        IntPredicate canSummon = index -> profiles.get(index).getCpuEventList().stream()
                .anyMatch(event -> event instanceof CCpuEventAttack attack
                        && attack.getMekWeaponInfoMapNo() == decoy
                        && (attack.getActivationProbability() > 0 || attack.getActivationProbabilityWhenCounter() > 0));
        assertTrue(canSummon.test(0));
        assertFalse(canSummon.test(NightmareAi.profileIndex(19)));
    }

    @Test
    void refusesDifferentActorsAndForeignTailTables() throws IOException {
        byte[] source = Files.readAllBytes(MEKS.resolve("Kou.mek"));
        assertThrows(IOException.class, () -> NightmareAi.patch(19, source));
        var owned = NightmareAi.patch(0, source);
        int begin = parse(0, source).getMekHead().getSequence5();
        int end = parse(0, owned).getMekHead().getSequence5();
        byte[] copy = Arrays.copyOf(owned, owned.length);
        for (int i = begin; i < end; i++) {
            if (copy[i] == 'H') {
                copy[i] = 'X';
                break;
            }
        }
        assertThrows(IOException.class, () -> NightmareAi.patch(0, copy));
    }

    private static Mek parse(int id, byte[] bytes) {
        return new MekParser().parse(bytes, NightmareAi.fileName(id), "windows-31j");
    }
}
