package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouCustomizer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouProtocolFixture.Subject;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouProtocolFixture;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real-source dash continuation regression. Its small native-condition model is not game/runtime validation. */
@Execution(ExecutionMode.SAME_THREAD)
class SouBoostProcterDashContinuationTest {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final List<String> PUBLIC_NAMES = List.of("BIT61", "BIT62", "BIT48");
    private static final List<String> PUBLIC_JP = List.of("◆蒼：ブースト・プロクターLv1", "◆蒼：ブースト・プロクターLv2", "◆蒼：ブースト・プロクターLv3");
    private static final List<String> PRIVATE_NAMES = List.of("DX_SOU_BOOST_PROCTER_LV1", "DX_SOU_BOOST_PROCTER_LV2", "DX_SOU_BOOST_PROCTER_LV3");
    private static final List<String> PRIVATE_JP = List.of("◆蒼：ブースト・プロクターLv1・継続", "◆蒼：ブースト・プロクターLv2・継続", "◆蒼：ブースト・プロクターLv3・継続");
    private static final String CHARSET = "windows-31j";
    @TempDir Path output;

    @Test void publicPrefixChildrenOtherRepairsAndMutableNodeIsolationArePreserved() throws Exception {
        Fixture f = fixture(); int count = f.host().getSkillList().size(); JsonNode prefix = payload(f.host().getSkillList());
        JsonNode groups = payload(f.context().getBaseline().getWazaGroupGrp()); Map<String,String> before = preserved(f);
        byte[] prefixBytes = binary(f.host(), output.resolve("prefix-before.waz"));
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(count + 3, f.host().getSkillList().size());
        assertEquals(prefix, payload(f.host().getSkillList().subList(0, count)));
        assertArrayEquals(prefixBytes, Arrays.copyOf(binary(f.host(), output.resolve("prefix-after.waz")), prefixBytes.length));
        assertIndependentMutableGraphs(java.util.stream.IntStream.range(0, 3).mapToObj(level -> publicBody(f, level)).toList(), PRIVATE_NAMES.stream().map(n -> skill(f.host(), n)).toList());
        ((ObjectNode) groups.path("wazaList").get(f.hostGroup())).put("param", count + 3);
        assertEquals(groups, payload(f.context().getBaseline().getWazaGroupGrp()));
        assertEquals(before, preserved(f), "includes the full rebound child host, other hosts, MEK and plans; the body prefix separately protects cohosted Cool Gain");
        assertSourceFiles(f);
    }

    @Test void dynamicTailAndVerifiedRepeatPreserveAllThreeInstalledObjectsAndLaterAppends() throws Exception {
        Fixture f = fixture(); appendUnrelated(f, "BEFORE_BOOST_PROCTER"); int tail = f.host().getSkillList().size();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        for (int level = 0; level < 3; level++) assertEquals(tail + level, index(f.host(), PRIVATE_NAMES.get(level)));
        appendUnrelated(f, "AFTER_BOOST_PROCTER");
        List<Waz.Skill> main = f.main().getSkillList(), host = f.host().getSkillList();
        List<Waz.Skill> installed = PRIVATE_NAMES.stream().map(n -> skill(f.host(), n)).toList(); String before = snapshot(f);
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(main, f.main().getSkillList()); assertSame(host, f.host().getSkillList()); assertEquals(before, snapshot(f));
        for (int level = 0; level < 3; level++) assertSame(installed.get(level), skill(f.host(), PRIVATE_NAMES.get(level)));
    }

