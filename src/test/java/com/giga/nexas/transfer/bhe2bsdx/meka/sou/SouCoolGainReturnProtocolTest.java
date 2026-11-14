package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectilePrepareStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.CommonProjectileTestSupport;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.ExePatchProfile;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.ExePatchSite;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.PatchExeStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.resolve.BheResourceIndexResolver;
import com.giga.nexas.transfer.bhe2bsdx.model.followup.FollowupGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Real-source protocol regression. The small native-condition model is not game/runtime validation. */
@Execution(ExecutionMode.SAME_THREAD)
class SouCoolGainReturnProtocolTest {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String BODY = "DX_SOU_COOL_GAIN_BODY", ICE = "DX_SOU_COOL_GAIN_ICE", COOLING = "DX_SOU_COOL_GAIN_COOLING";
    private static final String BODY_JP = "★蒼：クールゲイン：本体・回収", ICE_JP = "★蒼：クールゲイン：氷・回収", COOLING_JP = "★蒼：クールゲイン：熱冷却・専用";
    private static final Path BHE = Path.of("src/main/resources/game/bhe"), DX = Path.of("src/main/resources/game/bsdx");
    private static final String CHARSET = "windows-31j";
    @TempDir Path output;

    @Test void coolingWaitsForVictimHitInsteadOfHeatingItsRootOnActivation() throws Exception {
        Fixture f = fixture();
        Waz.Skill publicCooling = skill(f.host(), "0346");
        JsonNode sourceBefore = payload(publicCooling);
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill privateCooling = skill(f.host(), COOLING);
        assertTrue(privateCooling.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                        .noneMatch(unit -> Integer.valueOf(40).equals(unit.getUnitQuantity())),
                "Cooling must not apply a root heat pulse before an actual victim callback");
        assertEquals(sourceBefore, payload(publicCooling), "The public cooling source remains unchanged");
        Waz.Skill originalShape = copy(privateCooling, Waz.Skill.class);
        originalShape.setSkillNameJapanese(publicCooling.getSkillNameJapanese());
        originalShape.setSkillNameEnglish(publicCooling.getSkillNameEnglish());
        assertEquals(sourceBefore, payload(originalShape), "Only private identity changes; Hit and its schedule survive");
    }

    @Test void disabledExePatchingRejectsBeforeChangingSouResources() throws Exception {
        Fixture f = fixture();
        f.context().getRequest().setPlanExeCapacityPatch(false);
        String before = snapshot(f);
        assertThrows(IllegalStateException.class, () -> SouCustomizer.INSTANCE.customizeBeforeWrite(f.context()),
                "Victim heat requires the native adaptation; disabled EXE patching cannot silently omit it");
        assertEquals(before, snapshot(f), "Reject the incomplete delivery before publishing resource changes");
    }

    @Test void nativePatchExecutesEachVictimAndKeepsNonmatchingCallbacksAndZeroDamageBranch() throws Exception {
        Fixture f = fixture();
        appendUnrelated(f, "BEFORE_NATIVE_COOLING");
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        appendUnrelated(f, "AFTER_NATIVE_COOLING");
        String before = snapshot(f);
        List<ExePatchSite> sites = SouCustomizer.INSTANCE.createExePatchSites(f.context());
        Path patched = applyNativeSites(f, sites, output.resolve("native"));
        executeNativeCases(patched, f.hostGroup(), index(f.host(), COOLING), sourceCoolingHit(f).getInt10());
        assertEquals(before, snapshot(f), "Generating native sites does not mutate the final resource graph");
        assertSourceFiles(f);
    }

