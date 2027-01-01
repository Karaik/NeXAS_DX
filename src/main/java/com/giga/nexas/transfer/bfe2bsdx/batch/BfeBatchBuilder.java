package com.giga.nexas.transfer.bfe2bsdx.batch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch.Player;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;
import com.giga.nexas.transfer.bfe2bsdx.campaign.BheArenaAssets;
import com.giga.nexas.transfer.bfe2bsdx.campaign.BlackSoraSprite;
import com.giga.nexas.transfer.bfe2bsdx.campaign.CampaignAssets;
import com.giga.nexas.transfer.bfe2bsdx.genha.GenhaV2;
import com.giga.nexas.transfer.bfe2bsdx.genha.GenhaV2Media;
import com.giga.nexas.transfer.bfe2bsdx.mechmods.MechMods;
import com.giga.nexas.transfer.bfe2bsdx.menu.BatchMenu;
import com.giga.nexas.transfer.bfe2bsdx.menu.MenuOutlines;
import com.giga.nexas.transfer.bfe2bsdx.menu.plugins.BattlePlugins;
import com.giga.nexas.transfer.bfe2bsdx.menu.WeaponGuide;
import com.giga.nexas.transfer.bfe2bsdx.runtime.RosterExpansion;
import com.giga.nexas.transfer.bfe2bsdx.runtime.WeaponBank;
import com.giga.nexas.transfer.bfe2bsdx.weapons.TrueStrikes;
import com.giga.nexas.transfer.bfe2bsdx.voice.LeviathanVoice;
import com.giga.nexas.transfer.bfe2bsdx.voice.NekoVoice;
import com.giga.nexas.transfer.bfe2bsdx.voice.SecondVoice;
import com.giga.nexas.transfer.bfe2bsdx.voice.TooruVoiceInstaller;
import com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.PadBaselineMekMaterialStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacOverlay;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouFeiProjectiles;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouPlayerActions;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons.SouWeaponRoster;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.jinki2bsdx.v2.AkaoEnhancement;
import com.giga.nexas.transfer.util.InitializerRadialLines;
import com.giga.nexas.transfer.util.NamedModPacks;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Append the next ordered player batch to a verified predecessor without reusing DX IDs. */
public final class BfeBatchBuilder {
    public record Result(Path exe, Path assets, Path pac) {}
    private static final String ENCODING = "windows-31j";
    private final BsdxBinService io = new BsdxBinService();
    private final TsukuyomiBsdxBaselineBundle groups = new TsukuyomiBsdxBaselineBundle();
    private final Path baseline, resources, trio, assets;
    private final BfeBatch batch;

    private BfeBatchBuilder(Path baseline, Path resources, Path assets, BfeBatch batch, Path prepared) {
        this.baseline = baseline;
        this.resources = resources;
        this.batch = batch;
        this.trio = prepared.resolve(batch.source());
        this.assets = assets;
    }

    public static Result build(Path baseline, Path sourceExe, Path resources, Path output) throws IOException {
        return build(baseline, sourceExe, resources, output, BfeBatch.TRIO, null, null, resources);
    }

    public static Result buildSecond(Path baseline, Path sourceExe, Path resources, Path output) throws IOException {
        return build(baseline, sourceExe, resources, output, BfeBatch.SECOND, null, null, resources);
    }

    public static Result buildEight(Path baseline, Path sourceExe, Path resources, Path output,
                                    Path tooru, Path ps2, Path boss) throws IOException {
        return build(baseline, sourceExe, resources, output, BfeBatch.EIGHT, tooru.toRealPath(), ps2.toRealPath(),
                boss.toRealPath());
    }

    public static Result buildNeko(Path baseline, Path sourceExe, Path resources, Path output, Path tooru)
            throws IOException {
        return build(baseline, sourceExe, resources, output, BfeBatch.NEKO, tooru.toRealPath(), null, resources);
    }

