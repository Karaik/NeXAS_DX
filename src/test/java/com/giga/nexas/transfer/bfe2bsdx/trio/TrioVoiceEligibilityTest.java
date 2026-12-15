package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Run after Tooru's build. The emulator receives the two images on stdin, never as EXE files. */
class TrioVoiceEligibilityTest {
    public static void main(String[] args) throws Exception {
        var tests = new TrioVoiceEligibilityTest();
        tests.changesOnlyTheDispatchAndUnusedPadding();
        tests.rejectsUnexpectedBuildsAndPartialChanges();
        tests.onlyTheTrioGainsNativeVoiceEligibility();
    }

    private static byte[] tooru() throws IOException {
        var receipt = new ObjectMapper().readTree(Path.of("target/bfe-playable-builds/latest.json").toFile());
        return Files.readAllBytes(Path.of(receipt.required("exe").asText()));
    }

    @Test
    void changesOnlyTheDispatchAndUnusedPadding() throws IOException {
        byte[] source = tooru(), before = source.clone();
        byte[] patched = TrioVoiceEligibility.apply(source);
        assertNotSame(source, patched);
        assertArrayEquals(before, source);
        assertEquals(source.length, patched.length);
        assertArrayEquals(patched, TrioVoiceEligibility.apply(patched));
        assertFalse(Arrays.equals(source, patched));
        for (int[] range : new int[][]{{0, 0x3D9352}, {0x3D9360, 0x3D93E4},
                {0x3D93F0, 0x3D93F8}, {0x3D9400, source.length}}) {
            assertTrue(Arrays.equals(source, range[0], range[1], patched, range[0], range[1]));
        }
    }

