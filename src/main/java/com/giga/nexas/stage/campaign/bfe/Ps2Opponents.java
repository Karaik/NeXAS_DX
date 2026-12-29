package com.giga.nexas.stage.campaign.bfe;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One source CPU and a separately editable weapon translation per opponent. */
public final class Ps2Opponents {
    private static final String DIRECTORY = "/stage/bfe/";
    private static final Map<Integer, Opponent> BY_ACTOR = read();

    public record Weapon(int sourceIndex, String sourceName, int slot, String name) {}
    public record Opponent(Ps2Profile profile, Map<Integer, Weapon> weapons) {
        public Opponent {
            weapons = Map.copyOf(weapons);
            var expected = new HashSet<Integer>();
            for (var attack : profile.attacks()) expected.addAll(attack.skills());
            for (var counter : profile.counters()) expected.add(counter.skill());
            if (!expected.equals(weapons.keySet())) {
                throw new IllegalArgumentException("Inconsistent BFE weapon bindings for " + profile.code());
            }
        }
    }

    private Ps2Opponents() {}

    public static Set<Integer> actors() { return BY_ACTOR.keySet(); }

    public static Opponent forActor(int id) {
        var opponent = BY_ACTOR.get(id);
        if (opponent == null) throw new IllegalArgumentException("No BFE opponent for actor " + id);
        return opponent;
    }

    private static Map<Integer, Opponent> read() {
        try (var json = Ps2Opponents.class.getResourceAsStream(DIRECTORY + "decisions.json");
             var tsv = Ps2Opponents.class.getResourceAsStream(DIRECTORY + "weapons.tsv")) {
            if (json == null || tsv == null) throw new IOException("Missing BFE Hell tactic resources");
            var profiles = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                    .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).readValue(json, Ps2Profile[].class);
            var bySource = new HashMap<Integer, Ps2Profile>();
            var bindings = new HashMap<Integer, Map<Integer, Weapon>>();
            for (var profile : profiles) {
                if (bySource.put(profile.sourceId(), profile) != null
                        || bindings.put(profile.actorId(), new HashMap<>()) != null) {
                    throw new IOException("Ambiguous BFE opponent " + profile.code());
                }
            }
            var reader = new BufferedReader(new InputStreamReader(tsv, StandardCharsets.UTF_8));
            if (!"sourceId\tsourceSkill\tsourceName\tactorId\tweaponSlot\tweaponName".equals(reader.readLine())) {
                throw new IOException("Unexpected BFE weapon table header");
            }
            for (String line; (line = reader.readLine()) != null;) {
                var parts = line.split("\t", -1);
                if (parts.length != 6) throw new IOException("Invalid BFE binding " + line);
                var profile = bySource.get(Integer.parseInt(parts[0]));
                int actor = Integer.parseInt(parts[3]);
                var weapon = new Weapon(Integer.parseInt(parts[1]), parts[2], Integer.parseInt(parts[4]), parts[5]);
                if (profile == null || profile.actorId() != actor || weapon.name().isBlank() || weapon.slot() < 0
                        || bindings.get(actor).put(weapon.sourceIndex(), weapon) != null) {
                    throw new IOException("Invalid BFE weapon " + line);
                }
            }
            var result = new HashMap<Integer, Opponent>();
            for (var profile : profiles) {
                result.put(profile.actorId(), new Opponent(profile, bindings.get(profile.actorId())));
            }
            return Map.copyOf(result);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
