package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.voice.TooruVoiceInstaller;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.PadBaselineMekMaterialStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.util.PacUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Build the player overlay from a completed Tooru stage. Meka IDs and player button count stay fixed. */
public final class TrioBuild {
    public record Result(Path exe, Path assets, Path pac, Path alternate) {}
    private record Player(int id, String previous, String name) {}
    private static final List<Player> PLAYERS = List.of(
            new Player(77, "Zako113a", "Genha"),
            new Player(76, "Zako112a", "Yagisawa"),
            new Player(65, "Zako001a", "Bachelor"));
    private static final String ENCODING = "windows-31j";
    private final BsdxBinService io = new BsdxBinService();
    private final TsukuyomiBsdxBaselineBundle groups = new TsukuyomiBsdxBaselineBundle();
    private final Path baseline, trio, assets;

    private TrioBuild(Path baseline, Path trio, Path assets) {
        this.baseline = baseline;
        this.trio = trio;
        this.assets = assets;
    }

    public static Result build(Path baseline, Path sourceExe, Path resources, Path output) throws IOException {
        Path root = output.toAbsolutePath().normalize();
        Path target = Path.of("target").toRealPath();
        if (!root.startsWith(target) || !root.getParent().toRealPath().equals(root.getParent())
                || root.startsWith(baseline.toRealPath()) || root.startsWith(resources.toRealPath())) {
            throw new IOException("Trio output must be a separate managed directory under target");
        }
        Files.createDirectory(root);
        Path assets = Files.createDirectory(root.resolve("assets"));
        Path exe = root.resolve("BaldrSky.exe");
        byte[] voiced = TrioVoiceEligibility.apply(Files.readAllBytes(sourceExe));
        Files.write(exe, TrioDefaultGear.apply(voiced));
        var stage = new TrioBuild(baseline, resources.resolve("trio"), assets);
        stage.assemble();
        // Keep only one loose asset tree. Both archives differ only in Tooru's voice bank.
        var voices = stage.groups.getBatVoiceGrp();
        var original = voices.getVoiceList().get(41);
        TooruVoiceInstaller.switchBank(voices, Path.of("src/main/resources/game/bfe/ps2"),
                resources.resolve("voice"), true);
        stage.write("BatVoice.grp", voices);
        Path alternate = stage.pack(Files.createDirectory(root.resolve("alternate")));
        voices.getVoiceList().set(41, original);
        stage.write("BatVoice.grp", voices);
        Path pac = stage.pack(root);
        return new Result(exe, assets, pac, alternate);
    }

    private void assemble() throws IOException {
        groups.setMekaGroupGrp(read(baseline, "MekaGroup.grp", MekaGroupGrp.class));
        groups.setWazaGroupGrp(read(baseline, "WazaGroup.grp", WazaGroupGrp.class));
        groups.setSpriteGroupGrp(read(baseline, "SpriteGroup.grp", SpriteGroupGrp.class));
        groups.setSeGroupGrp(read(baseline, "SeGroup.grp", SeGroupGrp.class));
        groups.setBatVoiceGrp(read(baseline, "BatVoice.grp", BatVoiceGrp.class));
        require(groups.getMekaGroupGrp().getMekaList().size() == 114
                && groups.getWazaGroupGrp().getWazaList().size() == 122
                && groups.getSpriteGroupGrp().getSpriteList().size() == 152
                && groups.getBatVoiceGrp().getVoiceList().size() == 42, "Unexpected Tooru group layout");
        Path actions = trio.resolve("actions");
        var catalog = new ObjectMapper().readTree(actions.resolve("actions.json").toFile());
        mergeEffects(actions, catalog);
        Dat meka = read(baseline, "Meka.dat", Dat.class);
        Dat gear = read(baseline, "WeaponEquip.dat", Dat.class);
        Dat budget = read(baseline, "BQMekaMemory.dat", Dat.class);
        require(gear.getData().size() == 114 && budget.getData().size() == 114, "Unexpected actor tables");
        for (Player player : PLAYERS) {
            JsonNode actor = catalog.required("characters").required(player.name.toLowerCase(Locale.ROOT));
            installPlayer(player, actor, gear, meka, budget);
        }
        installSprite("EFFECT", "TrioEft", "TRIO_EFT");
        write("Meka.dat", meka);
        write("WeaponEquip.dat", gear);
        write("BQMekaMemory.dat", budget);
        write("MekaGroup.grp", groups.getMekaGroupGrp());
        write("WazaGroup.grp", groups.getWazaGroupGrp());
        write("SpriteGroup.grp", groups.getSpriteGroupGrp());
        write("SeGroup.grp", groups.getSeGroupGrp());
        padMaterials();
        TrioMenu.install(baseline, assets, trio.resolve("media"), PLAYERS.stream().mapToInt(Player::id).toArray());
        TrioOpponents.install(baseline, assets);
    }

