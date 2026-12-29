package com.giga.nexas.transfer.bfe2bsdx.tooru;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolve both ends of a donor reference before appending any of its recursive projectile graph. */
final class TooruActions {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final WazaGroupGrp vanilla;
    private final WazaGroupGrp source;
    private final WazaGroupGrp target;
    private final boolean installed;
    private final Map<Integer, Slice> slices = new LinkedHashMap<>();
    private final Map<String, Waz> shared = new LinkedHashMap<>();

    private record Slice(int oldStart, int targetStart, int end, List<Waz.Skill> additions) {}

    TooruActions(WazaGroupGrp vanilla, WazaGroupGrp source, WazaGroupGrp target, boolean installed) {
        this.vanilla = vanilla;
        this.source = source;
        this.target = target;
        this.installed = installed;
    }

    private static int find(WazaGroupGrp table, String file) {
        var entries = table.getWazaList();
        for (int i = 0; i < entries.size(); i++) {
            if (file.equalsIgnoreCase(entries.get(i).getWazaDisplayName() + ".waz")) return i;
        }
        throw new IllegalStateException("Missing WAZ registration: " + file);
    }

    void accept(String file, Waz inherited, Waz donor) {
        int group = find(vanilla, file);
        int start = vanilla.getWazaList().get(group).getParam();
        int end = donor.getSkillList().size();
        int count = inherited.getSkillList().size();
        if (find(source, file) != group || find(target, file) != group
                || source.getWazaList().get(group).getParam() != end
                || target.getWazaList().get(group).getParam() != count
                || end <= start || count < start) {
            throw new IllegalStateException("Incompatible common WAZ layout: " + file);
        }
        var tail = donor.getSkillList().subList(start, end);
        int dest = installed ? count - tail.size() : count;
        if (installed) {
            if (dest < start) throw new IllegalStateException("Missing Tooru tail: " + file);
            for (int i = 0; i < tail.size(); i++) {
                var old = inherited.getSkillList().get(dest + i);
                if (!java.util.Objects.equals(old.getSkillNameJapanese(), tail.get(i).getSkillNameJapanese()))
                    throw new IllegalStateException("Tooru tail does not match: " + file);
            }
        }
        slices.put(group, new Slice(start, dest, end, tail));
        shared.put(file, inherited);
    }

    Map<String, Waz> shared() {
        return shared;
    }

    void merge(Mek mek, Waz main) throws java.io.IOException {
        int from = find(source, "Tooru.waz");
        var entry = source.getWazaList().get(from);
        if (mek.getMekBasicInfo().getWazFileSequence() != from || entry.getParam() != main.getSkillList().size())
            throw new IllegalStateException("Tooru.mek / Tooru.waz registration mismatch");
        int to = installed ? find(target, "Tooru.waz") : target.getWazaList().size();
        if (!installed) {
            if (target.getWazaList().stream().anyMatch(x -> "TOORU".equals(x.getWazaCodeName())))
                throw new IllegalStateException("Partial Tooru registration");
            target.getWazaList().add(entry);
        }
        slices.put(from, new Slice(0, 0, main.getSkillList().size(), List.of()));
        mek.getMekBasicInfo().setWazFileSequence(to);
        main.setSkillList(relocate(main.getSkillList(), from, to));
        if (installed) return;
        for (var pair : shared.entrySet()) {
            int group = find(target, pair.getKey());
            var actions = pair.getValue().getSkillList();
            actions.addAll(relocate(slices.get(group).additions(), from, to));
            target.getWazaList().get(group).setParam(actions.size());
        }
    }

    private List<Waz.Skill> relocate(List<Waz.Skill> skills, int from, int to) throws java.io.IOException {
        var edited = new ArrayList<Waz.Skill>(skills.size());
        for (var skill : skills) {
            JsonNode tree = JSON.valueToTree(skill);
            rebind(tree, from, to);
            edited.add(JSON.treeToValue(tree, Waz.Skill.class));
        }
        return edited;
    }

    private int destination(int group, int index) {
        var slice = slices.get(group);
        if (slice == null || index < slice.oldStart()) return index;
        if (index >= slice.end()) throw new IllegalStateException("Out-of-range Tooru WAZ reference " + group + "/" + index);
        return slice.targetStart() + index - slice.oldStart();
    }

    private void rebind(JsonNode node, int from, int to) {
        if (!node.isContainerNode()) return;
        if (node instanceof ObjectNode item) {
            if (item.hasNonNull("wazFileNo") && item.hasNonNull("wazSequenceNo")) {
                int group = item.get("wazFileNo").intValue();
                item.put("wazSequenceNo", destination(group, item.get("wazSequenceNo").intValue()));
                if (group == from) item.put("wazFileNo", to);
                return;
            }
            // Native TURN/WAZA and OBJECT3/ACTION_WAZA encode an absolute (group, skill) pair.
            var types = item.path("typeList");
            if (item.get("paramList") instanceof ArrayNode params && params.size() >= 2
                    && ((item.path("int1").asInt() == 16 && types.equals(JSON.valueToTree(List.of(1))))
                        || types.equals(JSON.valueToTree(List.of(2, 1, 13))))) {
                int group = params.get(0).intValue();
                params.set(1, JSON.getNodeFactory().numberNode(destination(group, params.get(1).intValue())));
                if (group == from) params.set(0, JSON.getNodeFactory().numberNode(to));
                return;
            }
        }
        node.forEach(child -> rebind(child, from, to));
    }
}
