package com.giga.nexas.transfer.bfe2bsdx.campaign;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.stage.model.StageFormat;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Install only verified campaign files. The caller owns the Neko build directory. */
public final class CampaignAssets {
    private CampaignAssets() {}

    public static void install(Path directory, Path output) throws IOException {
        // Generated alongside the managed output by nightmare_assets.py. No
        // arbitrary file from this directory can enter the cumulative archive.
        var names = new java.util.HashSet<>(List.of("BGM.dat", "SurvivalMap.dat",
                "SurvivalMekaMain.dat", "SurvivalMekaZako.dat"));
        if (!directory.toRealPath().equals(directory)) throw new IOException("Unexpected campaign input path");
        var music = Files.readAllBytes(directory.resolve("BGM.dat"));
        var io = new BsdxBinService();
        var rows = ((Dat) io.parse(directory.resolve("BGM.dat").toString(), StageFormat.CHARSET.name()).getData()).getData();
        byte[] stock = Files.readAllBytes(Path.of("src/main/resources/game/bsdx/dat/BGM.dat"));
        if (rows.size() != 125 || music.length < stock.length
                || !java.util.Arrays.equals(music, 0, stock.length, stock, 0, stock.length)) {
            throw new IOException("Unexpected BGM table");
        }
        for (var row : rows.subList(92, rows.size())) {
            String name = row.get(0).toString();
            if (!name.matches("NXBHE[0-9]{2}|NXBF(?:HELL|[0-9]{2})") || !names.add(name + ".ogg"))
                throw new IOException("Invalid campaign music name");
        }
        for (int id = BfeRoster.FIRST_BFE_MAP; id < BfeRoster.MAP_CAPACITY; id++) {
            String key = StageMaps.find(id).resource();
            names.add(key + ".map");
            names.add(key + "_f.png");
            names.add("T_" + key + ".bmp");
        }
        for (String name : names.stream().sorted().toList()) {
            Path source = directory.resolve(name);
            if (!source.equals(source.toRealPath()) || !Files.isRegularFile(source))
                throw new IOException("Invalid campaign input " + name);
            Files.copy(source, output.resolve(name));
        }
    }
}
