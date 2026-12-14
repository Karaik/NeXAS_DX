package com.giga.nexas.transfer.bfe2bsdx;

import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.menu.TooruMenu;
import com.giga.nexas.transfer.bfe2bsdx.voice.TooruVoiceInstaller;
import com.giga.nexas.transfer.util.InitializerRadialLines;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.PadBaselineMekMaterialStep;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Joins the DX-ready Tooru release with the flat post-Sou build and PS2 voice sources. */
public final class TooruGraftPipeline {
    public static final int MEKA_ID = 10; // Sora2 is unused in the DX player and equipment tables.
    private static final String ENCODING = "windows-31j";
    private static final Path VANILLA = Path.of("src/main/resources/game/bsdx");
    private final BsdxBinService io = new BsdxBinService();

    public void writeOverlay(Path baseline, Path resources, Path ps2, Path output) throws IOException {
        Path donor = resources.resolve("dx");
        if (Files.exists(output)) throw new IOException("Expected a fresh BFE output directory: " + output);
        Files.createDirectories(output);
        var groups = new TsukuyomiBsdxBaselineBundle();
        groups.setMekaGroupGrp(read(baseline, "MekaGroup.grp", MekaGroupGrp.class));
        groups.setWazaGroupGrp(read(baseline, "WazaGroup.grp", WazaGroupGrp.class));
        groups.setSpriteGroupGrp(read(baseline, "SpriteGroup.grp", SpriteGroupGrp.class));
        groups.setSeGroupGrp(read(baseline, "SeGroup.grp", SeGroupGrp.class));
        groups.setBatVoiceGrp(read(baseline, "BatVoice.grp", BatVoiceGrp.class));
        boolean installed = registerActor(groups.getMekaGroupGrp(), donor);
        registerSprites(groups.getSpriteGroupGrp(), donor);
        registerSounds(groups.getSeGroupGrp(), donor, installed);

        var mek = read(donor, "Tooru.mek", Mek.class);
        var waz = read(donor, "Tooru.waz", Waz.class);
        var sourceGroups = read(donor, "WazaGroup.grp", WazaGroupGrp.class);
        var originalGroups = read(VANILLA.resolve("grp"), "WazaGroup.grp", WazaGroupGrp.class);
        var merger = new TooruActions(originalGroups, sourceGroups, groups.getWazaGroupGrp(), installed);
        for (String file : List.of("Tama02.waz", "Tama04.waz", "Laser.waz")) {
            merger.accept(file, read(baseline, file, Waz.class), read(donor, file, Waz.class));
        }
        merger.merge(mek, waz);
        InitializerRadialLines.addMissing("Tooru.waz", waz);
        for (var entry : merger.shared().entrySet()) write(output, entry.getKey(), entry.getValue());

        var clips = TooruVoiceInstaller.install(mek, waz, groups.getBatVoiceGrp(),
                ps2, resources.resolve("voice"), false);
        for (var clip : clips) Files.copy(clip, output.resolve(clip.getFileName()));
        write(output, "BatVoice.grp", groups.getBatVoiceGrp());
        write(output, "MekaGroup.grp", groups.getMekaGroupGrp());
        write(output, "SpriteGroup.grp", groups.getSpriteGroupGrp());
        write(output, "SeGroup.grp", groups.getSeGroupGrp());
        write(output, "WazaGroup.grp", groups.getWazaGroupGrp());
        write(output, "Tooru.waz", waz);
        syncMaterials(groups, mek, baseline, output);
        TooruMenu.apply(baseline, donor, resources.resolve("image"), output);
        var weights = read(baseline, "BQMekaMemory.dat", Dat.class);
        // Use the scheduling weight of the previous appended character for this formerly empty slot.
        var last = weights.getData().get(groups.getMekaGroupGrp().getMekaList().size() - 1);
        if (!installed && weights.getData().get(MEKA_ID).get(0).equals(0)) {
            weights.getData().set(MEKA_ID, new ArrayList<>(last));
        }
        write(output, "BQMekaMemory.dat", weights);
        // Only the files explicitly shipped with this mod belong to its media set. Extra files
        // in a user's extraction directory must not shadow the assembled game.
        for (var row : Files.readAllLines(Path.of("tools/bfe_source/dx-v1.1.0.sha256"))) {
            String filename = row.split("  ", 2)[1];
            String name = filename.toLowerCase(Locale.ROOT);
            if (!(name.endsWith(".png") || name.endsWith(".ogg") || name.endsWith(".spm"))) continue;
            if (name.equals("selectmekamenumeka.spm")) continue;
            Path file = donor.resolve(filename);
            Path original = baseline.resolve(filename);
            if (Files.exists(original) && Files.mismatch(original, file) != -1) {
                throw new IOException("Conflicting resource: " + filename);
            }
            Files.copy(file, output.resolve(filename));
        }
    }

