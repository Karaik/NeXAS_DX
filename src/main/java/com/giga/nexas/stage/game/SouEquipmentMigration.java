package com.giga.nexas.stage.game;

import java.io.IOException;
import java.nio.file.Path;

/** One-off transition from the December 29 mixed FC layout. The config has no roster version tag. */
public final class SouEquipmentMigration {
    private SouEquipmentMigration() {}

    public static void main(String[] args) throws IOException {
        if (args.length != 3 || !args[0].equals("--from-20261229")) {
            throw new IllegalArgumentException("Expected --from-20261229 <old Config.dat> <new directory>");
        }
        var result = EquipmentPresets.read(Path.of(args[1])).migrateSou(Path.of(args[2]));
        System.out.printf("Sou: current equipment and 20 sets checked, %d moved, %d removed. Copy: %s%n",
                result.moved(), result.cleared(), result.config());
    }
}
