package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.compiler.StageMaps;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;
import com.giga.nexas.transfer.bfe2bsdx.menu.QuickExitPlugin;
import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.voice.TooruVoiceInstaller;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.PadBaselineMekMaterialStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacOverlay;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouWeaponRoster;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.jinki2bsdx.v2.AkaoEnhancement;
import com.giga.nexas.transfer.util.NamedModPacks;
import com.giga.nexas.transfer.util.InitializerRadialLines;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Append the next ordered player batch to a verified predecessor without reusing DX IDs. */
public final class TrioBuild {
    public record Result(Path exe, Path assets, Path pac) {}
    private record Player(int id, String name) {}

    /** 各批同时追加机体、配装、预算及素材。原版 ID 与各模式的敌机配置保持不动。 */
    public enum Batch {
        TRIO("trio", 122, 152, 42, "BFE3_", List.of(
                new Player(BfeRoster.GENHA, "Genha"),
                new Player(BfeRoster.YAGISAWA, "Yagisawa"),
                new Player(BfeRoster.BACHELOR, "Bachelor"))),
        SECOND("second", 125, 156, 45, "BFE4_", List.of(
                new Player(BfeRoster.QUWON, "Quwon"),
                new Player(BfeRoster.AYANE, "Ayane"),
                new Player(BfeRoster.TUKINA, "Tukina"))),
        EIGHT("leviathan", 128, 159, 48, "BFE5_", List.of(
                new Player(BfeRoster.LEVIATHAN, "Leviathan"),
                new Player(BfeRoster.LEVIATHAN2, "Leviathan2"))),
        // 50 belongs to TOORU2. Use a separate bank of PS2 projectiles and effects.
        NEKO("neko", 130, 161, 51, "BFE6_", List.of(
                new Player(BfeRoster.SHINDOU, "Shindou"),
                new Player(BfeRoster.KIYOKA, "Kiyoka"),
                new Player(BfeRoster.HIYORI, "Hiyori"),
                new Player(BfeRoster.FAU, "Fau")));

        final String source, soundPrefix;
        final int wazBase, spriteBase, voiceBase;
        private final List<Player> players;

        Batch(String source, int wazBase, int spriteBase, int voiceBase, String soundPrefix, List<Player> players) {
            this.source = source;
            this.wazBase = wazBase;
            this.spriteBase = spriteBase;
            this.voiceBase = voiceBase;
            this.soundPrefix = soundPrefix;
            this.players = players;
        }

        int ordinalOf(String name) {
            for (int i = 0; i < players.size(); i++) if (players.get(i).name.equals(name)) return i;
            return -1;
        }

        static Batch forActor(String name) throws IOException {
            for (Batch batch : values()) if (batch.ordinalOf(name) >= 0) return batch;
            throw new IOException("Unknown BFE player " + name);
        }

        // Trio 追加图组 155，NEKO 独立追加图组 165。其它批次沿用 155。
        int finalSpriteCount() { return spriteBase + players.size() + (this == TRIO || this == NEKO ? 1 : 0); }
        int finalVoiceCount() { return voiceBase + players.size(); }
    }
    private static final String ENCODING = "windows-31j";
    private final BsdxBinService io = new BsdxBinService();
    private final TsukuyomiBsdxBaselineBundle groups = new TsukuyomiBsdxBaselineBundle();
    private final Path baseline, resources, trio, assets;
    private final Batch batch;

    private TrioBuild(Path baseline, Path resources, Path assets, Batch batch, Path prepared) {
        this.baseline = baseline;
        this.resources = resources;
        this.batch = batch;
        this.trio = prepared.resolve(batch.source);
        this.assets = assets;
    }

    public static Result build(Path baseline, Path sourceExe, Path resources, Path output) throws IOException {
        return build(baseline, sourceExe, resources, output, Batch.TRIO, null, null, resources);
    }

    public static Result buildSecond(Path baseline, Path sourceExe, Path resources, Path output) throws IOException {
        return build(baseline, sourceExe, resources, output, Batch.SECOND, null, null, resources);
    }

    public static Result buildEight(Path baseline, Path sourceExe, Path resources, Path output,
                                    Path tooru, Path ps2, Path boss) throws IOException {
        return build(baseline, sourceExe, resources, output, Batch.EIGHT, tooru.toRealPath(), ps2.toRealPath(),
                boss.toRealPath());
    }

