package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Synthetic config records and the prepared game's own gear table. No save files or game processes. */
class TrioDefaultGearTest {
    private static Path receipt(String stage, String key) throws IOException {
        var path = Path.of("target", "bfe-" + stage + "-builds", "latest.json");
        return Path.of(new ObjectMapper().readTree(path.toFile()).required(key).asText());
    }

    private static byte[] voiceCandidate() throws IOException {
        return TrioVoiceEligibility.apply(Files.readAllBytes(receipt("playable", "exe")));
    }

    public static void main(String[] args) throws Exception {
        var tests = new TrioDefaultGearTest();
        tests.onlyTheExpectedConfigurationReaderIsChanged();
        tests.preservesEveryNonemptyLoadoutAndUnrelatedData();
    }

    @Test
    void onlyTheExpectedConfigurationReaderIsChanged() throws IOException {
        byte[] source = voiceCandidate(), before = source.clone();
        byte[] output = TrioDefaultGear.apply(source);
        assertNotSame(source, output);
        assertArrayEquals(before, source);
        assertEquals(source.length, output.length);
        assertTrue(Arrays.equals(source, 0, 0x54100, output, 0, 0x54100));
        assertTrue(Arrays.equals(source, 0x541ad, source.length, output, 0x541ad, output.length));
        assertArrayEquals(output, TrioDefaultGear.apply(output));
        assertThrows(IOException.class, () -> TrioDefaultGear.apply(new byte[0]));
        for (byte[] bytes : new byte[][]{source, output}) {
            bytes[0x54100] ^= 1;
            assertThrows(IOException.class, () -> TrioDefaultGear.apply(bytes));
        }
    }