    private void installPlayer(Player player, JsonNode actor, Dat gear, Dat meka, Dat budget) throws IOException {
        int id = player.id;
        String name = player.name;
        var row = groups.getMekaGroupGrp().getMekaList().get(id);
        require(player.previous.equalsIgnoreCase(row.getMekaName())
                && gear.getData().get(id).stream().allMatch(v -> v.equals(-1)), "Occupied player slot " + id);
        row.setMekaName(name);
        row.setMekaCodeName(name.toUpperCase(Locale.ROOT));
        var matches = meka.getData().stream().filter(r -> r.get(0).equals(id)).toList();
        require(matches.size() == 1, "Missing or duplicate Meka row " + id);
        matches.get(0).set(1, 150);
        budget.getData().set(id, new ArrayList<>(budget.getData().get(10)));

        var waza = groups.getWazaGroupGrp().getWazaList();
        var voices = groups.getBatVoiceGrp();
        int sprite = groups.getSpriteGroupGrp().getSpriteList().size();
        Mek mek = TrioMek.build(baseline, name, actor, waza.size(), sprite, voices.getVoiceList().size());
        Waz waz = read(trio.resolve("actions"), name + ".waz", Waz.class);
        TrioVoice.install(voices, mek, waz, name, trio.resolve("media"), assets);
        var entry = new WazaGroupGrp.WazaGroupEntry();
        entry.setExistFlag(1);
        entry.setWazaName(mek.getMekBasicInfo().getPilotNameKanji());
        entry.setWazaDisplayName(name);
        entry.setWazaCodeName(row.getMekaCodeName());
        entry.setParam(waz.getSkillList().size());
        waza.add(entry);
        installSprite(row.getMekaCodeName(), name, row.getMekaCodeName());
        List<Object> equip = new ArrayList<>();
        for (var index : actor.required("loadout")) equip.add(index.intValue());
        equip.add(actor.required("fc").intValue());
        equip.add(actor.required("weapons").size());
        require(equip.size() == 14, "Loadout size " + name);
        for (int i = 0; i < equip.size(); i++) {
            var weapon = mek.getMekWeaponInfoMap().get((Integer) equip.get(i));
            require(weapon != null && weapon.getWeaponCategory() == Math.max(0, i - 11),
                    "Invalid initial equipment " + name + " slot " + i);
        }
        gear.getData().set(id, equip);
        write(name + ".mek", mek);
        write(name + ".waz", waz);
    }

    private void installSprite(String folder, String name, String code) throws IOException {
        Path source = trio.resolve("sprites").resolve(folder);
        String file = name + ".spm";
        var spm = read(source, file, Spm.class);
        copyNew(source, file);
        for (var image : spm.getImageData()) copyNew(source.resolve("png"), image.getImageName());
        var entry = new SpriteGroupGrp.SpriteGroupEntry();
        entry.setExistFlag(1);
        entry.setSpriteFileName(file);
        entry.setSpriteCodeName(code);
        entry.setParam(0);
        groups.getSpriteGroupGrp().getSpriteList().add(entry);
    }

