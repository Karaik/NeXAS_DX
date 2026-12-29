package com.giga.nexas.transfer.pipeline.build;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InventoryDigestsTest {
    @TempDir Path temp;

    @Test void preservesTheAssociationBetweenFilesAndRowsAcrossBatches() throws Exception {
        var rows = new ArrayList<Map<String, String>>();
        try (var hashes = new InventoryDigests()) {
            for (int i = 0; i < 80; i++) {
                Path file = temp.resolve(i + ".dat");
                Files.writeString(file, "x".repeat(i * 5000));
                var row = new LinkedHashMap<String, String>();
                row.put("path", file.getFileName().toString());
                rows.add(row);
                hashes.add(file, row);
            }
        }
        for (var row : rows) {
            var bytes = Files.readAllBytes(temp.resolve(row.get("path")));
            var expected = MessageDigest.getInstance("SHA-256").digest(bytes);
            assertEquals(HexFormat.of().formatHex(expected), row.get("sha256"));
        }
    }

    @Test void aMissingFileFailsTheInventoryEvenAtTheEndOfTheQueue() {
        assertThrows(IOException.class, () -> {
            try (var hashes = new InventoryDigests()) {
                hashes.add(temp.resolve("missing"), new LinkedHashMap<>());
            }
        });
    }
}
