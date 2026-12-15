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

    // MapGroup slot zero is unused. Resource keys stay intact for texture lookup.
    private static final List<String> MAPS = List.of(
            "Boot Camp", "Boot Camp 2", "Light Cyberspace", "Arena",
            "Seishu Academy Field", "Wolf's Garden", "Colosseum", "Mercenary Camp",
            "Virtual Practice", "Riverbank", "Meadow · Day", "Meadow · Dusk",
            "Meadow · Night", "Ether · Outbound", "Ether · Return", "Fenrir Command",
            "Abandoned Arcade", "Es Meadow", "Sea of Es", "Sea of Es · Ark 1",
            "Sea of Es · Ark 2", "Es Seascape 1", "Es Seascape 2", "Es Seascape 3",
            "Es Seascape 4", "Ark Plains 1", "Ark Plains 2", "Ark Gate",
            "Ark Iris Valve", "Ark Iris · Open", "Ark Gate · Ruins", "Ark Bulkhead 1",
            "Ark Bulkhead 2", "Ark Bulkhead 3", "Ark Gate Control", "Old Base · Security",
            "Old Base · Reactor", "Auxiliary Reactor", "Facility Gate", "Facility Database",
            "Suicide Bridge", "Smackjack Territory", "NPC Prison", "NPC Maintenance",
            "NPC Security Core", "NPC Factory", "Dominion Chapel", "Dominion Chapel 2",
            "CDF Outer Wall", "CDF Mayor's Office", "Midspire Control", "Midspire Gate",
            "Midspire · Baldr", "Elevator", "Elevator Terminal", "Neural Chip · Kou",
            "Kou · Partial", "Neural Chip · Nanoha", "Nanoha · Partial", "Nanoha · Cracked",
            "Neural Chip · Gil", "Gil · Partial", "Neural Chip · Naoki", "Naoki · Partial",
            "Renaissance Lab", "Fraying World", "Falling World", "Fading World",
            "Ending World", "World Beyond");

    static String map(int id) {
        return id >= 1 && id <= MAPS.size() ? MAPS.get(id - 1) : "Map " + id;
    }

    private record Caption(String title, String briefing) {}
    private static final List<Caption> SAMPLE = List.of(
            new Caption("Point Blank",
                    "Tooru blocks the front as Naoto flanks you. Two more units arrive when only one enemy remains."),
            new Caption("Cherry Blossom Trap",
                    "Enemies close in from both sides of Ouka. The second wave arrives with two foes still standing."),
            new Caption("Wolf Pack",
                    "Keep moving after you dodge Genha. The first reinforcements arrive on a timer."),
            new Caption("Crossfire",
                    "The enemy has split along the riverbank. Break one flank to create an escape route."),
            new Caption("White Night Echo",
                    "Every Nagi you chase leads to another. Each wave arrives sooner than the last."),
            new Caption("Barrage Overload",
                    "Fire comes from three directions. Two more units enter the training ground after eight seconds."),
            new Caption("Running Game",
                    "Stay ahead of the pursuit. New hunters take over whenever you bring down Shiden."),
            new Caption("No Return",
                    "Misaki covers the perimeter. Take out the rear guard before the next pair blocks your path."),
            new Caption("Retake the Bridge",
                    "Yagisawa alternates vanguard and support units. Two commanders await in the final wave."),
            new Caption("Knuckle Carnival",
                    "There is no escape from the Colosseum. Fight through four close-range units and defeat the champion."),
            new Caption("Auxiliary Power",
                    "Cutting the main power will not stop the reinforcements. Hold off the pursuers one at a time."),
            new Caption("Break the Canopy",
                    "Motoki controls the air above the gate. Clear the center before the next squad arrives."),
            new Caption("Masquerade",
                    "Bachelor changes the lineup on cue. Familiar silhouettes can still surprise you."),
            new Caption("Prison Guards",
                    "Each time a single foe remains, new guards arrive. Defeat them all to open the last door."),
            new Caption("Scarlet Grace",
                    "Get past Ayane's flanks and prepare for the next squad. Reinforcements arrive in under ten seconds."),
            new Caption("Moonlit Chapel",
                    "Tsukina shifts forms as the battle unfolds. Face two opponents at once in the last wave."),
            new Caption("Sisters of the Deep",
                    "Break Reika and Ren's formation. Leaving one of them alive will not stop the reinforcements."),
            new Caption("Threads of Ruin",
                    "Ren casts threads through a rift in the world. Two waves arrive while two enemies are still standing."),
            new Caption("Azure Finale",
                    "Break through Sou's vanguard and stop the ranged squad. Thin their ranks before the last trio arrives."),
            new Caption("The World Goes On",
                    "Akao, Tooru and Tsukuyomi bring three worlds together. Repel every wave and defeat the last enemy."));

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
