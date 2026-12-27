package com.giga.nexas.bsdx;

import com.giga.nexas.dto.bsdx.grp.generator.impl.MapGroupGrpGenerator;
import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MapGroupGrpParser;
import com.giga.nexas.exception.OperationException;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BsdxMapGroupReadTest {
    private static final String ENCODING = "windows-31j";
    private static final String NAME = "MapGroup.grp";

    @Test
    void looseAndSparseGroupsRoundTrip() throws Exception {
        roundTrip(Files.readAllBytes(Path.of("src/main/resources/game/bsdx/grp").resolve(NAME)));
        byte[] sparse = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(2).putInt(0).putInt(0).array();
        assertEquals(2, roundTrip(sparse));
        assertEquals(1, roundTrip(singleGroup()));
    }

    @Test
    void localGameCatalogsRoundTripAcrossAllLayers() throws Exception {
        var game = Path.of(System.getProperty("nexas.game", "target/bhe-user-playable/game"));
        assumeTrue(Files.isRegularFile(game.resolve("05ModBfe.pac")));
        int count = 0;
        for (String layer : List.of("01ModBhe", "03ModBfe", "05ModBfe", "Dat", "Update")) {
            var archive = PacIndex.open(game.resolve(layer + ".pac"));
            count += roundTrip(archive.read(NAME));
        }
        assertTrue(count > 0);
        System.out.println("MapGroup archive rows=" + count);
    }

    @Test
    void malformedCountsAndPartialRowsDoNotCreateIncompleteCatalogs() {
        var original = singleGroup();
        for (int position : new int[]{0, 15, 19, 23, 31, 35}) {
            for (int count : new int[]{-1, Integer.MAX_VALUE}) {
                var broken = ByteBuffer.wrap(original.clone()).order(ByteOrder.LITTLE_ENDIAN).putInt(position, count).array();
                assertThrows(OperationException.class, () -> parse(broken));
            }
        }
        assertThrows(OperationException.class, () -> parse(Arrays.copyOf(original, original.length + 1)));
        for (int i = 0; i < original.length; i++) {
            byte[] partial = Arrays.copyOf(original, i);
            assertThrows(OperationException.class, () -> parse(partial));
        }
    }

    private static byte[] singleGroup() {
        // One occupied row, three empty names, no items, one first-segment element and two empty segments.
        return ByteBuffer.allocate(39).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(1).putInt(1).put(new byte[3]).putInt(0).putInt(0)
                .putInt(1).putInt(1).putInt(9).putInt(0).putInt(0).array();
    }

    private static MapGroupGrp parse(byte[] raw) {
        return (MapGroupGrp) new MapGroupGrpParser().parse(new BinaryReader(raw, ENCODING));
    }

    private static int roundTrip(byte[] raw) throws Exception {
        var group = parse(raw);
        var bytes = new ByteArrayOutputStream();
        try (var output = new BinaryWriter(bytes, ENCODING)) {
            new MapGroupGrpGenerator().generate(output, group);
        }
        assertArrayEquals(raw, bytes.toByteArray());
        return group.getGroupList().size();
    }
}