    @Test
    void preservesEveryNonemptyLoadoutAndUnrelatedData() throws Exception {
        byte[] source = voiceCandidate();
        byte[] output = TrioDefaultGear.apply(source);
        byte[] gear = Files.readAllBytes(receipt("trio", "assetRoot").resolve("WeaponEquip.dat"));
        assertEquals(60 + 56 * 114, gear.length);
        var builder = new ProcessBuilder("python", "-B", "-c", NATIVE_TEST).redirectErrorStream(true);
        var scratch = Files.createDirectories(Path.of("target/bfe-trio-tmp/gear")).toAbsolutePath().toString();
        builder.environment().put("TEMP", scratch);
        builder.environment().put("TMP", scratch);
        builder.environment().remove("PYTHONOPTIMIZE");
        var process = builder.start();
        try (var input = process.getOutputStream()) {
            input.write(gear);
            input.write(source);
            input.write(output);
        }
        String report = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), report);
        assertTrue(report.contains("native gear checks passed"), report);
    }

    private static final String NATIVE_TEST = """
            import sys
            payload = sys.stdin.buffer.read()
            gear, images = payload[:6444], payload[6444:]
            source, output = images[:len(images)//2], images[len(images)//2:]
            import struct,random
            import pefile
            from unicorn import Uc, UC_ARCH_X86, UC_MODE_32, UC_HOOK_CODE
            from unicorn.x86_const import *
            COUNT, SIZE, HEAD = 114, 0x10f0, 0x1080
            SP, CFG, RECORDS, EXTRA, GEAR = 0x11008000, 0x10000000, 0x10010000, 0x10090000, 0x100a0000
            STREAM, VEC, FILE = 0x100b0000, 0x100b1000, 0x10100000
            indices = [4] + [0x7c + k*0xd0 for k in range(20)]
            trio = [65, 76, 77]
            blank = bytes([255]) * 56

            def defaults(table, actor):
                return table[60+actor*56:60+(actor+1)*56]

            def runner(image, gear):
                pe = pefile.PE(data=bytes(image), fast_load=True)
                u = Uc(UC_ARCH_X86, UC_MODE_32)
                u.mem_map(0x400000, 0x900000)
                for section in pe.sections:
                    u.mem_write(0x400000 + section.VirtualAddress, section.get_data())
                u.mem_map(CFG, 0x200000)
                u.mem_map(SP-0x8000, 0x10000)
                def put(addr,value):
                    u.mem_write(addr,struct.pack('<I', value & 0xffffffff))
                def get(addr):
                    return struct.unpack('<I', u.mem_read(addr,4))[0]
                def run(start, end, index=0):
                    u.reg_write(UC_X86_REG_EFLAGS, 0x202)
                    u.reg_write(UC_X86_REG_ECX, 0)
                    u.reg_write(UC_X86_REG_EBX, index)
                    u.reg_write(UC_X86_REG_EBP, 0)
                    u.reg_write(UC_X86_REG_EDI, STREAM)
                    u.reg_write(UC_X86_REG_ESI, CFG)
                    u.reg_write(UC_X86_REG_ESP, SP)
                    try:
                        u.ctl_remove_cache(0x454c90,0x454e52)
                        u.emu_start(start, end, count=5000000)
                    except Exception as e:
                        raise RuntimeError(hex(u.reg_read(UC_X86_REG_EIP))) from e
                    assert u.reg_read(UC_X86_REG_EIP) == end
                    assert u.reg_read(UC_X86_REG_ESP) == SP
                    assert u.reg_read(UC_X86_REG_ESI) == CFG
                put(CFG+0x52ac, RECORDS)
                put(CFG+0x52b0, RECORDS + SIZE*COUNT)
                u.mem_write(GEAR, bytes(gear[60:]))
                put(SP+0x54, GEAR)
                put(SP+0x58, GEAR+56*COUNT)
                # Only skip formatting a localized label via the Windows CRT. The actual
                # equipment loops and the load stream, copies and record checks run natively.
                def skip_label(cpu, address, size, state):
                    cpu.reg_write(UC_X86_REG_EIP, 0x45549b)
                u.hook_add(UC_HOOK_CODE, skip_label, begin=0x455496, end=0x455496)
                run(0x45538c, 0x455599)
                for i in range(COUNT):
                    for a in indices:
                        assert u.mem_read(RECORDS+i*SIZE+a,56) == defaults(gear, i), (i,hex(a))
                    for j in range(2):
                        a=RECORDS+i*SIZE+HEAD+0x18*j
                        put(a+12, EXTRA+64*i+32*j)
                        put(a+16, EXTRA+64*i+32*j+32)
                fresh = bytes(u.mem_read(RECORDS,SIZE*COUNT))
                put(STREAM+0x34, VEC)
                put(STREAM+0x58,4)
                put(VEC,VEC+0x100)
                put(VEC+0x100,VEC)
                put(VEC+12,FILE)
                def read(data, slot=None, end=None):
                    if slot is None:
                        u.mem_write(RECORDS, fresh)
                    else:
                        u.mem_write(RECORDS+slot*SIZE, fresh[slot*SIZE:(slot+1)*SIZE])
                    u.mem_write(FILE,bytes(data))
                    put(STREAM+0x40,0)
                    put(STREAM+0x50,len(data))
                    put(VEC+16, FILE+len(data))
                    if slot is not None:
                        put(SP+0x18, slot*SIZE)
                        run(0x454cd0, end or 0x454e13, slot)
                        assert u.reg_read(UC_X86_REG_EBX)==slot
                        assert u.reg_read(UC_X86_REG_EDI)==STREAM
                        return bytes(u.mem_read(RECORDS+slot*SIZE,SIZE)),get(STREAM+0x40)
                    run(0x454c9e, 0x454e41)
                    assert u.reg_read(UC_X86_REG_EBX)==COUNT
                    assert u.reg_read(UC_X86_REG_EDI)==STREAM
                    assert get(STREAM+0x40)==len(data)
                    assert u.mem_read(FILE,len(data))==data
                    return bytes(u.mem_read(RECORDS,SIZE*COUNT)),bytes(u.mem_read(EXTRA,64*COUNT))
                return fresh,read

            assert len(gear)==60+56*COUNT
            initial, original = runner(source, gear)
            fresh, migrated = runner(output, gear)
            assert fresh == initial
            rand = random.Random(65904)
            record = bytearray(rand.randbytes(HEAD))
            for offset in indices:
                record[offset:offset+56] = blank
            record.extend(struct.pack('<I',32))
            record.extend(rand.randbytes(64))
            all_rows = bytes(record)*COUNT
            before, extras = original(all_rows)
            after, extras2 = migrated(all_rows)
            expected = bytearray(before)
            for i in trio:
                assert defaults(gear, i) != blank
                expected[i*SIZE+4:i*SIZE+60] = defaults(gear, i)
            assert after==expected and extras==extras2
            assert extras==bytes(record[-64:])*COUNT

            # One nonempty cell anywhere in the current gear or any preset must protect
            # the whole saved record. Weapon index zero counts as equipped.
            for i in trio:
                for offset in indices:
                    for slot in range(14):
                        custom = bytearray(record)
                        struct.pack_into('<i',custom,offset+slot*4,0)
                        loaded,cursor = migrated(custom,i)
                        assert cursor==len(custom)
                        assert loaded[:HEAD]==custom[:HEAD], (i,offset,slot)
                        assert loaded[HEAD:]==fresh[i*SIZE+HEAD:(i+1)*SIZE]
                # Adjacent lengths are part of the stream, and oversized payloads must
                # still take the native failure branch. Truncated input must not migrate.
                invalid = bytearray(record)
                struct.pack_into('<I',invalid,HEAD,34)
                assert original(invalid,i,0x454989)[1]==migrated(invalid,i,0x454989)[1]==HEAD+4
                partial = record[:HEAD-8]
                assert original(partial,i,0x454d0d)==migrated(partial,i,0x454d58)

            # The source is the actual initialization table, not a hardcoded loadout.
            alternate = bytearray(gear)
            for i in trio:
                a = 60+i*56
                alternate[a:a+56] = gear[a+4:a+56]+gear[a:a+4]
            fresh, other = runner(output, alternate)
            for i in trio:
                assert other(record, i)[0][4:60] == defaults(alternate, i)
            print('native gear checks passed')
            """;
}