    @Test void nativePatchUsesCurrentHostMappingAndSourceHeatWithoutFreezingGameplayValues() throws Exception {
        Fixture f = fixture();
        appendUnrelated(f, "DYNAMIC_TAIL_ONE");
        appendUnrelated(f, "DYNAMIC_TAIL_TWO");
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        // The native adapter consumes the registered final host identity, not a historical fixed group.
        var groups = f.context().getBaseline().getWazaGroupGrp().getWazaList();
        int newGroup = groups.size();
        groups.add(copy(groups.get(f.hostGroup()), WazaGroupGrp.WazaGroupEntry.class));
        var common = f.context().getConvertedBundle().getCommonProjectileAppendPlan();
        common.getSourceWazIndexToTargetIndex().put(BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz"), newGroup);
        sourceCoolingHit(f).setInt10(-37);
        List<ExePatchSite> sites = SouCustomizer.INSTANCE.createExePatchSites(f.context());
        Path patched = applyNativeSites(f, sites, output.resolve("relocated"));
        executeNativeCases(patched, newGroup, index(f.host(), COOLING), -37);
    }

    @Test void nativeBindingRejectsAmbiguousHitsAndLegacyActivationPulse() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        var units = skill(f.host(), COOLING).getPhasesInfo().get(0).getSkillUnitCollection();
        var hitUnit = units.stream().filter(u -> Integer.valueOf(41).equals(u.getUnitQuantity())).findFirst().orElseThrow();
        hitUnit.getSkillInfoObjectList().add(copy(assertInstanceOf(CEventHit.class,
                hitUnit.getSkillInfoObjectList().get(0)), CEventHit.class));
        assertThrows(IllegalStateException.class, () -> SouCustomizer.INSTANCE.createExePatchSites(f.context()));
        hitUnit.getSkillInfoObjectList().remove(1);
        var heat = new com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit(40, "legacy activation heat");
        heat.getSkillInfoObjectList().add(new CEventVal(0));
        units.add(heat);
        assertThrows(IllegalStateException.class, () -> SouCustomizer.INSTANCE.createExePatchSites(f.context()));
        assertThrows(IllegalStateException.class, () -> SouCustomizer.INSTANCE.customizeBeforeWrite(f.context()));
    }

