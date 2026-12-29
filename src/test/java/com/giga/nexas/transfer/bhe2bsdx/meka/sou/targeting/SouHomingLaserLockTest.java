package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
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

class SouHomingLaserLockTest {
    @TempDir Path temp;

    @Test
    void chargedLaserUsesItsOwnLockCountAndConsumesItBeforeRepeating() throws Exception {
        var source = (com.giga.nexas.dto.bhe.waz.Waz)new BheBinService().parse(
                "src/main/resources/game/bhe/waz/sou/sou.waz", "windows-31j").getData();
        var small = new com.giga.nexas.dto.bhe.waz.Waz("sou");
        for (String id : List.of("H_LASER02", "H_LASER03"))
            small.getSkillList().add(source.getSkillList().stream()
                    .filter(s -> s != null && id.equals(s.getSkillNameEnglish())).findFirst().orElseThrow());
        var target = new BheToBsdxWazConverter().convert(small);
        target.setExtensionName("waz");
        new BheInfoCollectionObjectGraphRewriter().rewrite(target, "SouHomingLaserLockTest");
        var priorLevel = target.getSkillList().get(0);
        var originalBeam = events(target.getSkillList().get(1), 2, 48, CEventEffect.class).stream()
                .filter(effect -> effect.getInt1() == 1).findFirst().orElseThrow();
        int flags = originalBeam.getInt3();
        SouHomingLaserLockFixer.install(target, small, 23);
        assertEquals(3, target.getSkillList().size(), "the equipped level gets one independent sampler");
        assertSame(priorLevel, target.getSkillList().get(0));
        var caller = target.getSkillList().get(1);
        var sampler = target.getSkillList().get(2);
        var first = events(caller, 0, 48, CEventEffect.class).get(0);
        var ref = first.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .map(u -> (CEventWazaSelect)u.getData()).findFirst().orElseThrow();
        assertEquals(23, ref.getWazFileNo());
        assertSame(sampler, target.getSkillList().get(ref.getWazSequenceNo()));
        assertTrue(events(caller, 0, 71, CEventChange.class).stream().anyMatch(e ->
                e.getBsdxInfoCollectionList1().stream().anyMatch(t -> t.getTypeList().equals(List.of(2, 4, 3)))));
        var repeat = events(caller, 2, 71, CEventChange.class).get(0);
        assertTrue(repeat.getBsdxInfoCollectionList1().stream().anyMatch(t ->
                t.getTypeList().equals(List.of(2, 0, 0, 5)) && t.getParamList().equals(List.of(0))));
        var beam = events(caller, 2, 48, CEventEffect.class).stream().filter(e -> e.getInt1() == 1).findFirst().orElseThrow();
        assertEquals(flags & ~32, beam.getInt3());
        assertEquals(flags, originalBeam.getInt3());
        var codec = new BsdxBinService();
        var file = temp.resolve("sou.waz");
        codec.generate(file.toString(), target, "windows-31j");
        var parsed = (Waz)codec.parse(file.toString(), "windows-31j").getData();
        SouHomingLaserLockFixer.install(parsed, small, 23);
        var output = temp.resolve("again.waz");
        codec.generate(output.toString(), parsed, "windows-31j");
        assertEquals(-1L, Files.mismatch(file, output));
    }


