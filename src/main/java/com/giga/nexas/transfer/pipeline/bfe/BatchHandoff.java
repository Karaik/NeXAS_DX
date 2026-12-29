package com.giga.nexas.transfer.pipeline.bfe;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.bfe2bsdx.tooru.SouBaseline;
import com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild;

import java.io.IOException;
import java.nio.file.Path;

import static com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild.sha256;

/** 只接受目标批次直接前驱的已完成清单，避免混用不同构建的 EXE、散件和目录。 */
record BatchHandoff(String kind, Path owner, Path source, String hash, Path assets, JsonNode receipt) {
    private static final ObjectMapper JSON = new ObjectMapper();

    static BatchHandoff read(Path root, BfeBatch next) throws IOException {
        String kind = switch (next) {
            case TRIO -> "full";
            case SECOND -> "trio";
            case EIGHT -> "second";
            case NEKO -> "eight";
        };
        String folder = "full".equals(kind) ? "playable" : kind;
        Path input = root.resolve("target/bfe-" + folder + "-builds/latest.json");
        ManagedPlayableBuild.noAliases(input);
        if (next == BfeBatch.TRIO) SouBaseline.fromReceipt(input);
        var previous = JSON.readTree(input.toFile());
        if (!kind.equals(previous.required("packageKind").asText())) {
            throw new IOException("Expected " + kind + " input for " + next + " in " + input);
        }
        Path owner = batchRoot(input.getParent(), previous.required("buildRoot").asText());
        Path file = owner.resolve("build.json");
        var marker = JSON.readTree(owner.resolve(ManagedPlayableBuild.MARKER_NAME).toFile());
        if (!"COMPLETE".equals(marker.required("state").asText())
                || !sha256(file).equals(marker.required("receiptSha256").asText())
                || !previous.equals(JSON.readTree(file.toFile()))) {
            throw new IOException("Unverified batch handoff " + input);
        }
        Path source = Path.of(previous.required("exe").asText()).toRealPath();
        Path assets = Path.of(previous.required("assetRoot").asText()).toRealPath();
        String hash = previous.required("exeSha256").asText();
        if (!source.startsWith(owner) || !assets.startsWith(owner) || !hash.equals(sha256(source))) {
            throw new IOException("Batch output differs from " + input);
        }
        return new BatchHandoff(kind, owner, source, hash, assets, previous);
    }

    String upstreamField() {
        return "full".equals(kind) ? "tooruBuild" : kind + "Build";
    }

    /** 利维坦需要同一条链的透和赤緒散件，不能借用另一套安装目录。 */
    Path originalAssets(Path root) throws IOException {
        Path first = batchRoot(root.resolve("target/bfe-trio-builds"), receipt.required("trioBuild").asText());
        var trio = JSON.readTree(first.resolve("build.json").toFile());
        Path tooru = batchRoot(root.resolve("target/bfe-playable-builds"), trio.required("tooruBuild").asText());
        return tooruAssets(tooru.resolve("build.json"), tooru);
    }

    static Path tooruAssets(Path receipt, Path parent) throws IOException {
        SouBaseline.fromReceipt(receipt);
        Path assets = Path.of(JSON.readTree(receipt.toFile()).required("assetRoot").asText()).toRealPath();
        if (!assets.startsWith(parent)) throw new IOException("Unexpected Tooru assets " + assets);
        return assets;
    }

    private static Path batchRoot(Path expected, String value) throws IOException {
        Path owner = Path.of(value).toRealPath();
        if (!expected.equals(owner.getParent())) throw new IOException("Unexpected upstream batch " + owner);
        return owner;
    }
}
