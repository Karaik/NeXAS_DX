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
                    "Tooru and Naoto hold the wasteland. Defeat one to draw out Yuri, then clear the field for Tsukuyomi."),
            new Caption("Cherry Blossom Trap",
                    "Face Tsukuyomi and Yuri in the evening streets. Nagi and Motoki arrive after both fall."),
            new Caption("Wolf Pack",
                    "Genha and Kato close in together. Once one falls, the next attackers join one at a time."),
            new Caption("Crossfire",
                    "Break through two pairs of ranged fighters on the offshore walkway."),
            new Caption("White Night Echo",
                    "Nagi and Misaki guard the sanatorium at night. Yuri replaces the first loss. Kato waits for a clear field."),
            new Caption("Barrage Overload",
                    "Dodge Freja and Motoki in the wasteland. Misaki and Naoto enter together after the first pair falls."),
            new Caption("Running Game",
                    "Stop Naoto and Kato in the ruins. Their pursuers join as enemies fall."),
            new Caption("No Return",
                    "Break the line in the bio lab. Sou joins after one defeat. Clear the field for a duel with Kato."),
            new Caption("Retake the Bridge",
                    "Defeat Yagisawa and Ayane inside the ship. Tsukina and Quwon then block the bridge."),
            new Caption("Knuckle Carnival",
                    "Kato and Naoto advance side by side. Genha enters after one defeat. Tsukuyomi fights alone at the end."),
            new Caption("Auxiliary Power",
                    "Break the pair guarding the system core. Reinforcements arrive one at a time when at most one foe remains."),
            new Caption("Break the Canopy",
                    "Cross the deck under fire from Motoki and Freja. Nagi and Naoto form the second pair."),
            new Caption("Masquerade",
                    "Bachelor and Tooru open the fight. Genha follows the first defeat. Quwon closes the match."),
            new Caption("Prison Guards",
                    "Fight the two pairs guarding the Reincarnator. Quwon and Yagisawa go first, then Ayane and Bachelor."),
            new Caption("Scarlet Grace",
                    "Break Ayane and Tsukina's formation aboard the battleship. Their allies join one at a time."),
            new Caption("Moonlit Sanatorium",
                    "Face Tsukina and Ayane in the sanatorium. Defeat them both to face Quwon and Tooru."),
            new Caption("Sisters of the Deep",
                    "Separate Reika and Ren at the Wadatsumi core. Quwon follows the first loss. Tsukina appears last."),
            new Caption("Threads of Ruin",
                    "Dodge Ren's threads at sea. Tooru and Genha arrive after both sisters fall."),
            new Caption("Azure Finale",
                    "Sou and Nagi block the path. Freja and Kato replace fallen enemies one at a time."),
            new Caption("The World Goes On",
                    "Akao and Tooru guard the gates of Hell. Tsukuyomi joins after one defeat. Clear the field to face Sou."));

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
