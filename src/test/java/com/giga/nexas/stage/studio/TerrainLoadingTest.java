package com.giga.nexas.stage.studio;

import com.giga.nexas.dto.bsdx.map.parser.MapDataParser;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TerrainLoadingTest {
    private static final Path GAME = Path.of("target/bhe-user-playable/game");

    @Test void primitiveReadsPreserveOrderOffsetsAndBoundaries() {
        var random = new Random(521);
        byte[] bytes = new byte[4096];
        random.nextBytes(bytes);
        var reader = new BinaryReader(bytes);
        var reference = ByteBuffer.wrap(bytes);
        for (int i = 0; i < 200; i++) {
            boolean little = random.nextBoolean();
            reader.setLittleEndian(little);
            reference.order(little ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
            int start = random.nextInt(4060);
            reader.seek(start);
            reference.position(start);
            assertEquals(reference.get(), reader.readByte());
            assertEquals(reference.getShort(), reader.readShort());
            assertEquals(reference.getInt(), reader.readInt());
            assertEquals(reference.getLong(), reader.readLong());
            assertEquals(reference.getDouble(), reader.readDouble());
            assertEquals(reference.position(), reader.getPosition());
        }
        reader.seek(bytes.length - 1);
        assertThrows(IndexOutOfBoundsException.class, reader::readLong);
        assertThrows(IndexOutOfBoundsException.class, () -> reader.readBytes(-3));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.readBytes(Integer.MAX_VALUE));
        assertEquals(1, reader.remaining());
        assertEquals(bytes[bytes.length - 1], reader.readByte());
    }

    @Test void compactPathMatchesFullCodecForEverySampleMapAndRejectsBrokenSizes() throws Exception {
        Path dir = Path.of("src/main/resources/game/bsdx/map");
        assumeTrue(Files.isDirectory(dir));
        int maps = 0;
        var parser = new MapDataParser();
        try (var files = Files.newDirectoryStream(dir, "*.map")) {
            for (var file : files) {
                byte[] bytes = Files.readAllBytes(file);
                check(bytes, file.getFileName().toString());
                if (maps++ == 0) {
                    var malformed = bytes.clone();
                    var view = ByteBuffer.wrap(malformed).order(ByteOrder.LITTLE_ENDIAN);
                    while (view.get() != 0) { /* header */ }
                    view.putInt(Integer.MAX_VALUE);
                    assertThrows(IllegalArgumentException.class,
                            () -> parser.readSurface(malformed, "map.map", "windows-31j"));
                    assertThrows(RuntimeException.class,
                            () -> parser.readSurface(Arrays.copyOf(bytes, bytes.length - 1), "map.map", "windows-31j"));
                }
            }
        }
        assertTrue(maps >= 60, "Expected real map samples");
    }

    private static void check(byte[] bytes, String name) {
        var parser = new MapDataParser();
        var full = parser.parse(bytes, name, "windows-31j");
        var surface = parser.readSurface(bytes, name, "windows-31j");
        assertEquals(full.getForegroundImage(), surface.metadata().getForegroundImage());
        assertEquals(full.getCameraRectBlock(), surface.metadata().getCameraRectBlock());
        assertEquals(full.getTileRecords().size(), surface.flags().length);
        for (int i = 0; i < surface.flags().length; i++) {
            var record = full.getTileRecords().get(i);
            if (record.getPackedValue0() != surface.x()[i] || record.getPackedValue1() != surface.y()[i]
                    || surface.flags()[i] != (byte) (record.getByte0() | record.getByte1() << 4)) {
                fail(name + " tile " + i);
            }
        }
    }

    @Test void allBheMapsMatchCodecAndNavigationDoesNotRetainTheCampaign() throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(GAME);
        var maps = library.maps().stream().filter(m -> m.id() >= 372 && m.id() < 509).toList();
        var archive = PacIndex.open(GAME.resolve("01ModBhe.pac"));
        for (var map : maps) {
            String name = map.key() + ".map";
            check((library.mod().contains(name) ? library.mod() : archive).read(name), name);
            assertNotNull(library.terrain(map));
        }
        assertEquals(library.mod().contains("bhe_mapB06_HellGate02.map") ? 114 : 112, maps.size());
        assertTrue(maps.stream().filter(m -> library.cachedTerrain(m.id()) != null).count() <= 8);
        var small = maps.get(0);
        var expected = library.terrain(small);
        var pool = Executors.newFixedThreadPool(4);
        try {
            var jobs = new ArrayList<java.util.concurrent.Future<GameLibrary.Terrain>>();
            for (int i = 0; i < 80; i++) jobs.add(pool.submit(() -> library.terrain(small)));
            for (var job : jobs) assertSame(expected, job.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }
}
