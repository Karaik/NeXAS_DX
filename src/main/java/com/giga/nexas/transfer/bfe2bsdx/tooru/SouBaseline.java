package com.giga.nexas.transfer.bfe2bsdx.tooru;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Select the pre-Tooru stage from a completed BHE or joint build. */
public record SouBaseline(Path assets, Path exe) {
    public static Path receipt() {
        String configured = System.getProperty("bfe.baselineReceipt");
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        Path joint = Path.of("target/bfe-playable-builds/latest.json");
        return Files.isRegularFile(joint) ? joint : Path.of("target/bhe-playable-build-latest.json");
    }

    public static SouBaseline fromReceipt(Path receipt) throws IOException {
        var mapper = new ObjectMapper();
        var summary = mapper.readTree(receipt.toFile());
        var root = Path.of(summary.required("buildRoot").asText()).toRealPath();
        if (!root.startsWith(Path.of("target").toRealPath()) || !summary.path("includeSou").asBoolean()) {
            throw new IOException("Build a managed Sou baseline first");
        }
        var owner = mapper.readTree(root.resolve(".bhe-playable-owned.json").toFile());
        if (!"COMPLETE".equals(owner.path("state").asText())
                || !hash(root.resolve("build.json")).equals(owner.path("receiptSha256").asText())
                || !summary.equals(mapper.readTree(root.resolve("build.json").toFile()))) {
            throw new IOException("Source build is not a completed, published job: " + root);
        }
        boolean combined = summary.has("souAssetRoot");
        if (!combined && summary.path("characters").toString().contains("\"tooru\"")) {
            throw new IOException("This older combined build lacks a Sou handoff. Run testRunBfeByBhe first.");
        }
        Path assets = Path.of(summary.required(combined ? "souAssetRoot" : "assetRoot").asText()).toRealPath();
        Path exe = Path.of(summary.required(combined ? "souExe" : "exe").asText()).toRealPath();
        var target = Path.of("target").toRealPath();
        if (!assets.startsWith(target) || !exe.startsWith(target) || !Files.isRegularFile(assets.resolve("Sou.mek"))
                || Files.exists(assets.resolve("Tooru.mek"))
                || !hash(exe).equals(summary.required(combined ? "souExeSha256" : "exeSha256").asText())) {
            throw new IOException("Inconsistent Sou stage: " + assets);
        }
        return new SouBaseline(assets, exe);
    }

    private static String hash(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