    private static Result build(Path baseline, Path sourceExe, Path resources, Path output, BfeBatch batch,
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
        int before = batch.players().get(0).id();
        Files.write(exe, RosterExpansion.expand(source, before, before + batch.players().size()));
        var stage = new BfeBatchBuilder(baseline, resources, assets, batch, prepared);
        stage.assemble(tooru);
        if (batch != BfeBatch.EIGHT) stage.padMaterials(baseline, tooru);
        if (batch == BfeBatch.NEKO) {
            // 先固定全部旧武装和公共弹体，再追加 v3 的私有弹体。绝不以供体中的 ID 覆盖其他机体。
            Path audio = Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources"));
            MechMods.install(target.resolve("bfe-mechmods-input"), assets, tooru, audio.resolve("voice"), stage.groups);
            stage.write("SpriteGroup.grp", stage.groups.getSpriteGroupGrp());
        }
        if (batch != BfeBatch.TRIO) {
            // 最后一层是累计补丁，先保留早先各批全部未被本批修改的资源。
            try (var files = Files.list(baseline)) {
                for (Path old : files.filter(Files::isRegularFile).toList()) {
                    if (batch == BfeBatch.EIGHT && GenhaV2Media.supersedes(old.getFileName().toString())) continue;
                    Path destination = assets.resolve(old.getFileName());
                    if (Files.notExists(destination)) Files.copy(old, destination);
                }
            }
        }
        if (batch == BfeBatch.NEKO) {
            // 私有动作随各自的 WAZ 一起扩长。所有角色写完后再登记最终数量。
            MechMods.installDefaults(assets, tooru, stage.groups.getWazaGroupGrp());
            stage.write("WazaGroup.grp", stage.groups.getWazaGroupGrp());
            CampaignAssets.install(root.resolveSibling("nightmare-input"), assets);
            BlackSoraSprite.install(assets);
            BattlePlugins.install(assets);
            MenuOutlines.install(baseline, assets);
            WeaponGuide.install(assets);
            HellPilotAi.installDefaults(assets);
        }
        if (batch == BfeBatch.EIGHT) {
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
        int expected = batch.players().get(0).id();
        require(groups.getMekaGroupGrp().getMekaList().size() == expected
                && groups.getWazaGroupGrp().getWazaList().size() == batch.wazBase()
                && groups.getSpriteGroupGrp().getSpriteList().size() == batch.spriteBase()
                && groups.getBatVoiceGrp().getVoiceList().size() == batch.voiceBase(), "Unexpected BFE input layout");
        Path actions = trio.resolve("actions");
        var catalog = new ObjectMapper().readTree(actions.resolve("actions.json").toFile());
        mergeEffects(actions, catalog);
        Dat meka = read(baseline, "Meka.dat", Dat.class);
        Dat gear = read(baseline, "WeaponEquip.dat", Dat.class);
        Dat budget = read(baseline, "BQMekaMemory.dat", Dat.class);
        require(gear.getData().size() == expected && budget.getData().size() == expected, "Unexpected actor tables");
        var players = batch.players();
        for (Player player : players) {
            JsonNode actor = catalog.required("characters").required(player.name().toLowerCase(Locale.ROOT));
            installPlayer(player, actor, gear, meka, budget, tooru);
        }
        if (batch == BfeBatch.TRIO) installSprite("EFFECT", "TrioEft", "TRIO_EFT");
        if (batch == BfeBatch.NEKO) installSprite("EFFECT", "NekoEft", "NEKO_EFT");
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
            case TRIO -> BatchMenu.install(baseline, assets, media, ids);
            case SECOND -> BatchMenu.installSecond(baseline, assets, media, ids);
            case EIGHT -> BatchMenu.installLeviathans(baseline, assets, media, ids);
            case NEKO -> BatchMenu.installNeko(baseline, assets, media, ids);
        }
    }

    private void installPlayer(Player player, JsonNode actor, Dat gear, Dat meka, Dat budget, Path tooru)
            throws IOException {
        int id = player.id();
        String name = player.name();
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
        Mek mek = BatchMek.build(baseline, trio.getParent(), name, actor, waza.size(), sprite,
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
            item.setSeItemCodeName(batch.soundPrefix() + sounds.size());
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
                if (batch == BfeBatch.NEKO) {
                    installPlayerWeapons(name, mek, source, tooru);
                    // DX 的菜单按真实 ID 读取，部分统计还会按 MEK 长度遍历。隐藏也不能越过 255。
                    require(mek.getMekWeaponInfoMap().keySet().stream()
                                    .allMatch(id -> id >= 0 && id < WeaponBank.CAPACITY),
                            "Weapon ID outside 256-slot player bank in " + name);
                }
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
        if (batch == BfeBatch.EIGHT) {
            Path images = Path.of(System.getProperty("bhe.staticResourceRoot", resources.resolveSibling("bhe_resources").toString()));
            BheArenaAssets.install(maps, groups.getSeGroupGrp().getSeList().size(), tooru, images, assets);
        }
        if (batch == BfeBatch.NEKO) {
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

    /** 高编号只进入带有 256 格运行时的最终包。不能反向污染未扩容的中间包。 */
    private void installPlayerWeapons(String name, Mek mek, Path source, Path tooru) throws IOException {
        if (name.equalsIgnoreCase("Sou.mek")) {
            // 旧 Eight 保存了蒼的 MEK，动作可能仍在 Tooru 全包。
            SouWeaponRoster.install(mek);
            Path actions = Files.isRegularFile(source.resolve("Sou.waz")) ? source : tooru;
            var sou = read(actions, "Sou.waz", Waz.class);
            SouPlayerActions.install(mek, sou);
            var laser = read(assets, "Laser.waz", Waz.class);
            SouFeiProjectiles.install(sou, laser);
            TrueStrikes.append(TrueStrikes.Pilot.SOU, mek, sou);
            writeActionGroup(6, "Laser", laser);
            writeActionGroup(mek.getMekBasicInfo().getWazFileSequence(), "Sou", sou);
        } else if (name.equalsIgnoreCase("Kou.mek")) {
            // 甲的动作原本取自 Update.pac。已有上游覆盖时优先继承那一份。
            Path actions = Files.isRegularFile(source.resolve("Kou.waz")) ? source
                    : Files.isRegularFile(tooru.resolve("Kou.waz")) ? tooru : Path.of("src/main/resources/game/bsdx/waz");
            var kou = read(actions, "Kou.waz", Waz.class);
            TrueStrikes.append(TrueStrikes.Pilot.KOU, mek, kou);
            writeActionGroup(mek.getMekBasicInfo().getWazFileSequence(), "Kou", kou);
        }
    }

    private void writeActionGroup(int index, String name, Waz waz) throws IOException {
        var entry = groups.getWazaGroupGrp().getWazaList().get(index);
        require(name.equalsIgnoreCase(entry.getWazaDisplayName()), "Unexpected action group " + index);
        entry.setParam(waz.getSkillList().size());
        write(name + ".waz", waz);
    }

    private <T> T read(Path folder, String name, Class<T> type) throws IOException {
        return type.cast(io.parse(folder.resolve(name).toString(), ENCODING).getData());
    }

    private void write(String name, Bsdx value) throws IOException {
        io.generate(assets.resolve(name).toString(), value, ENCODING);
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
