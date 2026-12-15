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

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Real-source movement improvement, append capacity, idempotence and binary readback. */
class NineCharacterMobilityTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path output;
    record Role(String name) { }
    static Stream<Role> roles() {
        return Stream.of(
                new Role("tsukuyomi"),
                new Role("yuri"),
                new Role("freja"),
                new Role("nagi"),
                new Role("misaki"),
                new Role("naoto"),
                new Role("katou"),
                new Role("wilhelm"),
                new Role("motoki"));
    }
    record Fixture(Mek mek, Waz waz, int weapons, FollowupMekaContext context) { }
    private static Fixture fixture(Role role) throws Exception {
        if (List.of("misaki", "nagi", "motoki").contains(role.name)) {
            // Reuse the real common-hand append mapping required by this character.
            var method = Class.forName("com.giga.nexas.transfer.bhe2bsdx.meka." + role.name + "."
                    + Character.toUpperCase(role.name.charAt(0)) + role.name.substring(1) + "SixVariantsTest").getDeclaredMethod("fixture");
            method.setAccessible(true); Object source = method.invoke(null);
            Mek mek = (Mek) component(source, "mek"); Waz waz = (Waz) component(source, "waz");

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
    @TestFactory Stream<DynamicTest> movementImprovesFromSourceAndSurvivesReapplyAndBinaryReadback() {
        return roles().map(role -> DynamicTest.dynamicTest(role.name, () -> checkMovement(role)));
    }
    private void checkMovement(Role role) throws Exception {
        Fixture f = fixture(role); Integer displayMobility = f.mek.getMekBasicInfo().getMobility();
        List<Integer> originalSpeed = speeds(f.mek);
        customize(role, f);
        List<Integer> improvedSpeed = speeds(f.mek);
        for (int i = 0; i < originalSpeed.size(); i++)
            assertTrue(improvedSpeed.get(i) > originalSpeed.get(i), "actual movement must improve from its source");
        assertEquals(displayMobility, f.mek.getMekBasicInfo().getMobility());
        var added = f.mek.getMekWeaponInfoMap().entrySet().stream().filter(e -> e.getKey() >= f.weapons).map(java.util.Map.Entry::getValue).toList();
        assertTrue(added.size() >= 6);
        assertTrue(f.mek.getMekWeaponInfoMap().size() <= 153);
        var beforeMek = JSON.valueToTree(f.mek); var beforeWaz = JSON.valueToTree(f.waz);
        customize(role, f);
        assertEquals(beforeMek, JSON.valueToTree(f.mek)); assertEquals(beforeWaz, JSON.valueToTree(f.waz));
        var service = new BsdxBinService(); Path path = output.resolve(role.name + ".mek");
        service.generate(path.toString(), f.mek, "windows-31j");
        var parsed = (Mek) service.parse(path.toString(), "windows-31j").getData();
        assertEquals(improvedSpeed, speeds(parsed));
    }
}