    public static Result buildNeko(Path baseline, Path sourceExe, Path resources, Path output, Path tooru)
            throws IOException {
        return build(baseline, sourceExe, resources, output, Batch.NEKO, tooru.toRealPath(), null, resources);
    }

    private static Result build(Path baseline, Path sourceExe, Path resources, Path output, Batch batch,
                                Path tooru, Path ps2, Path prepared) throws IOException {
        Path root = output.toAbsolutePath().normalize();
        Path target = Path.of("target").toRealPath();
        if (!root.startsWith(target) || !root.getParent().toRealPath().equals(root.getParent())
                || root.startsWith(baseline.toRealPath()) || root.startsWith(resources.toRealPath()) || root.startsWith(prepared.toRealPath())) {
            throw new IOException("Trio output must be a separate managed directory under target");
        }
        Files.createDirectory(root);
        Path assets = Files.createDirectory(root.resolve("assets"));
        Path exe = root.resolve("BaldrSky.exe");
        byte[] source = Files.readAllBytes(sourceExe);
        int before = batch.players.get(0).id();
        Files.write(exe, BfeRoster.expand(source, before, before + batch.players.size()));
        var stage = new TrioBuild(baseline, resources, assets, batch, prepared);
        stage.assemble(tooru);
        if (batch != Batch.EIGHT) stage.padMaterials(baseline, tooru);
        if (batch != Batch.TRIO) {
            // 最后一层是累计补丁，先保留早先各批全部未被本批修改的资源。
            try (var files = Files.list(baseline)) {
                for (Path old : files.filter(Files::isRegularFile).toList()) {
                    if (batch == Batch.EIGHT && GenhaV2Media.supersedes(old.getFileName().toString())) continue;
                    Path destination = assets.resolve(old.getFileName());
                    if (Files.notExists(destination)) Files.copy(old, destination);
                }
            }
        }
        if (batch == Batch.NEKO) {
            installCampaignInputs(root.resolveSibling("nightmare-input"), assets);
            BlackSoraSprite.install(assets);
            QuickExitPlugin.install(assets);
            MenuOutlines.install(baseline, assets);
            WeaponGuide.install(assets);
            HellPilotAi.installDefaults(assets);
        }
        if (batch == Batch.EIGHT) {
            // 最终版只替换ゲンハ的实际战斗资源，其余七人的公共动作前缀和选机图保持原样。
            GenhaV2.install(resources.resolve("genha-v2"), assets, stage.groups);
            // 41 是透的默认组，42～49 都是玩家组。预留组独立编号，不能改变这些引用。
            var clips = TooruVoiceInstaller.registerReserve(stage.groups.getBatVoiceGrp(), ps2, resources.resolve("voice"));
            for (Path clip : clips) stage.copyNew(clip.getParent(), clip.getFileName().toString());
            // 包含刚覆盖的ゲンハ和本批两机，只给新增声组留空槽，不加载预留录音。
            stage.padMaterials(assets, tooru);
            // 透以前的资源不在前两批增量里，按原始名字单独覆盖。新鲜 V2 基线也能重复应用。
            AkaoEnhancement.install(tooru, assets);
            MenuOutlines.install(tooru, assets);
        }
        // 每个独立验收入口都可能是当前最后一个包，均须覆盖第二轮包名。
        NamedModPacks.install(assets);
        stage.write("BatVoice.grp", stage.groups.getBatVoiceGrp());
        return new Result(exe, assets, stage.pack(root));
    }

