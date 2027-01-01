package com.giga.nexas.stage.campaign.bfe;

import com.giga.nexas.stage.model.HellStage;

import java.util.List;

/**
 * Five encounters from SLPM-65904. Bind the special tactics to the arena and
 * its exact roster, never to the menu number alone. HP and spawn edits remain
 * independent of the selected tactics.
 */
public enum Ps2Encounter {
    TAIJI(13, 510, 122, List.of(3, 13, 120, 11), List.of(14)),
    KIYOKA(17, 511, 120, List.of(124), List.of()),
    PARTNERS(29, 512, 124, List.of(125, 122), List.of()),
    LEVIATHANS(30, 513, 124, List.of(121, 122), List.of()),
    DEPTHS(35, 509, 115, List.of(114, 122, 125), List.of());

    private final int original;
    private final int map;
    private final int track;
    private final List<Integer> opening;
    private final List<Integer> reserve;

    Ps2Encounter(int original, int map, int track, List<Integer> opening, List<Integer> reserve) {
        this.original = original;
        this.map = map;
        this.track = track;
        this.opening = opening;
        this.reserve = reserve;
    }

    public int slot() { return original + 100; }
    public int track() { return track; }

    private boolean matches(HellStage row) {
        return matches(row, opening);
    }

    private boolean matches(HellStage row, List<Integer> formation) {
        if (row.slot() != slot() || row.mapId() != map || row.opening().size() != formation.size()
                || row.waves().size() != reserve.size()) return false;
        for (int i = 0; i < formation.size(); i++) {
            if (row.opening().get(i).mekaId() != formation.get(i)) return false;
        }
        for (int i = 0; i < reserve.size(); i++) {
            var wave = row.waves().get(i);
            if (wave.enemies().size() != 1 || wave.enemies().get(0).mekaId() != reserve.get(i)) return false;
        }
        return true;
    }

    /** V3 #111 places Ren first. Older projects put Tooru first and keep their original AI and damage. */
    public static boolean v3Finale(HellStage stage) {
        return stage != null && DEPTHS.matches(stage, List.of(122, 114, 125));
    }

    /** Only Ren and Tooru have a v3 source CPU. Hiyori keeps the NEKO05 translation. */
    public static boolean usesDonorDefault(HellStage stage, int actor) {
        return (actor == 122 || actor == 114) && v3Finale(stage);
    }

    public static boolean recognises(HellStage stage) {
        if (stage == null || stage.slot() <= 100) return false;
        for (var entry : values()) if (entry.matches(stage)) return true;
        return v3Finale(stage);
    }

    /** Only the earlier Tooru-first template encoded 147% and 200% as damage.
     * Its asymmetric values are retained for exact project and PAC round trips. */
    public static boolean splitPower(HellStage stage) {
        return DEPTHS.matches(stage) && stage.enemyAttackPercent() == 147;
    }
}
