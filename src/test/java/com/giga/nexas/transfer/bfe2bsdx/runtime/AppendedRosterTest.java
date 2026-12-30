package com.giga.nexas.transfer.bfe2bsdx.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.transfer.bfe2bsdx.menu.RosterGrid;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.ExePatchProfile;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Read the five actual stages. The previous R6 replacement-only voice and gear edits are obsolete. */
class AppendedRosterTest {
    private static Path file(String stage, String key) throws IOException {
        var path = Path.of("target/bfe-" + stage + "-builds/latest.json");
        return Path.of(new ObjectMapper().readTree(path.toFile()).required(key).asText());
    }

    @Test
    void allFiveExecutablesKeepTheSouVoiceRulesAndUseMatchingCapacityAndGrid() throws IOException {
        var source = Files.readAllBytes(file("playable", "souExe"));
        var exe = source;
        int n = 114;
        int k = 0;
        for (var stage : List.of("playable", "trio", "second", "eight", "neko")) {
            int target = new int[] {115, 118, 121, 123, 127}[k++];
            var next = Files.readAllBytes(file(stage, "exe"));
            assertArrayEquals(RosterExpansion.expand(exe, n, target), next);
            assertTrue(next.length > source.length && next.length <= source.length + 4096);
            var view = ByteBuffer.wrap(next).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(6, view.getShort(0x10e));
            assertEquals(0x60000020, view.getInt(0x2c8 + 36)); // .roster is code, read + execute
            assertEquals(0x8e2000, view.getInt(0x158));
            assertEquals(target - 33, view.getInt(source.length));
            assertEquals(target, next[0x1E3F40]);
            assertEquals(target * 4336, view.getInt(0x56F45));
            assertEquals(target * 56, view.getInt(0x5498B));
            assertEquals(140 + 8 * target, view.getInt(0x1E5840));
            assertEquals(132 + 4 * target, view.getInt(0x648A6));
            assertEquals(132 + 8 * target, view.getInt(0x648A0));
            assertEquals(136 + 8 * target, view.getInt(0x6489A));
            int visible = target - 33;
            assertEquals((visible - 1) * 12, view.getInt(0x14F21F));
            assertEquals((697 + visible - 1) * 12, view.getInt(0x14E35C));
            assertEquals((697 + visible - 1) * 12, view.getInt(0x14E5AD));
            for (var site : ExePatchProfile.forCapacities(n, target, n, target).getSites()) {
                assertArrayEquals(site.getTargetBytes(), Arrays.copyOfRange(next, site.getOffset(),
                        site.getOffset() + site.getTargetBytes().length), site.getLabel());
            }
            // No embedded NPC ID bitmaps, roster-specific gear selection or preset rewriting.
            for (int[] range : new int[][] {{0x53400, 0x54000}, {0x54f00, 0x55080},
                    {0x20c060, 0x20c240}, {0x3d9360, 0x3d9400}}) {
                assertArrayEquals(Arrays.copyOfRange(source, range[0], range[1]),
                        Arrays.copyOfRange(next, range[0], range[1]));
            }
            exe = next;
            n = target;
        }
    }

    @Test
    void replayOptionUsesTheExistingReadOnlyTailAndExactOriginalInstructions() throws IOException {
        byte[] source = Files.readAllBytes(file("eight", "exe"));
        byte[] next = RosterExpansion.expand(source, 123, 127);
        int site = 0x44622d - 0x400c00;
        var view = ByteBuffer.wrap(next).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x492600 + view.getInt(0x2c8 + 16), next.length);
        assertEquals(0x3d9000 + view.getInt(0x2c8 + 16), view.getInt(0x124));
        assertTrue(next.length > source.length && next.length <= 0x492600 + 4096);
        assertEquals(0xe8, Byte.toUnsignedInt(next[site]));
        assertEquals(0x90, Byte.toUnsignedInt(next[site + 5]));
        assertEquals(view.getInt(0x492a40 + 24), 0x44622d + 5 + view.getInt(site + 1));
        assertEquals(306, view.getInt(site - 9));
        assertEquals(372, ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN).getInt(0x56ffc));
        assertEquals(514, view.getInt(0x56ffc));
        byte[] wrongSize = source.clone();
        wrongSize[0x56ffc] ^= 1;
        assertThrows(IllegalStateException.class, () -> RosterExpansion.expand(wrongSize, 123, 127));
        source[site + 5] ^= 1;
        assertThrows(IllegalStateException.class, () -> RosterExpansion.expand(source, 123, 127));
    }

    @Test
    void weaponStateCountersAndAllSaveBoundariesAreOneCapability() throws IOException {
        var eight = Files.readAllBytes(file("eight", "exe"));
        assertEquals(153, WeaponBank.capacity(eight));
        byte[] source = eight.clone();
        var mod = RosterExpansion.expand(source, 123, 127);
        assertArrayEquals(eight, source);
        assertEquals(256, WeaponBank.capacity(mod));

        // All players share 256 live rows. Weapon.dat and the five permanent
        // development tables still have their original length.
        var view = ByteBuffer.wrap(mod).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(153, view.getInt(0x457bd2 - 0x400c00));
        assertEquals(612, view.getInt(0x456be5 - 0x400c00));
        for (int site : new int[]{0x4567ff, 0x5e1429, 0x6779b4})
            assertEquals(256 * 96, view.getInt(site + 2 - 0x400c00));
        for (int site : new int[]{0x45683f, 0x5e1467, 0x6779f4})
            assertEquals(256 * 96, view.getInt(site + 2 - 0x400c00));
        for (int va : new int[]{0x4578bb, 0x455e41, 0x456624, 0x457b51, 0x457bd1, 0x4566c8,
                0x4567ff, 0x5e1429, 0x6779b4, 0x45683f, 0x5e1467, 0x6779f4,
                0x45352b, 0x4535f5, 0x45364a, 0x453567, 0x456bde, 0x607bad, 0x607c89, 0x608476, 0x676e7d}) {
            int offset = va + 1 - 0x400c00;
            mod[offset] ^= 1;
            assertEquals(0, WeaponBank.capacity(mod), Integer.toHexString(va));
            mod[offset] ^= 1;
            source[offset] ^= 1;
            assertThrows(IllegalStateException.class, () -> RosterExpansion.expand(source, 123, 127));
            source[offset] ^= 1;
        }
        mod[0x492a40 + 13 * 4] ^= 1;
        assertEquals(0, WeaponBank.capacity(mod));
        assertEquals(0, WeaponBank.capacity(new byte[8]));
    }

    @Test
    void unexpectedExecutableCannotBeUsedAsAnAppendBase() throws IOException {
        byte[] source = Files.readAllBytes(file("playable", "souExe"));
        for (int address : new int[]{0x648a6, 0x5498b, 0x1521ca, 0x3a811d, 0x3d9352, 0x14e35c, 0x79add7 - 0x400c00, 0x2c8}) {
            byte[] copy = source.clone();
            copy[address] ^= 1;
            byte[] before = copy.clone();
            assertThrows(IllegalStateException.class, () -> RosterExpansion.expand(copy, 114, 115));
            assertArrayEquals(before, copy);
        }
        assertThrows(IllegalArgumentException.class, () -> RosterGrid.expand(source, 70, 95));
    }
}