    public void writeAlternateBank(Path overlay, Path resources, Path ps2, Path output) throws IOException {
        Files.createDirectory(output);
        var voices = read(overlay, "BatVoice.grp", BatVoiceGrp.class);
        for (Path clip : TooruVoiceInstaller.switchBank(voices, ps2, resources.resolve("voice"), true)) {
            Files.copy(clip, output.resolve(clip.getFileName()));
        }
        write(output, "BatVoice.grp", voices);
    }

    private boolean registerActor(MekaGroupGrp table, Path donor) throws IOException {
        var existing = table.getMekaList().get(MEKA_ID);
        var source = read(donor, "MekaGroup.grp", MekaGroupGrp.class).getMekaList().get(MEKA_ID);
        if (!"TOORU".equals(source.getMekaCodeName())) throw new IOException("Tooru release not found");
        if (existing.equals(source)) return true;
        if (!"SORA2".equals(existing.getMekaCodeName())) throw new IOException("Sora2 slot is in use");
        table.getMekaList().set(MEKA_ID, source);
        return false;
    }

    private void registerSprites(SpriteGroupGrp table, Path donor) throws IOException {
        var source = read(donor, "SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList();
        var sprites = table.getSpriteList();
        for (int i = 0; i < source.size(); i++) {
            var addition = source.get(i);
            if (!List.of("TOORU", "TOORU_EFT").contains(Objects.toString(addition.getSpriteCodeName(), ""))) continue;
            var old = sprites.get(i);
            if (old.getExistFlag() != 0 && !old.equals(addition)) throw new IOException("Occupied sprite slot " + i);
            sprites.set(i, addition);
        }
    }

    private void registerSounds(SeGroupGrp table, Path donor, boolean installed) throws IOException {
        var original = read(VANILLA.resolve("grp"), "SeGroup.grp", SeGroupGrp.class).getSeList();
        var source = read(donor, "SeGroup.grp", SeGroupGrp.class).getSeList();
        // The release adds effects within Udagawa's existing category; native event IDs are absolute.
        int index = 37;
        var prefix = original.get(index).getSeItems();
        var target = table.getSeList().get(index).getSeItems();
        var sounds = source.get(index).getSeItems();
        if (target.size() < prefix.size() || sounds.size() < prefix.size()
                || !prefix.equals(target.subList(0, prefix.size())) || !prefix.equals(sounds.subList(0, prefix.size()))) {
            throw new IOException("Udagawa sound table has a conflicting prefix");
        }
        if (target.size() == prefix.size() && !installed) target.addAll(sounds.subList(prefix.size(), sounds.size()));
        else if (target.size() < sounds.size() || !sounds.equals(target.subList(0, sounds.size()))) {
            throw new IOException("Another mod occupies Tooru's sound IDs");
        }
    }

    private void syncMaterials(TsukuyomiBsdxBaselineBundle groups, Mek actor, Path baseline, Path output) throws IOException {
        var padding = new PadBaselineMekMaterialStep();
        padding.padMaterialBlock(actor, groups);
        write(output, "Tooru.mek", actor);
        try (var list = Files.list(baseline)) {
            for (Path file : list.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mek")).toList()) {
                String name = file.getFileName().toString();
                if (name.equalsIgnoreCase("Tooru.mek")) continue;
                Mek mek = read(baseline, name, Mek.class);
                padding.padMaterialBlock(mek, groups);
                write(output, name, mek);
            }
        }
        int count = groups.getBatVoiceGrp().getVoiceList().size();
        var program = read(baseline, "ProgramMaterial.grp", ProgramMaterialGrp.class);
        while (program.getArray3().size() < count) program.getArray3().add(new ProgramMaterialGrp.IntArray());
        write(output, "ProgramMaterial.grp", program);
        var maps = read(baseline, "MapGroup.grp", MapGroupGrp.class);
        for (var row : maps.getGroupList()) {
            if (row.getExistFlag() == 0) continue;
            while (row.getArray3().size() < count) row.getArray3().add(new MapGroupGrp.IntArray());
        }
        write(output, "MapGroup.grp", maps);
    }

    private <T> T read(Path folder, String name, Class<T> type) throws IOException {
        Path file = folder.resolve(name);
        return type.cast(io.parse(file.toString(), ENCODING).getData());
    }

    private void write(Path folder, String name, Bsdx data) throws IOException {
        io.generate(folder.resolve(name).toString(), data, ENCODING);
    }
}
