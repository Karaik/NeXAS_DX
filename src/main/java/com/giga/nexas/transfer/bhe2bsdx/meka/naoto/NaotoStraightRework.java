package com.giga.nexas.transfer.bhe2bsdx.meka.naoto;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BinaryNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.stream.Collectors;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** 原Straightの同一行を強化する。検査と副本編集を先に済ませ、追加武装成功後だけ公開する。 */
final class NaotoStraightRework {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String ORIGINAL = "0=13:0:3,13:4:13,13:14:16,13:17:19,13:20:22,13:23:47,13:48:57~;6=14:17:42~;10=3:0:0,3:15:15~;15=10:17:17~;18=3:17:22,3:23:37~;24=0:0:0~;27=0:0:0,0:48:57~;33=12:0:0~;41=16:17:30~;45=17:4:30~;48=19:17:30~;52=23:0:0,23:14:14,23:47:47~;53=24:12:12~;70=0:0:0,0:17:17~;71=34:57:57~";
    private static final String TARGET = "0=13:0:3,13:4:6,13:7:7,13:8:10,13:11:13,13:14:38,13:39:48~;6=14:8:33~;10=3:0:0,3:7:7~;15=10:8:8~;18=3:8:13,3:14:28~;21=2:0:0~;24=0:0:0~;27=0:0:0,0:39:48~;28=0:0:0~;33=12:0:0~;36=0:0:0,0:8:8~;41=16:8:21~;45=17:4:21~;47=0:0:0,0:1:47~;48=19:8:21~;52=23:0:0,23:7:7,23:38:38~;53=24:6:6~;70=0:0:0,0:8:8~;71=34:48:48~";
    private static final String DESCRIPTION = "踏み込んで素早く重い一撃を放つ。準備中は短い装甲があり、早い段階から別の武装やダッシュへつなげられる。";
    // Reviewed clean DTOs, independently canonicalized. Only the exact resource
    // fields changed by RebindWazStep are neutralized; all behavior stays signed.
    private static final String ORIGINAL_PAYLOAD = "5dfbc84277f7b294f98b8fb21ea4c0aa187d7964fdaf80c2100379b7ea0e1768";
    private static final String TARGET_PAYLOAD = "760b8ceeba0dd139fccf7f15d13a27d5ea7d329c946c1f73d2e77a9fe34a1ba7";

    private NaotoStraightRework() { }

    static Runnable prepare(Waz.Skill straight, Mek.MekWeaponInfo weapon) {
        String shape = shape(straight);
        boolean original = ORIGINAL.equals(shape);
        if (!original && !TARGET.equals(shape)) throw invalid("原始または完整な強化時間軸ではない");
        if (!Integer.valueOf(0).equals(weapon.getHeatMinConsumption())
                || !Integer.valueOf(original ? 15 : 10).equals(weapon.getHeatMaxConsumption())
                || !Integer.valueOf(0).equals(weapon.getUpgradeExp())
                || !original && !DESCRIPTION.equals(weapon.getWeaponDescription())) throw invalid("熱耗と時間軸の組が不完全");
        verify(straight, original);
        Waz.Skill prepared = copy(straight);
        if (original) edit(prepared);
        if (!TARGET.equals(shape(prepared))) throw invalid("強化副本の時間軸が不完全");
        verify(prepared, false);
        if (!resourceSnapshot(straight).equals(resourceSnapshot(prepared))) throw invalid("強化編集が既存の重绑参照を変更した");
        return () -> {
            straight.setPhasesInfo(prepared.getPhasesInfo());
            weapon.setHeatMaxConsumption(10);
            weapon.setWeaponDescription(DESCRIPTION);
        };
    }

    private static void edit(Waz.Skill s) {
        int[][] poses = {{0, 3}, {4, 6}, {7, 7}, {8, 10}, {11, 13}, {14, 38}, {39, 48}};
        var sprites = unit(s, 0).getSkillInfoObjectList();
        for (int i = 0; i < poses.length; i++) window(sprites.get(i), poses[i][0], poses[i][1]);
        move(s, 6, 17, 42, 8, 33); move(s, 10, 15, 15, 7, 7); move(s, 15, 17, 17, 8, 8);
        var forward = at(s, 18, CEventValRandom.class, 17, 22);
        window(forward, 8, 13); forward.setInt2(28); forward.setInt5(12);
        move(s, 18, 23, 37, 14, 28);
        constant(at(s, 24, CEventVal.class, 0, 0), 100);
        constant(at(s, 27, CEventVal.class, 0, 0), 100);
        var fall = at(s, 27, CEventVal.class, 48, 57); window(fall, 39, 48); constant(fall, 100);
        var hit = at(s, 41, CEventHit.class, 17, 30); attack(hit, 17, 30, 30, 8, 21, 60).run();
        move(s, 45, 4, 30, 4, 21); move(s, 48, 17, 30, 8, 21);
        move(s, 52, 14, 14, 7, 7); move(s, 52, 47, 47, 38, 38);
        move(s, 53, 12, 12, 6, 6); move(s, 70, 17, 17, 8, 8); move(s, 71, 57, 57, 48, 48);
        var gravity = new CEventValRandom(2); gravity.setSlotNum(21); window(gravity, 0, 0);
        gravity.setInt1(0); gravity.setInt2(50); gravity.setInt3(0); gravity.setInt4(0); gravity.setInt5(50); gravity.setInt6(0);
        addUnit(s, 21).getSkillInfoObjectList().add(gravity);
        addValue(s, 28, 0, 0, 100); addValue(s, 36, 0, 0, 4); addValue(s, 36, 8, 8, 0);
        addValue(s, 47, 0, 0, 1); addValue(s, 47, 1, 47, 3);
    }

