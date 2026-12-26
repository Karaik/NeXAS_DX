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
                    "Four rivals guard the gates of Hell. Defeat Akao, Tooru, Tsukuyomi and Sou to see what lies beyond."),
            new Caption("The Loud Newcomer",
                    "Dodge the two charging units before chasing Shindou through the gunfire."),
            new Caption("Under Satellite Fire",
                    "Kiyoka and Tsukina cover the same ground. Keep moving and break a flank."),
            new Caption("Magical Air Raid",
                    "Close on Hiyorin and Bachelor before their drones fill the sky."),
            new Caption("Time for a Checkup",
                    "Dodge Fou's syringe and the punch that follows. Break to one side of the ward."),
            new Caption("Neko Force Assembles",
                    "Four guests meet on the wasteland. Watch the drones and Kiyoka's orbital strikes behind the front line."),
            new Caption("Blades and Hammers",
                    "Slip past Akao and Hiyorin and strike from behind the rubble."),
            new Caption("Sniper Alley",
                    "Keep Yuri and Kiyoka on the same side so you can dodge both volleys at once."),
            new Caption("Pier Pursuit",
                    "Separate Tooru and Ayane before Fou's whirlwind catches you on the pier."),
            new Caption("Lab Alarm",
                    "Change altitude to shake off Misaki's barrage and the satellite beam."),
            new Caption("Battle Stations",
                    "Genha and Yagisawa hold the deck. Keep away from the rail."),
            new Caption("Within Sword Reach",
                    "Watch for Tsukuyomi and Akao to step in. Tooru covers the retreat."),
            new Caption("Offshore Defense",
                    "Three pilots cover Motoki's guns. Break the line and isolate the two in front."),
            new Caption("Midnight Brawl",
                    "Shindou joins Nagi and Kato mid-combo. Keep the fight in front of you."),
            new Caption("Crossing Wakes",
                    "Watch Ayane and Tooru for the signal. Intercept them as they charge down the passage."),
            new Caption("Hard Knocks",
                    "Fists, claws and a hammer come in quick succession. Leave room to dodge a second strike."),
            new Caption("Night Shift",
                    "Sou waits behind Fou. Draw one of the guards out and attack before the others arrive."),
            new Caption("Pocket Squadron",
                    "Three pilots bring their drones into town. Slip between the drones and attack their operators."),
            new Caption("Headlong Rush",
                    "Four attackers race through the ruins. Circle their charge and take them one at a time."),
            new Caption("Meteor Shower",
                    "Satellite fire and sniper rounds land together. Keep your combos short and stay mobile."),
            new Caption("Dojo Challenge",
                    "Yagisawa leads a close-range assault. Watch your back."),
            new Caption("At the Junction",
                    "Tooru fires from behind Genha. Pass the junction and cut two attackers off from the others."),
            new Caption("Lockdown",
                    "Sou and Akao have sealed the cell block. Use cover to cut off the supporting fire."),
            new Caption("Eye of the Storm",
                    "Keep clear of Quwon's blade when Fou's whirlwind pulls you in."),
            new Caption("Full Broadside",
                    "Break through the barrage. Get close before all four attackers can take aim."),
            new Caption("The Shell Awakens",
                    "Reika waits at the lab entrance. Thin out the guards before her shell opens."),
            new Caption("Threads Across the Sea",
                    "Flank Ren's three beams and watch for the pull at close range."),
            new Caption("Neko Force Returns",
                    "The four guests return at the harbor with tougher armor. Pace your attacks to keep heat under control."),
            new Caption("Sky Battery",
                    "Missiles and drones back up Reika's guns. Keep moving and cut through the escort."),
            new Caption("An Endless Dream",
                    "Stay clear of Ren's pull. Evade Sou, Akao and Genha to reach the shell."),
            new Caption("The Last Two Shells",
                    "Two Leviathans, Kiyoka and Hiyorin hold the last deck. Concentrate on one wing and break through."));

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
