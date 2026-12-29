package com.giga.nexas.stage.compiler;

import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** A small, declarative stage language. It expands to the same immutable data as the canvas. */
public final class EncounterScript {
    private static final Pattern TOKEN = Pattern.compile("[a-zA-Z_][a-zA-Z_0-9]*|[+-]?[0-9]+|<=|[(){},=]|\\S");
    private static final Set<String> HEADER = Set.of("map", "level", "music", "player");
    private static final Map<String, Integer> PILOTS = new HashMap<>();

    static {
        for (int id : HellPilotAi.allIds()) PILOTS.put(alias(id), id);
    }

    private EncounterScript() {}

    public static String alias(int id) {
        if (!HellPilotAi.allIds().contains(id)) return Integer.toString(id);
        String filename = HellPilotAi.fileName(id);
        return filename.substring(0, filename.lastIndexOf('.'));
    }

    public static String format(HellStage stage) {
        var out = new StringBuilder("// Relative positions. Wave delays are in frames.\n");
        out.append("map ").append(stage.mapId()).append(" at (").append(stage.centerX()).append(", ")
                .append(stage.centerY()).append(")\nlevel ").append(stage.level()).append("\nmusic ")
                .append(stage.bgm()).append("\nenemy attack ").append(stage.enemyAttackPercent()).append("\nplayer energy ").append(stage.playerEnergy()).append("\n\nopening {\n");
        for (var unit : stage.opening()) writeUnit(out, unit, true);
        out.append("}\n");
        for (var wave : stage.waves()) {
            String trigger = switch (wave.remaining()) {
                case 0 -> "clear";
                case HellStageRules.TIMED -> "timer";
                default -> "enemies <= " + wave.remaining();
            };
            out.append("\nwhen ").append(trigger).append(" wait ").append(wave.delay()).append(" {\n");
            for (var unit : wave.enemies()) writeUnit(out, unit, false);
            out.append("}\n");
        }
        return out.toString();
    }

    private static void writeUnit(StringBuilder out, Enemy enemy, boolean position) {
        out.append("  unit ").append(alias(enemy.mekaId()));
        if (position) out.append(" at (").append(enemy.x()).append(", ").append(enemy.y()).append(')');
        out.append(" hp ").append(enemy.health()).append(" energy ").append(enemy.energy()).append('\n');
    }

    public static HellStage parse(HellStage original, String text) throws IOException {
        if (original == null) throw new IOException("Select a stage first.");
        if (text == null || text.isBlank()) throw new IOException("Line 1 · Enter a stage script.");
        return new Parser(text).parse(original);
    }

    private record Token(int line, String value) {}
    private record Point(int x, int y) {}

    private static final class Parser {
        private final List<Token> tokens = new ArrayList<>();
        private final Map<String, Integer> constants = new HashMap<>();
        private int index;

        Parser(String text) {
            String[] lines = text.split("\\R", -1);
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                int comment = line.indexOf("//");
                var matcher = TOKEN.matcher(comment < 0 ? line : line.substring(0, comment));
                while (matcher.find()) tokens.add(new Token(i + 1, matcher.group()));
            }
            tokens.add(new Token(lines.length, ""));
        }

        private IOException error(String reason) {
            return new IOException("Line " + tokens.get(index).line() + " · " + reason);
        }

        private String peek() { return tokens.get(index).value(); }

        private boolean accept(String value) {
            if (!peek().equalsIgnoreCase(value)) return false;
            index++;
            return true;
        }

        private void need(String value) throws IOException {
            if (!accept(value)) throw error("Expected '" + value + "'.");
        }

        private int number(String field, int min, int max) throws IOException {
            Integer value = constants.get(peek());
            if (value == null) {
                try { value = Integer.valueOf(peek()); }
                catch (NumberFormatException ignored) { throw error("Expected a whole number or a defined constant for " + field + "."); }
            }
            if (value < min || value > max) throw error(field + " must be between " + min + " and " + max + ".");
            index++;
            return value;
        }

        private int number(String field) throws IOException {
            return number(field, Integer.MIN_VALUE, Integer.MAX_VALUE);
        }

        private Point point() throws IOException {
            need("(");
            int x = number("X");
            need(",");
            int y = number("Y");
            need(")");
            return new Point(x, y);
        }

