package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import com.giga.nexas.stage.compiler.StageMaps;
import com.giga.nexas.stage.studio.StageProject;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.InflaterInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Read-only parity check against the local game. It never writes an unpacked copy of an archive. */
class PacIndexReadTest {
    private static final Path GAME = Path.of(System.getProperty("nexas.game", "target/bhe-user-playable/game"));
    private static final List<String> PACKS = List.of("05ModBfe", "Bmp", "System", "Update", "03ModBfe",
            "02ModBhe", "01ModBhe", "Config");
    private static final List<String> MAP_LAYERS = List.of("05ModBfe", "03ModBfe", "02ModBhe", "01ModBhe", "Bmp");

    @Test
    void campaignLayersAndRepresentativeMembersMatchReferenceReads() throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")), "Local game fixture unavailable");
        var archives = openLayers();
        var directory = MessageDigest.getInstance("SHA-256");
        int count = 0;
        for (var archive : archives.values()) {
            for (String name : archive.names()) {
                var member = archive.entry(name);
                assertEquals(name, member.name());
                directory.update((name + "\t" + member.offset() + "\t" + member.plain() + "\t" + member.stored()
                        + "\n").getBytes(StandardCharsets.UTF_8));
                count++;
            }
        }
        var maps = new ArrayList<Member>();
        for (var stage : StageProject.example().stages()) {
            String name = StageMaps.find(stage.mapId()).resource() + ".map";
            var layer = MAP_LAYERS.stream().filter(k -> archives.get(k).contains(name)).findFirst().orElseThrow();
            maps.add(new Member(layer, name));
        }
        assertEquals(50, maps.size());
        var others = List.of(new Member("05ModBfe", "Hell.bin"), new Member("05ModBfe", "HellConfig.dat"),
                new Member("05ModBfe", "MapGroup.grp"), new Member("05ModBfe", "MekaGroup.grp"),
                new Member("05ModBfe", "Akao.mek"), new Member("05ModBfe", "Akao.waz"),
                new Member("Bmp", "mapARENA_L02_01.map"), new Member("System", "T_mapARENA_L02_01.bmp"),
                new Member("Update", "【地獄モードリプレイ】.png"), new Member("Update", "Hell.bin"),
                new Member("03ModBfe", "C_TOORU.png"), new Member("02ModBhe", "tama05.waz"),
                new Member("01ModBhe", "C_moribito_2.png"), new Member("01ModBhe", "T_bhe_mapB06_Kouya01.bmp"),
                new Member("01ModBhe", "Akao_0101.ogg"), new Member("Config", "System.dat"));
        System.out.printf("PAC directory members=%d sha256=%s%n", count, HexFormat.of().formatHex(directory.digest()));
        check(archives, maps);
        check(archives, others);
        int rounds = Integer.parseInt(System.getenv().getOrDefault("NEXAS_PAC_PROFILE_ROUNDS", "0"));
        if (rounds > 0) profile(maps, rounds);
    }

    private static Map<String, PacIndex> openLayers() throws IOException {
        var result = new LinkedHashMap<String, PacIndex>();
        for (String pack : PACKS) result.put(pack, PacIndex.open(GAME.resolve(pack + ".pac")));
        return result;
    }

    private static void check(Map<String, PacIndex> archives, List<Member> members) throws Exception {
        long bytes = 0;
        var digest = MessageDigest.getInstance("SHA-256");
        for (var item : members) {
            var index = archives.get(item.pack());
            var entry = index.entry(item.name());
            assertNotNull(entry, item.name());
            var actual = index.read(item.name().toUpperCase(Locale.ROOT));
            assertEquals(entry.plain(), actual.length);
            try (var source = new RandomAccessFile(index.path().toFile(), "r")) {
                source.seek(entry.offset());
                var raw = new byte[entry.stored()];
                source.readFully(raw);
                if (entry.plain() == entry.stored()) assertArrayEquals(raw, actual, item.name());
                else try (var in = new InflaterInputStream(new ByteArrayInputStream(raw))) {
                    assertArrayEquals(in.readAllBytes(), actual, item.name());
                }
            }
            digest.update(actual);
            bytes += actual.length;
        }
        System.out.printf("PAC members=%d bytes=%d sha256=%s%n", members.size(), bytes,
                HexFormat.of().formatHex(digest.digest()));
    }

    /** Optional isolated timings. These are PAC-only reads, excluding terrain parsing and rendering. */
    private static void profile(List<Member> maps, int rounds) throws IOException {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        var thread = Thread.currentThread().getId();
        var indexMs = new double[rounds];
        var readMs = new double[rounds];
        var indexMiB = new double[rounds];
        var readMiB = new double[rounds];
        long work = 0;
        for (int i = -2; i < rounds; i++) {
            long startBytes = bean.getThreadAllocatedBytes(thread);
            long start = System.nanoTime();
            var archives = openLayers();
            long connected = System.nanoTime();
            long openedBytes = bean.getThreadAllocatedBytes(thread);
            for (var item : maps) {
                var bytes = archives.get(item.pack()).read(item.name());
                work += bytes.length + (bytes[bytes.length / 2] & 255);
            }
            long done = System.nanoTime();
            long endBytes = bean.getThreadAllocatedBytes(thread);
            if (i < 0) continue;
            indexMs[i] = (connected - start) / 1e6;
            readMs[i] = (done - connected) / 1e6;
            indexMiB[i] = (openedBytes - startBytes) / 1048576.0;
            readMiB[i] = (endBytes - openedBytes) / 1048576.0;
        }
        System.out.printf(Locale.ROOT, "PAC medians rounds=%d work=%d index=%.3f ms / %.3f MiB"
                        + " 50 reads=%.3f ms / %.3f MiB%n",
                rounds, work, median(indexMs), median(indexMiB), median(readMs), median(readMiB));
    }

    private static double median(double[] sample) {
        Arrays.sort(sample);
        return (sample[(sample.length - 1) / 2] + sample[sample.length / 2]) / 2;
    }

    private record Member(String pack, String name) {}
}