    @Test void mainHostAndGroupSurviveTwoBinaryPassesAndParsedIdempotence() throws Exception {
        Fixture f = fixture(); SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        for (int level = 0; level < 3; level++) assertEquals(PRIVATE_JP.get(level), skill(f.host(), PRIVATE_NAMES.get(level)).getSkillNameJapanese());
        BsdxBinService service = new BsdxBinService(); Waz[] parsed = new Waz[2];
        Waz[] originals = {f.main(),f.host()};
        for (int i = 0; i < 2; i++) {
            Path first = output.resolve("waz-" + i + "-first.waz"), second = output.resolve("waz-" + i + "-second.waz");
            byte[] bytes = binary(originals[i], first); parsed[i] = (Waz) service.parse(first.toString(), CHARSET).getData();
            assertArrayEquals(bytes, binary(parsed[i], second));
        }
        Path first = Files.createDirectories(output.resolve("group-first")).resolve("WazaGroup.grp");
        Path second = Files.createDirectories(output.resolve("group-second")).resolve("WazaGroup.grp");
        service.generate(first.toString(), f.context().getBaseline().getWazaGroupGrp(), CHARSET);
        var group = (WazaGroupGrp) service.parse(first.toString(), CHARSET).getData(); service.generate(second.toString(), group, CHARSET);
        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));
        f.context().setReboundWaz(parsed[0]); f.context().getBaseline().getWazByFileName().put("sou.waz", parsed[0]);
        String hostKey = f.context().getBaseline().getWazByFileName().keySet().stream().filter(f.hostName()::equalsIgnoreCase).findFirst().orElseThrow();
        f.context().getBaseline().getWazByFileName().put(hostKey, parsed[1]); f.context().getBaseline().setWazaGroupGrp(group);
        String before = snapshot(f); SouCustomizer.INSTANCE.customizeBeforeWrite(f.context()); assertEquals(before, snapshot(f)); assertSourceFiles(f);
    }

    // Only the native condition-result rules in 6685D0/66A730/66B6E0 are evaluated; this is not a game simulator.
    private static void appendUnrelated(Fixture f, String name) { Waz.Skill extra = copy(publicBody(f, 0), Waz.Skill.class); extra.setSkillNameJapanese(name); extra.setSkillNameEnglish(name); f.host().getSkillList().add(extra); f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.hostGroup()).setParam(f.host().getSkillList().size()); }
    private static Waz.Skill publicBody(Fixture f, int level) {
        return sourceSliceSkill(f, "tama03.waz", 61 + level, PUBLIC_JP.get(level), PUBLIC_NAMES.get(level));
    }

    private static Waz.Skill sourceSliceSkill(Fixture f, String sourceName, int sourceIndex, String japanese, String english) {
        var plan = f.context().getConvertedBundle().getCommonProjectileAppendPlan();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf(sourceName);
        assertTrue(sourceGroup >= 0);
        var source = f.raw().getCommonProjectileWazByFileName().get(sourceName);
        assertNotNull(source); assertTrue(sourceIndex >= 0 && sourceIndex < source.getSkillList().size());
        assertEquals(japanese, source.getSkillList().get(sourceIndex).getSkillNameJapanese());
        assertEquals(english, source.getSkillList().get(sourceIndex).getSkillNameEnglish());
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        var hosts = f.context().getBaseline().getWazByFileName().entrySet().stream().filter(e -> hostName.equalsIgnoreCase(e.getKey())).toList();
        assertEquals(1, hosts.size()); Waz host = hosts.get(0).getValue();
        int base = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup);
        int count = plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup);
        assertEquals(source.getSkillList().size(), count);
        int end = Math.addExact(base, count);
        assertTrue(base >= 0 && end <= host.getSkillList().size());
        List<Integer> matches = new ArrayList<>();
        for (int i = base; i < end; i++) {
            Waz.Skill candidate = host.getSkillList().get(i);
            if (candidate != null && japanese.equals(candidate.getSkillNameJapanese()) && english.equals(candidate.getSkillNameEnglish())) matches.add(i);
        }
        assertEquals(List.of(Math.addExact(base, sourceIndex)), matches, "one exact dual-name skill at its original source offset within " + sourceName);
        return host.getSkillList().get(matches.get(0));
    }

    private static int index(Waz waz, String name) { List<Integer> matches = new ArrayList<>(); for (int i = 0; i < waz.getSkillList().size(); i++) if (waz.getSkillList().get(i) != null && name.equals(waz.getSkillList().get(i).getSkillNameEnglish())) matches.add(i); assertEquals(1, matches.size(), "unique skill " + name); return matches.get(0); }
    private static Waz.Skill skill(Waz waz, String name) { return waz.getSkillList().get(index(waz, name)); }
    private static byte[] binary(Waz waz, Path path) throws Exception { new BsdxBinService().generate(path.toString(), waz, CHARSET); return Files.readAllBytes(path); }
    private static String digest(Object value) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(payload(value)))); }
    private static JsonNode payload(Object value) { JsonNode n = JSON.valueToTree(value); strip(n); return n; }
    private static void strip(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset","length","slotNum","unitDescription","description","fileName","extensionName")); n.forEach(SouBoostProcterDashContinuationTest::strip); }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static void assertSourceFiles(Fixture f) throws Exception { for (var e : f.sourceFiles().entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey())); }
    private static Map<String,String> preserved(Fixture f) throws Exception { Map<String,String> m = new TreeMap<>(); m.put("raw",digest(f.raw())); m.put("mek",digest(f.context().getReboundMek())); m.put("selected",digest(f.context().getSelectedPackage())); m.put("private-plan",digest(f.context().getGrpAppendPlan())); m.put("common-plan",digest(f.context().getConvertedBundle().getCommonProjectileAppendPlan())); for (var e : f.context().getBaseline().getWazByFileName().entrySet()) if (!e.getKey().equalsIgnoreCase("sou.waz") && !e.getKey().equalsIgnoreCase(f.hostName())) m.put(e.getKey(),digest(e.getValue())); return m; }
    private static String snapshot(Fixture f) throws Exception { return digest(List.of(f.main(), f.host(), f.context().getBaseline().getWazaGroupGrp(), preserved(f))); }
    private static void assertIndependentMutableGraphs(Object publicGraph, Object privateGraph) throws Exception {
        Set<Object> publicNodes = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Object> privateNodes = Collections.newSetFromMap(new IdentityHashMap<>());
        collectMutableIdentities(publicGraph, publicNodes);
        collectMutableIdentities(privateGraph, privateNodes);
        for (Object node : privateNodes)
            assertFalse(publicNodes.contains(node), "private graph shares mutable " + node.getClass().getName() + " with a public prototype");
    }

    private static void collectMutableIdentities(Object node, Set<Object> seen) throws Exception {
        if (node == null) return;
        Class<?> type = node.getClass();
        if (!type.isArray() && !(node instanceof Collection<?>) && !(node instanceof Map<?, ?>)
                && !type.getName().startsWith("com.giga.nexas.dto.")) return;
        if (!seen.add(node)) return;
        if (type.isArray()) {
            if (!type.getComponentType().isPrimitive())
                for (int i = 0; i < Array.getLength(node); i++) collectMutableIdentities(Array.get(node, i), seen);
            return;
        }
        if (node instanceof Collection<?> values) {
            for (Object value : values) collectMutableIdentities(value, seen);
            return;
        }
        if (node instanceof Map<?, ?> values) {
            for (var entry : values.entrySet()) {
                collectMutableIdentities(entry.getKey(), seen);
                collectMutableIdentities(entry.getValue(), seen);
            }
            return;
        }
        for (Class<?> current = type; current != null; current = current.getSuperclass())
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                field.setAccessible(true);
                collectMutableIdentities(field.get(node), seen);
            }
    }

    private record Fixture(FollowupMekaContext context, TsukuyomiRawSourceBundle raw, String hostName, int hostGroup, String childName, int childGroup, int childBase, Map<Path,byte[]> sourceFiles) {
        Waz main() { return context.getReboundWaz(); }
        Waz child() { return context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> childName.equalsIgnoreCase(e.getKey())).findFirst().orElseThrow().getValue(); }
        Waz host() { return context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> hostName.equalsIgnoreCase(e.getKey())).findFirst().orElseThrow().getValue(); }
    }

    private Fixture fixture() throws Exception {
        var fixture = SouProtocolFixture.before(Subject.BOOST_PROCTER);
        var context = fixture.context();
        var raw = fixture.raw();
        var sourceFiles = fixture.sourceFiles();
        var plan = fixture.plan();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama03.waz");
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        int hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        int childSourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama04.waz");
        String childName = plan.getSourceWazIndexToTargetFileName().get(childSourceGroup);
        int childGroup = plan.getSourceWazIndexToTargetIndex().get(childSourceGroup), childBase = plan.getSourceWazIndexToTargetSkillBase().get(childSourceGroup);
        return new Fixture(context, raw, hostName, hostGroup, childName, childGroup, childBase, sourceFiles);
    }
}
