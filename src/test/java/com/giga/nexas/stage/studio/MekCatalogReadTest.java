package com.giga.nexas.stage.studio;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.generator.MekGenerator;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Compare every MEK in the available BSDX fixtures. Reuse one temporary output for round trips. */
class MekCatalogReadTest {
    private static final String ENCODING = "windows-31j";
    private static final Path FLAT = Path.of("src/main/resources/game/bsdx/mek");
    private static final Path GAME = Path.of(System.getProperty("nexas.game", "target/bhe-user-playable/game"));
    private final MekParser parser = new MekParser();
    private final MekGenerator generator = new MekGenerator();

    @Test
    void allLooseFilesRoundTrip(@TempDir Path temp) throws Exception {
        assumeTrue(Files.isDirectory(FLAT));
        int count = 0;
        var digest = MessageDigest.getInstance("SHA-256");
        try (var files = Files.list(FLAT)) {
            for (var file : files.filter(p -> isMek(p.getFileName().toString())).sorted().toList()) {
                var info = verify(file.getFileName().toString(), Files.readAllBytes(file), temp, digest);
                assertNotNull(info.getMekName());
                count++;
            }
        }
        assertTrue(count > 0);
        System.out.printf("MEK loose files=%d names=%s%n", count, HexFormat.of().formatHex(digest.digest()));
    }

    @Test
    void allLocalGameLayersRoundTrip(@TempDir Path temp) throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var counts = new LinkedHashMap<String, Integer>();
        var digest = MessageDigest.getInstance("SHA-256");
        var samples = new ArrayList<byte[]>();
        try (var files = Files.list(GAME)) {
            for (var file : files.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".pac")).sorted().toList()) {
                var archive = PacIndex.open(file);
                for (String name : archive.names()) {
                    if (!isMek(name)) continue;
                    String layer = file.getFileName().toString();
                    byte[] data = archive.read(name);
                    verify(name, data, temp, digest);
                    counts.merge(layer, 1, Integer::sum);
                    if (layer.equalsIgnoreCase("05ModBfe.pac")) samples.add(data);
                }
            }
        }
        assertFalse(samples.isEmpty());
        System.out.printf("MEK archives=%s names=%s%n", counts, HexFormat.of().formatHex(digest.digest()));
        int rounds = Integer.parseInt(System.getenv().getOrDefault("NEXAS_MEK_PROFILE_ROUNDS", "0"));
        if (rounds > 0) {
            profile(samples, rounds, false);
            profile(samples, rounds, true);
        }
    }

    @Test
    void gameLookupMatchesTheEffectiveUnitNamesAndPreservesFallbacks() throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var game = GameLibrary.open(GAME);
        for (int id = 0; id < game.units().size(); id++) {
            String name = game.units().get(id);
            String filename = name + ".mek";
            if (game.mod().contains(filename)) {
                String candidate = parser.parse(game.mod().read(filename), filename, ENCODING).getMekBasicInfo().getMekName();
                if (candidate != null && !candidate.isBlank()) name = candidate;
            }
            assertEquals(name, game.japaneseUnit(id), filename);
        }
        assertEquals("Unit -1", game.japaneseUnit(-1));
        assertEquals("Unit " + game.units().size(), game.japaneseUnit(game.units().size()));
        System.out.println("MEK effective units=" + game.units().size());
    }

    private Mek.MekBasicInfo verify(String filename, byte[] raw, Path temp, MessageDigest digest) throws Exception {
        var full = parser.parse(raw, filename, ENCODING);
        Path output = temp.resolve("roundtrip.mek");
        generator.generate(output.toString(), full, ENCODING);
        assertArrayEquals(raw, Files.readAllBytes(output), filename);
        var info = full.getMekBasicInfo();
        assertEquals(info, parser.readBasicInfo(raw, ENCODING), filename);
        assertEquals(info, parser.readBasicInfo(output, ENCODING), filename);
        var entries = full.getMekMaterialBlock().getEntries();
        assertEquals(0, entries.get(0).getOffset(), filename);
        int end = 0;
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (i == 7) end += Integer.BYTES; // Extra count immediately after the seven fixed entries.
            assertEquals(end, entry.getOffset(), filename);
            end += entry.getLength();
        }
        if (entries.size() == 7) end += Integer.BYTES;
        assertEquals(raw.length - full.getMekHead().getSequence6(), end, filename);
        for (var weapon : full.getMekWeaponInfoMap().values()) {
            int offset = weapon.getOffset();
            assertTrue(offset > full.getMekHead().getSequence3() && offset < full.getMekHead().getSequence4());
            int stop = offset;
            while (raw[stop] != 0) stop++;
            assertEquals(new String(raw, offset, stop - offset, ENCODING), weapon.getWeaponName(), filename);
        }
        digest.update((filename + "\t" + info.getMekName() + "\t" + info.getMekNameEnglish() + "\n")
                .getBytes(StandardCharsets.UTF_8));
        return info;
    }

    private static boolean isMek(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".mek");
    }

    /** Opt-in diagnostic using the same decoded inputs, without PAC I/O, map rendering or game startup. */
    private void profile(List<byte[]> samples, int rounds, boolean lookup) {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        var thread = Thread.currentThread().getId();
        var time = new double[rounds];
        var allocated = new double[rounds];
        long work = 0;
        for (int i = -2; i < rounds; i++) {
            long before = bean.getThreadAllocatedBytes(thread);
            long start = System.nanoTime();
            for (var data : samples) {
                var info = lookup ? parser.readBasicInfo(data, ENCODING)
                        : parser.parse(data, "catalog.mek", ENCODING).getMekBasicInfo();
                work += info.getMekName().length() + info.getMekNameEnglish().length();
            }
            long done = System.nanoTime();
            if (i < 0) continue;
            allocated[i] = (bean.getThreadAllocatedBytes(thread) - before) / 1048576.0;
            time[i] = (done - start) / 1e6;
        }
        Arrays.sort(time);
        Arrays.sort(allocated);
        System.out.printf(Locale.ROOT, "MEK %s entries=%d work=%d rounds=%d median=%.3f ms / %.3f MiB%n",
                lookup ? "basic" : "full", samples.size(), work, rounds, time[rounds / 2], allocated[rounds / 2]);
    }
}