    private void assemble(Path tooru) throws IOException {
        groups.setMekaGroupGrp(read(baseline, "MekaGroup.grp", MekaGroupGrp.class));
        groups.setWazaGroupGrp(read(baseline, "WazaGroup.grp", WazaGroupGrp.class));
        groups.setSpriteGroupGrp(read(baseline, "SpriteGroup.grp", SpriteGroupGrp.class));
        groups.setSeGroupGrp(read(baseline, "SeGroup.grp", SeGroupGrp.class));
        groups.setBatVoiceGrp(read(baseline, "BatVoice.grp", BatVoiceGrp.class));
        int expected = batch.players.get(0).id();
        require(groups.getMekaGroupGrp().getMekaList().size() == expected
                && groups.getWazaGroupGrp().getWazaList().size() == batch.wazBase
                && groups.getSpriteGroupGrp().getSpriteList().size() == batch.spriteBase
                && groups.getBatVoiceGrp().getVoiceList().size() == batch.voiceBase, "Unexpected BFE input layout");
        Path actions = trio.resolve("actions");
        var catalog = new ObjectMapper().readTree(actions.resolve("actions.json").toFile());
        mergeEffects(actions, catalog);
        Dat meka = read(baseline, "Meka.dat", Dat.class);
        Dat gear = read(baseline, "WeaponEquip.dat", Dat.class);
        Dat budget = read(baseline, "BQMekaMemory.dat", Dat.class);
        require(gear.getData().size() == expected && budget.getData().size() == expected, "Unexpected actor tables");
        var players = batch.players;
        for (Player player : players) {
            JsonNode actor = catalog.required("characters").required(player.name.toLowerCase(Locale.ROOT));
            installPlayer(player, actor, gear, meka, budget, tooru);
        }
        if (batch == Batch.TRIO) installSprite("EFFECT", "TrioEft", "TRIO_EFT");
        if (batch == Batch.NEKO) installSprite("EFFECT", "NekoEft", "NEKO_EFT");
        write("Meka.dat", meka);
        write("WeaponEquip.dat", gear);
        write("BQMekaMemory.dat", budget);
        write("MekaGroup.grp", groups.getMekaGroupGrp());
        write("WazaGroup.grp", groups.getWazaGroupGrp());
        write("SpriteGroup.grp", groups.getSpriteGroupGrp());
        write("SeGroup.grp", groups.getSeGroupGrp());
        int[] ids = players.stream().mapToInt(Player::id).toArray();
        Path media = trio.resolve("media");
        switch (batch) {
            case TRIO -> TrioMenu.install(baseline, assets, media, ids);
            case SECOND -> TrioMenu.installSecond(baseline, assets, media, ids);
            case EIGHT -> TrioMenu.installLeviathans(baseline, assets, media, ids);
            case NEKO -> TrioMenu.installNeko(baseline, assets, media, ids);
        }
    }

