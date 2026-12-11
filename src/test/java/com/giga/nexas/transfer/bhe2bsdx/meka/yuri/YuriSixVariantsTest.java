package com.giga.nexas.transfer.bhe2bsdx.meka.yuri;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProjectileHostFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real binary structural/event regression; this does not establish runtime playability. */
class YuriSixVariantsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CHARSET = "windows-31j";
    private static final String ROLE = "yuri";
    private static final int TARGET_GROUP = 211;
    @TempDir Path output;

    @Test
    void appendsSixEquipableWeaponsWithoutChangingUnrelatedOriginals() throws Exception {
        Fixture f = fixture();
        Snapshot before = snapshot(f);
        customize(f);
        assertSix(f.mek(), f.waz(), f.originalWeapons());
        assertOriginalPrefix(before, f);
        assertSourceUnchanged(f);
    }

    @Test
    void generatedBinaryRetainsEveryVariantAndSecondApplicationIsIdentical() throws Exception {
        Fixture f = fixture(); customize(f);
        JsonNode onceMek = JSON.valueToTree(f.mek()), onceWaz = JSON.valueToTree(f.waz());
        customize(f);
        assertEquals(onceMek, JSON.valueToTree(f.mek()));
        assertEquals(onceWaz, JSON.valueToTree(f.waz()));
        BsdxBinService service = new BsdxBinService();
        Path m = output.resolve("yuri.mek"), w = output.resolve("yuri.waz");
        service.generate(m.toString(), f.mek(), CHARSET); service.generate(w.toString(), f.waz(), CHARSET);
        Mek parsedMek = (Mek) service.parse(m.toString(), CHARSET).getData();
        Waz parsedWaz = (Waz) service.parse(w.toString(), CHARSET).getData();
        assertSix(parsedMek, parsedWaz, f.originalWeapons());
        Path m2 = output.resolve("yuri-again.mek"), w2 = output.resolve("yuri-again.waz");
        service.generate(m2.toString(), parsedMek, CHARSET); service.generate(w2.toString(), parsedWaz, CHARSET);
        assertArrayEquals(Files.readAllBytes(m), Files.readAllBytes(m2));
        assertArrayEquals(Files.readAllBytes(w), Files.readAllBytes(w2));
        assertSourceUnchanged(f);
    }

    @Test
    void tapFiresTheSniperFromItsEntryAndTheMineFiresForwardAsItDrops() throws Exception {
        Fixture f = fixture();
        customize(f);
        Waz.Skill sniper = f.waz().getSkillList().stream()
                .filter(s -> "DX_SNIPER_SINGLE".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        int firingPhase = sniper.getSkillSuffixList().get(0).getInt1() + 1;
        Waz.Skill sourceSniper = f.waz().getSkillList().stream()
                .filter(s -> "RIFLE04".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var assassin = f.waz().getSkillList().stream().filter(s -> "DX_ASSASSIN_QUICK".equals(s.getSkillNameEnglish()))
                .findFirst().orElseThrow();
        for (var direct : List.of(assassin, sniper)) {
            var entries = direct.getSkillSuffixList().stream().map(Waz.Skill.SkillSuffix::getInt1).toList();
            assertEquals(List.of(2, 3), entries, "NEXT must enter recovery and end without replaying preparation");
        }
        var shot = realLaunch(sniper, firingPhase);
        assertTrue(shot.getStartFrame() <= 5, "a tap must fire without an aiming or release branch");
        assertEquals(projectile(realLaunch(sourceSniper, 3)), projectile(shot));

        Waz.Skill mine = f.waz().getSkillList().stream()
                .filter(s -> "DX_MINE_RETREAT".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        Waz.Skill sourceMine = f.waz().getSkillList().stream()
                .filter(s -> "MINE_S05".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        Waz.Skill pulse = f.waz().getSkillList().stream()
                .filter(s -> "RIFLE4".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var shots = phaseEvents(mine, 1, 48).stream().map(CEventEffect.class::cast)
                .filter(e -> e.getStartFrame() <= 6).map(YuriSixVariantsTest::projectile).toList();
        assertTrue(shots.contains(projectile(realLaunch(sourceMine, 1))), "the mine is deployed");
        var burst = f.waz().getSkillList().stream().filter(s -> "DX_PULSE_THREE".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var local = projectile(realLaunch(burst, 2));
        assertEquals(f.mek().getMekBasicInfo().getWazFileSequence(), local.get(0));
        assertTrue(shots.contains(local), "the mine and rifle share their own stagger-capable bullet");
        assertNotEquals(projectile(realLaunch(pulse, 2)), local);
        var body = f.waz().getSkillList().get(local.get(1));
        for (int slot : List.of(17, 19)) {
            assertTrue(phaseEvents(body, 1, 41).stream().map(CEventHit.class::cast)
                    .flatMap(hit -> hit.getCeventHitUnitList().stream()).filter(u -> u.getUnitSlotNum() == slot)
                    .map(u -> (CEventNokezori)u.getData()).anyMatch(r -> r.getInt3() > 0 && r.getInt10() == 0),
                    "a standing target must stagger even when the rifle fires from a raised muzzle");
        }
    }

    private static List<Integer> projectile(CEventEffect effect) {
        CEventWazaSelect ref = effect.getCeventEffectUnitList().stream()
                .map(CEventEffect.CEventEffectUnit::getData).filter(CEventWazaSelect.class::isInstance)
                .map(CEventWazaSelect.class::cast).findFirst().orElseThrow();
        return List.of(ref.getWazFileNo(), ref.getWazSequenceNo());
    }

    @Test
    void assassinContactOpensAnOrdinaryFollowupWithoutStoppingItsOwner() throws Exception {
        Fixture f = fixture();
        customize(f);
        var action = f.waz().getSkillList().stream().filter(s -> "DX_ASSASSIN_QUICK".equals(s.getSkillNameEnglish()))
                .findFirst().orElseThrow();
        int firingPhase = action.getSkillSuffixList().get(0).getInt1() + 1;
        var hit = (CEventHit)phaseEvents(action, firingPhase, 41).get(0);
        assertEquals(1, hit.getSelfStunFrame(), "native collision must set the normal cancel flag to 1");
        assertEquals(0, hit.getInt13(), "attacker stop duration");
        assertEquals(0, hit.getInt16(), "attacker hitstop");
    }

    @Test
    void sniperKeepsPromptOrdinaryCancelWithItsMuzzleShot() throws Exception {
        Fixture f = fixture();
        Waz.Skill original = f.waz().getSkillList().stream()
                .filter(s -> "RIFLE04".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var sourceShot = realLaunch(original, 3);
        var muzzle = phaseEvents(original, 3, 48).stream().map(CEventEffect.class::cast)
                .filter(e -> e != sourceShot && Objects.equals(e.getStartFrame(), sourceShot.getStartFrame()))
                .findFirst().orElseThrow();
        customize(f);
        Waz.Skill sniper = f.waz().getSkillList().stream()
                .filter(s -> "DX_SNIPER_SINGLE".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        CEventEffect launch = realLaunch(sniper, 3);
        CEventVal gate = phaseEvents(sniper, 3, 47).stream()
                .filter(CEventVal.class::isInstance).map(CEventVal.class::cast)
                .filter(v -> Integer.valueOf(1).equals(v.getInt4())).findFirst().orElse(null);
        assertNotNull(gate, "a fired sniper must be able to hand off to another ordinary weapon");
        assertTrue(gate.getStartFrame() >= launch.getEndFrame(), "cancel must not open before the shot frame");
        assertTrue(gate.getStartFrame() <= launch.getEndFrame() + 2, "cancel must open promptly after firing");
        assertEquals(projectile(sourceShot), projectile(launch));
        assertEquals(payload(muzzle.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 7).findFirst().orElseThrow().getData()),
                payload(launch.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 7).findFirst().orElseThrow().getData()),
                "the bullet originates on the firing mech");
        var weapon = f.mek().getMekWeaponInfoMap().values().stream()
                .filter(w -> "狙撃・一射離脱".equals(w.getWeaponName())).findFirst().orElseThrow();
        assertTrue(weapon.getHeatMinConsumption() <= 3 && weapon.getHeatMaxConsumption() <= 3);
        assertSourceUnchanged(f);
    }

    private static List<SkillInfoObject> phaseEvents(Waz.Skill skill, int phase, int slot) {
        return skill.getPhasesInfo().get(phase - 1).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity()))
                .flatMap(u -> u.getSkillInfoObjectList().stream()).toList();
    }

    private static CEventEffect realLaunch(Waz.Skill skill, int phase) {
        var launches = phaseEvents(skill, phase, 48).stream()
                .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                .filter(e -> e.getCeventEffectUnitList().stream()
                        .anyMatch(u -> Integer.valueOf(3).equals(u.getUnitSlotNum())
                                && u.getData() instanceof CEventWazaSelect ref && ref.getWazFileNo() > 0)).toList();
        assertEquals(1, launches.size(), "one real projectile emitter per sniper phase");
        return launches.get(0);
    }

    private static void assertSix(Mek mek, Waz waz, int originalWeapons) throws Exception {
        int count = mek.getMekWeaponInfoMap().size();
        assertTrue(count - originalWeapons >= 6);
        assertTrue(count <= 153);
        Set<Integer> targets = new HashSet<>();
        var block = mek.getMekMaterialBlock();
        for (int row = originalWeapons; row < count; row++) {
            var weapon = mek.getMekWeaponInfoMap().get(row);
            int target = weapon.getWazSequence();
            assertTrue(target >= 0 && target < waz.getSkillList().size());
            assertTrue(targets.add(target));
            var skill = waz.getSkillList().get(target);
            assertEquals(weapon.getWeaponName(), skill.getSkillNameJapanese());
            assertEquals(0, weapon.getWeaponCategory());
            assertFalse(weapon.getWeaponDescription().isBlank());
            assertJapanese(weapon.getWeaponName()); assertJapanese(weapon.getWeaponDescription());
            var material = block.getTrailingEntries().get(row);
            for (int donor = 0; donor < originalWeapons; donor++) {
                var source = block.getTrailingEntries().get(donor);
                assertNotSame(source, material);
                assertNotSame(source.getSpriteGroups(), material.getSpriteGroups());
                assertNotSame(source.getSeGroups(), material.getSeGroups());
                assertNotSame(source.getVoiceGroups(), material.getVoiceGroups());
                for (int[] a : source.getSpriteGroups()) for (int[] b : material.getSpriteGroups()) assertNotSame(a, b);
                for (int[] a : source.getSeGroups()) for (int[] b : material.getSeGroups()) assertNotSame(a, b);
                for (int[] a : source.getVoiceGroups()) for (int[] b : material.getVoiceGroups()) assertNotSame(a, b);
            }
        }
        assertEquals(count, block.getTrailingEntries().size());
        var views = new ArrayList<>(block.getRegularEntries()); views.addAll(block.getTrailingEntries());
        assertEquals(payload(views), payload(block.getEntries()));
    }

    private static Fixture fixture() throws Exception {
        Path mekPath = Path.of("src/main/resources/game/bhe/mek", ROLE, ROLE + ".mek");
        Path wazPath = Path.of("src/main/resources/game/bhe/waz", ROLE, ROLE + ".waz");
        byte[] mekBytes = Files.readAllBytes(mekPath);
        byte[] wazBytes = Files.readAllBytes(wazPath);
        BheBinService service = new BheBinService();
        var sourceMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mekPath.toString(), CHARSET).getData();
        var sourceWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wazPath.toString(), CHARSET).getData();
        JsonNode sourceMekTree = JSON.valueToTree(sourceMek);
        JsonNode sourceWazTree = JSON.valueToTree(sourceWaz);
        Mek mek = new BheToBsdxMekConverter().convert(sourceMek);
        Waz waz = new BheToBsdxWazConverter().convert(sourceWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, ROLE + "SixVariantsTest");
        int originalWeapons = mek.getMekWeaponInfoMap().size();
        int sourceGroup = mek.getMekBasicInfo().getWazFileSequence();
        mek.getMekBasicInfo().setWazFileSequence(TARGET_GROUP);
        // Shift the real converted graph, including its incoming local jumps: bare BHE indices must fail.
        waz.getSkillList().add(0, new Waz.Skill());
        for (var weapon : mek.getMekWeaponInfoMap().values()) weapon.setWazSequence(weapon.getWazSequence() + 1);
        for (var skill : waz.getSkillList()) for (var phase : skill.getPhasesInfo()) {
            for (var unit : phase.getSkillUnitCollection()) for (var event : unit.getSkillInfoObjectList()) {
                if (event instanceof CEventChange change) for (var jump : change.getBsdxInfoCollectionList2()) {
                    if (Integer.valueOf(16).equals(jump.getInt1()) && List.of(1).equals(jump.getTypeList())
                            && jump.getParamList().size() == 2 && Objects.equals(sourceGroup, jump.getParamList().get(0))) {
                        jump.setParamList(new ArrayList<>(List.of(TARGET_GROUP, jump.getParamList().get(1) + 1)));
                    }
                }
            }
        }
        int originalSkills = waz.getSkillList().size();
        Fixture f = new Fixture(mek, waz, originalWeapons, originalSkills, mekPath, wazPath, mekBytes, wazBytes,
                sourceMek, sourceWaz, sourceMekTree, sourceWazTree);
        return f;
    }

    private static void customize(Fixture f) throws Exception {
        FollowupMekaContext context = new FollowupMekaContext();
        context.setReboundMek(f.mek());
        context.setReboundWaz(f.waz());
        ProjectileHostFixture.attach(context, 1, "tama01");
        YuriCustomizer.INSTANCE.customizeBeforeWrite(context);
    }

    private static Snapshot snapshot(Fixture f) {
        return new Snapshot(f.mek().getMekWeaponInfoMap().size(), f.waz().getSkillList().size(),
                JSON.valueToTree(f.mek().getMekWeaponInfoMap()), JSON.valueToTree(f.waz().getSkillList()),
                JSON.valueToTree(f.mek().getMekMaterialBlock().getTrailingEntries()), JSON.valueToTree(f.mek().getMekAiInfoList()));
    }

    private static void assertOriginalPrefix(Snapshot before, Fixture f) {
        Set<String> editedWeapons = Set.of("アサシンダガー", "サイドステップキック");
        Set<String> editedSkills = Set.of("STRAIGHT04", "SIDESTEPKICK04");
        for (int i = 0; i < before.weapons(); i++) {
            var weapon = f.mek().getMekWeaponInfoMap().get(i);
            if (!editedWeapons.contains(weapon.getWeaponName()))
                assertEquals(before.weaponTree().get(Integer.toString(i)), JSON.valueToTree(weapon));
        }
        for (int i = 0; i < before.skills(); i++) {
            var skill = f.waz().getSkillList().get(i);
            if (!editedSkills.contains(Objects.toString(skill.getSkillNameEnglish(), "")))
                assertEquals(before.skillTree().get(i), JSON.valueToTree(skill));
        }
        assertEquals(before.materialTree(), JSON.valueToTree(f.mek().getMekMaterialBlock().getTrailingEntries().subList(0, before.weapons())));
        assertEquals(before.aiTree(), JSON.valueToTree(f.mek().getMekAiInfoList()));
    }

    private static void assertSourceUnchanged(Fixture f) throws Exception {
        assertEquals(f.sourceMekTree(), JSON.valueToTree(f.sourceMek()));
        assertEquals(f.sourceWazTree(), JSON.valueToTree(f.sourceWaz()));
        assertArrayEquals(f.mekBytes(), Files.readAllBytes(f.mekPath()), "original BHE MEK is read-only");
        assertArrayEquals(f.wazBytes(), Files.readAllBytes(f.wazPath()), "original BHE WAZ is read-only");
    }

    private static void assertJapanese(String text) throws Exception {
        assertNotNull(text);
        assertFalse(text.isBlank());
        var charset = Charset.forName(CHARSET);
        assertEquals(text, charset.decode(charset.newEncoder().encode(CharBuffer.wrap(text))).toString());
    }

    private static JsonNode payload(Object value) {
        JsonNode tree = JSON.valueToTree(value);
        stripMetadata(tree);
        return tree;
    }

    private static void stripMetadata(JsonNode node) {
        if (node instanceof ObjectNode object) object.remove(List.of("offset", "length", "slotNum", "unitDescription", "description"));
        node.forEach(YuriSixVariantsTest::stripMetadata);
    }

    private record Snapshot(int weapons, int skills, JsonNode weaponTree, JsonNode skillTree,
                            JsonNode materialTree, JsonNode aiTree) { }

    private record Fixture(Mek mek, Waz waz, int originalWeapons, int originalSkills, Path mekPath, Path wazPath,
                           byte[] mekBytes, byte[] wazBytes, com.giga.nexas.dto.bhe.mek.Mek sourceMek,
                           com.giga.nexas.dto.bhe.waz.Waz sourceWaz, JsonNode sourceMekTree, JsonNode sourceWazTree) { }

}
