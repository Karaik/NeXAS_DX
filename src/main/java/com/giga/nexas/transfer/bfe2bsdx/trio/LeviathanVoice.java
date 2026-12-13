package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bfe2bsdx.trio.TrioVoice.Bank;
import com.giga.nexas.transfer.bfe2bsdx.trio.TrioVoice.Profile;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

import static com.giga.nexas.transfer.bfe2bsdx.trio.TrioVoice.add;
import static com.giga.nexas.transfer.bfe2bsdx.trio.TrioVoice.frame;

/** Separate SLPM-65904 pilot banks for the two Leviathan forms. */
public final class LeviathanVoice {
    private static final Profile REIKA = new Profile("橘 玲佳", "BLV", 15, "", Set.of(), "Reika", Set.of());
    private static final Profile RENN = new Profile("水坂 憐", "BL2", 10, "", Set.of(), "Renn", Set.of(0, 1, 2));

    private LeviathanVoice() {}

    public static void install(BatVoiceGrp table, Mek mek, Waz waz, String name, Path media, Path output)
            throws IOException {
        var groups = table.getVoiceList();
        boolean first = "Leviathan".equals(name);
        if (!(first || "Leviathan2".equals(name)) || groups.size() != (first ? 48 : 49)
                || !"TUKINA".equals(groups.get(47).getCharacterCodeName())
                || !first && !"LEVIATHAN".equals(groups.get(48).getCharacterCodeName())) {
            throw new IOException("Expected ordered Leviathan voice groups after Tukina for " + name);
        }
        TrioVoice.installBank(table, mek, waz, name, media, output, 50, first ? REIKA : RENN,
                first ? LeviathanVoice::reika : LeviathanVoice::renn);
    }

    private static void reika(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        if (fc) {
            add(skill, 0, 0, group, bank.ids(3), 100, true, used);
            return;
        }
        // 星 and 月 call once at entry to the attack phase. The ranged actions
        // start their call on the second animation, after the charge.
        switch (row) {
            case 0, 1 -> add(skill, 2, 0, group, bank.ids(0), 20, false, used);
            case 4, 10, 11, 14, 15 -> { } // No call on the original movement or trap actions.
            default -> {
                int animation = switch (row) {
                    case 2, 3 -> 116;
                    case 5 -> 122;
                    case 6 -> 126;
                    case 7 -> 130;
                    case 8 -> 136;
                    case 9 -> 142;
                    default -> throw new IllegalArgumentException("Unexpected Reika row " + row);
                };
                add(skill, 0, frame(skill, animation), group, bank.ids(0), row == 8 ? 20 : 10, false, used);
            }
        }
    }

    private static void renn(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        // No regular attack, evade or counter aliases in LEVIATHAN2.DAT.
        // 永遠の世界 has separate wakeup and finish branches. Announce its
        // category 11 call once at FC entry so no branch adds a second voice.
        if (fc) add(skill, 0, 0, group, bank.ids(row == 12 ? 11 : 3), 100, true, used);
    }
}
