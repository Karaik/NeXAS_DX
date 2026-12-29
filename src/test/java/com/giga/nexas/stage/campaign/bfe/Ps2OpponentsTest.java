package com.giga.nexas.stage.campaign.bfe;

import com.giga.nexas.dto.bfe.BfeCpu;
import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.nio.charset.Charset;
import java.io.BufferedInputStream;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class Ps2OpponentsTest {
    @Test
    void allDecisionsResolveToANamedWeaponOnTheirOwnActor() {
        var ids = Ps2Opponents.actors();
        assertEquals(Set.of(3, 11, 13, 14, 114, 120, 121, 122, 124, 125), ids);
        var profiles = ids.stream().map(id -> Ps2Opponents.forActor(id).profile()).toList();
        assertEquals(65, profiles.stream().mapToInt(p -> p.moves().size()).sum());
        assertEquals(195, profiles.stream().mapToInt(p -> p.attacks().size()).sum());
        assertEquals(22, profiles.stream().mapToInt(p -> p.counters().size()).sum());
        assertEquals(187, ids.stream().mapToInt(id -> Ps2Opponents.forActor(id).weapons().size()).sum());
        assertEquals("サテライトキャノン", Ps2Opponents.forActor(124).weapons().get(5).name());
        assertEquals("永遠の世界", Ps2Opponents.forActor(122).weapons().get(12).name());
        assertThrows(IllegalArgumentException.class, () -> Ps2Opponents.forActor(0));
    }

    /** Direct media is local-only. Read the ten small CPU members over a pipe, with no files on disk. */
    @Test
    void compareEveryRuleWithTheOriginalDiscViaTheBfeDecoder() throws Exception {
        var proc = new ProcessBuilder("python", "-B", "tools/bfe_source/ps2_hell/inspect_source.py", "--cpu-pipe")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var seen = new HashSet<Integer>();
        try (var in = new DataInputStream(new BufferedInputStream(proc.getInputStream()))) {
            in.mark(1);
            if (in.read() < 0) {
                assertTrue(proc.waitFor(15, TimeUnit.SECONDS));
                assertEquals(0, proc.exitValue(), "PS2 source inspection failed");
                assertFalse(Boolean.getBoolean("bfe.verifyDisc"), "SLPM-65904 is required for this run");
                assumeTrue(false, "Optional local SLPM-65904 disc is absent");
            }
            in.reset();
            for (int i = 0; i < Ps2Opponents.actors().size(); i++) {
                int source = in.readInt();
                int size = in.readInt();
                assertTrue(size > 0 && size <= 64 * 1024 && seen.add(source));
                byte[] bytes = in.readNBytes(size);
                assertEquals(size, bytes.length);
                String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                var cpu = BfeCpu.parse(bytes, Charset.forName("windows-31j"));
                var expected = Ps2Opponents.actors().stream().map(Ps2Opponents::forActor)
                        .map(Ps2Opponents.Opponent::profile).filter(p -> p.sourceId() == source)
                        .findFirst().orElseThrow();
                assertEquals(expected, Ps2Profile.fromCpu(source, expected.code(), expected.actorId(), digest, cpu));
            }
            assertEquals(-1, in.read());
            assertTrue(proc.waitFor(15, TimeUnit.SECONDS));
            assertEquals(0, proc.exitValue());
        } finally {
            if (proc.isAlive()) proc.destroy();
        }
    }
}
