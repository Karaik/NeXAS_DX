package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventValRandom;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SouLockOnMissileTest {
    @TempDir Path temp;

    private record Fixture(Waz main, Waz host, com.giga.nexas.dto.bhe.waz.Waz source) {
        void install() { SouLockOnMissileFixer.install(main, 47, host, 39, source); }
    }

    private static Fixture fixture() throws Exception {
        var source = (com.giga.nexas.dto.bhe.waz.Waz) new BheBinService().parse(
                "src/main/resources/game/bhe/waz/tama02.waz", "windows-31j").getData();
        var selected = new com.giga.nexas.dto.bhe.waz.Waz("tama02.waz");
        for (int id : List.of(145, 146, 147, 149)) selected.getSkillList().add(source.getSkillList().get(id));
        var target = new BheToBsdxWazConverter().convert(selected);
        new BheInfoCollectionObjectGraphRewriter().rewrite(target, "Sou lock-on missile");
        var sourceMain = (com.giga.nexas.dto.bhe.waz.Waz) new BheBinService().parse(
                "src/main/resources/game/bhe/waz/sou/sou.waz", "windows-31j").getData();
        var three = new com.giga.nexas.dto.bhe.waz.Waz("sou.waz");
        for (int id : List.of(293, 294, 295)) three.getSkillList().add(sourceMain.getSkillList().get(id));
        var main = new BheToBsdxWazConverter().convert(three);
        new BheInfoCollectionObjectGraphRewriter().rewrite(main, "Sou lock-on callers");
        main.setExtensionName("waz");
        target.setExtensionName("waz");
        for (int i = 0; i < 3; i++) {
            var ref = reference(main.getSkillList().get(i), 0);
            ref.setWazFileNo(39); ref.setWazSequenceNo(i);
            var shot = reference(target.getSkillList().get(i), 1);
            shot.setWazFileNo(39); shot.setWazSequenceNo(3);
        }
        return new Fixture(main, target, selected);
    }

    @Test
    void aRecordedTargetCanReachTheMissileWhileAnEmptySightEnds() throws Exception {
        var fixture = fixture();
        var main = fixture.main();
        var target = fixture.host();
        var selected = fixture.source();
        var codec = new BsdxBinService();
        var before = temp.resolve("common-before.waz");
        codec.generate(before.toString(), target, "windows-31j");
        var rawBefore = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(selected);
        SouLockOnMissileFixer.install(main, 47, target, 39, selected);
        for (int level = 0; level < 3; level++) {
            var caller = main.getSkillList().get(level);
            assertEquals(47, reference(caller, 0).getWazFileNo());
            var sight = main.getSkillList().get(reference(caller, 0).getWazSequenceNo());
            var gate = sight.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                    .filter(u -> u.getUnitQuantity() == 71).flatMap(u -> u.getSkillInfoObjectList().stream())
                    .map(CEventChange.class::cast).filter(e -> e.getStartFrame() == 55).findFirst().orElseThrow();
            assertNotEquals(List.of(0), gate.getBsdxInfoCollectionList1().get(0).getTypeList(),
                    "the converted 55f unconditional END shadows the missile firing phase");
            var condition = gate.getBsdxInfoCollectionList1().get(0);
            assertEquals(List.of(2, 0, 0, 2), condition.getTypeList());
            assertEquals(List.of(14, 0), condition.getIntList3());
            assertEquals(List.of(0), condition.getParamList());
            var actions = sight.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                    .filter(u -> u.getUnitQuantity() == 71).flatMap(u -> u.getSkillInfoObjectList().stream())
                    .map(CEventChange.class::cast).toList();
            assertEquals(List.of(2, 1, 10), actions.get(0).getBsdxInfoCollectionList1().get(0).getTypeList(),
                    "the original parent hit reaction still ends acquisition");
            assertEquals(56, actions.get(2).getStartFrame());
            assertEquals(List.of(0, 0), actions.get(2).getBsdxInfoCollectionList2().get(0).getTypeList());
            var collector = main.getSkillList().get(reference(sight, 0).getWazSequenceNo());
            assertEquals(List.of(4, 6, 8).get(level) * 3 + 2, collector.getPhasesInfo().size());
            assertTrue(collector.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                    .filter(u -> u.getUnitQuantity() == 11).flatMap(u -> u.getSkillInfoObjectList().stream())
                    .map(CEventTerm.class::cast)
                    .flatMap(e -> e.getBsdxInfoCollectionList().stream())
                    .anyMatch(t -> t.getTypeList().equals(List.of(1)) && t.getIntList3().equals(List.of(2, 0))),
                    "nearest-enemy registration must follow the actual sight through its 500-unit travel");
            var checks = collector.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                    .filter(u -> u.getUnitQuantity() == 71).flatMap(u -> u.getSkillInfoObjectList().stream())
                    .map(CEventChange.class::cast).flatMap(c -> c.getBsdxInfoCollectionList1().stream()).toList();
            int radius = List.of(150,225,300).get(level);
            assertTrue(checks.stream().anyMatch(t -> t.getTypeList().equals(List.of(2,3,6,2))
                    && t.getParamList().equals(List.of(radius))));
        }
        var marker = main.getSkillList().get(9);
        assertEquals(10, reference(marker, marker.getPhasesInfo().size() - 2).getWazSequenceNo());
        var shot = main.getSkillList().get(10);
        assertEquals(4, shot.getPhasesInfo().size());
        assertTrue(shot.getPhasesInfo().get(2).getSkillUnitCollection().stream()
                .anyMatch(u -> u.getUnitQuantity() == 41 && !u.getSkillInfoObjectList().isEmpty()));
        var after = temp.resolve("common-after.waz");
        codec.generate(after.toString(), target, "windows-31j");
        assertEquals(-1L, Files.mismatch(before, after));
        assertEquals(rawBefore, new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(selected));
        var first = temp.resolve("sight.waz");
        codec.generate(first.toString(), main, "windows-31j");
        var reopened = (Waz) codec.parse(first.toString(), "windows-31j").getData();
        SouLockOnMissileFixer.install(reopened, 47, target, 39, selected);
        var again = temp.resolve("again.waz");
        codec.generate(again.toString(), reopened, "windows-31j");
        assertEquals(-1L, Files.mismatch(first, again));
    }

    @Test
    void eachLevelRegistersOneTicketAtEachSourceSampleAndFiresAtMostOncePerRank() throws Exception {
        var fixture = fixture();
        fixture.install();
        var possible = List.of(List.of(5, 18, 31, 44), List.of(5, 15, 25, 35, 45, 55),
                List.of(5, 12, 19, 26, 33, 40, 47, 54));
        var main = fixture.main();
        int markerIndex = 9;
        for (int level = 0; level < 3; level++) {
            var sight = main.getSkillList().get(reference(main.getSkillList().get(level), 0).getWazSequenceNo());
            var counter = main.getSkillList().get(reference(sight, 0).getWazSequenceNo());
            var samples = possible.get(level);
            for (int i = 0; i < samples.size(); i++) {
                int watch = i * 3;
                var accepted = routes(counter, watch).stream()
                        .filter(e -> e.getBsdxInfoCollectionList2().get(0).getParamList().equals(List.of(watch + 1)))
                        .findFirst().orElseThrow().getBsdxInfoCollectionList1();
                assertEquals(List.of(samples.get(i)), accepted.get(0).getParamList());
                assertEquals(List.of(i % 2 == 0 ? 1 : 7, 0), accepted.get(1).getIntList3());
                for (int entry : List.of(watch + 1, watch + 2)) {
                    assertEquals(markerIndex, reference(counter, entry).getWazSequenceNo());
                    assertEquals(1, effect(counter, entry).getCeventEffectUnitList().stream()
                            .filter(u -> u.getUnitSlotNum() == 4).map(u -> (CEventValRandom) u.getData())
                            .findFirst().orElseThrow().getInt5());
                    var leave = routes(counter, entry).get(0);
                    assertEquals(1, leave.getStartFrame());
                    assertEquals(List.of(watch + 3), leave.getBsdxInfoCollectionList2().get(0).getParamList());
                }
            }
            var terminate = routes(counter, counter.getPhasesInfo().size() - 1).get(0);
            assertEquals(samples.size() + 4, terminate.getEndFrame());
            assertEquals(List.of(0, 2), terminate.getBsdxInfoCollectionList2().get(0).getTypeList());
        }
        var marker = main.getSkillList().get(markerIndex);
        assertEquals(1L, marker.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .filter(u -> u.getUnitQuantity() == 48).flatMap(u -> u.getSkillInfoObjectList().stream()).count());
        int launch = marker.getPhasesInfo().size() - 2;
        for (int rank = 1; rank <= 8; rank++) {
            var emit = routes(marker, 2 * rank).get(0);
            assertEquals(rank - 1, emit.getStartFrame());
            assertEquals(List.of(launch), emit.getBsdxInfoCollectionList2().get(0).getParamList());
        }
        assertEquals(1, routes(marker, launch).get(0).getStartFrame());
    }

    @Test
    void upgradesTheSerializedOffsetCollectorWithoutReallocatingSightMarkerOrMissile() throws Exception {
        var fixture = fixture();
        fixture.install();
        var codec = new BsdxBinService();
        var expected = temp.resolve("centered.waz");
        codec.generate(expected.toString(), fixture.main(), "windows-31j");
        for (int level = 0; level < 3; level++) {
            var main = fixture.main();
            var sight = main.getSkillList().get(reference(main.getSkillList().get(level), 0).getWazSequenceNo());
            var collector = main.getSkillList().get(reference(sight, 0).getWazSequenceNo());
            for (var phase : collector.getPhasesInfo())
                phase.getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 11);
            var seed = effect(sight, 0);
            var bearing = new CEventTerm(9);
            bearing.setStartFrame(0); bearing.setEndFrame(0);
            var aim = SouLockSampling.term(List.of(1), List.of(), List.of(1, 0), List.of(0, 0), 0);
            aim.setInt1(18); bearing.setBsdxInfoCollectionList(List.of(aim));
            SouLockSampling.effectUnit(seed, 8, bearing);
            SouLockSampling.effectUnit(seed, 9, offset(0));
            SouLockSampling.effectUnit(seed, 10, offset(List.of(100, 150, 200).get(level)));
        }
        var old = temp.resolve("offset.waz");
        codec.generate(old.toString(), fixture.main(), "windows-31j");
        assertNotEquals(-1L, Files.mismatch(old, expected));
        var previous = (Waz) codec.parse(old.toString(), "windows-31j").getData();
        SouLockOnMissileFixer.install(previous, 47, fixture.host(), 39, fixture.source());
        var upgraded = temp.resolve("upgraded.waz");
        codec.generate(upgraded.toString(), previous, "windows-31j");
        assertEquals(-1L, Files.mismatch(expected, upgraded));
    }

    private static CEventValRandom offset(int amount) {
        var event = new CEventValRandom(3);
        event.setStartFrame(0); event.setEndFrame(0);
        event.setInt1(0); event.setInt2(amount); event.setInt3(0);
        event.setInt4(0); event.setInt5(amount); event.setInt6(0);
        return event;
    }

    private static List<CEventChange> routes(Waz.Skill skill, int phase) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 71).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventChange.class::cast).toList();
    }

    private static CEventEffect effect(Waz.Skill skill, int phase) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 48).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventEffect.class::cast).findFirst().orElseThrow();
    }

    private static CEventWazaSelect reference(Waz.Skill skill, int phase) {
        return effect(skill, phase).getCeventEffectUnitList().stream()
                .filter(u -> u.getUnitSlotNum() == 3).map(u -> (CEventWazaSelect) u.getData())
                .findFirst().orElseThrow();
    }
}
