package com.giga.nexas.transfer.bfe2bsdx.trio;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.giga.nexas.transfer.bfe2bsdx.trio.SecondOpponents.*;

/** Keep the two reused slots out of the enemy pools without changing the scripted encounters. */
public final class LeviathanOpponents {
    // Replace Metal Cargo with another missile-support virus (Jagd Weib) and
    // Gold Scissor with another mid-range crustacean virus (Eques). Survival
    // retains each draw's own level and weight. Gold Scissor has no rare draw.
    private static final List<Draw> COMMON = List.of(new Draw(35, 88, 4, 9), new Draw(53, 41, 20, 42));
    private static final List<Draw> RARE_DRAWS = List.of(new Draw(35, 88, 13, 20), new Draw(53, 41, 21));
    // Both substitutes keep their original first-match entries in Arena and BQ.
    private static final List<Draw> MATCHES = List.of(new Draw(35, 88, 37, 42), new Draw(53, 41, 55, 77));

    private LeviathanOpponents() {}

    public static void install(Path baseline, Path output) throws IOException {
        SecondOpponents.install(baseline, output, Map.of(
                ZAKO, COMMON, RARE, RARE_DRAWS, ARENA, MATCHES, QUEST, MATCHES));
    }
}
