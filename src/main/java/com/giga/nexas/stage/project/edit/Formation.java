package com.giga.nexas.stage.project.edit;

import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.StageFormat;

import java.util.List;

/** Original DiveX InitDeployMek offsets from the named Hell slots, in native unit order.
 * Each shape is symmetric around the player's X coordinate. Slots with allies are excluded. */
public enum Formation {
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

    record Offset(int x, int y) {}

    /** 先试最近一圈空位，同时避开玩家和其他首发机体。 */
    static Offset freePosition(List<Enemy> opening) {
        for (int ring = 1; ring <= 3; ring++) {
            for (int i = 0; i < 8; i++) {
                int x = (int) Math.round(200 * ring * Math.cos(i * Math.PI / 4));
                int y = (int) Math.round(200 * ring * Math.sin(i * Math.PI / 4));
                if (Math.hypot(x, y - StageFormat.PLAYER_OFFSET_Y) < 120) continue;
                if (opening.stream().noneMatch(e -> Math.hypot(e.x() - x, e.y() - y) < 120)) {
                    return new Offset(x, y);
                }
            }
        }
        throw new IllegalArgumentException("No free starting position near the formation.");
    }

    @Override public String toString() { return label + "  ·  DX " + source; }

    public void arrange(StageEdit draft) {
        if (draft.opening.size() != offsets.length / 2) throw new IllegalArgumentException("Select four starting units.");
        for (int i = 0; i < draft.opening.size(); i++) {
            Enemy unit = draft.opening.get(i);
            draft.enemy(0, i, new Enemy(unit.mekaId(), offsets[2 * i], offsets[2 * i + 1], unit.health(), unit.energy()));
        }
    }
}