    @Test
    void assignedShotKeepsItsZeroFrameEffectAliveAndLeavesThePublicBeamUntouched() throws Exception {
        var context = targetContext();
        var originalHost = context.getBaseline().getWazByFileName().get("trialbeam.waz");
        var before = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(originalHost);
        var priorLevel = context.getReboundWaz().getSkillList().get(0);
        var laterHelper = new Waz.Skill();
        laterHelper.setSkillNameEnglish("EXISTING_UNRELATED_HELPER");
        context.getReboundWaz().getSkillList().add(laterHelper);
        int beforeCount = context.getReboundWaz().getSkillList().size();
        SouHomingLaserLockFixer.fix(context);
        var updated = context.getReboundWaz();
        var assigned = updated.getSkillList().stream().filter(s -> "DX_SOU_HOMING_BEAM_SECOND".equals(s.getSkillNameEnglish())).toList();
        assertEquals(1, assigned.size(), "the reserved registration needs a real private projectile");
        int beamIndex = updated.getSkillList().indexOf(assigned.get(0));
        assertEquals(beforeCount, beamIndex, "append after all existing helpers");
        assertSame(priorLevel, updated.getSkillList().get(0));
        assertSame(laterHelper, updated.getSkillList().get(beforeCount - 1));
        assertEquals(before, new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(originalHost));
        var sampler = updated.getSkillList().stream().filter(s -> "DX_SOU_HOMING_LASER_LOCKS".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var launches = sampler.getPhasesInfo().stream().filter(p -> p.getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 48).flatMap(u -> u.getSkillInfoObjectList().stream())
                .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                .flatMap(e -> e.getCeventEffectUnitList().stream())
                .anyMatch(u -> u.getData() instanceof CEventWazaSelect ref && ref.getWazFileNo() == 23 && ref.getWazSequenceNo() == beamIndex)).toList();
        assertEquals(1, launches.size());
        var launch = launches.get(0);
        var effect = launch.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 48)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).map(CEventEffect.class::cast).findFirst().orElseThrow();
        assertTrue(launch.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 71)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).allMatch(e -> e.getStartFrame() > effect.getEndFrame()),
                "a same-frame transition skips the only Effect update in native DX");
        var aim = events(assigned.get(0), 0, 15, com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm.class).get(0);
        assertEquals(List.of(2, 0), aim.getBsdxInfoCollectionList().get(0).getIntList4());
        assertEquals(updated.getSkillList().size(), context.getBaseline().getWazaGroupGrp().getWazaList().get(23).getParam());
        assertEquals(updated.getSkillList().size(), context.getGrpAppendPlan().getTargetWazSkillCountByGroupIndex().get(23));
        var codec = new BsdxBinService();
        var first = temp.resolve("secondary-first.waz");
        codec.generate(first.toString(), updated, "windows-31j");
        var checked = (Waz)codec.parse(first.toString(), "windows-31j").getData();
        context.setReboundWaz(checked);
        SouHomingLaserLockFixer.fix(context);
        var second = temp.resolve("secondary-again.waz");
        codec.generate(second.toString(), context.getReboundWaz(), "windows-31j");
        assertEquals(-1L, Files.mismatch(first, second), "reentry must preserve every installed index and payload");
    }


    @Test
    void aRetimedRelayPreservesTheEditedEmissionAndRecoveryOnReentry() throws Exception {
        var context = targetContext();
        SouHomingLaserLockFixer.fix(context);
        var sampler = context.getReboundWaz().getSkillList().stream()
                .filter(s -> "DX_SOU_HOMING_LASER_LOCKS".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var launch = sampler.getPhasesInfo().stream().filter(p -> p.getSkillUnitCollection().stream()
                .anyMatch(u -> u.getUnitQuantity() == 48 && !u.getSkillInfoObjectList().isEmpty())).findFirst().orElseThrow();
        var effect = SouLockSampling.unit(launch, 48).getSkillInfoObjectList().get(0);
        var exit = SouLockSampling.unit(launch, 71).getSkillInfoObjectList().get(0);
        effect.setStartFrame(3);
        effect.setEndFrame(5);
        exit.setStartFrame(9);
        exit.setEndFrame(12);
        var codec = new BsdxBinService();
        var edited = temp.resolve("retimed.waz");
        codec.generate(edited.toString(), context.getReboundWaz(), "windows-31j");
        context.setReboundWaz((Waz)codec.parse(edited.toString(), "windows-31j").getData());
        SouHomingLaserLockFixer.fix(context);
        var repeated = temp.resolve("retimed-reapplied.waz");
        codec.generate(repeated.toString(), context.getReboundWaz(), "windows-31j");
        assertEquals(-1L, Files.mismatch(edited, repeated));
    }

    @Test
    void anExtraEmissionInTheAcquisitionPhaseKeepsItsOwnRoutesOnReentry() throws Exception {
        var context = targetContext();
        SouHomingLaserLockFixer.fix(context);
        var main = context.getReboundWaz();
        var sampler = main.getSkillList().stream()
                .filter(s -> "DX_SOU_HOMING_LASER_LOCKS".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var caller = main.getSkillList().stream()
                .filter(s -> "H_LASER03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var publicShot = events(caller, 2, 48, CEventEffect.class).stream()
                .filter(e -> e.getInt1() == 1).findFirst().orElseThrow();
        var authored = new com.fasterxml.jackson.databind.ObjectMapper().convertValue(publicShot, CEventEffect.class);
        authored.setStartFrame(2);
        authored.setEndFrame(2);
        SouLockSampling.unit(sampler.getPhasesInfo().get(0), 48).getSkillInfoObjectList().add(authored);
        var codec = new BsdxBinService();
        var before = temp.resolve("authored-acquisition.waz");
        codec.generate(before.toString(), main, "windows-31j");
        context.setReboundWaz((Waz)codec.parse(before.toString(), "windows-31j").getData());
        SouHomingLaserLockFixer.fix(context);
        var after = temp.resolve("reapplied-acquisition.waz");
        codec.generate(after.toString(), context.getReboundWaz(), "windows-31j");
        assertEquals(-1L, Files.mismatch(before, after));
    }

    @Test
    void anInstalledZeroFrameRelayIsRepairedWithoutReallocatingItsBeam() throws Exception {
        var context = targetContext();
        SouHomingLaserLockFixer.fix(context);
        var codec = new BsdxBinService();
        var expected = temp.resolve("correct-launch.waz");
        codec.generate(expected.toString(), context.getReboundWaz(), "windows-31j");
        var sampler = context.getReboundWaz().getSkillList().stream()
                .filter(s -> "DX_SOU_HOMING_LASER_LOCKS".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        int launchPhases = 0;
        for (var phase : sampler.getPhasesInfo()) {
            boolean emits = phase.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 48)
                    .anyMatch(u -> !u.getSkillInfoObjectList().isEmpty());
            if (emits) {
                phase.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 71)
                        .flatMap(u -> u.getSkillInfoObjectList().stream()).forEach(e -> e.setStartFrame(0));
                launchPhases++;
            }
        }
        assertEquals(2, launchPhases, "assigned and lost-target fallback both need a complete launch frame");
        int skills = context.getReboundWaz().getSkillList().size();
        SouHomingLaserLockFixer.fix(context);
        assertEquals(skills, context.getReboundWaz().getSkillList().size());
        var repaired = temp.resolve("repaired-launch.waz");
        codec.generate(repaired.toString(), context.getReboundWaz(), "windows-31j");
        assertEquals(-1L, Files.mismatch(expected, repaired));
    }

    @Test
    void anInstalledBeamWithNoRelayBindingIsRejectedWithoutWritingPartialRepairs() throws Exception {
        var context = targetContext();
        SouHomingLaserLockFixer.fix(context);
        var sampler = context.getReboundWaz().getSkillList().stream()
                .filter(s -> "DX_SOU_HOMING_LASER_LOCKS".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        int beam = context.getReboundWaz().getSkillList().size() - 1;
        sampler.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .filter(u -> u.getUnitQuantity() == 48).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventEffect.class::cast).flatMap(e -> e.getCeventEffectUnitList().stream())
                .filter(u -> u.getData() instanceof CEventWazaSelect).map(u -> (CEventWazaSelect)u.getData())
                .filter(ref -> ref.getWazFileNo() == 23 && ref.getWazSequenceNo() == beam).forEach(ref -> ref.setWazSequenceNo(0));
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        String before = json.writeValueAsString(context.getReboundWaz());
        assertThrows(IllegalStateException.class, () -> SouHomingLaserLockFixer.fix(context));
        assertEquals(before, json.writeValueAsString(context.getReboundWaz()));
    }


    @Test
    void anInstalledBeamThatNoLongerTracksItsMarkerIsRejected() throws Exception {
        var context = targetContext();
        SouHomingLaserLockFixer.fix(context);
        var beam = context.getReboundWaz().getSkillList().stream()
                .filter(s -> "DX_SOU_HOMING_BEAM_SECOND".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        events(beam, 0, 15, com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm.class)
                .get(0).getBsdxInfoCollectionList().get(0).setIntList4(new java.util.ArrayList<>(List.of(1, 0)));
        assertThrows(IllegalStateException.class, () -> SouHomingLaserLockFixer.fix(context));
    }


    @Test
    void eachPersistentVolleySpendsItsFiniteTicketsInAlternatingOrder() throws Exception {
        var context = targetContext();
        SouHomingLaserLockFixer.fix(context);
        var caller = context.getReboundWaz().getSkillList().get(1);
        for (int registrations = 2; registrations <= 21; registrations++) {
        final int taggedCount = 32 + registrations;
        var release = events(caller, 0, 71, CEventChange.class).stream().filter(e -> e.getBsdxInfoCollectionList1().stream()
                .anyMatch(t -> t.getTypeList().equals(List.of(2, 0, 0, 0)) && t.getParamList().equals(List.of(taggedCount))))
                .findFirst().orElseThrow();
        int preparation = release.getBsdxInfoCollectionList2().get(0).getParamList().get(0);
        int entry = events(caller, preparation, 71, CEventChange.class).get(1).getBsdxInfoCollectionList2().get(0).getParamList().get(0);
        int remaining = registrations;
        var shots = new java.util.ArrayList<String>();
        for (int step = 0; entry != 3 && step < 30; step++) {
            var value = events(caller, entry, 35, com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal.class).get(0);
            remaining = value.getInt3() == 0 ? value.getInt2() : remaining + value.getInt2();
            if (remaining < -1) shots.add("secondary");
            if (events(caller, entry, 48, CEventEffect.class).stream().anyMatch(e -> e.getInt1() == 1)) shots.add("primary");
            final int count = remaining;
            var next = events(caller, entry, 71, CEventChange.class).stream().filter(e -> e.getBsdxInfoCollectionList1().stream().allMatch(t -> {
                if (t.getTypeList().equals(List.of(0))) return true;
                if (t.getTypeList().equals(List.of(2, 1, 0))) return t.getInt2() == 1;
                if (t.getTypeList().equals(List.of(2, 0, 0, 5))) return count > t.getParamList().get(0);
                if (t.getTypeList().equals(List.of(2, 0, 0, 0))) return count == t.getParamList().get(0);
                throw new AssertionError("Unexpected volley predicate " + t.getTypeList());
            })).findFirst().orElseThrow();
            var destination = next.getBsdxInfoCollectionList2().get(0);
            entry = destination.getTypeList().equals(List.of(0, 0)) ? entry + 1 : destination.getParamList().get(0);
        }
        assertEquals(3, entry, "the original recovery remains reachable with a finite ticket budget");
        var expected = java.util.stream.IntStream.range(0, registrations)
                .mapToObj(index -> index % 2 == 0 ? "primary" : "secondary").toList();
        assertEquals(expected, shots, "registration count " + registrations);
        }
    }


    @Test
    void anInstalledSingleSecondaryRelayUpgradesInPlaceToTheVerifiedRotation() throws Exception {
        var context = targetContext();
        SouHomingLaserLockFixer.fix(context);
        var later = new Waz.Skill(); later.setSkillNameEnglish("LATER_UNRELATED_HELPER");
        context.getReboundWaz().getSkillList().add(later);
        var codec = new BsdxBinService();
        var expected = temp.resolve("expected-rotation.waz");
        codec.generate(expected.toString(), context.getReboundWaz(), "windows-31j");
        restoreKnownOneShotGraph(context.getReboundWaz());
        int beforeCount = context.getReboundWaz().getSkillList().size();
        SouHomingLaserLockFixer.fix(context);
        assertEquals(beforeCount, context.getReboundWaz().getSkillList().size());
        assertSame(later, context.getReboundWaz().getSkillList().get(beforeCount - 1));
        var upgraded = temp.resolve("upgraded-rotation.waz");
        codec.generate(upgraded.toString(), context.getReboundWaz(), "windows-31j");
        assertEquals(-1L, Files.mismatch(expected, upgraded), "the old one-shot helper must adopt the tested alternating graph without shifting skills");
        SouHomingLaserLockFixer.fix(context);
        codec.generate(upgraded.toString(), context.getReboundWaz(), "windows-31j");
        assertEquals(-1L, Files.mismatch(expected, upgraded));
    }

    /** Recreate the independently exercised 2026-12-03/07 one-secondary layout at its original entries. */
    private static void restoreKnownOneShotGraph(Waz target) {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var caller = target.getSkillList().get(1);
        var sampler = target.getSkillList().stream().filter(s -> "DX_SOU_HOMING_LASER_LOCKS".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        assertEquals(49, sampler.getPhasesInfo().size());
        sampler.getPhasesInfo().remove(48); sampler.getSkillSuffixList().remove(48); sampler.setPhaseQuantity(48);
        events(sampler, 44, 71, CEventChange.class).get(1).setBsdxInfoCollectionList2(new java.util.ArrayList<>(List.of(SouLockSampling.destination(-1))));
        SouLockSampling.unit(sampler.getPhasesInfo().get(47), 71).setSkillInfoObjectList(new java.util.ArrayList<>(List.of(
                SouLockSampling.change(0, 160, -1, SouLockSampling.objectNull(2, false)),
                SouLockSampling.change(0, 160, -1, SouLockSampling.objectNull(14, false)),
                SouLockSampling.change(160, 160, -1, SouLockSampling.unconditional()))));
        caller.getPhasesInfo().remove(27); caller.getSkillSuffixList().remove(27); caller.setPhaseQuantity(47);
        for (int i = 0; i < caller.getSkillSuffixList().size(); i++) caller.getSkillSuffixList().get(i).setInt1(i);
        for (var route : events(caller, 0, 71, CEventChange.class)) {
            boolean marked = route.getBsdxInfoCollectionList1().stream().anyMatch(t -> t.getTypeList().equals(List.of(2, 0, 0, 0))
                    && t.getIntList3().equals(List.of(14, 0)) && t.getParamList().get(0) >= 32);
            if (marked) {
                var destination = route.getBsdxInfoCollectionList2().get(0);
                destination.setParamList(new java.util.ArrayList<>(List.of(destination.getParamList().get(0) - 1)));
            }
        }
        var first = json.convertValue(caller.getPhasesInfo().get(2), Waz.Skill.SkillPhase.class);
        SouLockSampling.unit(first, 48).getSkillInfoObjectList().removeIf(x -> x instanceof CEventEffect e && e.getInt1() == 1);
        SouLockSampling.scalar(first, 1, -32);
        var firstRules = SouLockSampling.unit(first, 71).getSkillInfoObjectList();
        var next = (CEventChange)firstRules.get(0); next.setFlag(1);
        next.setBsdxInfoCollectionList1(new java.util.ArrayList<>(List.of(SouLockSampling.objectNull(1, true))));
        next.setBsdxInfoCollectionList2(new java.util.ArrayList<>(List.of(SouLockSampling.destination(26))));
        ((CEventChange)firstRules.get(1)).setBsdxInfoCollectionList2(new java.util.ArrayList<>(List.of(SouLockSampling.destination(3))));
        var second = json.convertValue(caller.getPhasesInfo().get(2), Waz.Skill.SkillPhase.class);
        SouLockSampling.scalar(second, 1, 30);
        ((CEventChange)SouLockSampling.unit(second, 71).getSkillInfoObjectList().get(1))
                .setBsdxInfoCollectionList2(new java.util.ArrayList<>(List.of(SouLockSampling.destination(3))));
        caller.getPhasesInfo().set(25, first); caller.getPhasesInfo().set(26, second);
    }

    private static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext targetContext() throws Exception {
        var raw = (com.giga.nexas.dto.bhe.waz.Waz)new BheBinService().parse(
                "src/main/resources/game/bhe/waz/sou/sou.waz", "windows-31j").getData();
        var small = new com.giga.nexas.dto.bhe.waz.Waz("sou");
        for (String id : List.of("H_LASER02", "H_LASER03")) small.getSkillList().add(raw.getSkillList().stream()
                .filter(s -> s != null && id.equals(s.getSkillNameEnglish())).findFirst().orElseThrow());
        var target = new BheToBsdxWazConverter().convert(small);
        target.setExtensionName("waz");
        new BheInfoCollectionObjectGraphRewriter().rewrite(target, "Homing secondary test");
        SouHomingLaserLockFixer.install(target, small, 23);
        var shot = events(target.getSkillList().get(1), 2, 48, CEventEffect.class).stream().filter(e -> e.getInt1() == 1).findFirst().orElseThrow();
        var ref = shot.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3).map(u -> (CEventWazaSelect)u.getData()).findFirst().orElseThrow();
        var common = (com.giga.nexas.dto.bhe.waz.Waz)new BheBinService().parse("src/main/resources/game/bhe/waz/tama04.waz", "windows-31j").getData();
        var one = new com.giga.nexas.dto.bhe.waz.Waz("trialbeam");
        one.getSkillList().add(common.getSkillList().get(ref.getWazSequenceNo()));
        var host = new BheToBsdxWazConverter().convert(one);
        host.setExtensionName("waz");
        new BheInfoCollectionObjectGraphRewriter().rewrite(host, "Homing beam test");
        for (int i = 0; i < 5; i++) host.getSkillList().add(0, new Waz.Skill());
        ref.setWazFileNo(43); ref.setWazSequenceNo(5);
        var groups = new com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp();
        for (int i = 0; i < 44; i++) groups.getWazaList().add(new com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp.WazaGroupEntry());
        groups.getWazaList().get(23).setWazaDisplayName("sou");
        groups.getWazaList().get(23).setParam(target.getSkillList().size());
        groups.getWazaList().get(43).setWazaDisplayName("trialbeam");
        groups.getWazaList().get(43).setParam(host.getSkillList().size());
        var context = new com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext();
        var baseline = new com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle();
        baseline.setWazaGroupGrp(groups); baseline.getWazByFileName().put("trialbeam.waz", host);
        var converted = new com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiConvertedBundle();
        converted.getRawSourceBundle().getWazByFileName().put("sou.waz", small);
        converted.setPreparedBaselineBundle(baseline);
        var mek = new com.giga.nexas.dto.bsdx.mek.Mek(); mek.getMekBasicInfo().setWazFileSequence(23);
        context.setBaseline(baseline); context.setConvertedBundle(converted); context.setReboundWaz(target); context.setReboundMek(mek);
        context.setGrpAppendPlan(new com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGrpAppendPlan());
        return context;
    }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill skill, int phase, int slot, Class<T> type) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == slot).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(type::cast).toList();
    }
}
