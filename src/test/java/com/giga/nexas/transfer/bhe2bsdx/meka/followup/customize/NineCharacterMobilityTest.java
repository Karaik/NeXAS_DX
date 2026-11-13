package com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Real-source movement and combo-heat contract; no runtime acceptance is implied. */
class NineCharacterMobilityTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path output;
    record Role(String name, List<Integer> source, List<Integer> target) { }
    static Stream<Role> roles() {
        return Stream.of(
                new Role("tsukuyomi", List.of(2,7,14,12), List.of(4,11,20,18)),
                new Role("yuri", List.of(2,7,14,12), List.of(4,12,22,20)),
                new Role("freja", List.of(4,3,16,14), List.of(6,8,23,21)),
                new Role("nagi", List.of(2,5,8,9), List.of(4,9,16,17)),
                new Role("misaki", List.of(3,4,11,8), List.of(5,8,17,15)),
                new Role("naoto", List.of(4,7,12,10), List.of(6,12,20,18)),
                new Role("katou", List.of(4,7,16,14), List.of(6,11,23,21)),
                new Role("wilhelm", List.of(2,4,10,9), List.of(4,8,16,16)),
                new Role("motoki", List.of(2,4,10,10), List.of(4,9,18,18)));
    }
    record Fixture(Mek mek, Waz waz, int weapons, FollowupMekaContext context) { }
    private static Fixture fixture(Role role) throws Exception {
        if (List.of("misaki", "nagi", "motoki").contains(role.name)) {
            // Reuse the real common-hand append mapping required by this character.
            var method = Class.forName("com.giga.nexas.transfer.bhe2bsdx.meka." + role.name + "."
                    + Character.toUpperCase(role.name.charAt(0)) + role.name.substring(1) + "SixVariantsTest").getDeclaredMethod("fixture");
            method.setAccessible(true); Object source = method.invoke(null);
            Mek mek = (Mek) component(source, "mek"); Waz waz = (Waz) component(source, "waz");
            assertEquals(role.source, speeds(mek));
            return new Fixture(mek, waz, mek.getMekWeaponInfoMap().size(), (FollowupMekaContext) component(source, "context"));
        }
        var reader = new BheBinService();
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) reader.parse(
                "src/main/resources/game/bhe/mek/" + role.name + "/" + role.name + ".mek", "windows-31j").getData();
        var rawWaz = (com.giga.nexas.dto.bhe.waz.Waz) reader.parse(
                "src/main/resources/game/bhe/waz/" + role.name + "/" + role.name + ".waz", "windows-31j").getData();
        Mek mek = new BheToBsdxMekConverter().convert(rawMek);
        Waz waz = new BheToBsdxWazConverter().convert(rawWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, role.name + "MobilityTest");
        assertEquals(role.source, speeds(mek));
        var context = new FollowupMekaContext(); context.setReboundMek(mek); context.setReboundWaz(waz);
        return new Fixture(mek, waz, mek.getMekWeaponInfoMap().size(), context);
    }
    private static Object component(Object record, String name) throws Exception {
        var getter = record.getClass().getDeclaredMethod(name); getter.setAccessible(true); return getter.invoke(record);
    }
    private static List<Integer> speeds(Mek mek) {
        var basic = mek.getMekBasicInfo();
        return List.of(basic.getWalkingSpeed(), basic.getNormalDashSpeed(),
                basic.getSearchDashSpeed(), basic.getBoostDashSpeed());
    }
    private static void customize(Role role, Fixture f) throws Exception {
        String type = "com.giga.nexas.transfer.bhe2bsdx.meka." + role.name + "."
                + Character.toUpperCase(role.name.charAt(0)) + role.name.substring(1) + "Customizer";
        Object instance = Class.forName(type).getField("INSTANCE").get(null);
        if (role.name.equals("tsukuyomi")) {
            instance.getClass().getMethod("customizeBeforeWrite", Mek.class, Waz.class).invoke(instance, f.mek, f.waz);
        } else {
            instance.getClass().getMethod("customizeBeforeWrite", FollowupMekaContext.class).invoke(instance, f.context);
        }
    }
    @TestFactory Stream<DynamicTest> movementAndSixWeaponHeatSurviveReapplyAndBinaryReadback() {
        return roles().map(role -> DynamicTest.dynamicTest(role.name, () -> checkMovement(role)));
    }
    private void checkMovement(Role role) throws Exception {
        Fixture f = fixture(role); Integer displayMobility = f.mek.getMekBasicInfo().getMobility();
        customize(role, f);
        assertEquals(role.target, speeds(f.mek), "actual movement must improve, not only the encyclopedia rating");
        assertEquals(displayMobility, f.mek.getMekBasicInfo().getMobility());
        var added = f.mek.getMekWeaponInfoMap().entrySet().stream().filter(e -> e.getKey() >= f.weapons).map(java.util.Map.Entry::getValue).toList();
        assertEquals(6, added.size());
        assertTrue(added.stream().allMatch(w -> w.getHeatMaxConsumption() >= 3 && w.getHeatMaxConsumption() <= 16));
        assertTrue(added.stream().mapToInt(Mek.MekWeaponInfo::getHeatMaxConsumption).sum() <= 65,
                "nominal MEK entry costs must leave room in a 100-heat budget; WAZ-internal heat is checked separately");
        var beforeMek = JSON.valueToTree(f.mek); var beforeWaz = JSON.valueToTree(f.waz);
        customize(role, f);
        assertEquals(beforeMek, JSON.valueToTree(f.mek)); assertEquals(beforeWaz, JSON.valueToTree(f.waz));
        var service = new BsdxBinService(); Path path = output.resolve(role.name + ".mek");
        service.generate(path.toString(), f.mek, "windows-31j");
        var parsed = (Mek) service.parse(path.toString(), "windows-31j").getData();
        assertEquals(role.target, speeds(parsed));
    }
    @TestFactory Stream<DynamicTest> unexpectedMovementRejectsBeforeAnyRoleEdits() {
        return roles().map(role -> DynamicTest.dynamicTest(role.name, () -> checkRejectedMovement(role)));
    }
    private void checkRejectedMovement(Role role) throws Exception {
        Fixture f = fixture(role);
        f.mek.getMekBasicInfo().setWalkingSpeed(role.source.get(0) + 1);
        var beforeMek = JSON.valueToTree(f.mek); var beforeWaz = JSON.valueToTree(f.waz);
        assertThrows(Exception.class, () -> customize(role, f));
        assertEquals(beforeMek, JSON.valueToTree(f.mek)); assertEquals(beforeWaz, JSON.valueToTree(f.waz));
    }
}
