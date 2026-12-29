package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouCustomizer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouProtocolFixture.Subject;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouProtocolFixture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Resource/native-formula regression only; this is not game trajectory validation. */
@Execution(ExecutionMode.SAME_THREAD)
class SouNightmarePartyMotionTest {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String CHARSET = "windows-31j", BAT = "DX_SOU_NIGHTMARE_BAT_RETURN";
    private static final List<String> CALLERS = List.of("KOUMORI01", "KOUMORI02", "KOUMORI03");
    @TempDir Path output;

    @Test void realCallersRecoverTheSampledDashAndStopWithoutChangingTheirTrigger() throws Exception {
        SouProtocolFixture f = fixture();
        List<Waz.Skill> before = CALLERS.stream().map(n -> copy(skill(f.main(), n), Waz.Skill.class)).toList();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz parsed = roundtrip(f.main(), "main-motion");
        for (int level = 0; level < 3; level++) {
            Waz.Skill caller = skill(parsed, CALLERS.get(level));
            double[] speed = speedTrace(caller, 1, 30);
            assertAll("case80 P1/15f must have the source dash, not zero velocity",
                    () -> assertEquals(64, speed[15], 1e-9), () -> assertEquals(64, speed[20], 1e-9),
                    () -> assertEquals(64, speed[21], 1e-9), () -> assertEquals(0, speed[28], 1e-9),
                    () -> assertEquals(0, speed[29], 1e-9));
            var direction = angle(caller, 1);
            assertEquals(List.of(1), direction.getBsdxInfoCollectionList().get(0).getTypeList());
            assertEquals(List.of(1, 0), direction.getBsdxInfoCollectionList().get(0).getIntList4());
            assertEquals(15, direction.getStartFrame()); assertEquals(15, direction.getEndFrame());
            assertEquals(payload(before.get(level).getPhasesInfo().get(0)), payload(caller.getPhasesInfo().get(0)));
            assertEquals(payload(unit(before.get(level), 1, 71)), payload(unit(caller, 1, 71)));
            assertEquals(payload(unit(before.get(level), 1, 19)), payload(unit(caller, 1, 19)),
                    "Do not substitute center-to-center jump tracking for BHE base-to-center motion");
            Waz.Skill restored = copy(caller, Waz.Skill.class);
            var restoredUnits = restored.getPhasesInfo().get(1).getSkillUnitCollection();
            restoredUnits.removeIf(u -> u.getUnitQuantity() == 15 || u.getUnitQuantity() == 18);
            restoredUnits.add(copy(unit(before.get(level), 1, 15), SkillUnit.class));
            restoredUnits.sort(Comparator.comparingInt(SkillUnit::getUnitQuantity));
            for (int edge = 0; edge < 2; edge++) reference(effect(restored, 1, edge)).setWazSequenceNo(
                    reference(effect(before.get(level), 1, edge)).getWazSequenceNo());
            assertEquals(payload(before.get(level).getPhasesInfo().get(1)), payload(restored.getPhasesInfo().get(1)),
                    "Every caller field outside direction/speed and the two bat references is preserved");
        }
        double bheHorizontal = 64 * 207 / Math.hypot(207, 28);
        assertEquals(63.4224161, bheHorizontal, 1e-5);
        assertTrue(64 / bheHorizontal - 1 < .01, "case80 horizontal approximation is under one percent");
        assertSourceFiles(f);
    }

    @Test void actualEmittedBatMovesTowardItsRootAndUsesTheOriginalArrivalExitAfterReadback() throws Exception {
        SouProtocolFixture f = fixture(); Waz.Skill original = copy(skill(f.host(), "RESEARCH04"), Waz.Skill.class);
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz parsed = roundtrip(f.host(), "bat-motion");
        Waz.Skill bat = parsed.getSkillList().get(reference(effect(skill(f.main(), "KOUMORI03"), 1, 0)).getWazSequenceNo());
        double[] speed = speedTrace(bat, 2, 121);
        assertAll("The real caller must emit a moving return resource",
                () -> assertEquals(32, speed[0], 1e-9), () -> assertEquals(16, speed[55], 1e-9),
                () -> assertEquals(16, speed[56], 1e-9), () -> assertEquals(10, speed[120], 1e-9));
        assertEquals(List.of(1), angle(bat, 2).getBsdxInfoCollectionList().get(0).getTypeList());
        assertEquals(List.of(3, 0), angle(bat, 2).getBsdxInfoCollectionList().get(0).getIntList4());
        CEventHeight height = (CEventHeight) unit(bat, 2, 20).getSkillInfoObjectList().get(0);
        assertEquals(1, height.getInt1(), "Direct parent is the same main actor as root in all six producer edges");
        assertEquals(payload(unit(original, 2, 71)), payload(unit(bat, 2, 71)), "No manufactured END or timeout");
        for (int slot : List.of(16, 17, 23, 41, 42))
            assertEquals(payload(unit(original, 2, slot)), payload(unit(bat, 2, slot)), "Preserve yaw, inertia and hits");
        int arrival = zeroYawArrival(bat, 207, 28);
        assertTrue(arrival >= 0 && arrival < 121, "Native XY/height sample must reach the original distance gate: " + arrival);
        assertEquals(-1, zeroYawArrival(original, 207, 28), "Inherited planar speed without return height cannot reach the same gate");
        System.out.println("Nightmare native-formula sample: XY=207, centerHeight=28, zero yaw; arrival clock=" + arrival);
        assertEquals(4, bat.getPhasesInfo().size());
        assertSourceFiles(f);
    }

