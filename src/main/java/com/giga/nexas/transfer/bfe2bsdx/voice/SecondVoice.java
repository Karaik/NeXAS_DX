package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.Bank;
import com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.Profile;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.add;
import static com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.frame;

/** Install the SLPM-65904 voice choices and rates for the second merged equipment catalog. */
public final class SecondVoice {
    private static final List<String> NAMES = List.of("Quwon", "Ayane", "Tukina");
    private static final List<Profile> PROFILES = List.of(
            new Profile("クーウォン", "BQW", 16, "", Set.of()),
            new Profile("紫藤 彩音", "BAY", 16, "AYANE_BOSS.DAT", Set.of(7)),
            new Profile("笹桐 月菜", "BTK", 25, "TUKINA_B.DAT", Set.of(0, 3)));
    private static final List<TrioVoice.Calls> CALLS = List.of(
            SecondVoice::quwon, SecondVoice::ayane, SecondVoice::tukina);

    private SecondVoice() {}

    public static void install(BatVoiceGrp table, Mek mek, Waz waz, String name, Path media, Path output)
            throws IOException {
        int index = NAMES.indexOf(name);
        var groups = table.getVoiceList();
        if (index < 0 || groups.size() != 45 + index || !"BACHELOR".equals(groups.get(44).getCharacterCodeName())
                || index > 0 && !NAMES.get(index - 1).equalsIgnoreCase(groups.get(44 + index).getCharacterCodeName())) {
            throw new IOException("Expected the first trio and ordered second voice groups before " + name);
        }
        TrioVoice.installBank(table, mek, waz, name, media, output, 48, PROFILES.get(index), CALLS.get(index));
    }

    private static void quwon(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        if (fc) {
            // 刀神舞闘斬 requests 0401 in category 11. 太極波 uses the regular 0402.
            add(skill, 0, 0, group, bank.ids(row == 5 ? 11 : 3), 100, true, used);
        } else {
            int chance = row == 0 ? 20 : row < 5 ? 30 : 10;
            add(skill, 1, 0, group, bank.ids(0), chance, false, used);
        }
    }

    private static void ayane(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        if (fc) {
            add(skill, 0, 0, group, bank.ids(3), 100, true, used);
            return;
        }
        var attack = bank.ids(0);
        var first = List.of(attack.get(0));
        var second = List.of(attack.get(1));
        switch (row) {
            case 0, 5 -> {
                add(skill, 0, frame(skill, 116), group, first, 10, false, used);
                if (row == 5) add(skill, 1, 0, group, first, 10, false, used);
            }
            case 1, 11, 16 -> add(skill, 1, 0, group, first, 20, false, used);
            case 2, 3 -> add(skill, 1, 0, group, attack, row == 2 ? 50 : 30, false, used);
            case 4 -> add(skill, 1, 0, group, first, 40, false, used);
            case 6, 7, 8 -> add(skill, 0, 0, group, second, 30, false, used);
            case 10 -> add(skill, 1, 0, group, first, 10, false, used);
            case 12, 13 -> add(skill, 0, 0, group, first, row == 12 ? 20 : 30, false, used);
            case 14 -> add(skill, 1, 0, group, first, 60, false, used);
            // 体当たり splits the original P1 into a dispatch and two exclusive attack branches.
            case 15 -> add(skill, 1, 0, group, first, 50, false, used);
            case 17, 18, 19 -> add(skill, 0, 0, group, second, 20, false, used);
            case 20 -> add(skill, 2, 0, group, second, 20, false, used);
            case 21 -> add(skill, 0, frame(skill, 352), group, second, 20, false, used);
            default -> throw new IllegalArgumentException("Unexpected Ayane row " + row);
        }
    }

    private static void tukina(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        // A shares the regular bank. Only rows 17, 21, 23 and BOSS use the B bank.
        int base = row == 17 || row == 21 || row >= 23 ? 12 : 0;
        if (fc) {
            add(skill, 0, 0, group, bank.ids(base + 3), 100, true, used);
            return;
        }
        var attack = bank.ids(base);
        switch (row) {
            case 0, 1, 10, 11, 12, 13, 14 -> add(skill, 1, 0, group, attack, 20, false, used);
            case 2, 7 -> add(skill, 1, 0, group, attack, 30, false, used);
            case 3, 15 -> {
                add(skill, 1, 0, group, attack, 20, false, used);
                add(skill, 2, 0, group, attack, 20, false, used);
            }
            case 4, 17, 18, 19, 29, 35, 36 -> add(skill, 0, 0, group, attack, 10, false, used);
            case 5 -> add(skill, 0, 0, group, attack, 20, false, used);
            case 6 -> add(skill, 3, 0, group, attack, 20, false, used);
            case 9 -> {
                add(skill, 0, 0, group, List.of(bank.ids(1).get(0)), 100, false, used);
                add(skill, 3, 0, group, bank.ids(6), 50, false, used);
            }
            case 16 -> add(skill, 2, 0, group, attack, 20, false, used);
            case 20, 21 -> add(skill, 1, 0, group, attack, row == 20 ? 10 : 40, false, used);
            case 24, 27, 28, 31, 33 -> { } // No voice event in these source actions.
            // The converter moved the startup animations to P3. Choice 3 is Tukina0311.
            case 25, 26 -> add(skill, 3, 0, group, List.of(attack.get(3)), 20, false, used);
            case 30, 32 -> add(skill, 1, 0, group, List.of(attack.get(row == 30 ? 2 : 1)), 20, false, used);
            case 34 -> add(skill, 0, 0, group, List.of(attack.get(2)), 20, false, used);
            default -> throw new IllegalArgumentException("Unexpected Tukina row " + row);
        }
    }
}
