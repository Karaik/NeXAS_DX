package com.giga.nexas.transfer.bhe2bsdx.meka.followup.pack;

import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiImportedAssetSet;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiPacPackPlan;
import com.giga.nexas.transfer.util.BaldrSkyCrashDumpScriptWriter;
import com.giga.nexas.transfer.util.NamedModPacks;
import com.giga.nexas.util.PacUtil;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.AssetDeliveryValidator;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public class PackUpdatePacStep {

    
    private static final long PAC_NEW_WAIT_TIMEOUT_MS = 5000;

    public TsukuyomiPacPackPlan packUpdatePac(TsukuyomiGraftRequest request, TsukuyomiImportedAssetSet importedAssetSet) {
        TsukuyomiPacPackPlan plan = new TsukuyomiPacPackPlan();
        if (request == null || importedAssetSet == null || importedAssetSet.getOutputRootDir() == null) {
            return plan;
        }

        AssetDeliveryValidator.validate(request, importedAssetSet);
        if (!request.isPackUpdatePac()) {
            Path sourceFolder = importedAssetSet.getOutputRootDir().toAbsolutePath().normalize();
            plan.setSourceFolder(sourceFolder);
            plan.setCompressMode(request.getPacCompressMode());
            plan.setPacked(false);
            return plan;
        }

        Path sourceFolder = importedAssetSet.getOutputRootDir().toAbsolutePath().normalize();
        plan.setSourceFolder(sourceFolder);
        plan.setCompressMode(request.getPacCompressMode());

        try {
            if (request.isNamedModPack()) NamedModPacks.install(sourceFolder);
            Path stalePacNew = sourceFolder.resolveSibling(sourceFolder.getFileName().toString() + ".pacNew");
            if (Files.exists(stalePacNew)) throw new IllegalStateException("拒绝复用旧 pacNew: " + stalePacNew);
            String packLog = PacUtil.pack(sourceFolder.toString(), request.getPacCompressMode(), sourceFolder.getParent());
            plan.setPackLog(packLog);

            Path pacNew = sourceFolder.resolveSibling(sourceFolder.getFileName().toString() + ".pacNew");
            if (!waitForFile(pacNew, PAC_NEW_WAIT_TIMEOUT_MS)) {
                throw new IllegalStateException("PacUtil.pack 已执行，但未找到 pacNew: " + pacNew);
            }

            Path outputPac = sourceFolder.resolveSibling(request.isNamedModPack() ? NamedModPacks.BHE : "Update3.pac");
            PacDeliveryVerifier.verify(sourceFolder, pacNew);
            Files.move(pacNew, outputPac, StandardCopyOption.REPLACE_EXISTING);
            BaldrSkyCrashDumpScriptWriter.writeScripts(outputPac.getParent());
            plan.setOutputPacPath(outputPac);
            plan.setPacked(true);
            return plan;
        } catch (IOException e) {
            throw new IllegalStateException("BHE 封包失败: " + sourceFolder, e);
        }
    }

    private boolean waitForFile(Path path, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(path)) {
                return true;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Files.exists(path);
            }
        }
        return Files.exists(path);
    }
}
