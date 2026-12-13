package com.giga.nexas.transfer.bfe2bsdx;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bfe.BfeEquipmentInfo;
import com.giga.nexas.dto.bfe.BfeWaz;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.voice.TooruVoiceEligibility;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;
import com.giga.nexas.transfer.util.NamedModPacks;
import com.giga.nexas.util.PacUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A fresh job owns all of its output. Its inputs are the already composed DX files and EXE. */
public final class TooruBuild {
    public record Request(Path baseline, Path exe, Path resources, Path ps2, Path output) {}
    public record Result(Path exe, Path assets, Path pac, Path alternate, Path sourceMap) {}
    record WeaponSource(int dxRow, String name, int dxAction, Integer bfeAction, String bfeName,
                        Integer descriptionRow, String descriptionOrigin) {}

    private TooruBuild() {}

    public static Result build(Request request, boolean full) throws IOException {
        Path output = request.output().toAbsolutePath().normalize();
        Path target = Path.of("target").toRealPath();
        if (!output.startsWith(target) || !output.getParent().toRealPath().startsWith(target))
            throw new IOException("BFE build must use a fresh directory within target");
        for (Path input : List.of(request.baseline(), request.resources(), request.ps2())) {
            if (output.startsWith(input.toRealPath())) throw new IOException("BFE output overlaps input: " + input);
        }
        Files.createDirectory(output);
        Path assets = output.resolve("assets");
        var pipeline = new TooruGraftPipeline();
        pipeline.writeOverlay(request.baseline(), request.resources(), request.ps2(), assets);
        Path sourceMap = output.resolve("weapon-sources.json");
        var actor = (Mek) new BsdxBinService().parse(assets.resolve("Tooru.mek").toString(), "windows-31j").getData();
        var sources = weaponSources(actor, request.ps2());
        String report = new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(sources);
        Files.writeString(sourceMap, report.replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n");
        Path exe = output.resolve("BaldrSky.exe");
        Files.write(exe, TooruVoiceEligibility.apply(Files.readAllBytes(request.exe())));
        Path other = Files.createDirectory(output.resolve("alternate"));
        Path bank = other.resolve("voice");
        pipeline.writeAlternateBank(assets, request.resources(), request.ps2(), bank);
        Path alternate = pack(bank, NamedModPacks.ALTERNATE);
        if (full) {
            try (var paths = Files.list(request.baseline())) {
                for (Path input : paths.filter(Files::isRegularFile).toList()) {
                    Path dest = assets.resolve(input.getFileName());
                    if (!Files.exists(dest)) Files.copy(input, dest);
                }
            }
        }
        // 整包内含 BHE 基线，差分包依赖同一版 BHE，二者是互斥的 03 来源。
        NamedModPacks.install(assets);
        return new Result(exe, assets, pack(assets, NamedModPacks.TOORU), alternate, sourceMap);
    }

    static List<WeaponSource> weaponSources(Mek actor, Path ps2) throws IOException {
        var descriptions = BfeEquipmentInfo.read(ps2.resolve("dat/EquipmentInfo.DAT")).getDescriptions();
        var actions = BfeWaz.read(ps2.resolve("waz/TOORU.WAZ")).getActions();
        List<WeaponSource> rows = new ArrayList<>();
        for (var entry : actor.getMekWeaponInfoMap().entrySet()) {
            int row = entry.getKey();
            var weapon = entry.getValue();
            if (weapon.getWeaponCategory() == 2) {
                rows.add(new WeaponSource(row, weapon.getWeaponName(), weapon.getWazSequence(),
                        null, null, null, "DX initializer"));
                continue;
            }
            // BFE stores three levels for each of the 63 standard moves. The three marker
            // levels share one unused description, followed by one entry per Force Crash.
            int action = row < 63 ? 3 * row + 2 : 189 + row - 63;
            int description = row < 63 ? row : Math.max(63, row - 2);
            String origin = descriptions.get(description).equals(weapon.getWeaponDescription()) ? "PS2" : "DX variant";
            rows.add(new WeaponSource(row, weapon.getWeaponName(), weapon.getWazSequence(),
                    action, actions.get(action).getName(), description, origin));
        }
        return rows;
    }

    private static Path pack(Path folder, String name) throws IOException {
        PacUtil.pack(folder.toString(), "4", folder.getParent());
        Path result = folder.resolveSibling(folder.getFileName() + ".pacNew");
        PacDeliveryVerifier.verify(folder, result);
        return Files.move(result, folder.resolveSibling(name));
    }
}
