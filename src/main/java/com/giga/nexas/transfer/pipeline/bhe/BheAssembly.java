package com.giga.nexas.transfer.pipeline.bhe;

import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftResult;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftRequest;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftResult;
import com.giga.nexas.transfer.jinki2bsdx.v2.Jinki2BsdxTransferV2;
import com.giga.nexas.transfer.pipeline.build.BuildReceipt;
import com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/** 用同一份 JINKI V2 基线顺序追加 BHE。独立运行时由蒼封包，交接到 BFE 时由透封包。 */
@Slf4j
public final class BheAssembly {
    private static final String ORIGINAL_EXE_SHA256 =
            "713cf605360a55a863f87bfbdea5453aaeeb2a33983ad4a005c9297e3a86e757";

    private BheAssembly() {}

    @FunctionalInterface
    public interface AfterSou {
        void finish(ManagedPlayableBuild build, TsukuyomiGraftResult sou, Path original, String originalHash) throws Exception;
    }

    public static void standalone() throws Exception {
        run("JINKI", null);
    }

    public static void run(String from, AfterSou continuation) throws Exception {
        Path root = Path.of("").toRealPath();
        String directory = System.getProperty("bhe.playableBuildRoot");
        if (continuation != null && (directory == null || directory.isBlank())) {
            directory = root.resolve("target/bfe-playable-builds").toString();
        }
        ManagedPlayableBuild.execute(root, directory, build -> {
            Path source = root.resolve("src/main/resources/ida-reverse/BaldrSky.exe");
            String hash = ManagedPlayableBuild.sha256(source);
            if (!ORIGINAL_EXE_SHA256.equals(hash)) {
                throw new IOException("九角色构建必须使用已实测的 800×600 参考 EXE，不能继承旧宽屏基线");
            }
            var jinki = buildAkao(source, build.runRoot());
            var sou = new BheChain(build.runRoot(), jinki, from, continuation == null).run();
            if (continuation == null) {
                publish(build, sou, source, hash);
            } else {
                if (sou.getPacPackPlan().isPacked()) throw new IOException("BFE must own the final archive");
                continuation.finish(build, sou, source, hash);
            }
        });
    }

    private static AkaoGraftResult buildAkao(Path source, Path output) {
        var request = new AkaoGraftRequest();
        request.setExeOutputDir(output.resolve("akao"));
        request.setPackUpdatePac(false);
        request.setTargetExePath(source);
        request.setPatchMenuData(true);
        long started = System.nanoTime();
        var result = Jinki2BsdxTransferV2.process(request);
        log.info("JINKI V2 赤緒完成，耗时 {} ms", (System.nanoTime() - started) / 1_000_000);
        return result;
    }

    private static void publish(ManagedPlayableBuild build, TsukuyomiGraftResult result, Path source,
                                String hash) throws IOException {
        if (result.getImportedAssetSet() == null || result.getPacPackPlan() == null || !result.getPacPackPlan().isPacked()) {
            throw new IOException("最终阶段必须封包并完成现有解包字节验收");
        }
        BuildReceipt.publish(build, source, hash, result.getImportedAssetSet().getOutputRootDir(),
                result.getExePatchPlan().getOutputExePath().toAbsolutePath().normalize(),
                result.getPacPackPlan().getOutputPacPath().toAbsolutePath().normalize(), Map.of());
    }
}
