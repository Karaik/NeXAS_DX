package com.giga.nexas.transfer.bfe2bsdx.batch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.WazaGroupGrpParser;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventStatus;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 在实际叠加后的动作图中检查命中特效。无需游戏进程，也不写出解包文件。 */
class HitEffectIntegrityTest {
    private static final String CHARSET = "windows-31j";
    private static final List<String> SHARED = List.of(
            "Effect", "Tama01", "Tama02", "Tama03", "Tama04", "Tama05", "Laser", "Bomb");

    private record Key(int group, int action) {}
    private record Link(Key target, boolean hitEffect) {}

    // 只保留检查所需的边与标记，避免把 32 个大 WAZ 的完整 DTO 留在内存中。
    private static final class Action {
        final String name;
        final String code;
        final List<Link> links = new ArrayList<>();
        boolean hasHit;

        Action(Waz.Skill skill) {
            name = skill.getSkillNameJapanese();
            code = skill.getSkillNameEnglish();
            for (var phase : skill.getPhasesInfo()) {
                for (var unit : phase.getSkillUnitCollection()) {
                    for (var event : unit.getSkillInfoObjectList()) collect(event, false);
                }
            }
        }

        private void collect(SkillInfoObject event, boolean inHit) {
            if (event instanceof CEventWazaSelect ref) {
                links.add(new Link(new Key(ref.getWazFileNo(), ref.getWazSequenceNo()), inHit));
            } else if (event instanceof CEventHit hit) {
                hasHit = true;
                for (var child : hit.getCeventHitUnitList()) collect(child.getData(), true);
            } else if (event instanceof CEventEffect effect) {
                for (var child : effect.getCeventEffectUnitList()) collect(child.getData(), inHit);
            } else if (event instanceof CEventStatus status) {
                for (var child : status.getCeventStatusUnitList()) collect(child.getData(), inHit);
            }
        }
    }

    private static Path assets(String layer) throws IOException {
        var receipt = Path.of("target/bfe-" + layer + "-builds/latest.json");
        assumeTrue(Files.isRegularFile(receipt), "Build the playable and Neko layers first");
        return Path.of(new ObjectMapper().readTree(receipt.toFile()).required("assetRoot").asText());
    }

    @Test
    void hitEffectsCannotSpawnAttacksOrEmptyActionsInTheFinalRoster() throws IOException {
        Path latest = assets("neko"), first = assets("playable");
        var groups = (WazaGroupGrp) new WazaGroupGrpParser().parse(
                new BinaryReader(Files.readAllBytes(latest.resolve("WazaGroup.grp")), CHARSET));
        var files = new HashMap<Integer, String>();
        for (int i = 0; i < SHARED.size(); i++) files.put(i, SHARED.get(i) + ".waz");
        int genha = -1;
        for (int actor : HellPilotAi.allIds()) {
            String name = HellPilotAi.fileName(actor);
            var mek = new MekParser().parse(Files.readAllBytes(latest.resolve(name)), name, CHARSET);
            int group = mek.getMekBasicInfo().getWazFileSequence();
            assertNull(files.put(group, name.replace(".mek", ".waz")), name);
            if (actor == BfeRoster.GENHA) genha = group;
        }
        assertEquals(32, files.size());
        assertTrue(genha >= 0);
        var graph = new HashMap<Key, Action>();
        for (var file : files.entrySet()) {
            int group = file.getKey();
            var registered = groups.getWazaList().get(group);
            String name = registered.getWazaDisplayName() + ".waz";
            assertTrue(name.equalsIgnoreCase(file.getValue()), name);
            var path = Files.isRegularFile(latest.resolve(name)) ? latest.resolve(name) : first.resolve(name);
            var skills = new WazParser().parse(Files.readAllBytes(path), name, CHARSET).getSkillList();
            assertEquals(registered.getParam().intValue(), skills.size(), name);
            for (int i = 0; i < skills.size(); i++) {
                var skill = skills.get(i);
                if (!skill.getPhasesInfo().isEmpty()) graph.put(new Key(group, i), new Action(skill));
            }
        }

        // V2 projectiles remain as a prefix for older callers, including the other BFE actors.
        // Count only actions reached by the installed Genha, but still validate every hit graph.
        var live = reachable(graph, genha);
        var sources = new HashMap<Integer, Integer>();
        var effects = new HashMap<String, Integer>();
        var checked = new HashSet<Key>();
        for (var entry : graph.entrySet()) {
            var from = entry.getKey();
            var action = entry.getValue();
            for (var link : action.links) {
                if (!link.hitEffect) continue;
                checkVisuals(graph, from, link.target, checked);
                if (from.group == genha || action.name.contains("ゲンハ移植")) {
                    var target = graph.get(link.target);
                    assertEquals(2, link.target.group, from.toString());
                    assertTrue(target.name.contains("ゲンハ移植"), from + " -> " + target.name);
                    if (!live.contains(from)) continue;
                    sources.merge(from.group, 1, Integer::sum);
                    effects.merge(target.code, 1, Integer::sum);
                }
            }
        }
        // v3 供体 93 处 Hit[16]，包括多段演出和敌方专用阶段的绑定。
        assertEquals(Map.of(genha, 48, 4, 43, 6, 2), sources);
        assertEquals(Map.of("BFE_EFFECT10", 15, "BFE_EFFECT11", 15, "BFE_EFFECT12", 28,
                "BFE_EFFECT13", 8, "BFE_EFFECT14", 3, "BFE_EFFECT20", 24), effects);
    }

    private static HashSet<Key> reachable(Map<Key, Action> graph, int group) {
        var seen = new HashSet<Key>();
        var queue = new ArrayDeque<Key>();
        graph.keySet().stream().filter(k -> k.group == group).forEach(queue::add);
        while (!queue.isEmpty()) {
            var key = queue.removeFirst();
            if (!seen.add(key) || !graph.containsKey(key)) continue;
            for (var link : graph.get(key).links) queue.addLast(link.target);
        }
        return seen;
    }

    private static void checkVisuals(Map<Key, Action> graph, Key source, Key root, HashSet<Key> checked) {
        // 普通特效可以产生攻击，也可能沿用原版的空位（例如 Laser[49] → Effect[78]）。
        // 仅从命中特效出发，检查该特效及其生成的所有后继，防止第二层又生成爆风。
        var queue = new ArrayDeque<Key>();
        queue.add(root);
        while (!queue.isEmpty()) {
            var key = queue.removeFirst();
            if (!checked.add(key)) continue;
            var target = graph.get(key);
            String path = source + " hit effect " + root + " reaches " + key;
            assertNotNull(target, path + " (missing or empty action)");
            assertFalse(target.hasHit, path + " (" + target.name + ")");
            for (var next : target.links) queue.addLast(next.target);
        }
    }
}
