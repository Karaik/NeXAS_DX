package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class SecondCompatibilityTest {
    private static Path trio(String key) throws IOException {
        var json = new ObjectMapper().readTree(Path.of("target/bfe-trio-builds/latest.json").toFile());
        return Path.of(json.required(key).asText());
    }

    public static void main(String[] args) throws Exception {
        var test = new SecondCompatibilityTest();
        test.onlyPatchesTheKnownTrioReaderAndVoiceGate();
        test.executesVoiceAndLegacyConfigurationPathsInMemory();
    }

    @Test
    void onlyPatchesTheKnownTrioReaderAndVoiceGate() throws Exception {
        byte[] source = Files.readAllBytes(trio("exe")), before = source.clone();
        byte[] second = SecondCompatibility.apply(source);
        assertNotSame(source, second);
        assertArrayEquals(before, source);
        assertEquals(source.length, second.length);
        assertEquals("4f5832e6bd5b950c60538130cdf410c513b879fa5b77464a982bb1ffd27e1e3f",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(second)));
        assertArrayEquals(second, SecondCompatibility.apply(second));
        assertThrows(IOException.class, () -> SecondCompatibility.apply(new byte[0]));
        int end = 0;
        for (int[] range : new int[][]{{0x54118, 0x541AD}, {0x541B9, 0x541F0}, {0x20C07A, 0x20C080},
                {0x3D9352, 0x3D9360}, {0x3D93E2, 0x3D93F0}, {0x3D93F8, 0x3D9400}}) {
            assertTrue(Arrays.equals(source, end, range[0], second, end, range[0]));
            end = range[1];
            for (byte[] bytes : new byte[][]{source, second}) {
                byte[] broken = bytes.clone();
                broken[range[0]] ^= 1;
                assertThrows(IOException.class, () -> SecondCompatibility.apply(broken));
            }
        }
        assertTrue(Arrays.equals(source, end, source.length, second, end, second.length));
    }

    @Test
    void executesVoiceAndLegacyConfigurationPathsInMemory() throws Exception {
        byte[] source = Files.readAllBytes(trio("exe"));
        byte[] gear = Files.readAllBytes(trio("assetRoot").resolve("WeaponEquip.dat"));
        checkReader(source, SecondCompatibility.apply(source), gear, Path.of("target/bfe-second-tmp/slots"),
                SECOND_CASES);
    }

    // Both batches exercise the same PE entry points. Keep the emulator setup shared,
    // while each test supplies its own baseline image, equipment and assertions.
    static void checkReader(byte[] source, byte[] updated, byte[] gear, Path work, String checks) throws Exception {
        assertEquals(6444, gear.length);
        var command = new ProcessBuilder("python", "-B", "-c", READER + checks).redirectErrorStream(true);
        var scratch = Files.createDirectories(work).toAbsolutePath().toString();
        command.environment().put("TEMP", scratch);
        command.environment().put("TMP", scratch);
        command.environment().remove("PYTHONOPTIMIZE");
        var process = command.start();
        try (var stream = process.getOutputStream()) {
            stream.write(gear);
            stream.write(source);
            stream.write(updated);
        }
        String report = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), report);
        assertTrue(report.contains("compatibility passed"), report);
    }

    // Run the two PE images entirely in memory. Give each actor a distinct initial
    // loadout and feed the real config reader synthetic records and stream metadata.
    private static final String READER = """
            import sys, struct, random
            raw = sys.stdin.buffer.read()
            import pefile
            from unicorn import Uc, UC_ARCH_X86, UC_MODE_32, UC_HOOK_CODE
            from unicorn.x86_const import *
            gear, images = raw[:6444], raw[6444:]
            SP, CFG, RECORDS, EXTRA, FILE = 0x11008000, 0x10000000, 0x10010000, 0x10090000, 0x10100000
            STREAM, VEC = 0x100b0000, 0x100b1000
            COUNT, SIZE, HEAD = 114, 0x10f0, 0x1080
            offsets = [4] + [0x7c + i*0xd0 for i in range(20)]
            empty = bytes([255])*56
            ged = struct.pack('<14i', *([-1]*9+[0,1,2,-1,-1]))
            def initial(i):
                return struct.pack('<14i', *range(i,i+14))

            def machine(image):
                pe = pefile.PE(data=image,fast_load=True)
                cpu = Uc(UC_ARCH_X86,UC_MODE_32)
                cpu.mem_map(0x400000,0x900000)
                for section in pe.sections:
                    cpu.mem_write(0x400000+section.VirtualAddress,section.get_data())
                cpu.mem_map(CFG,0x200000)
                cpu.mem_map(SP-0x8000,0x10000)
                def put(addr,value):
                    cpu.mem_write(addr,struct.pack('<I',value & 0xffffffff))
                def get(addr):
                    return struct.unpack('<I',cpu.mem_read(addr,4))[0]
                def reg(name):
                    return cpu.reg_read(name)
                def run(start,stop,actor):
                    for key,value in ((UC_X86_REG_EFLAGS,0x202),(UC_X86_REG_EBX,actor),
                            (UC_X86_REG_ESI,CFG),(UC_X86_REG_EDI,STREAM),(UC_X86_REG_ESP,SP)):
                        cpu.reg_write(key,value)
                    # The partial-record check stops inside the usual translated block.
                    cpu.ctl_remove_cache(0x454c90,0x454e52)
                    cpu.emu_start(start,stop,count=5000000)
                    assert reg(UC_X86_REG_EIP)==stop, hex(reg(UC_X86_REG_EIP))
                    assert reg(UC_X86_REG_ESP)==SP
                    assert reg(UC_X86_REG_ESI)==CFG and reg(UC_X86_REG_EDI)==STREAM
                # Observe the real voice dispatch before the scene check or rejection.
                def stop(cpu,addr,size,state):
                    if addr in (0x60cd07,0x60cd75):
                        cpu.emu_stop()
                hook=cpu.hook_add(UC_HOOK_CODE,stop,begin=0x60cd07,end=0x60cd75)
                voices={}
                for i in [*range(-1,257),0x121,0x127,0x138,0x10021,0x80000027,0x7fffffff]:
                    cpu.reg_write(UC_X86_REG_EAX,i)
                    cpu.reg_write(UC_X86_REG_ESI,CFG)
                    cpu.reg_write(UC_X86_REG_ESP,SP)
                    cpu.emu_start(0x60cc76,0x60cd80,count=30)
                    end=reg(UC_X86_REG_EIP)
                    assert end in (0x60cd07,0x60cd75)
                    assert reg(UC_X86_REG_ESP)==SP-4 and get(SP-4)==CFG
                    voices[i]=reg(UC_X86_REG_ESI) if end==0x60cd07 else None
                cpu.hook_del(hook)
                put(CFG+0x52ac,RECORDS)
                put(CFG+0x52b0,RECORDS+COUNT*SIZE)
                put(STREAM+0x34,VEC)
                put(STREAM+0x58,4)
                put(VEC,VEC+0x100)
                put(VEC+0x100,VEC)
                put(VEC+12,FILE)
                for i in range(COUNT):
                    base=RECORDS+i*SIZE
                    for a in offsets:
                        cpu.mem_write(base+a,initial(i))
                    for j in range(2):
                        pointer=EXTRA+64*i+32*j
                        put(base+HEAD+24*j+12,pointer)
                        put(base+HEAD+24*j+16,pointer+32)
                fresh=bytes(cpu.mem_read(RECORDS,SIZE*COUNT))
                def load(data,i=None,stop=None):
                    if i is None:
                        cpu.mem_write(RECORDS,fresh)
                    else:
                        cpu.mem_write(RECORDS+i*SIZE,fresh[i*SIZE:(i+1)*SIZE])
                    cpu.mem_write(FILE,bytes(data))
                    put(STREAM+0x40,0)
                    put(STREAM+0x50,len(data))
                    put(VEC+16,FILE+len(data))
                    if i is None:
                        run(0x454c9e,0x454e41,0)
                        assert reg(UC_X86_REG_EBX)==COUNT and get(STREAM+0x40)==len(data)
                        assert cpu.mem_read(FILE,len(data))==data
                        return bytes(cpu.mem_read(RECORDS,SIZE*COUNT)),bytes(cpu.mem_read(EXTRA,64*COUNT))
                    put(SP+0x18,i*SIZE)
                    run(0x454cd0,stop or 0x454e13,i)
                    assert reg(UC_X86_REG_EBX)==i
                    return bytes(cpu.mem_read(RECORDS+i*SIZE,HEAD)),get(STREAM+0x40)
                return voices,load

            oldvoice,old=machine(images[:len(images)//2])
            voice,load=machine(images[len(images)//2:])
            """;

    private static final String SECOND_CASES = """
            new, prior = {33,39,56}, {65,76,77}
            for i in new:
                assert gear[60+56*i:60+56*(i+1)] == (ged if i==39 else empty)
            assert {i for i in voice if oldvoice[i]!=voice[i]}==new
            assert all(voice[i]==0xffffffff for i in new|prior|{10}|set(range(103,127)))
            rand=random.Random(565339)
            def record(pattern):
                data=bytearray(rand.randbytes(HEAD))
                for a in offsets:
                    data[a:a+56]=pattern
                data.extend(struct.pack('<I',32))
                data.extend(rand.randbytes(64))
                return data
            for pattern in (empty,ged):
                base=record(pattern)
                stream=bytes(base)*COUNT
                before,extra=old(stream)
                after,extra2=load(stream)
                assert extra==extra2==bytes(base[-64:])*COUNT
                expected=bytearray(before)
                for i in (new if pattern==empty else {39}):
                    expected[i*SIZE+4:i*SIZE+60]=initial(i)
                assert after==expected
                for i in new|prior:
                    actual,cursor=load(base,i)
                    body=bytearray(base[:HEAD])
                    if pattern==empty or i==39:
                        body[4:60]=initial(i)
                    assert actual==body and cursor==len(base)
                    for a in offsets:
                        for k in range(14):
                            custom=bytearray(base)
                            pos=a+4*k
                            struct.pack_into('<i',custom,pos,0 if custom[pos]!=0 else -1)
                            assert load(custom,i)==(custom[:HEAD],len(custom)),(i,a,k)
                    # Invalid lengths and short reads must follow the old failure paths.
                    invalid=bytearray(base)
                    struct.pack_into('<I',invalid,HEAD,34)
                    assert old(invalid,i,0x454989)[1]==load(invalid,i,0x454989)[1]==HEAD+4
                    short=base[:HEAD-8]
                    assert old(short,i,0x454d58)==load(short,i,0x454d81)
            # Even valid groups cannot be mixed. A custom preset protects current gear.
            for pattern,other in ((empty,ged),(ged,empty)):
                for a in offsets:
                    mixed=record(pattern)
                    mixed[a:a+56]=other
                    assert load(mixed,39)==(mixed[:HEAD],len(mixed))
            print('second compatibility passed')
            """;
}
