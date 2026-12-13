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
        assertEquals("4eae53c9420cf6bd79c038a884d07f2653fe20580b3bdd9cb2fe74ec3ca094ba",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(patched)));
        assertArrayEquals(patched, LeviathanCompatibility.apply(patched));
        assertThrows(IOException.class, () -> LeviathanCompatibility.apply(new byte[0]));
        int end = 0;
        for (int[] range : new int[][]{{0x5409E, 0x54100}, {0x5413A, 0x5415C},
                {0x3D9354, 0x3D9355}, {0x3D9356, 0x3D9357}}) {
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