    @Test
    void rejectsUnexpectedBuildsAndPartialChanges() throws IOException {
        byte[] source = tooru(), patched = TrioVoiceEligibility.apply(source);
        for (int offset : new int[]{0x208, 0x20C07A, 0x20C1A8, 0x3D9352, 0x3D9360, 0x3D93E4, 0x3D93F0, 0x3D93F8}) {
            for (byte[] bytes : new byte[][]{source, patched}) {
                byte[] broken = bytes.clone();
                broken[offset] ^= 1;
                assertThrows(IllegalArgumentException.class, () -> TrioVoiceEligibility.apply(broken));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> TrioVoiceEligibility.apply(new byte[0]));
    }

    @Test
    void onlyTheTrioGainsNativeVoiceEligibility() throws Exception {
        byte[] source = tooru(), patched = TrioVoiceEligibility.apply(source);
        var builder = new ProcessBuilder("python", "-B", "-c", NATIVE_TEST).redirectErrorStream(true);
        String temp = Files.createDirectories(Path.of("target/bfe-trio-tmp/eligibility")).toAbsolutePath().toString();
        builder.environment().put("TEMP", temp);
        builder.environment().put("TMP", temp);
        builder.environment().remove("PYTHONOPTIMIZE");
        var process = builder.start();
        try (var input = process.getOutputStream()) {
            input.write(source);
            input.write(patched);
        }
        String result = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), result);
        assertTrue(result.contains("native voice checks passed"), result);
        assertArrayEquals(source, tooru());
    }

    // Exercise the real table-driven caller and 60CC20 using the local x86 game image.
    // No OS audio calls are made. Both the return value and pending voice queue are checked.
    private static final String NATIVE_TEST = """
            import struct, sys
            data = sys.stdin.buffer.read()
            import pefile
            from unicorn import Uc, UC_ARCH_X86, UC_MODE_32, UC_HOOK_CODE
            from unicorn.x86_const import *
            ACTOR, UNIT, RES, VOICES, PENDING, SCENE, BUSY, PREF, MODE, SPECIAL = [
                0x10000000 + i * 0x10000 for i in range(10)]
            SP, STOP = 0x20008000, 0x401000
            SAVED = {UC_X86_REG_EBX: 0x11223344, UC_X86_REG_ESI: 0x55667788,
                     UC_X86_REG_EDI: 0x10203040, UC_X86_REG_EBP: 0x50607080}

            def runner(image):
                pe = pefile.PE(data=image, fast_load=True)
                u = Uc(UC_ARCH_X86, UC_MODE_32)
                u.mem_map(0x400000, 0x900000)
                for section in pe.sections:
                    u.mem_write(0x400000 + section.VirtualAddress, section.get_data())
                u.mem_map(ACTOR, 0x100000)
                u.mem_map(0x20000000, 0x10000)
                def put(addr, value):
                    u.mem_write(addr, struct.pack('<I', value & 0xffffffff))
                put(ACTOR + 0x158, UNIT)
                put(UNIT + 0x7c, SPECIAL)
                put(RES + 0xd8, VOICES)
                put(ACTOR + 0x1558, PENDING)
                put(0x86cfb8, SCENE)
                put(0xcb6be0 + 0x0c, PREF)
                put(0xcb6be0 + 0x10, PREF + 22 * 68)
                put(0xcb6b68 + 0x0c, MODE)
                put(0xcb6b68 + 0x10, MODE + 4)
                for row in range(22):
                    put(PREF + row * 68 + 0x20, -1)
                trace = []
                def observe(uc, addr, size, state):
                    if addr in (0x60cc20, 0x4c4300, 0x44fa30, 0x65b450):
                        trace.append(addr)
                u.hook_add(UC_HOOK_CODE, observe)
                def run(i, group=42, busy=False, enabled=True, choice=0, resource=True,
                        blocked=False, special=False):
                    trace.clear()
                    put(ACTOR + 0x1834, RES if resource else 0)
                    put(ACTOR + 0x18a4, i)
                    put(UNIT + 0x2c, i)
                    put(ACTOR + 0x1970, choice)
                    put(VOICES + 0x48, group)
                    put(0x86cd58, 6 if enabled else 0)
                    put(SCENE + 0x1e0, BUSY if busy else 0)
                    put(PREF + 2 * 68 + 0x20, 0 if blocked else -1)
                    put(SPECIAL + 0x154, int(special))
                    put(SPECIAL + 0x15c, int(special))
                    u.mem_write(PENDING, bytes([255]) * 24)
                    u.mem_write(SP, struct.pack('<8I', STOP, 5, 0, 10, 0, 0, 0, 0))
                    for register, value in SAVED.items():
                        u.reg_write(register, value)
                    u.reg_write(UC_X86_REG_ECX, ACTOR)
                    u.reg_write(UC_X86_REG_ESP, SP)
                    u.reg_write(UC_X86_REG_EFLAGS, 0x202)
                    u.emu_start(0x60cec0, STOP, count=500)
                    assert u.reg_read(UC_X86_REG_EIP) == STOP
                    assert u.reg_read(UC_X86_REG_ESP) == SP + 32
                    assert all(u.reg_read(r) == v for r, v in SAVED.items())
                    assert trace.count(0x60cc20) == 1
                    result = u.reg_read(UC_X86_REG_EAX)
                    pending = struct.unpack('<6i', u.mem_read(PENDING, 24))
                    if result:
                        assert result == PENDING and pending[:5] == (5, 1, 10, 0, 0), (i, pending)
                    else:
                        assert pending == (-1,) * 6
                    return bool(result), tuple(trace)
                return run

            old, new = runner(data[:len(data)//2]), runner(data[len(data)//2:])
            changed = []
            for i in [*range(-1, 257), 0x141, 0x14c, 0x14d, 0x10041, 0x80000041, 0x8000004c, 0x7fffffff]:
                a, b = old(i), new(i)
                if a != b:
                    assert not a[0] and b == (True, (0x60cc20, 0x4c4300)), (i, a, b)
                    changed.append(i)
                if i == 10 or 103 <= i <= 126:
                    assert a == b == (True, (0x60cc20, 0x4c4300))
            assert changed == [65, 76, 77], changed
            for i in [10, 65, 76, 77, *range(103, 127)]:
                assert new(i, busy=True) == (False, (0x60cc20, 0x4c4300))
                for bad in (dict(group=-1), dict(choice=-1), dict(enabled=False), dict(resource=False)):
                    assert new(i, **bad) == (False, (0x60cc20,)), (i, bad)
            assert old(4, blocked=True) == new(4, blocked=True) and not new(4, blocked=True)[0]
            assert old(26, special=True) == new(26, special=True) and not new(26, special=True)[0]
            print('native voice checks passed')
            """;
}
