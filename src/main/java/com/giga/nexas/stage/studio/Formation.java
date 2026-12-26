package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStage.Enemy;

/** Original DiveX InitDeployMek offsets from the named Hell slots, in native unit order.
 * Each shape is symmetric around the player's X coordinate. Slots with allies are excluded. */
enum Formation {
    CHEVRON(72, "Chevron", -50, 50, 50, 50, -100, 0, 100, 0),
    DIAMOND(75, "Diamond", 0, 75, -100, 25, 100, 25, 0, -15),
    // Same DX 75 coordinates, with the two large shells assigned to the wings.
    WIDE(75, "Diamond · Wide leads", -100, 25, 100, 25, 0, 75, 0, -15),
    SPEAR(77, "Spearhead", 0, -25, 100, 50, -100, 50, 0, 150),
    BOX(83, "Box", -50, -50, 50, -50, -50, 50, 50, 50),
    TRAPEZOID(86, "Trapezoid", -75, 50, 75, 50, 50, -25, -50, -25),
    WINGS(90, "Wings", -50, 0, 50, 0, -100, 75, 100, 75);

    private final int source;
    private final String label;
    private final int[] offsets;

    Formation(int source, String label, int... offsets) {
        this.source = source;
        this.label = label;
        this.offsets = offsets;
    }

    int sourceSlot() { return source; }

    @Override public String toString() { return label + "  ·  DX " + source; }

    void arrange(StageEdit draft) {
        if (draft.opening.size() != offsets.length / 2) throw new IllegalArgumentException("Select four starting units.");
        for (int i = 0; i < draft.opening.size(); i++) {
            Enemy unit = draft.opening.get(i);
            draft.enemy(0, i, new Enemy(unit.mekaId(), offsets[2 * i], offsets[2 * i + 1], unit.health(), unit.energy()));
        }
    }
}
