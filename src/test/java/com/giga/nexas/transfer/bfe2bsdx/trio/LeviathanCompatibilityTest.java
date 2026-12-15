package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class LeviathanCompatibilityTest {
    private static Path second(String key) throws IOException {
        var receipt = new ObjectMapper().readTree(Path.of("target/bfe-second-builds/latest.json").toFile());
        return Path.of(receipt.required(key).asText());
    }

    public static void main(String[] args) throws Exception {
        var test = new LeviathanCompatibilityTest();
        test.changesOnlyReaderAndTwoSharedBitmapBits();
        test.migratesOnlyMatchingFactoryRecords();
    }

    @Test
    void changesOnlyReaderAndTwoSharedBitmapBits() throws Exception {
        byte[] source = Files.readAllBytes(second("exe")), before = source.clone();
        byte[] patched = LeviathanCompatibility.apply(source);
        assertNotSame(source, patched);
        assertArrayEquals(before, source);
        assertEquals(source.length, patched.length);
        assertEquals("c49d214d05a70d5182c34f2acb65c42cb7209d0adb8310be6b56d948e4741381",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(patched)));
        assertArrayEquals(patched, LeviathanCompatibility.apply(patched));
        assertThrows(IOException.class, () -> LeviathanCompatibility.apply(new byte[0]));
        int end = 0;
        for (int[] range : new int[][]{{0x5409E, 0x54100}, {0x5413A, 0x5415C},
                {0x54FBC, 0x55059}, {0x3D9354, 0x3D9355}, {0x3D9356, 0x3D9357}}) {
            assertTrue(Arrays.equals(source, end, range[0], patched, end, range[0]));
            end = range[1];
            for (byte[] bytes : new byte[][]{source, patched}) {
                byte[] broken = bytes.clone();
                broken[range[0]] ^= 1;
                assertThrows(IOException.class, () -> LeviathanCompatibility.apply(broken));
            }
        }
        assertTrue(Arrays.equals(source, end, source.length, patched, end, patched.length));
        assertEquals(8, source[0x3D9354] ^ patched[0x3D9354]);
        assertEquals(32, source[0x3D9356] ^ patched[0x3D9356]);
    }

    @Test
    void samePilotReloadUsesCurrentSlotsOnlyForUntouchedLegacyPresets() throws Exception {
        byte[] source = Files.readAllBytes(second("exe"));
        byte[] gear = Files.readAllBytes(second("assetRoot").resolve("WeaponEquip.dat"));
        SecondCompatibilityTest.checkReader(source, LeviathanCompatibility.apply(source), gear,
                Path.of("target/bfe-second-tmp/last-slots"), STARTUP);
    }

    // The game loads a preset into working slots before selection. Confirm the
    // unmodified and adjusted loops on every ID, without writing any save file.
    private static final String STARTUP = """
            def equipment_loop(image):
                cpu = Uc(UC_ARCH_X86, UC_MODE_32)
                cpu.mem_map(0x400000, 0x900000)
                for section in pefile.PE(data=image, fast_load=True).sections:
                    cpu.mem_write(0x400000+section.VirtualAddress, section.get_data())
                cpu.mem_map(CFG, 0x200000)
                cpu.mem_map(SP-0x8000, 0x10000)
                def put(addr,value):
                    cpu.mem_write(addr,struct.pack('<I',value & 0xffffffff))
                put(CFG+0x52ac, RECORDS)
                put(CFG+0x52b0, RECORDS+COUNT*SIZE)
                def run(i,record,mode=1):
                    dest=CFG+0x4b1c
                    cpu.mem_write(dest-1, b'X'*58)
                    put(0x86cd5c,mode)
                    put(CFG+0x4228,i if mode else 4)
                    put(CFG+0x4b84,4 if mode else i)
                    if i < COUNT:
                        cpu.mem_write(RECORDS+i*SIZE,bytes(record))
                    for r,v in ((UC_X86_REG_EFLAGS,0x202),(UC_X86_REG_ESI,CFG),(UC_X86_REG_ESP,SP),
                                (UC_X86_REG_EBP,0),(UC_X86_REG_EDI,1)):
                        cpu.reg_write(r,v)
                    cpu.emu_start(0x455b01,0x67961e if i>=COUNT else 0x455c59,count=1500)
                    if i>=COUNT:
                        assert cpu.reg_read(UC_X86_REG_EIP)==0x67961e
                        return
                    assert cpu.reg_read(UC_X86_REG_EIP)==0x455c59
                    assert cpu.reg_read(UC_X86_REG_ESI)==CFG and cpu.reg_read(UC_X86_REG_ESP)==SP
                    assert cpu.reg_read(UC_X86_REG_EBP)==14
                    assert cpu.mem_read(RECORDS+i*SIZE,SIZE)==record
                    buf=bytes(cpu.mem_read(dest-1,58))
                    assert buf[0]==buf[-1]==88
                    return buf[1:-1]
                return run

            native=equipment_loop(images[:len(images)//2])
            adjusted=equipment_loop(images[len(images)//2:])
            targets={77,76,65,56,33,39,53,35}
            old_gear={35:gear[60+56*35:60+56*36],39:ged,53:gear[60+56*53:60+56*54]}
            def sample(pattern,selected):
                row=bytearray(b'Z'*SIZE)
                for off in offsets[1:]:
                    row[off:off+56]=pattern
                    struct.pack_into('<i',row,off+56,-1)
                row[4:60]=initial(0)
                struct.pack_into('<i',row,0x107c,selected)
                return row
            for i in range(COUNT):
                for mode in (0,1,3):
                    pattern=old_gear.get(i,empty)
                    row=sample(pattern,19)
                    assert native(i,row,mode)==pattern
                    expected=initial(0) if mode and i in targets else pattern
                    assert adjusted(i,row,mode)==expected,(i,mode)
            for i in targets:
                for pattern in {empty,old_gear.get(i,empty)}:
                    for n,off in enumerate(offsets[1:]):
                        row=sample(pattern,n)
                        assert adjusted(i,row)==initial(0)
                        # Even a manually saved empty preset must be preserved.
                        struct.pack_into('<i',row,off+56,2026)
                        assert adjusted(i,row)==pattern
                        row=sample(pattern,n)
                        for k in (0,13):
                            custom=bytearray(row)
                            struct.pack_into('<i',custom,off+4*k,10)
                            assert adjusted(i,custom)==native(i,custom)
                            struct.pack_into('<i',custom,0x107c,(n+1)%20)
                            assert adjusted(i,custom)==pattern
                assert adjusted(i,sample(old_gear.get(53 if i!=53 else 35),5))!=initial(0)
            for i in (COUNT,0x7fffffff,0xffffffff):
                native(i,None)
                adjusted(i,None)
            print('startup compatibility passed')
            """;

    @Test
    void migratesOnlyMatchingFactoryRecords() throws Exception {
        byte[] source = Files.readAllBytes(second("exe"));
        var gear = Files.readAllBytes(second("assetRoot").resolve("WeaponEquip.dat"));
        SecondCompatibilityTest.checkReader(source, LeviathanCompatibility.apply(source), gear,
                Path.of("target/bfe-second-tmp/last-slots"), LEVIATHAN_CASES);
    }

    private static final String LEVIATHAN_CASES = """
            new, prior = {35,53}, {33,39,56,65,76,77}
            assert {i for i in voice if oldvoice[i]!=voice[i]}==new
            assert all(voice[i]==0xffffffff for i in new|prior|{10}|set(range(103,127)))
            factory={i:gear[60+56*i:60+56*(i+1)] for i in new}
            assert struct.unpack('<14i',factory[35])==(0,-1,-1,1,3,2,5,-1,-1,4,6,7,8,-1)
            assert struct.unpack('<14i',factory[53])==(-1,-1,-1,-1,-1,-1,0,-1,-1,1,3,2,-1,-1)
            rand=random.Random(5335)
            def record(pattern):
                data=bytearray(rand.randbytes(HEAD))
                for a in offsets:
                    data[a:a+56]=pattern
                data.extend(struct.pack('<I',32))
                data.extend(rand.randbytes(64))
                return data
            # Compare the complete 114-record stream against the previous image.
            for pattern in (empty,ged,*factory.values()):
                base=record(pattern)
                stream=bytes(base)*COUNT
                before,extra=old(stream)
                after,extra2=load(stream)
                assert extra==extra2==bytes(base[-64:])*COUNT
                expected=bytearray(before)
                for i in new:
                    if pattern in (empty,factory[i]):
                        expected[i*SIZE+4:i*SIZE+60]=initial(i)
                assert expected==after
                for i in new|prior:
                    expected=bytearray(base[:HEAD])
                    if pattern==empty or pattern==factory.get(i) or (i==39 and pattern==ged):
                        expected[4:60]=initial(i)
                    assert load(base,i)==(expected,len(base)),(i,pattern)
                    if i not in new: continue
                    invalid=bytearray(base)
                    struct.pack_into('<I',invalid,HEAD,34)
                    assert old(invalid,i,0x454989)[1]==load(invalid,i,0x454989)[1]==HEAD+4
                    short=base[:HEAD-8]
                    assert old(short,i,0x454d81)==load(short,i,0x454d81)
            # Even one modified dword anywhere protects the complete record.
            # Matching empty and factory rows cannot be mixed across presets.
            for i,stock in {**factory,39:ged}.items():
                for pattern,other in ((empty,stock),(stock,empty)):
                    base=record(pattern)
                    for a in offsets:
                        mixed=bytearray(base)
                        mixed[a:a+56]=other
                        assert load(mixed,i)==(mixed[:HEAD],len(mixed))
                        for k in range(14):
                            custom=bytearray(base)
                            custom[a+4*k]^=1
                            assert load(custom,i)==(custom[:HEAD],len(custom)),(i,a,k)
                    # All 21 copies agree, but a high-byte change is still a custom weapon.
                    for k in range(14):
                        custom=bytearray(base)
                        for a in offsets:
                            custom[a+4*k+2]^=1
                        assert load(custom,i)==(custom[:HEAD],len(custom)),(i,k)
            print('leviathan compatibility passed')
            """;
}