        private void define() throws IOException {
            String name = peek();
            if (!name.matches("[a-zA-Z_][a-zA-Z_0-9]*") || PILOTS.containsKey(name.toLowerCase(Locale.ROOT))) {
                throw error("Choose a constant name that is not a pilot alias.");
            }
            if (constants.containsKey(name)) throw error("Duplicate constant '" + name + "'.");
            index++;
            need("=");
            constants.put(name, number("constant"));
        }

        private HellStage parse(HellStage original) throws IOException {
            var fields = new java.util.HashSet<String>();
            int map = 0, level = 0, music = 0, energy = 0;
            int attackPercent = original.enemyAttackPercent();
            Point center = new Point(0, 0);
            while (!accept("opening")) {
                if (accept("let")) { define(); continue; }
                String key = peek().toLowerCase(Locale.ROOT);
                if (!HEADER.contains(key) && !key.equals("enemy")) throw error("Expected map, level, music, enemy attack, player energy or opening.");
                if (!fields.add(key)) throw error("Duplicate '" + key + "' setting.");
                index++;
                switch (key) {
                    case "map" -> {
                        map = number("Map ID");
                        if (!StageMaps.isSupported(map)) {
                            index--;
                            throw error("Unknown battle map " + map + ". Choose a map from the catalog.");
                        }
                        need("at");
                        center = point();
                    }
                    case "level" -> level = number("Hell level", 0, 101);
                    case "music" -> music = number("Music ID", 0, NightmareStages.LAST_TRACK);
                    case "enemy" -> {
                        need("attack");
                        attackPercent = number("Enemy attack (%)", 0, 200);
                    }
                    case "player" -> {
                        need("energy");
                        energy = number("Player energy", 0, 200);
                    }
                }
            }
            for (String required : HEADER) if (!fields.contains(required)) throw error("Missing " + required + " setting.");
            var opening = group(true);
            var waves = new ArrayList<Wave>();
            while (!peek().isEmpty()) {
                need("when");
                int remaining;
                if (accept("timer")) remaining = HellStageRules.TIMED;
                else if (accept("clear")) remaining = 0;
                else {
                    need("enemies");
                    need("<=");
                    remaining = number("Remaining enemies", 0, 8);
                }
                need("wait");
                int delay = number("Delay", remaining == HellStageRules.TIMED ? 1 : 0, 4500);
                waves.add(new Wave(remaining, delay, group(false)));
            }
            var result = new HellStage(original.slot(), original.title(), original.description(), level,
                    map, center.x(), center.y(), music, energy, opening, List.copyOf(waves), attackPercent);
            var errors = HellStageRules.validate(List.of(result));
            if (!errors.isEmpty()) throw error(String.join("\n", errors));
            return result;
        }

        private int pilot() throws IOException {
            Integer id = PILOTS.get(peek().toLowerCase(Locale.ROOT));
            if (id == null) return number("Pilot alias or unit ID", 0, BfeRoster.CAPACITY - 1);
            index++;
            return id;
        }

        private List<Enemy> group(boolean opening) throws IOException {
            need("{");
            var units = new ArrayList<Enemy>();
            while (!accept("}")) {
                if (peek().isEmpty()) throw error("Missing '}' at the end of the group.");
                boolean line = opening && accept("line");
                if (!line) need("unit");
                var ids = new ArrayList<Integer>();
                do { ids.add(pilot()); } while (line && accept(","));
                Point first = new Point(0, 0), step = new Point(0, 0);
                if (opening) {
                    need(line ? "from" : "at");
                    first = point();
                    if (line) {
                        need("step");
                        step = point();
                    }
                } else if (peek().equalsIgnoreCase("at")) {
                    throw error("The game places reinforcements. Remove the 'at' coordinates.");
                }
                need("hp");
                int hp = number("Durability", 1, 999);
                need("energy");
                int energy = number("Energy", 0, 200);
                for (int n = 0; n < ids.size(); n++) {
                    if (units.size() >= 8) throw error("A group can contain up to 8 units.");
                    try {
                        int x = Math.toIntExact(first.x() + (long) n * step.x());
                        int y = Math.toIntExact(first.y() + (long) n * step.y());
                        units.add(new Enemy(ids.get(n), x, y, hp, energy));
                    } catch (ArithmeticException ex) {
                        throw error("The line extends beyond the coordinate range.");
                    }
                }
            }
            if (units.isEmpty()) throw error("A group needs at least one unit.");
            return List.copyOf(units);
        }
    }
}