    private static void verify(Waz.Skill s, boolean original) {
        int start = original ? 17 : 8, end = original ? 30 : 21;
        attack(at(s, 41, CEventHit.class, start, end), start, end, original ? 30 : 60, start, end, original ? 30 : 60);
        var hit = at(s, 41, CEventHit.class, start, end);
        scalars(hit, List.of("attackTargetType", "short2", "hitCount", "hitInterval", "minDamage", "selfStunFrame"), List.of(1, 7, 1, 0, 5, 1));
        var hitUnits = hit.getCeventHitUnitList();
        if (!hitUnits.stream().map(u -> u.getUnitSlotNum()).toList().equals(List.of(6, 16, 17, 18, 19, 20, 27, 28))
                || hitUnits.stream().anyMatch(u -> !Integer.valueOf(1).equals(u.getBuffer()) || !frames(u.getData(), 0, 0))) throw invalid("Hit内部署名が変更された");
        var effect = at(s, 48, CEventEffect.class, start, end);
        scalars(effect, List.of("int1", "int2", "int3", "int4", "int5", "int6", "int7", "int8", "int9", "int10", "int11"), List.of(0, 0, 0, 0, -1, -1, -1, 0, 1, 0, 0));
        var effects = effect.getCeventEffectUnitList();
        if (!effects.stream().map(u -> u.getUnitSlotNum()).toList().equals(List.of(3, 4, 6, 7, 16, 28, 29, 31))
                || effects.stream().anyMatch(u -> !Integer.valueOf(1).equals(u.getBuffer()) || !frames(u.getData(), 0, 13))
                || !effects.stream().map(u -> u.getData().getTypeId()).toList().equals(List.of(4, 2, 2, 5, 2, 9, 3, 3))) throw invalid("Effect内部相対時刻または型が変更された");
        six(at(s, 10, CEventValRandom.class, 0, 0), List.of(0, 0, 0, 0, 300, 0));
        six(at(s, 10, CEventValRandom.class, original ? 15 : 7, original ? 15 : 7), List.of(0, 0, 0, 0, 0, 0));
        six(at(s, 18, CEventValRandom.class, start, original ? 22 : 13), original ? List.of(0, 20, 0, 0, 8, 0) : List.of(0, 28, 0, 0, 12, 0));
        six(at(s, 18, CEventValRandom.class, original ? 23 : 14, original ? 37 : 28), List.of(1, 0, 0, 0, 0, 0));
        four(at(s, 24, CEventVal.class, 0, 0), original ? List.of(1, 0, 0, 0) : List.of(0, 100, 0, 100));
        four(at(s, 27, CEventVal.class, 0, 0), original ? List.of(0, 0, 0, 20) : List.of(0, 100, 0, 100));
        four(at(s, 27, CEventVal.class, original ? 48 : 39, original ? 57 : 48), original ? List.of(1, 0, 0, 100) : List.of(0, 100, 0, 100));
        four(at(s, 70, CEventVal.class, 0, 0), List.of(0, 0, 0, 0));
        four(at(s, 70, CEventVal.class, start, start), List.of(0, 0, 0, 100));
        requireNormalEnd(at(s, 71, CEventChange.class, original ? 57 : 48, original ? 57 : 48));
        if (!original) {
            six(at(s, 21, CEventValRandom.class, 0, 0), List.of(0, 50, 0, 0, 50, 0));
            four(at(s, 28, CEventVal.class, 0, 0), List.of(0, 100, 0, 100));
            four(at(s, 36, CEventVal.class, 0, 0), List.of(0, 4, 0, 4));
            four(at(s, 36, CEventVal.class, 8, 8), List.of(0, 0, 0, 0));
            four(at(s, 47, CEventVal.class, 0, 0), List.of(0, 1, 0, 1));
            four(at(s, 47, CEventVal.class, 1, 47), List.of(0, 3, 0, 3));
        }
        String signature = payloadSignature(s);
        if (!(original ? ORIGINAL_PAYLOAD : TARGET_PAYLOAD).equals(signature)) throw invalid("完整載荷署名が変更された: " + signature);
    }

