package com.giga.nexas.stage.studio.names;

import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** English presentation only. The compiler always receives the project's original game strings. */
public final class StageLabels {
    private static final int NIGHTMARE_SLOTS = 156;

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

    // OVERDRIVE historically follows each exact source string through renumbering.
    // Keep that behavior, including when a user changes just one of the two fields.
    private static final class Overdrive {
        static final Map<String, String> TITLES = new HashMap<>();
        static final Map<String, String> BRIEFINGS = new HashMap<>();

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
    }

    private record NightmareCaption(String title, String briefing, String lineup, Caption english) {}

    // The sample and project counter never open NIGHTMARE. The TSV carries its own
    // original strings so this path never needs to deserialize a second full project.
    private static final class Nightmare {
        static final List<NightmareCaption> ROWS = load();
        // Keep the original bilingual caption when importing a Tooru-first #235.
        static final NightmareCaption OLD_DEPTHS = new NightmareCaption("地獄の最深部",
                "透、憐、ひよりが円環の奥で待ち受ける。@n三方向からの攻撃をくぐり抜けろ。", "509,114,122,125",
                new Caption("The Depths of Hell",
                        "Tooru and Ren are joined by Hiyori. Break the triangle around the central platform."));

        private static List<NightmareCaption> load() {
            var rows = new ArrayList<NightmareCaption>();
            try (var in = StageLabels.class.getResourceAsStream("/stage/nightmare-en.tsv")) {
                if (in == null) throw new IOException("Missing English NIGHTMARE captions");
                var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line; (line = reader.readLine()) != null;) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] fields = line.split("\t", -1);
                    if (fields.length != 6 || !fields[0].equals(Integer.toString(rows.size() + 1))) {
                        throw new IOException("Unexpected NIGHTMARE caption at slot " + (rows.size() + 1));
                    }
                    rows.add(new NightmareCaption(fields[1], fields[2], fields[3], new Caption(fields[4], fields[5])));
                }
                if (rows.size() != NIGHTMARE_SLOTS) throw new IOException("Incomplete NIGHTMARE captions");
                return List.copyOf(rows);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private static NightmareCaption nightmare(HellStage stage) {
        if (stage.slot() < 1 || stage.slot() > NIGHTMARE_SLOTS
                || Overdrive.TITLES.containsKey(stage.title()) && Overdrive.BRIEFINGS.containsKey(stage.description())) {
            return null;
        }
        if (stage.slot() == 135 && (Nightmare.OLD_DEPTHS.title().equals(stage.title())
                || Nightmare.OLD_DEPTHS.briefing().equals(stage.description()))) return Nightmare.OLD_DEPTHS;
        var row = Nightmare.ROWS.get(stage.slot() - 1);
        return row.title().equals(stage.title()) || row.briefing().equals(stage.description()) ? row : null;
    }

    public static String title(HellStage stage) {
        var row = nightmare(stage);
        if (row == null) return Overdrive.TITLES.getOrDefault(stage.title(), stage.title());
        return row.title().equals(stage.title()) ? row.english().title() : stage.title();
    }

    public static String briefing(HellStage stage) {
        var row = nightmare(stage);
        if (row == null) return Overdrive.BRIEFINGS.getOrDefault(stage.description(), stage.description());
        // A stock hint may mention specific attackers, terrain and reinforcements.
        // Fall back to the project's own text after a roster or wave edit.
        if (!row.briefing().equals(stage.description()) || stage.opening() == null || stage.waves() == null) {
            return stage.description();
        }
        var lineup = new StringBuilder().append(stage.mapId());
        for (var enemy : stage.opening()) lineup.append(',').append(enemy.mekaId());
        for (var wave : stage.waves()) {
            lineup.append('/').append(wave.remaining()).append(',').append(wave.delay());
            for (var enemy : wave.enemies()) lineup.append(',').append(enemy.mekaId());
        }
        return row.lineup().contentEquals(lineup) ? row.english().briefing() : stage.description();
    }

    public static String count(int amount, String noun) {
        return amount + " " + noun + (amount == 1 ? "" : "s");
    }
}