    private static com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventHit sourceCoolingHit(Fixture f) {
        var source = f.raw().getCommonProjectileWazByFileName().entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase("tama05.waz")).findFirst().orElseThrow().getValue();
        return source.getSkillList().stream().filter(s -> "0346".equals(s.getSkillNameEnglish())).findFirst().orElseThrow()
                .getPhasesInfo().get(0).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(46).equals(u.getUnitQuantity()))
                .flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(o -> assertInstanceOf(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventHit.class, o))
                .findFirst().orElseThrow();
    }

    private static Path applyNativeSites(Fixture f, List<ExePatchSite> sites, Path directory) throws Exception {
        Path original = Path.of("src/main/resources/ida-reverse/BaldrSky.exe").toAbsolutePath();
        byte[] source = Files.readAllBytes(original);
        var request = f.context().getRequest();
        request.setTargetExePath(original); request.setExeOutputDir(directory);
        ExePatchProfile baseProfile = new ExePatchProfile();
        PatchExeStep step = new PatchExeStep(null, null, baseProfile);
        var plan = step.patchExe(request, f.context().getBaseline(), f.context().getGrpAppendPlan(), new TsukuyomiGraftResult(), sites);
        byte[] patched = Files.readAllBytes(plan.getOutputExePath());
        assertTrue(plan.isPatched());
        assertEquals(sites.size(), plan.getTargetOffsets().size(), "All native sites go through the existing patch audit");
        assertTrue(baseProfile.getSites().isEmpty(), "Do not mutate a caller-supplied reusable profile");
        assertEquals(source.length, patched.length, "Native adaptation stays within the existing PE file");
        BitSet allowed = new BitSet(source.length);
        for (ExePatchSite site : sites) allowed.set(site.getOffset(), site.getOffset() + site.getTargetBytes().length);
        for (int i = 0; i < source.length; i++) if (!allowed.get(i)) assertEquals(source[i], patched[i], "Unrelated EXE byte " + i);
        assertArrayEquals(source, Files.readAllBytes(original), "The original EXE is read-only");
        request.setTargetExePath(plan.getOutputExePath()); request.setExeOutputDir(directory.resolve("repeat"));
        var repeated = step.patchExe(request, f.context().getBaseline(), f.context().getGrpAppendPlan(), new TsukuyomiGraftResult(), sites);
        assertArrayEquals(patched, Files.readAllBytes(repeated.getOutputExePath()), "Repeated application is byte-idempotent");
        request.setPlanExeCapacityPatch(false);
        assertThrows(IllegalStateException.class, () -> step.patchExe(request, f.context().getBaseline(),
                f.context().getGrpAppendPlan(), new TsukuyomiGraftResult(), sites), "Explicit native sites cannot be silently skipped");
        request.setPlanExeCapacityPatch(true);
        return plan.getOutputExePath();
    }

    private static void executeNativeCases(Path exe, int group, int skill, int heat) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(System.getProperty("bhe.nativeTestPython", "python"), "-B", "-c",
                NATIVE_CASES, exe.toAbsolutePath().toString(), Integer.toString(group), Integer.toString(skill), Integer.toString(heat));
        builder.redirectErrorStream(true);
        builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
        Process process = builder.start();
        boolean exited = process.waitFor(30, TimeUnit.SECONDS);
        if (!exited) process.destroyForcibly().waitFor();
        String result = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(exited, "Native instruction cases timed out: " + result);
        assertEquals(0, process.exitValue(), result);
        assertTrue(result.contains("native victim callback cases passed"), result);
    }

    // Executes the emitted machine code, with only the existing heat API replaced by an ABI observer.
    // Synthetic resource pointers isolate event selection and callback preservation; this is not game validation.
    private static final String NATIVE_CASES = """
            import pathlib, struct, sys
            import pefile
            from capstone import Cs, CS_ARCH_X86, CS_MODE_32
            from unicorn import Uc, UC_ARCH_X86, UC_MODE_32, UC_HOOK_CODE
            from unicorn.x86_const import *

            exe, group, skill, heat = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
            data = pathlib.Path(exe).read_bytes()
            pe = pefile.PE(data=data)
            text = pe.sections[0]
            assert pe.OPTIONAL_HEADER.ImageBase == 0x400000
            assert text.VirtualAddress + text.Misc_VirtualSize <= pe.sections[1].VirtualAddress
            assert text.Misc_VirtualSize <= text.SizeOfRawData
            code = data[0x3d9360:0x3d9360+130]
            instructions = list(Cs(CS_ARCH_X86, CS_MODE_32).disasm(code, 0x7d9f60))
            assert sum(i.size for i in instructions) == len(code) <= 160
            assert instructions[-1].mnemonic == 'jmp' and instructions[-1].op_str == '0x6238eb'
            u = Uc(UC_ARCH_X86, UC_MODE_32)
            u.mem_map(0x400000, 0x900000)
            for section in pe.sections:
                u.mem_write(0x400000+section.VirtualAddress, section.get_data())
            u.mem_map(0x10000000, 0x1000000)
            u.mem_map(0x20000000, 0x10000)
            R, GV, W, SV, S, PV, P, HV, H, OTHER, V1, V2 = [0x10000000+i*0x10000 for i in range(12)]
            SP = 0x20008000
            def put(address, value): u.mem_write(address, struct.pack('<I', value & 0xffffffff))
            def get(address): return struct.unpack('<I', u.mem_read(address, 4))[0]
            def reset_graph():
                put(0x86cdf8, R)
                put(R+0x10, GV); put(R+0x14, GV+4*(group+1)); put(GV+4*group, W)
                put(W+0x78, SV); put(W+0x7c, SV+4*(skill+1)); put(SV+4*skill, S)
                put(S+0x54, PV); put(S+0x58, PV+4); put(PV, P)
                put(P+0x908, HV); put(P+0x90c, HV+4); put(HV, H)
            reset_graph()
            regs = [UC_X86_REG_EAX, UC_X86_REG_EBX, UC_X86_REG_ECX, UC_X86_REG_EDX,
                    UC_X86_REG_ESI, UC_X86_REG_EDI, UC_X86_REG_EBP]
            calls, exits = [], []
            def observe(uc, address, size, _):
                if address == 0x621780:
                    esp = uc.reg_read(UC_X86_REG_ESP)
                    calls.append((uc.reg_read(UC_X86_REG_ECX), struct.unpack('<i', uc.mem_read(esp+4, 4))[0]))
                    ret = get(esp)
                    for index, reg in enumerate(regs): uc.reg_write(reg, 0xbad000+index)
                    uc.reg_write(UC_X86_REG_ESP, esp+8)
                    uc.reg_write(UC_X86_REG_EIP, ret)
                elif address in (0x6238f1, 0x623f01):
                    exits.append(address)
                    uc.emu_stop()
            u.hook_add(UC_HOOK_CODE, observe)
            def run(event=H, victim=V1, damage=0, matched=True):
                calls.clear(); exits.clear()
                initial = [0x10203040, event, 0x20304050, 0x30405060, victim, 0x40506070, 0x50607080]
                for reg, value in zip(regs, initial): u.reg_write(reg, value)
                u.mem_write(SP, b'Z'*0x200); put(SP+0x10, damage)
                stack = bytes(u.mem_read(SP, 0x200))
                u.reg_write(UC_X86_REG_ESP, SP); u.reg_write(UC_X86_REG_EFLAGS, 0x202)
                u.emu_start(0x6238e6, 0, count=200)
                assert calls == ([(victim, heat)] if matched else []), calls
                assert exits == [0x623f01 if damage <= 0 else 0x6238f1], exits
                assert [u.reg_read(r) for r in regs] == initial
                assert u.reg_read(UC_X86_REG_ESP) == SP
                assert bytes(u.mem_read(SP, 0x200)) == stack
                flags = (0x40 if damage == 0 else 0) | (0x80 if damage < 0 else 0)
                flags |= 4 if (damage & 255).bit_count() % 2 == 0 else 0
                assert u.reg_read(UC_X86_REG_EFLAGS) & 0x8d5 == flags

            for victim in (V1, V2, V1): run(victim=victim)
            for damage in (-5, 0, 5):
                run(damage=damage)
                run(event=OTHER, damage=damage, matched=False)
            mutations = [(0x86cdf8, 0), (R+0x14, GV+4*group), (R+0x14, GV-4),
                         (GV+4*group, 0), (W+0x7c, SV+4*skill), (W+0x7c, SV-4),
                         (SV+4*skill, 0), (S+0x58, PV), (PV, 0),
                         (P+0x90c, HV), (P+0x90c, HV+8), (HV, OTHER)]
            for address, value in mutations:
                reset_graph(); put(address, value); run(matched=False)
            reset_graph(); put(HV, OTHER)
            run(event=OTHER); run(event=H, matched=False)
            print('native victim callback cases passed; emitted stub decoded completely within 160 bytes')
            """;

    @Test void dynamicTailAndVerifiedRepeatPreserveInstalledObjectsAndLaterPrivateAppends() throws Exception {
        Fixture f = fixture(); appendUnrelated(f, "BEFORE_COOL_GAIN"); int tail = f.host().getSkillList().size();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(tail, index(f.host(), BODY)); assertEquals(tail + 1, index(f.host(), ICE)); assertEquals(tail + 2, index(f.host(), COOLING));
        assertEquals(tail + 3, f.host().getSkillList().size());
        appendUnrelated(f, "AFTER_COOL_GAIN");
        List<Waz.Skill> main = f.main().getSkillList(), host = f.host().getSkillList();
        Waz.Skill body = skill(f.host(), BODY), ice = skill(f.host(), ICE), cooling = skill(f.host(), COOLING); String before = snapshot(f);
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(main, f.main().getSkillList()); assertSame(host, f.host().getSkillList());
        assertSame(body, skill(f.host(), BODY)); assertSame(ice, skill(f.host(), ICE)); assertSame(cooling, skill(f.host(), COOLING)); assertEquals(before, snapshot(f));
    }

    @Test void mainHostAndGroupSurviveTwoBinaryPassesAndParsedIdempotence() throws Exception {
        Fixture f = fixture(); SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(BODY_JP, skill(f.host(), BODY).getSkillNameJapanese()); assertEquals(ICE_JP, skill(f.host(), ICE).getSkillNameJapanese());
        assertEquals(COOLING_JP, skill(f.host(), COOLING).getSkillNameJapanese());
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

    // Independent evaluation of only the approved predicates in 66B6E0/66B230/66EB40; no native game calls.
    private static void appendUnrelated(Fixture f, String name) { Waz.Skill extra = copy(skill(f.host(), "0346"), Waz.Skill.class); extra.setSkillNameJapanese(name); extra.setSkillNameEnglish(name); f.host().getSkillList().add(extra); f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.hostGroup()).setParam(f.host().getSkillList().size()); }
    private static int index(Waz waz, String name) { List<Integer> matches = new ArrayList<>(); for (int i = 0; i < waz.getSkillList().size(); i++) if (waz.getSkillList().get(i) != null && name.equals(waz.getSkillList().get(i).getSkillNameEnglish())) matches.add(i); assertEquals(1, matches.size(), "unique skill " + name); return matches.get(0); }
    private static Waz.Skill skill(Waz waz, String name) { return waz.getSkillList().get(index(waz, name)); }
    private static CEventWazaSelect reference(CEventEffect e) { return e.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3).map(u -> assertInstanceOf(CEventWazaSelect.class, u.getData())).findFirst().orElseThrow(); }
    private static byte[] binary(Waz waz, Path path) throws Exception { new BsdxBinService().generate(path.toString(), waz, CHARSET); return Files.readAllBytes(path); }
    private static String digest(Object value) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(payload(value)))); }
    private static JsonNode payload(Object value) { JsonNode n = JSON.valueToTree(value); strip(n); return n; }
    private static void strip(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset","length","slotNum","unitDescription","description","fileName","extensionName")); n.forEach(SouCoolGainReturnProtocolTest::strip); }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static void assertSourceFiles(Fixture f) throws Exception { for (var e : f.sourceFiles().entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey())); }
    private static Map<String,String> preserved(Fixture f) throws Exception { Map<String,String> m = new TreeMap<>(); m.put("raw",digest(f.raw())); m.put("mek",digest(f.context().getReboundMek())); m.put("selected",digest(f.context().getSelectedPackage())); m.put("private-plan",digest(f.context().getGrpAppendPlan())); m.put("common-plan",digest(f.context().getConvertedBundle().getCommonProjectileAppendPlan())); for (var e : f.context().getBaseline().getWazByFileName().entrySet()) if (!e.getKey().equalsIgnoreCase("sou.waz") && !e.getKey().equalsIgnoreCase(f.hostName())) m.put(e.getKey(),digest(e.getValue())); return m; }
    private static String snapshot(Fixture f) throws Exception { return digest(List.of(f.main(), f.host(), f.context().getBaseline().getWazaGroupGrp(), preserved(f))); }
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

    private record Fixture(FollowupMekaContext context, TsukuyomiRawSourceBundle raw, String hostName, int hostGroup, Waz.Skill heatGrammarDonor, Map<Path,byte[]> sourceFiles) {
        Waz main() { return context.getReboundWaz(); }
        Waz host() { return context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> hostName.equalsIgnoreCase(e.getKey())).findFirst().orElseThrow().getValue(); }
    }

    private Fixture fixture() throws Exception {
        BheBinService bhe = new BheBinService();
        Path mekPath = BHE.resolve("mek/sou/sou.mek"), mainPath = BHE.resolve("waz/sou/sou.waz");
        Map<Path, byte[]> sourceFiles = new LinkedHashMap<>();
        for (Path p : List.of(mekPath, mainPath, resolve(BHE.resolve("waz"), "tama05.waz"), resolve(DX.resolve("waz"), "Tama05.waz"), resolve(DX.resolve("waz"), "Bomb.waz")))
            sourceFiles.put(p, Files.readAllBytes(p));
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) bhe.parse(mekPath.toString(), CHARSET).getData();
        var rawMain = (com.giga.nexas.dto.bhe.waz.Waz) bhe.parse(mainPath.toString(), CHARSET).getData();
        TsukuyomiRawSourceBundle raw = loadCommonSource(bhe);
        raw.setTsukuyomiMek(rawMek); raw.getWazByFileName().put("sou.waz", rawMain);
        TsukuyomiBsdxBaselineBundle baseline = loadBaseline();
        Waz vanillaBomb = baseline.getWazByFileName().entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase("Bomb.waz")).findFirst().orElseThrow().getValue();
        Waz.Skill heatGrammarDonor = copy(vanillaBomb.getSkillList().get(23), Waz.Skill.class);
        TsukuyomiConvertedBundle prepared = new TsukuyomiConvertedBundle();
        new BheCommonProjectilePrepareStep().prepare(new TsukuyomiGraftRequest(), raw, baseline, prepared);
        var plan = prepared.getCommonProjectileAppendPlan();
        Mek mek = new BheToBsdxMekConverter().convert(rawMek);
        Waz main = new BheToBsdxWazConverter().convert(rawMain);
        TsukuyomiPackageBundle selected = new TsukuyomiPackageBundle();
        selected.setTsukuyomiMek(mek); selected.getWazByFileName().put("sou.waz", copy(main, Waz.class));
        TsukuyomiGrpAppendPlan privatePlan = new TsukuyomiGrpAppendPlan();
        int mainGroup = baseline.getWazaGroupGrp().getWazaList().size();
        privatePlan.setWazaGroupIndex(mainGroup);
        privatePlan.getSourceWazGroupIndexToTargetIndex().put(rawMek.getMekBasicInfo().getWazFileSequence(), mainGroup);
        // Declare the actual nonidentity private-SE reference boundary, without pretending this fixture delivers audio assets.
        privatePlan.getSourceSeGroupIndexToTargetIndex().put(16, 46);
        privatePlan.getSourceSeItemIndexToTargetIndexByGroup().put(16, new LinkedHashMap<>(Map.of(4, 11)));
        rebindWazaSelects(main, new BheResourceIndexResolver(plan, privatePlan), Collections.newSetFromMap(new IdentityHashMap<>()));
        new BheInfoCollectionObjectGraphRewriter().rewrite(main, "SouCoolGainReturnProtocolTest main");
        mek.getMekBasicInfo().setWazFileSequence(mainGroup);
        WazaGroupGrp.WazaGroupEntry entry = new WazaGroupGrp.WazaGroupEntry();
        entry.setExistFlag(1); entry.setWazaName("sou"); entry.setWazaCodeName("SOU"); entry.setWazaDisplayName("蒼");
        entry.setParam(main.getSkillList().size()); baseline.getWazaGroupGrp().getWazaList().add(entry);
        baseline.getWazByFileName().put("sou.waz", main);
        privatePlan.getTargetWazSkillCountByGroupIndex().put(mainGroup, main.getSkillList().size());
        FollowupGraftRequest request = new FollowupGraftRequest();
        request.setMekaCodeName("SOU"); request.setWazCodeName("SOU"); request.setWazFileName("sou.waz");
        request.setMekFileName("Sou.mek"); request.setSpriteFileName("sou.spm");
        TsukuyomiConvertedBundle currentSou = new TsukuyomiConvertedBundle();
        currentSou.setRawSourceBundle(raw); currentSou.setCommonProjectileAppendPlan(plan);
        currentSou.setPreparedBaselineBundle(baseline); currentSou.setSelectedResourceBundle(selected);
        FollowupMekaContext context = new FollowupMekaContext();
        context.setRequest(request); context.setBaseline(baseline); context.setConvertedBundle(currentSou);
        context.setSelectedPackage(selected); context.setGrpAppendPlan(privatePlan); context.setReboundMek(mek); context.setReboundWaz(main);
        // Existing repairs are isolated; Cool Gain first runs through the public Customizer in each test.
        SouSkillGlitchFixer.INSTANCE.fix(context);
        SouHumanCannonCounterFixer.fix(context);
        SouCursedBladeSingleTargetFixer.fix(context);
        SouSnowMoonSingleTargetFixer.fix(context);
        SouFlareSeekerSingleTargetFixer.fix(context);
        SouBoostProcterDashContinuationFixer.fix(context);
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        int hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        Fixture f = new Fixture(context, raw, hostName, hostGroup, heatGrammarDonor, sourceFiles);
        return f;
    }

    private static TsukuyomiRawSourceBundle loadCommonSource(BheBinService service) throws Exception {
        TsukuyomiRawSourceBundle raw = new TsukuyomiRawSourceBundle();
        raw.setWazaGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.WazaGroupGrp) service.parse(resolve(BHE.resolve("grp"), "WazaGroup.grp").toString(), CHARSET).getData());
        raw.setSpriteGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.SpriteGroupGrp) service.parse(resolve(BHE.resolve("grp"), "SpriteGroup.grp").toString(), CHARSET).getData());
        raw.setSeGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.SeGroupGrp) service.parse(resolve(BHE.resolve("grp"), "SeGroup.grp").toString(), CHARSET).getData());
        for (String name : BheCommonProjectileResources.commonProjectileWazFiles())
            raw.getCommonProjectileWazByFileName().put(name, (com.giga.nexas.dto.bhe.waz.Waz) service.parse(resolve(BHE.resolve("waz"), name).toString(), CHARSET).getData());
        for (String name : BheCommonProjectileResources.commonProjectileSpmFiles())
            raw.getCommonProjectileSpmByFileName().put(name, (com.giga.nexas.dto.bhe.spm.Spm) service.parse(resolve(BHE.resolve("spm"), name).toString(), CHARSET).getData());
        return raw;
    }

    private static TsukuyomiBsdxBaselineBundle loadBaseline() throws Exception {
        BsdxBinService service = new BsdxBinService();
        TsukuyomiBsdxBaselineBundle b = new TsukuyomiBsdxBaselineBundle();
        b.setWazaGroupGrp((WazaGroupGrp) service.parse(resolve(DX.resolve("grp"), "WazaGroup.grp").toString(), CHARSET).getData());
        b.setSpriteGroupGrp((SpriteGroupGrp) service.parse(resolve(DX.resolve("grp"), "SpriteGroup.grp").toString(), CHARSET).getData());
        b.setSeGroupGrp((SeGroupGrp) service.parse(resolve(DX.resolve("grp"), "SeGroup.grp").toString(), CHARSET).getData());
        b.setBatVoiceGrp((BatVoiceGrp) service.parse(resolve(DX.resolve("grp"), "BatVoice.grp").toString(), CHARSET).getData());
        b.setProgramMaterialGrp((ProgramMaterialGrp) service.parse(resolve(DX.resolve("grp"), "ProgramMaterial.grp").toString(), CHARSET).getData());
        b.setMapGroupGrp((MapGroupGrp) service.parse(resolve(DX.resolve("grp"), "MapGroup.grp").toString(), CHARSET).getData());
        CommonProjectileTestSupport.loadBsdxHostCommonResources(b);
        return b;
    }

    private static void rebindWazaSelects(Object node, BheResourceIndexResolver resolver, Set<Object> seen) throws Exception {
        if (node == null || node instanceof Number || node instanceof String || node instanceof Boolean || !seen.add(node)) return;
        if (node instanceof CEventSe se && se.getByteDataList() != null) {
            List<byte[]> rebound = null;
            for (int i = 0; i < se.getByteDataList().size(); i++) {
                byte[] source = se.getByteDataList().get(i);
                if (source == null || source.length < 8) continue;
                var pair = java.nio.ByteBuffer.wrap(source).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                if (pair.getInt(0) != 16 || pair.getInt(4) != 4) continue;
                var target = resolver.resolveSe(16, 4);
                byte[] independent = source.clone();
                var bytes = java.nio.ByteBuffer.wrap(independent).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                bytes.putInt(0, target.targetGroupIndex()); bytes.putInt(4, target.targetItemIndex());
                if (rebound == null) rebound = new ArrayList<>(se.getByteDataList());
                rebound.set(i, independent);
            }
            if (rebound != null) se.setByteDataList(rebound);
            return;
        }
        if (node instanceof CEventWazaSelect ref && ref.getWazFileNo() != null && ref.getWazFileNo() >= 0) {
            int group = ref.getWazFileNo();
            ref.setWazSequenceNo(resolver.resolveWazSkillIndex(group, ref.getWazSequenceNo()));
            ref.setWazFileNo(resolver.resolveWazGroupIndex(group));
            return;
        }
        if (node instanceof Collection<?> values) { for (Object value : values) rebindWazaSelects(value, resolver, seen); return; }
        if (node instanceof Map<?, ?> values) { for (Object value : values.values()) rebindWazaSelects(value, resolver, seen); return; }
        if (!node.getClass().getName().startsWith("com.giga.nexas.dto.")) return;
        for (Class<?> type = node.getClass(); type != null; type = type.getSuperclass()) for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
            field.setAccessible(true); rebindWazaSelects(field.get(node), resolver, seen);
        }
    }

    private static Path resolve(Path directory, String name) throws Exception {
        try (var paths = Files.list(directory)) {
            var matches = paths.filter(p -> p.getFileName().toString().equalsIgnoreCase(name)).toList();
            assertEquals(1, matches.size(), "one actual source file " + name);
            return matches.get(0);
        }
    }

}