    private static String payloadSignature(Waz.Skill skill) {
        JsonNode tree = JSON.valueToTree(skill);
        normalizeResources(tree, new ArrayList<>());
        for (JsonNode phase : tree.path("phasesInfo")) {
            List<JsonNode> units = new ArrayList<>();
            phase.path("skillUnitCollection").forEach(u -> {
                if (!u.path("skillInfoObjectList").isEmpty() || !u.path("skillInfoUnknownList").isEmpty()) units.add(u);
            });
            units.sort(Comparator.comparingInt(u -> u.path("unitQuantity").intValue()));
            ArrayNode normalized = JSON.createArrayNode(); units.forEach(normalized::add);
            ((ObjectNode) phase).set("skillUnitCollection", normalized);
        }
        try {
            byte[] payload = JSON.writeValueAsBytes(canonical(tree));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Naoto Straight署名生成失敗", e);
        }
    }

    private static JsonNode resourceSnapshot(Waz.Skill skill) {
        List<JsonNode> resources = new ArrayList<>();
        normalizeResources(JSON.valueToTree(skill), resources);
        return JSON.valueToTree(resources);
    }

    /** This whitelist mirrors only this Straight's actual rebinding sites. */
    private static void normalizeResources(JsonNode tree, List<JsonNode> resources) {
        for (JsonNode phase : tree.path("phasesInfo")) {
            List<JsonNode> units = new ArrayList<>(); phase.path("skillUnitCollection").forEach(units::add);
            units.sort(Comparator.comparingInt(u -> u.path("unitQuantity").intValue()));
            for (JsonNode unit : units) for (JsonNode event : unit.path("skillInfoObjectList")) {
                switch (unit.path("unitQuantity").intValue()) {
                    case 0 -> neutralPair(event, "spmFileSequence", "actionGroupNumber", -1, resources);
                    case 41 -> {
                        for (JsonNode child : event.path("ceventHitUnitList")) {
                            if (child.path("unitSlotNum").intValue() == 16) neutralPair(child.path("data"), "wazFileNo", "wazSequenceNo", 0, resources);
                            if (child.path("unitSlotNum").intValue() == 28) neutralAudio(child.path("data"), 16, 8, resources);
                        }
                    }
                    case 48 -> {
                        for (JsonNode child : event.path("ceventEffectUnitList"))
                            if (child.path("unitSlotNum").intValue() == 3) neutralPair(child.path("data"), "wazFileNo", "wazSequenceNo", 0, resources);
                    }
                    case 52 -> neutralAudio(event, 16, 8, resources);
                    case 53 -> neutralAudio(event, 12, 4, resources);
                    default -> { }
                }
            }
        }
    }

    private static void neutralPair(JsonNode node, String first, String second, int minimumFirst, List<JsonNode> resources) {
        if (!(node instanceof ObjectNode object) || !node.path(first).isIntegralNumber() || !node.path(second).isIntegralNumber()
                || node.path(first).intValue() < minimumFirst || node.path(second).intValue() < 0) throw invalid("資源参照が不正");
        resources.add(JSON.valueToTree(List.of(node.path(first).intValue(), node.path(second).intValue())));
        object.put(first, 0); object.put(second, 0);
    }

    private static void neutralAudio(JsonNode node, int width, int prefix, List<JsonNode> resources) {
        if (!(node.path("byteDataList") instanceof ArrayNode records)) throw invalid("音声レコードが欠落");
        for (int i = 0; i < records.size(); i++) {
            byte[] bytes;
            try { bytes = records.get(i).binaryValue().clone(); }
            catch (IOException | RuntimeException e) { throw invalid("音声レコードが不正"); }
            if (bytes.length != width) throw invalid("音声レコード長が変更された");
            ByteBuffer values = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            for (int offset = 0; offset < prefix; offset += 4) if (values.getInt(offset) < 0) throw invalid("音声資源参照が負数");
            resources.add(BinaryNode.valueOf(Arrays.copyOf(bytes, prefix)));
            Arrays.fill(bytes, 0, prefix, (byte) 0); records.set(i, BinaryNode.valueOf(bytes));
        }
    }

