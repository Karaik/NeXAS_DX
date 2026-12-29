package com.giga.nexas.transfer.pipeline.bfe;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BatchHandoffTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path root;
    Path batch, owner, exe;
    ObjectNode record;

    @BeforeEach
    void prepare() throws IOException {
        batch = Files.createDirectories(root.resolve("target/bfe-eight-builds"));
        owner = Files.createDirectory(batch.resolve("run_sample"));
        exe = Files.writeString(owner.resolve("program.txt"), "reference program");
        record = JSON.createObjectNode().put("packageKind", "eight")
                .put("buildRoot", owner.toString()).put("exe", exe.toString())
                .put("assetRoot", Files.createDirectory(owner.resolve("assets")).toString())
                .put("exeSha256", ManagedPlayableBuild.sha256(exe));
        seal();
    }

    private void seal() throws IOException {
        Path receipt = owner.resolve("build.json");
        JSON.writeValue(receipt.toFile(), record);
        JSON.writeValue(batch.resolve("latest.json").toFile(), record);
        JSON.writeValue(owner.resolve(ManagedPlayableBuild.MARKER_NAME).toFile(), JSON.createObjectNode()
                .put("state", "COMPLETE").put("receiptSha256", ManagedPlayableBuild.sha256(receipt)));
    }

    @Test
    void acceptsTheNamedPredecessorUntilItsContentsChange() throws IOException {
        var input = BatchHandoff.read(root, BfeBatch.NEKO);
        assertEquals(owner, input.owner());
        assertEquals("eightBuild", input.upstreamField());
        Files.writeString(exe, "changed");
        assertThrows(IOException.class, () -> BatchHandoff.read(root, BfeBatch.NEKO));
    }

    @Test
    void refusesAStalePointerEvenWhenTheOldOwnerStillExists() throws IOException {
        JSON.writeValue(batch.resolve("latest.json").toFile(), record.put("foreign", true));
        assertThrows(IOException.class, () -> BatchHandoff.read(root, BfeBatch.NEKO));
    }

    @Test
    void evenAResealedReceiptMayNotReadAnotherBatch() throws IOException {
        record.put("assetRoot", batch.toString());
        seal();
        assertThrows(IOException.class, () -> BatchHandoff.read(root, BfeBatch.NEKO));
        record.put("packageKind", "second").put("assetRoot", owner.resolve("assets").toString());
        seal();
        assertThrows(IOException.class, () -> BatchHandoff.read(root, BfeBatch.NEKO));
    }
}
