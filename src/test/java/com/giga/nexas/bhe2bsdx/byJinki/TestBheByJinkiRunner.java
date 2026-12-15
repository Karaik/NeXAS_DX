package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.transfer.bhe2bsdx.meka.shared.BheAssetWorkspace;
import com.giga.nexas.transfer.bhe2bsdx.model.followup.FollowupGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.TsukuyomiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.freja.FrejaTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.katou.KatouTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.misaki.MisakiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.motoki.MotokiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.naoto.NaotoTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.nagi.NagiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.wilhelm.WilhelmTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.yuri.YuriTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuLayoutPolicy;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuOverrideSpec;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftResult;
import com.giga.nexas.transfer.bhe2bsdx.model.freja.FrejaGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.katou.KatouGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.misaki.MisakiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.motoki.MotokiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.naoto.NaotoGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.nagi.NagiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.sou.SouGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.wilhelm.WilhelmGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.yuri.YuriGraftRequest;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftRequest;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftResult;
import com.giga.nexas.transfer.jinki2bsdx.v2.Jinki2BsdxTransferV2;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Slf4j
public class TestBheByJinkiRunner {

    @Test
    public void testRunBheByJinki() throws Exception {
        runBheByJinki(true);
    }

    @Test
    public void testRunNineCharacterRework() throws Exception {
        // 九角色参与本轮重做；原有Sou仍保留，避免旧配置中的机体编号失效。
        runBheByJinki(true);
    }

    @FunctionalInterface
    interface AfterSou {
        void finish(ManagedPlayableBuild build, TsukuyomiGraftResult sou, Path original, String originalHash) throws Exception;
    }

    private void runBheByJinki(boolean includeSou) throws Exception {
        runBheByJinki(includeSou, null);
    }

