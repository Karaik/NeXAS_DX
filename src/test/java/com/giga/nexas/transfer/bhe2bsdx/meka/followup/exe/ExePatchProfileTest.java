package com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ExePatchProfileTest {

    private final PatchBytesVerifier verifier = new PatchBytesVerifier();

    @Test
    @DisplayName("验证 ExePatchProfile 的所有位点匹配实际 BaldrSky.exe 基线")
    void testExePatchProfileSitesMatchBaselineExe() throws Exception {
        Path exePath = Paths.get("src/main/resources/ida-reverse/BaldrSky.exe");
        assertTrue(Files.exists(exePath), "BaldrSky.exe baseline must exist");

        byte[] exeBytes = Files.readAllBytes(exePath);
        ExePatchProfile profile = ExePatchProfile.forCapacities(104, 104);

        assertNotNull(profile.getSites());
        assertFalse(profile.getSites().isEmpty());

        for (ExePatchSite site : profile.getSites()) {
            verifier.verifySiteInRange(exeBytes, site);
            boolean matchExpected = verifier.matches(exeBytes, site.getOffset(), site.getExpectedBytes());
            boolean matchTarget = verifier.matches(exeBytes, site.getOffset(), site.getTargetBytes());

            assertTrue(
                    matchExpected || matchTarget,
                    String.format("Patch site 0x%06X (%s) failed to match expected or target bytes", site.getOffset(), site.getLabel())
            );
        }
    }

    @Test
    @DisplayName("扩展机体容量时保留153格玩家武装及原生范围检查")
    void mekaCapacityExpansionPreservesWeaponBankAndNativeBoundsChecks() throws Exception {
        ExePatchProfile profile = ExePatchProfile.forCapacities(104, 104);
        byte[] original = Files.readAllBytes(Path.of("src/main/resources/ida-reverse/BaldrSky.exe"));
        byte[] expanded = original.clone();
        for (ExePatchSite site : profile.getSites()) {
            verifier.verifySiteInRange(expanded, site);
            assertTrue(verifier.matches(expanded, site.getOffset(), site.getExpectedBytes())
                    || verifier.matches(expanded, site.getOffset(), site.getTargetBytes()));
            System.arraycopy(site.getTargetBytes(), 0, expanded, site.getOffset(), site.getTargetBytes().length);
        }
        assertFalse(Arrays.equals(original, expanded), "The real meka-capacity profile must perform its edits");
        // These are native weapon-bank/lookup sites from the retired 512-weapon patch,
        // independent of the dynamically sized meka table. Keep their original code.
        for (int offset : new int[]{0x056CBB, 0x056F51, 0x056FD1, 0x05BC09, 0x057081,
                0x0570E1, 0x053DF1, 0x055129, 0x0559D1, 0x052AF0, 0x215D6B}) {
            assertArrayEquals(Arrays.copyOfRange(original, offset, offset + 8),
                    Arrays.copyOfRange(expanded, offset, offset + 8),
                    String.format("Preserve native weapon capacity/range check at 0x%06X", offset));
        }
    }

    @Test
    @DisplayName("原生无声NPC的表驱动固定语音请求保留门禁，同时允许合法direct路径")
    void tableDrivenVoiceRequestsPreserveNativeRejectionForVoicelessNpc() throws Exception {
        runNativeVoiceCases(NATIVE_VOICE_GATE_CASES, "native voice gate cases passed");
    }

    @Test
    @DisplayName("有声导入角色保留auto语音资格且不绕过无声、场景、旧角色偏好与ID边界")
    void importedBattleVoiceEligibilityPreservesNativeSafetyAndLegacyContracts() throws Exception {
        runNativeVoiceCases(NATIVE_VOICE_GATE_CASES + NATIVE_IMPORTED_VOICE_CASES,
                "native imported voice eligibility cases passed");
    }

    @Test
    void saveTitleStopsBeforeAnIncompleteDoubleByteGlyph() throws Exception {
        byte[] image = Files.readAllBytes(Path.of("src/main/resources/ida-reverse/BaldrSky.exe"));
        for (ExePatchSite site : ExePatchProfile.forCapacities(104, 104).getSites()) {
            verifier.verifySiteInRange(image, site);
            System.arraycopy(site.getTargetBytes(), 0, image, site.getOffset(), site.getTargetBytes().length);
        }
        // Exercise the game's own two-byte formatting decision with a full glyph and a legacy save title.
        String decision = HexFormat.of().formatHex(Arrays.copyOfRange(image, 0x53666, 0x5367f));
        String check = """
                import sys, struct
                from unicorn import Uc, UC_ARCH_X86, UC_MODE_32, UC_HOOK_CODE
                from unicorn.x86_const import UC_X86_REG_EBX, UC_X86_REG_ESI, UC_X86_REG_ESP
                def would_copy(text, pos, used, limit):
                    uc = Uc(UC_ARCH_X86, UC_MODE_32)
                    uc.mem_map(0x454000, 0x1000)
                    uc.mem_map(0x10000, 0x2000)
                    uc.mem_write(0x454266, bytes.fromhex(sys.argv[1]))
                    uc.reg_write(UC_X86_REG_EBX, 0x10000)
                    uc.reg_write(UC_X86_REG_ESI, pos)
                    uc.reg_write(UC_X86_REG_ESP, 0x11000)
                    uc.mem_write(0x10014, struct.pack('<I', len(text)))
                    uc.mem_write(0x11014, struct.pack('<I', used))
                    uc.mem_write(0x11048, struct.pack('<I', limit))
                    branches = []
                    def reached(machine, address, size, _):
                        if address in (0x45427f, 0x454375):
                            branches.append(address == 0x45427f)
                            machine.emu_stop()
                    uc.hook_add(UC_HOOK_CODE, reached)
                    uc.emu_start(0x454266, 0x454376, count=20)
                    assert len(branches) == 1
                    return branches[0]
                normal = 'A空'.encode('cp932')
                assert would_copy(normal, 1, 1, 3), 'complete Japanese glyph fits'
                assert not would_copy(normal, 1, 1, 2), 'original display width still applies'
                old = '『克里斯』 结束'.encode('cp936')
                assert not would_copy(old, len(old) - 1, 14, 80), 'incomplete last glyph must stop formatting'
                """;
        ProcessBuilder builder = new ProcessBuilder(System.getProperty("bhe.nativeTestPython", "python"),
                "-B", "-c", check, decision).redirectErrorStream(true);
        Path tmp = Files.createDirectories(Path.of("target/bhe-tmp").toAbsolutePath());
        for (String key : new String[]{"TEMP", "TMP", "TMPDIR"}) builder.environment().put(key, tmp.toString());
        Process process = builder.start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
            fail("Save title regression timed out");
        }
        assertEquals(0, process.exitValue(), new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    private void runNativeVoiceCases(String script, String successMarker) throws Exception {
        Path original = Path.of("src/main/resources/ida-reverse/BaldrSky.exe").toAbsolutePath();
        Path npc = Path.of("src/main/resources/game/bsdx/mek/Zako021a.mek").toAbsolutePath();
        Path sou = Path.of("src/main/resources/game/bhe/mek/sou.mek").toAbsolutePath();
        byte[] before = Files.readAllBytes(original);
        assertEquals("713cf605360a55a863f87bfbdea5453aaeeb2a33983ad4a005c9297e3a86e757",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(before)));
        var profiles = java.util.List.of(
                ExePatchProfile.forCapacities(104, 104).getSites().stream()
                        .map(site -> site.getOffset() + ":" + HexFormat.of().formatHex(site.getExpectedBytes())
                                + ":" + HexFormat.of().formatHex(site.getTargetBytes())).collect(Collectors.joining(",")),
                com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.exe.ExePatchProfile.forCapacities(104, 104).getSites().stream()
                        .map(site -> site.getOffset() + ":" + HexFormat.of().formatHex(site.getExpectedBytes())
                                + ":" + HexFormat.of().formatHex(site.getTargetBytes())).collect(Collectors.joining(",")),
                com.giga.nexas.transfer.jinki2bsdx.v2.exe.ExePatchProfile.defaultAkaoCompatibilityProfile().getSites().stream()
                        .map(site -> site.getOffset() + ":" + HexFormat.of().formatHex(site.getExpectedBytes())
                                + ":" + HexFormat.of().formatHex(site.getTargetBytes())).collect(Collectors.joining(",")));
        for (String sites : profiles) {
            ProcessBuilder builder = new ProcessBuilder(System.getProperty("bhe.nativeTestPython", "python"),
                    "-B", "-c", script, original.toString(), npc.toString(), sites, sou.toString());
            builder.redirectErrorStream(true);
            Path temporary = Files.createDirectories(Path.of("target/bhe-tmp").toAbsolutePath());
            for (String key : new String[]{"TEMP", "TMP", "TMPDIR"}) builder.environment().put(key, temporary.toString());
            builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
            Process process = builder.start();
            boolean exited = process.waitFor(30, TimeUnit.SECONDS);
            if (!exited) process.destroyForcibly().waitFor();
            String result = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertArrayEquals(before, Files.readAllBytes(original), "The original EXE remains read-only");
            assertTrue(exited, "Native voice gate cases timed out: " + result);
            assertEquals(0, process.exitValue(), result);
            assertTrue(result.contains(successMarker), result);
        }
    }

    // Apply the real profile in memory and execute the original thiscall bodies, including 60CC20.
    // No EXE copy, audio API replacement or game process is needed for these queue-level cases.
    private static final String NATIVE_VOICE_GATE_CASES = """
            import hashlib, pathlib, struct, sys
            import pefile
            from unicorn import Uc, UC_ARCH_X86, UC_MODE_32, UC_HOOK_CODE
            from unicorn.x86_const import *

            source = pathlib.Path(sys.argv[1]).read_bytes()
            assert hashlib.sha256(source).hexdigest() == '713cf605360a55a863f87bfbdea5453aaeeb2a33983ad4a005c9297e3a86e757'
            npc = pathlib.Path(sys.argv[2]).read_bytes()
            sections = struct.unpack_from('<6I', npc)
            voice = npc[sections[4]:sections[5]]
            assert len(voice) == 12 and struct.unpack('<3i', voice) == (-1, 0, 0), 'Use the real voiceless NPC shape'
            def apply_sites(image):
                result = bytearray(image)
                for encoded in sys.argv[3].split(','):
                    offset, expected, target = encoded.split(':')
                    offset = int(offset)
                    expected, target = bytes.fromhex(expected), bytes.fromhex(target)
                    assert result[offset:offset+len(expected)] in (expected, target), hex(offset)
                    result[offset:offset+len(target)] = target
                return result
            patched = apply_sites(source)

            ACTOR, UNIT, RESOURCE, VOICES, PENDING = [0x10000000 + i*0x10000 for i in range(5)]
            SCENE, BUSY, PREFERENCES, PREF_VALUES = [0x10050000 + i*0x10000 for i in range(4)]
            SP, STOP = 0x20008000, 0x401000
            def run(image, entry, arguments, *, meka=27, default_group=None, choice=0, mode=6,
                    busy=False, pref_blocked=False, resource_present=True):
                pe = pefile.PE(data=bytes(image), fast_load=True)
                assert pe.FILE_HEADER.Machine == 0x14c and pe.OPTIONAL_HEADER.ImageBase == 0x400000
                u = Uc(UC_ARCH_X86, UC_MODE_32)
                u.mem_map(0x400000, 0x900000)
                for section in pe.sections:
                    u.mem_write(0x400000+section.VirtualAddress, section.get_data())
                u.mem_map(0x10000000, 0x100000)
                u.mem_map(0x20000000, 0x10000)
                def put(address, value): u.mem_write(address, struct.pack('<I', value & 0xffffffff))
                put(ACTOR+0x158c, 0)
                put(ACTOR+0x158, UNIT)
                put(UNIT+0x2c, meka)
                put(UNIT+0x80, 0)  # No current sound object: no external audio API can be reached.
                put(ACTOR+0x1834, RESOURCE if resource_present else 0)
                put(RESOURCE+0xd8, VOICES)
                put(VOICES+0x48, struct.unpack_from('<i', voice)[0] if default_group is None else default_group)
                put(ACTOR+0x18a4, meka)  # This field is the actual Meka ID, not an action state.
                put(ACTOR+0x1970, choice)
                put(0x86cd58, mode)
                put(0x86cfb8, SCENE)
                put(SCENE+0x1e0, BUSY if busy else 0)
                put(BUSY+0x158, 0)
                # Execute the original 44FA30/65B450 preference lookups for old Meka 4.
                put(0xcb6be0+0x0c, PREFERENCES)
                put(0xcb6be0+0x10, PREFERENCES+22*68)
                for row in range(22): put(PREFERENCES+row*68+0x20, -1)
                if pref_blocked: put(PREFERENCES+2*68+0x20, 0)
                put(0xcb6b68+0x0c, PREF_VALUES)
                put(0xcb6b68+0x10, PREF_VALUES+4)
                put(PREF_VALUES, 0)
                put(ACTOR+0x1558, PENDING)
                u.mem_write(PENDING, b'\\xff'*24)
                put(SP, STOP)
                for index, value in enumerate(arguments): put(SP+4*(index+1), value)
                saved = {UC_X86_REG_EBX:0x10203040, UC_X86_REG_ESI:0x20304050,
                         UC_X86_REG_EDI:0x30405060, UC_X86_REG_EBP:0x40506070}
                for register, value in saved.items(): u.reg_write(register, value)
                u.reg_write(UC_X86_REG_ECX, ACTOR)
                u.reg_write(UC_X86_REG_ESP, SP)
                u.reg_write(UC_X86_REG_EFLAGS, 0x202)
                gate_entries, gate_returns = [], []
                observed = {'scene':0, 'preferences':0, 'helper':0}
                def observe(uc, address, size, _):
                    if address == 0x60cc20: gate_entries.append(address)
                    elif address in (0x60cc5b, 0x60cd72, 0x60cd79): gate_returns.append(uc.reg_read(UC_X86_REG_EAX) & 255)
                    elif address == 0x4c4300: observed['scene'] += 1
                    elif address in (0x44fa30, 0x65b450): observed['preferences'] += 1
                    elif address == 0x7d9fe4: observed['helper'] += 1
                u.hook_add(UC_HOOK_CODE, observe)
                u.emu_start(entry, STOP, count=500)
                assert u.reg_read(UC_X86_REG_EIP) == STOP, 'The native caller must really return'
                assert u.reg_read(UC_X86_REG_ESP) == SP+4+4*len(arguments), 'Native thiscall argument cleanup'
                assert all(u.reg_read(register) == value for register, value in saved.items()), 'Native nonvolatile registers'
                assert gate_entries == [0x60cc20] and len(gate_returns) == 1, 'Execute the real 60CC20, without a fake return'
                if default_group is None: assert gate_returns == [0], 'The actual empty NPC table must be rejected'
                run.gate, run.observed = gate_returns[0], observed
                return struct.unpack('<6i', u.mem_read(PENDING, 24)), u.reg_read(UC_X86_REG_EAX)

            fixed_request = [5, 0, 10, 0, 3, 0, 0]  # Table row10/category0/fixed ordinal3, using the original queue ABI.
            baseline, result = run(source, 0x60cec0, fixed_request)
            assert baseline == (-1,)*6 and result == 0, 'The original game rejects this empty-table request'
            direct, result = run(patched, 0x60cdf0, [0, 0, 7, 0, 0, 0])
            assert direct[:5] == (0, 1, 7, -1, 0) and direct[5] & 255 == 0 and result == PENDING, 'Keep the valid direct/global AT route available'
            guarded, result = run(patched, 0x60cec0, fixed_request)
            assert guarded == (-1,)*6 and result == 0, 'Voiceless NPC entered pending via table-driven fixed ordinal despite native gate AL=0: '+str(guarded)
            assert pathlib.Path(sys.argv[1]).read_bytes() == source, 'The baseline EXE must not be changed'
            print('native voice gate cases passed')
            """;

    private static final String NATIVE_IMPORTED_VOICE_CASES = """

            # Read the permanent original Sou source, not a disposable target build.
            sou = pathlib.Path(sys.argv[4]).read_bytes()
            sou_sections = struct.unpack_from('<6I', sou)
            sou_voice = sou[sou_sections[4]:sou_sections[5]]
            position = 0
            def integer():
                global position
                result = struct.unpack_from('<i', sou_voice, position)[0]
                position += 4
                return result
            def skip_string():
                global position
                position = sou_voice.index(0, position)+1
            source_default = integer()
            for _ in range(integer()): skip_string(); skip_string()
            categories = integer()
            assert categories > 0, 'Real Sou voice categories are required for the gate fixture'
            for _ in range(categories): skip_string(); skip_string()
            sou_rows = []
            while position < len(sou_voice):
                row = []
                for _ in range(categories): row.append([tuple(integer() for _ in range(3)) for _ in range(integer())])
                sou_rows.append(row)
            assert source_default >= 0 and position == len(sou_voice), 'Consume the complete real Sou voice block'
            assert len(sou_rows) > 10 and sou_rows[10] and sou_rows[10][0], 'Real Sou row10/category0 must contain usable fixed ordinals'

            # A second application and a historical globally bypassed table gate converge to the same safe bytes.
            assert apply_sites(patched) == patched, 'The three factory profiles must be byte-idempotent'
            historical = bytearray(source)
            historical[0x20c1fd:0x20c201] = bytes.fromhex('9090eb06')
            historical[0x20c2cd:0x20c2d1] = bytes.fromhex('9090eb06')
            repaired = apply_sites(historical)
            assert repaired == patched and apply_sites(repaired) == repaired, 'Repair the old NOP/JMP table gate idempotently'
            assert patched[0x20c2cd:0x20c2d1] == bytes.fromhex('84c07506'), 'Keep the native table-driven caller gate'
            assert patched[0x3d9360:0x3d93e2] == source[0x3d9360:0x3d93e2], 'Do not borrow the existing 130-byte Cool Gain cave'
            for offset in (0x056cbb,0x056f51,0x056fd1,0x05bc09,0x057081,0x0570e1,0x053df1,0x055129,0x0559d1,0x052af0,0x215d6b):
                assert patched[offset:offset+8] == source[offset:offset+8], 'Preserve native weapon-bank checks: '+hex(offset)

            def require_rejected(image, label, **settings):
                queued, result = run(image, 0x60cec0, fixed_request, **settings)
                assert run.gate == 0 and queued == (-1,)*6 and result == 0, label+': '+str((run.gate,queued,result))

            # Old voiced Meka 4 still follows its real scene and CB6BE0 preference path, without API stubs.
            for image in (source, patched):
                queued, result = run(image, 0x60cec0, fixed_request, meka=4, default_group=2)
                assert run.gate == 1 and queued[:5] == (5,1,10,0,3) and result == PENDING, 'Keep valid legacy voiced Meka 4'
                assert run.observed['scene'] == 1 and run.observed['preferences'] > 0, 'Keep original legacy lookups'
                require_rejected(image, 'Legacy scene voice remains busy', meka=4, default_group=2, busy=True)
                require_rejected(image, 'Legacy CB preference remains disabled', meka=4, default_group=2, pref_blocked=True)

            # This is the current regression: the original ID switch rejects a legitimate appended Sou.
            require_rejected(source, 'Original switch has no imported Meka branch', meka=113, default_group=40)
            imported_request = [5,0,10,0,0,0,0]
            for meka in (113, 103, 126):
                queued, result = run(patched, 0x60cec0, imported_request, meka=meka, default_group=40, pref_blocked=True)
                assert run.gate == 1 and queued[:5] == (5,1,10,0,0) and result == PENDING, 'Audited imported Meka '+str(meka)+' lost auto voice: '+str((run.gate,queued,result))
                assert run.observed == {'scene':1,'preferences':0,'helper':1}, 'Use the real scene gate, without borrowing any old actor preference'
                for ordinal in range(len(sou_rows[10][0])):
                    request = [5,0,10,0,ordinal,0,0]
                    queued, result = run(patched, 0x60cec0, request, meka=meka, default_group=40)
                    assert run.gate == 1 and queued[:5] == (5,1,10,0,ordinal) and result == PENDING, 'Keep each real fixed Sou combo-end ordinal'

            for meka in (27, 29, 102, 127, -1):
                require_rejected(patched, 'Do not broaden the audited imported ID range', meka=meka, default_group=40)
            for settings in ({'default_group':-1}, {'default_group':40,'choice':-1},
                             {'default_group':40,'mode':0}, {'default_group':40,'resource_present':False}):
                require_rejected(patched, 'Keep the native early rejection', meka=113, **settings)
                assert run.observed['helper'] == 0, 'The imported helper must not run before native resource/voice/choice/mode checks'
            require_rejected(patched, 'Imported scene voice remains busy', meka=113, default_group=40, busy=True)
            assert run.observed['scene'] == 1 and run.observed['preferences'] == 0
            assert pathlib.Path(sys.argv[1]).read_bytes() == source, 'The baseline source remains read-only'
            print('native imported voice eligibility cases passed')
            """;
}
