package com.giga.nexas.transfer.pipeline.build;

import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.bhe2bsdx.meka.BheActor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

import static com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild.sha256;

/** 给下一批和本地交付工具的交接清单。实机验收由独立记录证明，构建成功不会代替它。 */
@Slf4j
public final class BuildReceipt {
    private static final List<String> REWORKED = Arrays.stream(BheActor.values())
            .filter(actor -> actor != BheActor.SOU).map(BheActor::code).toList();

    private BuildReceipt() {}

    public static void publish(ManagedPlayableBuild build, Path sourceExe, String sourceHash,
                               Path assets, Path exe, Path pac, Map<String, Object> metadata) throws IOException {
        if (!sourceHash.equals(sha256(sourceExe))) throw new IOException("构建期间源 EXE 发生变化 " + sourceExe);
        String kind = (String) metadata.get("packageKind");
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("buildRoot", build.runRoot().toString());
        receipt.put("sourceExe", sourceExe.toAbsolutePath().normalize().toString());
        receipt.put("sourceExeSha256", sourceHash);
        receipt.put("assetRoot", assets.toAbsolutePath().normalize().toString());
        receipt.put("exe", exe.toString());
        receipt.put("pac", pac.toString());
        receipt.put("exeSha256", sha256(exe));
        receipt.put("pacSha256", sha256(pac));
        receipt.put("includeSou", true);
        receipt.put("reworkedCharacters", REWORKED);
        receipt.put("preservedCharacters", List.of(BheActor.SOU.code()));
        receipt.put("runtimeValidated", false);
        receipt.put("characters", characters(kind));
        for (var entry : metadata.entrySet()) {
            if (receipt.putIfAbsent(entry.getKey(), entry.getValue()) != null) {
                throw new IllegalArgumentException("Reserved receipt field " + entry.getKey());
            }
        }
        long start = System.nanoTime();
        build.complete(receipt);
        log.info("构建清单及旧批次回收耗时 {} ms，记录写入 {}",
                (System.nanoTime() - start) / 1_000_000, build.runRoot().resolve("build.json"));
    }

    /** 依实际接入顺序累加。NEKO 必须包括前面八台和四台特典机，不能退回到透。 */
    static List<String> characters(String kind) {
        var characters = new ArrayList<String>();
        characters.add("akao");
        for (var actor : BheActor.values()) characters.add(actor.code());
        if (kind == null) return List.copyOf(characters);
        characters.add("tooru");
        if (kind.equals("full") || kind.equals("overlay")) return List.copyOf(characters);
        BfeBatch last = BfeBatch.valueOf(kind.toUpperCase(Locale.ROOT));
        for (var batch : BfeBatch.values()) {
            for (var player : batch.players()) characters.add(player.name().toLowerCase(Locale.ROOT));
            if (batch == last) break;
        }
        return List.copyOf(characters);
    }
}
