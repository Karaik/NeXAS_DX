package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** English presentation only. The compiler always receives the project's original game strings. */
final class StageLabels {
    private StageLabels() {}

    private record Caption(String title, String briefing) {}
    private static final List<Caption> SAMPLE = List.of(
            new Caption("Point Blank",
                    "Tooru and Naoto close in across the wasteland. Watch Yuri and Tsukuyomi in the rear."),
            new Caption("Cherry Blossom Trap",
                    "Tsukuyomi leads a diamond in the dusk district. Slip between the flanks to reach Motoki."),
            new Caption("Wolf Pack",
                    "Genha and Kato charge together. Keep an escape route past Naoto and Quwon."),
            new Caption("Crossfire",
                    "Four lines of fire cross the offshore walkway. Circle the flank to break their formation."),
            new Caption("White Night Echo",
                    "Nagi and Misaki guard the sanatorium at night. Shake off Yuri and Kato."),
            new Caption("Barrage Overload",
                    "Freja and Motoki cover the wasteland. Slip between Misaki and Naoto to get behind them."),
            new Caption("Running Game",
                    "Stop Naoto and Kato in the ruins. Yagisawa and Yuri cover their backs."),
            new Caption("No Return",
                    "Misaki and Tsukuyomi guard the bio lab. Break through Sou and Kato on the wings."),
            new Caption("Retake the Bridge",
                    "Yagisawa and Ayane hold the bridge. Tsukina and Quwon guard the approach."),
            new Caption("Knuckle Carnival",
                    "Kato and Naoto lead the rush. Take on all four, including Genha and Tsukuyomi."),
            new Caption("Auxiliary Power",
                    "Break through the four defenders of the system core. Freja and Yuri cover the front pair."),
            new Caption("Break the Canopy",
                    "Motoki and Freja hold the deck. Separate Nagi and Naoto to get past the barrage."),
            new Caption("Masquerade",
                    "Bachelor and Tooru open the dance. Genha and Quwon hold the rear."),
            new Caption("Prison Guards",
                    "Defeat the Reincarnator's four guards. Quwon, Yagisawa, Ayane and Bachelor stand together."),
            new Caption("Scarlet Grace",
                    "Break Ayane and Tsukina's formation aboard the battleship. Keep Yagisawa and Bachelor in sight."),
            new Caption("Moonlit Sanatorium",
                    "Dodge Tsukina and Ayane in the sanatorium and break through Quwon and Tooru."),
            new Caption("Sisters of the Deep",
                    "Separate Reika and Ren at the Wadatsumi core. Quwon and Tsukina defend them."),
            new Caption("Threads of Ruin",
                    "Dodge Ren's threads at sea as Reika, Tooru and Genha close from both sides."),
            new Caption("Azure Finale",
                    "Sou and Nagi face you in a crumbling Amagahara. Disrupt Freja and Kato's teamwork."),
            new Caption("The World Goes On",
                    "Four rivals guard the gates of Hell. Defeat Akao, Tooru, Tsukuyomi and Sou to see what lies beyond."));

    // Match source text, not the current slot. Renumbering and copying retain the
    // preview, while a user's own title or briefing appears exactly as entered.
    private static final Map<String, String> TITLES = new HashMap<>();
    private static final Map<String, String> BRIEFINGS = new HashMap<>();

    static {
        try {
            for (var stage : StageProject.example().stages()) {
                var caption = SAMPLE.get(stage.slot() - 1);
                TITLES.put(stage.title(), caption.title());
                BRIEFINGS.put(stage.description(), caption.briefing());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String title(HellStage stage) {
        return TITLES.getOrDefault(stage.title(), stage.title());
    }

    static String briefing(HellStage stage) {
        return BRIEFINGS.getOrDefault(stage.description(), stage.description());
    }

    static String count(int amount, String noun) {
        return amount + " " + noun + (amount == 1 ? "" : "s");
    }
}