    @Test void dynamicPrivateAppendAndRepeatsPreserveSourcesOtherSkillsAndTuning() throws Exception {
        SouProtocolFixture f = fixture();
        appendUnrelated(f, "NIGHTMARE_BEFORE"); int tail = f.host().getSkillList().size();
        JsonNode prefix = payload(f.host().getSkillList()), raw = payload(f.raw());
        Map<String,JsonNode> others = new TreeMap<>();
        for (int i = 0; i < f.main().getSkillList().size(); i++)
            if (f.main().getSkillList().get(i).getSkillNameEnglish() == null || !CALLERS.contains(f.main().getSkillList().get(i).getSkillNameEnglish())) others.put("" + i, payload(f.main().getSkillList().get(i)));
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(tail + 1, f.host().getSkillList().size()); assertEquals(tail, index(f.host(), BAT));
        assertEquals(prefix, payload(f.host().getSkillList().subList(0, tail))); assertEquals(raw, payload(f.raw()));
        assertEquals(tail + 1, f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.hostGroup()).getParam());
        for (var e : others.entrySet()) assertEquals(e.getValue(), payload(f.main().getSkillList().get(Integer.parseInt(e.getKey()))));
        Waz.Skill bat = skill(f.host(), BAT);
        ((CEventValRandom) unit(bat, 2, 18).getSkillInfoObjectList().get(0)).setInt2(35);
        heightLimit(bat).setInt2(20); heightLimit(bat).setInt5(20);
        ((CEventValRandom) unit(skill(f.main(), "KOUMORI03"), 1, 18).getSkillInfoObjectList().get(0)).setInt5(60);
        appendUnrelated(f, "NIGHTMARE_AFTER");
        String before = snapshot(f); var main = f.main().getSkillList(); var host = f.host().getSkillList();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(main, f.main().getSkillList()); assertSame(host, f.host().getSkillList());
        assertSame(bat, skill(f.host(), BAT)); assertEquals(before, snapshot(f));
        assertEquals(prefix, payload(f.host().getSkillList().subList(0, tail)), "Private tuning cannot mutate the public donor/source graphs");
        assertSourceFiles(f);
    }

    @Test void partialInstallOrAnEnemyHeightSelectorRejectsWithoutPublishing() throws Exception {
        SouProtocolFixture f = fixture(); SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        int publicBat = index(f.host(), "RESEARCH04");
        CEventWazaSelect edge = reference(effect(skill(f.main(), "KOUMORI02"), 1, 0));
        int privateBat = edge.getWazSequenceNo(); edge.setWazSequenceNo(publicBat);
        String before = snapshot(f);
        assertThrows(IllegalStateException.class, () -> SouCustomizer.INSTANCE.customizeBeforeWrite(f.context()));
        assertEquals(before, snapshot(f)); edge.setWazSequenceNo(privateBat);
        ((CEventHeight) unit(skill(f.host(), BAT), 2, 20).getSkillInfoObjectList().get(0)).setInt1(0);
        before = snapshot(f);
        assertThrows(IllegalStateException.class, () -> SouCustomizer.INSTANCE.customizeBeforeWrite(f.context()));
        assertEquals(before, snapshot(f));
    }

    private Waz roundtrip(Waz original, String name) throws Exception {
        Path first = output.resolve(name + ".waz"), second = output.resolve(name + "-again.waz");
        byte[] bytes = binary(original, first);
        Waz parsed = (Waz) new BsdxBinService().parse(first.toString(), CHARSET).getData();
        assertArrayEquals(bytes, binary(parsed, second)); return parsed;
    }
    private static SkillUnit unit(Waz.Skill skill, int phase, int slot) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == slot).findFirst().orElse(null);
    }
    private static CEventTerm angle(Waz.Skill skill, int phase) { return (CEventTerm) unit(skill, phase, 15).getSkillInfoObjectList().get(0); }
    private static CEventEffect effect(Waz.Skill skill, int phase, int ordinal) { return (CEventEffect) unit(skill, phase, 48).getSkillInfoObjectList().get(ordinal); }
    private static CEventValRandom heightLimit(Waz.Skill bat) {
        return ((CEventHeight) unit(bat, 2, 20).getSkillInfoObjectList().get(0)).getCeventHeightUnitList().stream()
                .filter(u -> u.getUnitSlotNum() == 1).map(u -> (CEventValRandom) u.getData()).findFirst().orElseThrow();
    }
    // 5E6D00 seeds start/end once per event; 5E6AD0 uses the inclusive frame span.
    private static double[] speedTrace(Waz.Skill skill, int phase, int lastFrame) {
        double[] trace = new double[lastFrame + 1]; double current = 0;
        // The real bat enters P2 with the last P1 planar speed (2 in this source), not a forced zero.
        if (phase == 2 && unit(skill, 1, 18) != null) {
            int previousEnd = unit(skill, 1, 18).getSkillInfoObjectList().stream().mapToInt(SkillInfoObject::getEndFrame).max().orElse(0);
            current = speedTrace(skill, 1, previousEnd)[previousEnd];
        }
        var slot = unit(skill, phase, 18); Map<CEventValRandom,double[]> endpoints = new IdentityHashMap<>();
        for (int frame = 0; frame <= lastFrame; frame++) {
            if (slot != null) for (var object : slot.getSkillInfoObjectList()) {
                CEventValRandom value = (CEventValRandom) object;
                if (frame < value.getStartFrame() || frame > value.getEndFrame()) continue;
                double[] ends = endpoints.get(value);
                if (ends == null) {
                    double start = value.getInt2() + (value.getInt1() == 1 ? current : 0);
                    double end = value.getInt5() + (value.getInt4() == 1 ? current : value.getInt4() == 2 ? start : 0);
                    ends = new double[]{start, end}; endpoints.put(value, ends);
                }
                int span = value.getEndFrame() - value.getStartFrame();
                current = span == 0 ? ends[1] : ends[0] + (ends[1] - ends[0]) * (frame - value.getStartFrame()) / span;
            }
            trace[frame] = current;
        }
        return trace;
    }
    // Narrow 1x, stationary-root, zero-yaw sample of 60FCE0, NOT a battle simulator.
    private static int zeroYawArrival(Waz.Skill bat, int distance, int centerHeightDifference) {
        int x = distance * 1024, z = centerHeightDifference * 1024, vz = 0;
        double[] speed = speedTrace(bat, 2, 120);
        SkillUnit heightSlot = unit(bat, 2, 20);
        int cap = heightSlot == null ? 0 : heightLimit(bat).getInt5() * 1024 / 100;
        int threshold = ((CEventChange) unit(bat, 2, 71).getSkillInfoObjectList().get(0)).getBsdxInfoCollectionList1().get(0).getParamList().get(0);
        for (int frame = 0; frame <= 120; frame++) {
            int px = (x + 512) >> 10, pz = (z + 512) >> 10, radius = Math.abs(px);
            if (radius + Math.abs(pz) <= threshold) return frame;
            int scalar = (int) (speed[frame] * 1024);
            if (heightSlot != null) {
                int error = -pz, desired = radius != 0 && scalar != 0 ? error * scalar / radius : error << 10;
                if (Math.abs(((desired + 512) >> 10) - ((vz + 512) >> 10)) * 1024 > cap)
                    vz += desired > 0 ? cap : desired < 0 ? -cap : -vz;
                else vz = desired;
                int magnitude = Math.abs((vz + 512) >> 10);
                if (magnitude > Math.abs(error)) vz = (vz <= 0 ? Math.abs(error) - magnitude : magnitude - Math.abs(error)) << 10;
            }
            x -= Integer.signum(x) * scalar; z += vz;
        }
        return -1;
    }
    private static void appendUnrelated(SouProtocolFixture f, String name) { Waz.Skill extra = copy(skill(f.host(), "0346"), Waz.Skill.class); extra.setSkillNameJapanese(name); extra.setSkillNameEnglish(name); f.host().getSkillList().add(extra); f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.hostGroup()).setParam(f.host().getSkillList().size()); }
    private static int index(Waz waz, String name) { for (int i = 0; i < waz.getSkillList().size(); i++) if (name.equals(waz.getSkillList().get(i).getSkillNameEnglish())) return i; throw new AssertionError("Missing skill " + name); }
    private static Waz.Skill skill(Waz waz, String name) { return waz.getSkillList().get(index(waz, name)); }
    private static CEventWazaSelect reference(CEventEffect e) { return e.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3).map(u -> (CEventWazaSelect) u.getData()).findFirst().orElseThrow(); }
    private static byte[] binary(Waz waz, Path path) throws Exception { new BsdxBinService().generate(path.toString(), waz, CHARSET); return Files.readAllBytes(path); }
    private static String snapshot(SouProtocolFixture f) throws Exception { return JSON.writeValueAsString(payload(List.of(f.main(), f.host(), f.context().getBaseline().getWazaGroupGrp()))); }
    private static JsonNode payload(Object value) { JsonNode n = JSON.valueToTree(value); strip(n); return n; }
    private static void strip(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset","length","slotNum","unitDescription","description","fileName","extensionName")); n.forEach(SouNightmarePartyMotionTest::strip); }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static void assertSourceFiles(SouProtocolFixture f) throws Exception { for (var e : f.sourceFiles().entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey())); }

    private static SouProtocolFixture fixture() throws Exception {
        return SouProtocolFixture.before(Subject.NIGHTMARE_PARTY);
    }
}