    private void copyNew(Path source, String file) throws IOException {
        require(Path.of(file).getFileName().toString().equals(file), "Invalid asset name");
        Path input = source.resolve(file);
        Path output = assets.resolve(file);
        if (Files.exists(baseline.resolve(file))) {
            require(Files.mismatch(baseline.resolve(file), input) == -1, "Baseline asset collision " + file);
        }
        if (Files.exists(output)) require(Files.mismatch(output, input) == -1, "Asset collision " + file);
        else Files.copy(input, output);
    }

    private void mergeEffects(Path actions, JsonNode catalog) throws IOException {
        var list = groups.getWazaGroupGrp().getWazaList();
        for (int index : List.of(2, 4, 6)) {
            var group = list.get(index);
            String name = group.getWazaDisplayName() + ".waz";
            Path file = actions.resolve(name);
            long prefix = Files.size(baseline.resolve(name));
            require(Files.mismatch(baseline.resolve(name), file) == prefix, "Changed shared prefix " + name);
            var host = read(actions, name, Waz.class);
            group.setParam(host.getSkillList().size());
            Files.copy(file, assets.resolve(name));
        }
        var sounds = groups.getSeGroupGrp().getSeList().get(37).getSeItems();
        for (var sound : catalog.required("se")) {
            require(sound.required("category").intValue() == 37 && sound.required("index").intValue() == sounds.size(),
                    "Shared sound table changed");
            String file = sound.required("file").asText();
            var item = new SeGroupGrp.SeGroupItem();
            item.setExistFlag(1);
            item.setSeItemName(sound.required("name").asText());
            item.setSeItemCodeName("BFE3_" + sounds.size());
            item.setSeFileName(file.substring(0, file.length() - 4));
            sounds.add(item);
            copyNew(actions, file);
        }
    }

    private void padMaterials() throws IOException {
        var pad = new PadBaselineMekMaterialStep();
        try (var files = Files.list(baseline)) {
            for (Path file : files.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mek")).toList()) {
                String name = file.getFileName().toString();
                Mek mek = read(baseline, name, Mek.class);
                pad.padMaterialBlock(mek, groups);
                write(name, mek);
            }
        }
        int sprites = groups.getSpriteGroupGrp().getSpriteList().size();
        int voices = groups.getBatVoiceGrp().getVoiceList().size();
        var program = read(baseline, "ProgramMaterial.grp", ProgramMaterialGrp.class);
        while (program.getArray1().size() < sprites) program.getArray1().add(new ProgramMaterialGrp.IntArray());
        while (program.getArray3().size() < voices) program.getArray3().add(new ProgramMaterialGrp.IntArray());
        write("ProgramMaterial.grp", program);
        var maps = read(baseline, "MapGroup.grp", MapGroupGrp.class);
        for (var map : maps.getGroupList()) {
            if (map.getExistFlag() == 0) continue;
            while (map.getArray1().size() < sprites) map.getArray1().add(new MapGroupGrp.IntArray());
            while (map.getArray3().size() < voices) map.getArray3().add(new MapGroupGrp.IntArray());
        }
        write("MapGroup.grp", maps);
    }

    private <T> T read(Path folder, String name, Class<T> type) throws IOException {
        return type.cast(io.parse(folder.resolve(name).toString(), ENCODING).getData());
    }

    private void write(String name, Bsdx value) throws IOException {
        io.generate(assets.resolve(name).toString(), value, ENCODING);
    }

    private Path pack(Path directory) throws IOException {
        PacUtil.pack(assets.toString(), "4", assets.getParent());
        Path produced = assets.resolveSibling("assets.pacNew");
        PacDeliveryVerifier.verify(assets, produced);
        return Files.move(produced, directory.resolve("Update7.pac"));
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
