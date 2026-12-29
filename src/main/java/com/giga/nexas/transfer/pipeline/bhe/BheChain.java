package com.giga.nexas.transfer.pipeline.bhe;

import com.giga.nexas.transfer.bhe2bsdx.meka.BheActor;
import com.giga.nexas.transfer.bhe2bsdx.meka.freja.FrejaTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.katou.KatouTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.misaki.MisakiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.motoki.MotokiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.nagi.NagiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.naoto.NaotoTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.BheAssetWorkspace;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.TsukuyomiTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuOverrideSpec;
import com.giga.nexas.transfer.bhe2bsdx.meka.wilhelm.WilhelmTransfer;
import com.giga.nexas.transfer.bhe2bsdx.meka.yuri.YuriTransfer;
import com.giga.nexas.transfer.bhe2bsdx.model.followup.FollowupGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.freja.FrejaGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.katou.KatouGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.misaki.MisakiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.motoki.MotokiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.nagi.NagiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.naoto.NaotoGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.sou.SouGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftResult;
import com.giga.nexas.transfer.bhe2bsdx.model.wilhelm.WilhelmGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.yuri.YuriGraftRequest;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;

/** 只有正在构建的角色可以改动共享资源。续接点只复用指定角色之前的前缀。 */
@Slf4j
final class BheChain {
    static final Path MEDIA = Path.of("D:/BDY/NeXAS_Resources/bhe_resources");
    private final Path root;
    private final AkaoGraftResult jinki;
    private final BheAssetWorkspace workspace;
    private final boolean packFinal;
    private final String startAt;
    private final String inputs;
    private boolean reusing;
    private TsukuyomiGraftResult previous;

    BheChain(Path root, AkaoGraftResult jinki, String from, boolean packFinal) throws IOException {
        this.root = root;
        this.jinki = jinki;
        this.packFinal = packFinal;
        Path finalStage = Files.createDirectory(root.resolve(BheActor.SOU.code()));
        Path assets = finalStage.resolve("assets");
        workspace = BheAssetWorkspace.create(assets);
        startAt = from.toUpperCase(Locale.ROOT);
        if (!packFinal && BheActor.ORDER.indexOf(startAt) > 0) {
            inputs = BheCheckpoint.inputs(startAt, jinki.getImportedAssetSet().getOutputRootDir());
            previous = BheCheckpoint.loadPrevious(root, assets, startAt, inputs);
            reusing = previous != null;
            log.info("{} 续接点{}", startAt, reusing ? "已复用" : "不可用，将重建前序角色");
        } else {
            inputs = null;
        }
    }

    TsukuyomiGraftResult run() throws IOException {
        for (BheActor actor : BheActor.values()) {
            previous = switch (actor) {
                case TSUKUYOMI -> append(new TsukuyomiGraftRequest(), actor.menu(), TsukuyomiTransfer::process);
                case YURI -> append(new YuriGraftRequest(), actor.menu(), YuriTransfer::process);
                case FREJA -> append(new FrejaGraftRequest(), actor.menu(), FrejaTransfer::process);
                case NAGI -> append(new NagiGraftRequest(), actor.menu(), NagiTransfer::process);
                case MISAKI -> append(new MisakiGraftRequest(), actor.menu(), MisakiTransfer::process);
                case NAOTO -> append(new NaotoGraftRequest(), actor.menu(), NaotoTransfer::process);
                case KATOU -> append(new KatouGraftRequest(), actor.menu(), KatouTransfer::process);
                case WILHELM -> append(new WilhelmGraftRequest(), actor.menu(), WilhelmTransfer::process);
                case MOTOKI -> append(new MotokiGraftRequest(), actor.menu(), MotokiTransfer::process);
                case SOU -> append(souRequest(), actor.menu(), SouTransfer::process);
            };
        }
        return previous;
    }

    private static SouGraftRequest souRequest() {
        var request = new SouGraftRequest();
        request.setMapAppendEnabled(true);
        request.setBheMapGroupPath(Path.of("src/main/resources/game/bhe/grp/mapgroup.grp"));
        request.setBheMapDir(Path.of("src/main/resources/game/bhe/map"));
        request.setBheStaticResourceRoot(MEDIA);
        return request;
    }

    private <Q extends TsukuyomiGraftRequest, R extends TsukuyomiGraftResult>
    TsukuyomiGraftResult append(Q request, MenuOverrideSpec menu, Function<Q, R> transfer) throws IOException {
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
        request.setNamedModPack(name.equals(BheActor.SOU.code()));
        request.setPackUpdatePac(packFinal && name.equals(BheActor.SOU.code()));
        long start = System.nanoTime();
        var result = transfer.apply(request);
        log.info("BHE {} 完成，耗时 {} ms", name, (System.nanoTime() - start) / 1_000_000);
        return result;
    }
}