    private void installPlayer(Player player, JsonNode actor, Dat gear, Dat meka, Dat budget, Path tooru)
            throws IOException {
        int id = player.id;
        String name = player.name;
        var actors = groups.getMekaGroupGrp().getMekaList();
        require(actors.size() == id && gear.getData().size() == id && budget.getData().size() == id,
                "Noncontiguous player ID " + id);
        require(actors.stream().noneMatch(r -> name.equalsIgnoreCase(r.getMekaName()))
                && meka.getData().stream().noneMatch(r -> r.get(0).equals(id)), "Duplicate actor " + name);
        var row = new MekaGroupGrp.MekaGroup();
        row.setExistFlag(1);
        row.setMekaName(name);
        row.setMekaCodeName(name.toUpperCase(Locale.ROOT));
        actors.add(row);
        meka.addRow(List.of(id, 150));
        budget.addRow(new ArrayList<>(budget.getData().get(BfeRoster.TOORU)));

        var waza = groups.getWazaGroupGrp().getWazaList();
        var voices = groups.getBatVoiceGrp();
        int sprite = groups.getSpriteGroupGrp().getSpriteList().size();
        Mek mek = TrioMek.build(baseline, trio.getParent(), name, actor, waza.size(), sprite,
                voices.getVoiceList().size(), tooru);
        Waz waz = read(trio.resolve("actions"), name + ".waz", Waz.class);
        switch (batch) {
            case TRIO -> TrioVoice.install(voices, mek, waz, name, trio.resolve("media"), assets);
            case SECOND -> SecondVoice.install(voices, mek, waz, name, trio.resolve("media"), assets);
            case EIGHT -> LeviathanVoice.install(voices, mek, waz, name, trio.resolve("media"), assets);
            case NEKO -> NekoVoice.install(voices, mek, waz, name, trio.resolve("media"), assets, actor);
        }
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
        gear.addRow(equip);
        write(name + ".mek", mek);
        InitializerRadialLines.addMissing(name + ".waz", waz);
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
            item.setSeItemCodeName(batch.soundPrefix + sounds.size());
            item.setSeFileName(file.substring(0, file.length() - 4));
            sounds.add(item);
            copyNew(actions, file);
        }
    }

    private void padMaterials(Path source, Path tooru) throws IOException {
        var pad = new PadBaselineMekMaterialStep();
        try (var files = Files.list(source)) {
            for (Path file : files.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mek")).toList()) {
                String name = file.getFileName().toString();
                Mek mek = read(source, name, Mek.class);
                pad.padMaterialBlock(mek, groups);
                // 从旧 Eight 续建时补齐蒼的全国榜菜单。完整构建已经重排，重复调用不改变结果。
                if (batch == Batch.NEKO && name.equalsIgnoreCase("Sou.mek")) SouWeaponRoster.install(mek);
                write(name, mek);
            }
        }
        int sprites = groups.getSpriteGroupGrp().getSpriteList().size();
        int voices = groups.getBatVoiceGrp().getVoiceList().size();
        var program = read(source, "ProgramMaterial.grp", ProgramMaterialGrp.class);
        while (program.getArray1().size() < sprites) program.getArray1().add(new ProgramMaterialGrp.IntArray());
        while (program.getArray3().size() < voices) program.getArray3().add(new ProgramMaterialGrp.IntArray());
        write("ProgramMaterial.grp", program);
        var maps = read(source, "MapGroup.grp", MapGroupGrp.class);
        for (var map : maps.getGroupList()) {
            if (map.getExistFlag() == 0) continue;
            while (map.getArray1().size() < sprites) map.getArray1().add(new MapGroupGrp.IntArray());
            while (map.getArray3().size() < voices) map.getArray3().add(new MapGroupGrp.IntArray());
        }
        if (batch == Batch.EIGHT) {
            Path images = Path.of(System.getProperty("bhe.staticResourceRoot", resources.resolveSibling("bhe_resources").toString()));
            BheArenaAssets.install(maps, groups.getSeGroupGrp().getSeList().size(), tooru, images, assets);
        }
        if (batch == Batch.NEKO) {
            require(maps.getGroupList().size() == BfeRoster.FIRST_BFE_MAP,
                    "Expected the original 372 maps followed by the 137 BHE entries");
            for (int id = BfeRoster.FIRST_BFE_MAP; id < BfeRoster.MAP_CAPACITY; id++) {
                var spec = StageMaps.find(id);
                require(StageMaps.isBfe(id), "Missing BFE map " + id);
                // Object images were baked from the user's PS2 layers. None
                // of the five maps needs a DX sprite, voice or sound group.
                var row = new MapGroupGrp.MapGroup();
                row.setExistFlag(1);
                row.setGroupName(spec.japanese());
                row.setGroupCodeName(spec.resource().toUpperCase(Locale.ROOT));
                row.setGroupResourceName(spec.resource());
                row.setInt1(1);
                while (row.getArray1().size() < sprites) row.getArray1().add(new MapGroupGrp.IntArray());
                while (row.getArray2().size() < groups.getSeGroupGrp().getSeList().size())
                    row.getArray2().add(new MapGroupGrp.IntArray());
                while (row.getArray3().size() < voices) row.getArray3().add(new MapGroupGrp.IntArray());
                maps.getGroupList().add(row);
            }
        }
        write("MapGroup.grp", maps);
    }

    private <T> T read(Path folder, String name, Class<T> type) throws IOException {
        return type.cast(io.parse(folder.resolve(name).toString(), ENCODING).getData());
    }

    private void write(String name, Bsdx value) throws IOException {
        io.generate(assets.resolve(name).toString(), value, ENCODING);
    }

    private static void installCampaignInputs(Path directory, Path output) throws IOException {
        // Generated alongside the managed output by nightmare_assets.py. No
        // arbitrary file from this directory can enter the cumulative archive.
        var names = new java.util.HashSet<>(List.of("BGM.dat", "SurvivalMap.dat",
                "SurvivalMekaMain.dat", "SurvivalMekaZako.dat"));
        if (!directory.toRealPath().equals(directory)) throw new IOException("Unexpected campaign input path");
        var music = Files.readAllBytes(directory.resolve("BGM.dat"));
        var io = new BsdxBinService();
        var rows = ((Dat) io.parse(directory.resolve("BGM.dat").toString(), ENCODING).getData()).getData();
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

    private Path pack(Path directory) throws IOException {
        Path produced = assets.resolveSibling("assets.pacNew");
        PacOverlay.pack(assets, produced);
        // 以独立文件名发布，原版 Update.pac、Update2.pac 继续由游戏加载。
        return Files.move(produced, directory.resolve(NamedModPacks.CUMULATIVE));
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