    private static JsonNode canonical(JsonNode node) {
        if (node instanceof ObjectNode object) {
            ObjectNode result = JSON.createObjectNode(); List<String> keys = new ArrayList<>(); object.fieldNames().forEachRemaining(keys::add);
            keys.stream().sorted().filter(k -> !Set.of("offset", "length", "slotNum", "unitDescription", "description").contains(k))
                    .forEach(k -> result.set(k, canonical(object.get(k))));
            return result;
        }
        if (node instanceof ArrayNode array) { ArrayNode result = JSON.createArrayNode(); array.forEach(value -> result.add(canonical(value))); return result; }
        return node;
    }

    private static String shape(Waz.Skill s) {
        if (!Integer.valueOf(1).equals(s.getPhaseQuantity()) || s.getPhasesInfo().size() != 1
                || s.getSkillSuffixList().size() != 1 || s.getSkillSuffixList().get(0).getInt1() != 0 || s.getSkillSuffixList().get(0).getInt2() != 0) throw invalid("phase/suffixが変更された");
        var units = s.getPhasesInfo().get(0).getSkillUnitCollection();
        List<String> shape = new ArrayList<>();
        Set<Integer> occupied = new HashSet<>();
        for (var u : units.stream().sorted(Comparator.comparing(SkillUnit::getUnitQuantity)).toList()) {
            int slot = u.getUnitQuantity();
            if (slot < 0 || slot > 71 || !occupied.add(slot) || !u.getSkillInfoUnknownList().isEmpty()) throw invalid("単元重複またはFFが変更された");
            if (!u.getSkillInfoObjectList().isEmpty()) shape.add(slot + "=" + u.getSkillInfoObjectList().stream()
                    .map(e -> e.getTypeId() + ":" + e.getStartFrame() + ":" + e.getEndFrame()).collect(Collectors.joining(",")) + "~");
        }
        return String.join(";", shape);
    }
    private static void scalars(Object value, List<String> keys, List<Integer> expected) { JsonNode n = JSON.valueToTree(value); for (int i = 0; i < keys.size(); i++) if (!n.has(keys.get(i)) || n.get(keys.get(i)).intValue() != expected.get(i)) throw invalid("数値署名が変更された: " + keys.get(i)); }
    private static void four(CEventVal v, List<Integer> values) { if (!values.equals(Arrays.asList(v.getInt1(), v.getInt2(), v.getInt3(), v.getInt4()))) throw invalid("倍率/甲/取消値が変更された"); }
    private static void six(CEventValRandom v, List<Integer> values) { if (!values.equals(Arrays.asList(v.getInt1(), v.getInt2(), v.getInt3(), v.getInt4(), v.getInt5(), v.getInt6()))) throw invalid("六整数署名が変更された"); }
    private static SkillUnit unit(Waz.Skill s, int slot) { var found = s.getPhasesInfo().get(0).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList(); if (found.size() != 1) throw invalid("単元が欠落または重複"); return found.get(0); }
    private static SkillUnit addUnit(Waz.Skill s, int slot) { var list = s.getPhasesInfo().get(0).getSkillUnitCollection(); var found = list.stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList(); if (found.size() > 1) throw invalid("追加単元が重複"); if (!found.isEmpty()) return found.get(0); var u = new SkillUnit(); u.setUnitQuantity(slot); list.add(u); list.sort(Comparator.comparing(SkillUnit::getUnitQuantity)); return u; }
    private static <T extends SkillInfoObject> T at(Waz.Skill s, int slot, Class<T> type, int start, int end) { var found = unit(s, slot).getSkillInfoObjectList().stream().filter(type::isInstance).map(type::cast).filter(e -> frames(e, start, end)).toList(); if (found.size() != 1) throw invalid("イベントが不明または重複"); return found.get(0); }
    private static void move(Waz.Skill s, int slot, int start, int end, int toStart, int toEnd) { window(at(s, slot, SkillInfoObject.class, start, end), toStart, toEnd); }
    private static void window(SkillInfoObject e, int start, int end) { e.setStartFrame(start); e.setEndFrame(end); }
    private static void constant(CEventVal v, int value) { v.setInt1(0); v.setInt2(value); v.setInt3(0); v.setInt4(value); }
    private static void addValue(Waz.Skill s, int slot, int start, int end, int value) { var v = new CEventVal(0); v.setSlotNum(slot); window(v, start, end); constant(v, value); addUnit(s, slot).getSkillInfoObjectList().add(v); }
    private static Waz.Skill copy(Waz.Skill s) { try { return JSON.readValue(JSON.writeValueAsBytes(s), Waz.Skill.class); } catch (IOException e) { throw new IllegalStateException("Naoto Straight DTOコピー失敗", e); } }
    private static IllegalStateException invalid(String reason) { return new IllegalStateException("Naoto原Straight入力不符: " + reason); }
}
