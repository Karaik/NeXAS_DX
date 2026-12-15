package com.giga.nexas.transfer.bhe2bsdx.meka.followup.pack;

import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiImportedAssetSet;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiPacPackPlan;
import com.giga.nexas.transfer.util.BaldrSkyCrashDumpScriptWriter;
import com.giga.nexas.transfer.util.NamedModPacks;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.AssetDeliveryValidator;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public class PackUpdatePacStep {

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
            plan.setPackLog(PacDeliveryVerifier.pack(sourceFolder, request.getPacCompressMode()));
            Path pacNew = sourceFolder.resolveSibling(sourceFolder.getFileName() + ".pacNew");
            Path outputPac = sourceFolder.resolveSibling(request.isNamedModPack() ? NamedModPacks.BHE : "Update3.pac");
            Files.move(pacNew, outputPac, StandardCopyOption.REPLACE_EXISTING);
            BaldrSkyCrashDumpScriptWriter.writeScripts(outputPac.getParent());
            plan.setOutputPacPath(outputPac);
            plan.setPacked(true);
            return plan;
        } catch (IOException e) {
            throw new IllegalStateException("BHE 封包失败: " + sourceFolder, e);
        }
    }
}