    void runBheByJinki(boolean includeSou, AfterSou continuation) throws Exception {
        Path projectRoot = Paths.get("").toAbsolutePath().normalize();
        String temporaryProperty = System.getProperty("java.io.tmpdir");
        if (temporaryProperty == null || temporaryProperty.isBlank()) {
            throw new IllegalStateException("必须通过仓库内受控入口设置JVM临时目录");
        }
        Path temporary = Paths.get(temporaryProperty).toAbsolutePath().normalize();
        if (!temporary.startsWith(projectRoot.resolve("target")) || !Files.isDirectory(temporary)
                || !temporary.toRealPath().equals(temporary)) {
            throw new IllegalStateException("JVM临时目录必须是仓库target内的真实目录；请使用tools/Invoke-BheChecks.ps1");
        }
        String buildDirectory = System.getProperty("bhe.playableBuildRoot");
        if (continuation != null && (buildDirectory == null || buildDirectory.isBlank())) {
            buildDirectory = projectRoot.resolve("target/bfe-playable-builds").toString();
        }
        try (ManagedPlayableBuild build = ManagedPlayableBuild.start(projectRoot,
                buildDirectory, message -> log.warn("{}", message))) {
            try {
                runBheByJinki(includeSou, projectRoot, build, continuation);
            } catch (Exception | Error failure) {
                try { build.failed(failure); }
                catch (Exception cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        }
    }

    private void runBheByJinki(boolean includeSou, Path projectRoot, ManagedPlayableBuild build,
                               AfterSou continuation) throws Exception {
        Path buildRoot = build.runRoot();

        // 1. akao
        AkaoGraftRequest jinkiRequest = new AkaoGraftRequest();
        jinkiRequest.setExeOutputDir(buildRoot.resolve("akao"));
        jinkiRequest.setPackUpdatePac(false);
        // bsdx_game中的EXE带旧宽屏补丁，会让原版机体也偏离装备预览视野。
        jinkiRequest.setTargetExePath(projectRoot.resolve("src/main/resources/ida-reverse/BaldrSky.exe"));
        Path sourceExe = jinkiRequest.getTargetExePath().toAbsolutePath().normalize();
        String sourceExeSha256 = sha256(sourceExe);
        assertEquals("713cf605360a55a863f87bfbdea5453aaeeb2a33983ad4a005c9297e3a86e757", sourceExeSha256,
                "九角色构建必须使用已实测的800×600参考EXE，不能继承旧宽屏基线");
        jinkiRequest.setPatchMenuData(true);
        long started = System.nanoTime();
        AkaoGraftResult jinki = Jinki2BsdxTransferV2.process(jinkiRequest);
        log.info("JINKI V2 赤緒完成，耗时 {} ms", elapsedMillis(started));

        // 每个角色沿用上一个角色的索引、资源和 EXE，顺序决定成品里的槽位。
        var chain = new BheChain(buildRoot, jinki, includeSou ? "sou" : "motoki", continuation == null);
        chain.append(new TsukuyomiGraftRequest(), tsukuyomiMenuOverrideSpec(), TsukuyomiTransfer::process);
        chain.append(new YuriGraftRequest(), yuriMenuOverrideSpec(), YuriTransfer::process);
        chain.append(new FrejaGraftRequest(), frejaMenuOverrideSpec(), FrejaTransfer::process);
        chain.append(new NagiGraftRequest(), nagiMenuOverrideSpec(), NagiTransfer::process);
        chain.append(new MisakiGraftRequest(), misakiMenuOverrideSpec(), MisakiTransfer::process);
        chain.append(new NaotoGraftRequest(), naotoMenuOverrideSpec(), NaotoTransfer::process);
        chain.append(new KatouGraftRequest(), katouMenuOverrideSpec(), KatouTransfer::process);
        chain.append(new WilhelmGraftRequest(), wilhelmMenuOverrideSpec(), WilhelmTransfer::process);

        var motokiResult = chain.append(new MotokiGraftRequest(), motokiMenuOverrideSpec(), MotokiTransfer::process);
        if (!includeSou) {
            writeBuildReceipt(build, motokiResult, false, sourceExe, sourceExeSha256);
            return;
        }

        var sou = new SouGraftRequest();
        sou.setMapAppendEnabled(true);
        sou.setBheMapGroupPath(Paths.get("src/main/resources/game/bhe/grp/mapgroup.grp"));
        sou.setBheMapDir(Paths.get("src/main/resources/game/bhe/map"));
        sou.setBheStaticResourceRoot(BheChain.MEDIA);
        var result = chain.append(sou, souMenuOverrideSpec(), SouTransfer::process);
        if (continuation == null) writeBuildReceipt(build, result, true, sourceExe, sourceExeSha256);
        else continuation.finish(build, result, sourceExe, sourceExeSha256);
    }

    private static long elapsedMillis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    /** 单次构建的可写资源只创建一次。独立角色入口仍可使用各自的快照目录。 */
    private static final class BheChain {
        static final Path MEDIA = Path.of("D:/BDY/NeXAS_Resources/bhe_resources");
        private final Path root;
        private final AkaoGraftResult jinki;
        private final BheAssetWorkspace workspace;
        private final String lastActor;
        private final boolean packFinal;
        private final String startAt;
        private final String inputs;
        private boolean reusing;
        private TsukuyomiGraftResult previous;

        BheChain(Path root, AkaoGraftResult jinki, String lastActor, boolean packFinal) throws java.io.IOException {
            this.root = root;
            this.jinki = jinki;
            this.lastActor = lastActor;
            this.packFinal = packFinal;
            Path finalStage = Files.createDirectory(root.resolve(lastActor));
            Path assets = finalStage.resolve("assets");
            workspace = BheAssetWorkspace.create(assets);
            startAt = System.getProperty("mod.from", "Jinki").toUpperCase(Locale.ROOT);
            if (!packFinal && ModPipelinePlan.BHE.indexOf(startAt) > 0) {
                inputs = BheCheckpoint.inputs(startAt, jinki.getImportedAssetSet().getOutputRootDir());
                previous = BheCheckpoint.loadPrevious(root, assets, startAt, inputs);
                reusing = previous != null;
                log.info("{} 续接点{}", startAt, reusing ? "已复用" : "不可用，将重建前序角色");
            } else {
                inputs = null;
            }
        }

        <Q extends TsukuyomiGraftRequest, R extends TsukuyomiGraftResult>
        TsukuyomiGraftResult append(Q request, MenuOverrideSpec menu, Function<Q, R> transfer) throws java.io.IOException {
            String name = request.getMekaCodeName().toLowerCase(Locale.ROOT);
            if (startAt.equalsIgnoreCase(name)) {
                if (!reusing && inputs != null) BheCheckpoint.save(root.resolve("resume.zip"), startAt, inputs, previous);
                reusing = false;
            }
            if (reusing) return previous;
            request.setExeOutputDir(root.resolve(name));
            request.setWorkspace(workspace);
            request.setInheritedJinkiResult(jinki);
            if (request instanceof FollowupGraftRequest followup) {
                followup.setPreviousCharacterResult(previous);
                request.setJinkiGeneratedExePath(previous.getExePatchPlan().getOutputExePath().toAbsolutePath().normalize());
                request.setJinkiGeneratedAssetDir(previous.getImportedAssetSet().getOutputRootDir().toAbsolutePath().normalize());
            } else {
                request.setTsukuyomiResourceDir(Path.of("tsukuyomi"));
                request.setJinkiGeneratedExePath(jinki.getExePatchPlan().getOutputExePath().toAbsolutePath().normalize());
                request.setJinkiGeneratedAssetDir(jinki.getImportedAssetSet().getOutputRootDir().toAbsolutePath().normalize());
            }
            request.setBheGameResourceRoot(null);
            request.setExternalStaticAssetRoot(MEDIA);
            request.setPatchMenuData(true);
            request.setMenuOverrideSpec(menu);
            // 接入透时由 BFE 阶段封包。每一步都保留独立校验。
            request.setNamedModPack(name.equals(lastActor));
            request.setPackUpdatePac(packFinal && name.equals(lastActor));
            long start = System.nanoTime();
            R result = transfer.apply(request);
            previous = result;
            log.info("BHE {} 完成，耗时 {} ms", name, elapsedMillis(start));
            return result;
        }
    }

    private void writeBuildReceipt(ManagedPlayableBuild build,
                                   TsukuyomiGraftResult result, boolean includeSou,
                                   Path sourceExe, String sourceExeSha256) throws Exception {
        assertNotNull(result.getImportedAssetSet());
        assertNotNull(result.getPacPackPlan());
        assertTrue(result.getPacPackPlan().isPacked(), "最终阶段必须封包并完成现有解包字节验收");
        Path exe = result.getExePatchPlan().getOutputExePath().toAbsolutePath().normalize();
        Path pac = result.getPacPackPlan().getOutputPacPath().toAbsolutePath().normalize();
        finishBuild(build, sourceExe, sourceExeSha256, result.getImportedAssetSet().getOutputRootDir(),
                exe, pac, includeSou, Map.of());
    }

    static void finishBuild(ManagedPlayableBuild build, Path sourceExe, String sourceExeSha256,
                            Path assets, Path exe, Path pac, boolean includeSou, Map<String, Object> extension) throws Exception {
        Path buildRoot = build.runRoot();
        assertEquals(sourceExeSha256, sha256(sourceExe), "构建期间源EXE不得变化");
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("buildRoot", buildRoot.toString());
        receipt.put("sourceExe", sourceExe.toAbsolutePath().normalize().toString());
        receipt.put("sourceExeSha256", sourceExeSha256);
        receipt.put("assetRoot", assets.toAbsolutePath().toString());
        receipt.put("exe", exe.toString());
        receipt.put("pac", pac.toString());
        receipt.put("exeSha256", sha256(exe));
        receipt.put("pacSha256", sha256(pac));
        receipt.put("includeSou", includeSou);
        receipt.put("reworkedCharacters", List.of("tsukuyomi", "yuri", "freja", "nagi", "misaki",
                "naoto", "katou", "wilhelm", "motoki"));
        receipt.put("preservedCharacters", includeSou ? List.of("sou") : List.of());
        receipt.put("runtimeValidated", false);
        var characters = new java.util.ArrayList<>(List.of("tsukuyomi", "yuri", "freja", "nagi", "misaki", "naoto",
                "katou", "wilhelm", "motoki"));
        if (includeSou) characters.add("sou");
        if (extension.containsKey("alternateVoicePac")) {
            characters.add("tooru");
            if (List.of("trio", "second", "eight").contains(extension.get("packageKind"))) {
                characters.addAll(List.of("genha", "yagisawa", "bachelor"));
            }
            if (List.of("second", "eight").contains(extension.get("packageKind"))) {
                characters.addAll(List.of("quwon", "ayane", "tukina"));
            }
            if ("eight".equals(extension.get("packageKind"))) {
                characters.addAll(List.of("leviathan", "leviathan2"));
            }
            receipt.putAll(extension);
        }
        receipt.put("characters", characters);
        long start = System.nanoTime();
        build.complete(receipt);
        log.info("构建清单及旧批次回收耗时 {} ms，记录写入 {}", elapsedMillis(start), buildRoot.resolve("build.json"));
    }

    static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[1024 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    // 2. tsukuyomi
    private MenuOverrideSpec tsukuyomiMenuOverrideSpec() {
        return new MenuOverrideSpec(
                25,
                24,
                List.of(
                        "MOD_001_HELL_TSUKUYOMI_001.png",
                        "MOD_001_HELL_MEKA_TSUKUYOMI_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_Sakurabi_001.png",
                        "MOD_001_SelectMekaMenuMeka_Sakurabi_002.png"
                ),
                MenuLayoutPolicy.HELL_TSUKUYOMI,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 3. yuri
    private MenuOverrideSpec yuriMenuOverrideSpec() {
        return new MenuOverrideSpec(
                26,
                25,
                List.of(
                        "MOD_001_HELL_YURI_001.png",
                        "MOD_001_HELL_MEKA_YURI_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_GrimmTail_001.png",
                        "MOD_001_SelectMekaMenuMeka_GrimmTail_002.png"
                ),
                MenuLayoutPolicy.HELL_YURI,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 4. freja
    private MenuOverrideSpec frejaMenuOverrideSpec() {
        return new MenuOverrideSpec(
                27,
                26,
                List.of(
                        "MOD_001_HELL_FREJA_001.png",
                        "MOD_001_HELL_MEKA_FREJA_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_Strjeljets_001.png",
                        "MOD_001_SelectMekaMenuMeka_Strjeljets_002.png"
                ),
                MenuLayoutPolicy.HELL_FREJA,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 5. nagi
    private MenuOverrideSpec nagiMenuOverrideSpec() {
        return new MenuOverrideSpec(
                28,
                27,
                List.of(
                        "MOD_001_HELL_NAGI_001.png",
                        "MOD_001_HELL_MEKA_NAGI_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_EdelWeiss_001.png",
                        "MOD_001_SelectMekaMenuMeka_EdelWeiss_002.png"
                ),
                MenuLayoutPolicy.HELL_NAGI,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 6. misaki
    private MenuOverrideSpec misakiMenuOverrideSpec() {
        return new MenuOverrideSpec(
                29,
                28,
                List.of(
                        "MOD_001_HELL_MISAKI_001.png",
                        "MOD_001_HELL_MEKA_MISAKI_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_Misaki_001.png",
                        "MOD_001_SelectMekaMenuMeka_Misaki_002.png"
                ),
                MenuLayoutPolicy.HELL_MISAKI,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 7. naoto
    private MenuOverrideSpec naotoMenuOverrideSpec() {
        return new MenuOverrideSpec(
                30,
                29,
                List.of(
                        "MOD_001_HELL_NAOTO_001.png",
                        "MOD_001_HELL_MEKA_NAOTO_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_Shiden_001.png",
                        "MOD_001_SelectMekaMenuMeka_Shiden_002.png"
                ),
                MenuLayoutPolicy.HELL_NAOTO,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 8. katou
    private MenuOverrideSpec katouMenuOverrideSpec() {
        return new MenuOverrideSpec(
                31,
                30,
                List.of(
                        "MOD_001_HELL_KATOU_001.png",
                        "MOD_001_HELL_MEKA_KATOU_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_MorgueMan_001.png",
                        "MOD_001_SelectMekaMenuMeka_MorgueMan_002.png"
                ),
                MenuLayoutPolicy.HELL_KATOU,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 9. wilhelm
    private MenuOverrideSpec wilhelmMenuOverrideSpec() {
        return new MenuOverrideSpec(
                32,
                31,
                List.of(
                        "MOD_001_HELL_WILHELM_001.png",
                        "MOD_001_HELL_MEKA_WILHELM_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_Gestoeber_001.png",
                        "MOD_001_SelectMekaMenuMeka_Gestoeber_002.png"
                ),
                MenuLayoutPolicy.HELL_WILHELM,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 10. motoki
    private MenuOverrideSpec motokiMenuOverrideSpec() {
        return new MenuOverrideSpec(
                33,
                32,
                List.of(
                        "MOD_001_HELL_MOTOKI_001.png",
                        "MOD_001_HELL_MEKA_MOTOKI_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_Shinatsuhiko_001.png",
                        "MOD_001_SelectMekaMenuMeka_Shinatsuhiko_002.png"
                ),
                MenuLayoutPolicy.HELL_MOTOKI,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

    // 11. sou
    private MenuOverrideSpec souMenuOverrideSpec() {
        return new MenuOverrideSpec(
                34,
                33,
                List.of(
                        "MOD_001_HELL_SOU_001.png",
                        "MOD_001_HELL_MEKA_SOU_001.png"
                ),
                List.of(
                        "MOD_001_SelectMekaMenuMeka_Schwertiger_001.png",
                        "MOD_001_SelectMekaMenuMeka_Schwertiger_002.png"
                ),
                MenuLayoutPolicy.HELL_SOU,
                MenuLayoutPolicy.ORIGIN_CENTER
        );
    }

}
