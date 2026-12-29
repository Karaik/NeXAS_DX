package com.giga.nexas.transfer.bfe2bsdx.batch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.map.MapData;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.menu.MenuOutlines;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** Read the completed eight-player archives and their actual ancestor receipts. Never run a build. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EightPlayerIntegrationTest {
    private static final String ENCODING = "windows-31j";
    private static final Path MEDIA = Path.of(System.getProperty("bfe.resourceRoot",
            "D:/BDY/NeXAS_Resources/bfe_resources"));
    private static final Path DX = Path.of("src/main/resources/game/bsdx");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final BsdxBinService io = new BsdxBinService();
    private JsonNode build, tooruBuild;
    private Path out, second, trio, tooru;
    private List<MekaGroupGrp.MekaGroup> roster;
    private List<SpriteGroupGrp.SpriteGroupEntry> sprites;
    private List<WazaGroupGrp.WazaGroupEntry> actions;
    private BatVoiceGrp voices;

    // Independent of the batch allocator. The shared effect occupies sprite slot 155.
    private record Player(int id, String name, String wave, int sprite, int pilot) {
        String code() { return name.toUpperCase(Locale.ROOT); }
        String lower() { return name.toLowerCase(Locale.ROOT); }
        Path source() { return MEDIA.resolve(wave); }
    }

    private static final List<Player> PLAYERS = List.of(
            new Player(115, "Genha", "trio", 152, 82), new Player(116, "Yagisawa", "trio", 153, 83),
            new Player(117, "Bachelor", "trio", 154, 84), new Player(118, "Quwon", "second", 156, 85),
            new Player(119, "Ayane", "second", 157, 86), new Player(120, "Tukina", "second", 158, 87),
            new Player(121, "Leviathan", "leviathan", 159, 88), new Player(122, "Leviathan2", "leviathan", 160, 89));

    private <T> T read(Path dir, String file, Class<T> type) throws IOException {
        Path path = dir.resolve(file);
        assertTrue(Files.isRegularFile(path), path.toString());
        return type.cast(io.parse(path.toString(), ENCODING).getData());
    }

    private List<List<Object>> rows(Path dir, String file) throws IOException {
        return read(dir, file, Dat.class).getData();
    }

    private static Path file(JsonNode receipt, String key) {
        return Path.of(receipt.required(key).asText());
    }

    private static String hash(Path path) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        try (var stream = Files.newInputStream(path)) {
            byte[] buf = new byte[65536];
            for (int n; (n = stream.read(buf)) >= 0; ) digest.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static JsonNode managed(Path root) throws Exception {
        var owner = JSON.readTree(root.resolve(".bhe-playable-owned.json").toFile());
        var receipt = root.resolve("build.json");
        assertEquals("COMPLETE", owner.required("state").asText(), root.toString());
        assertEquals(root.getFileName().toString(), owner.required("runName").asText());
        assertEquals(root.getParent(), file(owner, "buildsRoot"));
        assertEquals(hash(receipt), owner.required("receiptSha256").asText());
        var data = JSON.readTree(receipt.toFile());
        assertEquals(root, file(data, "buildRoot"));
        assertTrue(file(data, "assetRoot").toRealPath().startsWith(root.toRealPath()));
        return data;
    }

    private static JsonNode ancestor(JsonNode child, String key) throws Exception {
        JsonNode parent = managed(file(child, key));
        assertEquals(file(parent, "exe"), file(child, "sourceExe"));
        assertEquals(parent.required("exeSha256"), child.required("sourceExeSha256"));
        return parent;
    }

    @BeforeAll
    void pinReceiptChain() throws Exception {
        Path builds = Path.of("target/bfe-eight-builds").toRealPath();
        build = JSON.readTree(builds.resolve("latest.json").toFile());
        assertEquals(builds, file(build, "buildRoot").getParent());
        assertEquals(build, managed(file(build, "buildRoot")));
        assertEquals("eight", build.required("packageKind").asText());
        var six = ancestor(build, "secondBuild");
        var three = ancestor(six, "trioBuild");
        tooruBuild = ancestor(three, "tooruBuild");
        out = file(build, "assetRoot");
        second = file(six, "assetRoot");
        trio = file(three, "assetRoot");
        tooru = file(tooruBuild, "assetRoot");
        roster = read(out, "MekaGroup.grp", MekaGroupGrp.class).getMekaList();
        sprites = read(out, "SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList();
        actions = read(out, "WazaGroup.grp", WazaGroupGrp.class).getWazaList();
        voices = read(out, "BatVoice.grp", BatVoiceGrp.class);
    }

    @Test
    void oneArchiveKeepsTooruAndTooru2InSeparateGroups() throws Exception {
        Path main = file(build, "pac");
        assertEquals(out.resolveSibling("05ModBfe.pac"), main);
        assertEquals(build.required("exeSha256").asText(), hash(file(build, "exe")));
        assertEquals(build.required("pacSha256").asText(), hash(main));
        for (var stage : List.of(tooruBuild, build)) {
            assertFalse(stage.has("alternateVoicePac"));
            assertFalse(stage.has("alternateVoiceSha256"));
            assertTrue(Files.notExists(file(stage, "pac").getParent().resolve("alternate")));
        }
        // 由独立的 Python 读包器核对最终 PAC 的全部成员。
        String script = """
                from pathlib import Path
                import sys
                sys.path.insert(0, 'tools/bfe_delivery')
                from pac import compare_loose
                compare_loose(Path(sys.argv[1]), Path(sys.argv[2]))
                """;
        var process = new ProcessBuilder("python", "-B", "-c", script, main.toString(),
                out.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        assertEquals(0, process.waitFor(), "PAC inventory or bytes differ");
        var normal = read(tooru, "BatVoice.grp", BatVoiceGrp.class);
        assertEquals(51, voices.getVoiceList().size());
        assertEquals(normal.getVoiceTypeList(), voices.getVoiceTypeList());
        assertEquals(normal.getVoiceList(), voices.getVoiceList().subList(0, 42));
        var pilot = voices.getVoiceList().get(41);
        assertEquals("TOORU", pilot.getCharacterCodeName());
        var clips = pilot.getVoices();
        assertEquals(24, clips.size());
        assertEquals("TooruStory500008", clips.get(20).getVoiceFileName());
        for (var clip : clips) assertTrue(Files.isRegularFile(tooru.resolve(clip.getVoiceFileName() + ".ogg")));
        var reserve = voices.getVoiceList().get(50);
        assertEquals("TOORU2", reserve.getCharacterCodeName());
        assertEquals(List.of("Tooru0111", "Tooru0211", "Tooru0311", "Tooru0411", "Tooru0511",
                "Tooru0611", "Tooru0711", "Tooru0911", "Tooru0811", "TooruStory630062",
                "TooruStory538030", "TooruStory646022", "TooruStory674000"),
                reserve.getVoices().stream().map(BatVoiceGrp.BatVoice::getVoiceFileName).toList());
        for (var clip : reserve.getVoices()) {
            String file = clip.getVoiceFileName() + ".ogg";
            assertTrue(Files.isRegularFile(out.resolve(file)), file);
            assertTrue(Files.notExists(tooru.resolve(file)), file);
        }
        // Config supplies the first lookup. The archive must supply the same names
        // for the second lookup, otherwise Update2 silently drops the MOD tables.
        assertEquals(List.of("Update", "Update2", "01ModBhe", "02ModBhe", "03ModBfe", "04ModBfe", "05ModBfe"),
                rows(out, "system.dat").get(0).subList(81, 88));
        assertEquals(-1L, Files.mismatch(out.resolve("Akao.waz"), out.resolve("赤緒.waz")));
    }

    @Test
    void finalRosterKeepsEveryOtherSlotAndPadsTheEntireMaterialTree() throws IOException {
        var old = read(tooru, "MekaGroup.grp", MekaGroupGrp.class).getMekaList();
        var oldGear = rows(tooru, "WeaponEquip.dat");
        var gear = rows(out, "WeaponEquip.dat");
        var budget = rows(out, "BQMekaMemory.dat");
        var oldBudget = rows(tooru, "BQMekaMemory.dat");
        var stats = rows(out, "Meka.dat");
        var oldStats = rows(tooru, "Meka.dat");
        assertEquals(123, roster.size());
        assertEquals(123, gear.size());
        assertEquals(123, budget.size());
        assertEquals(161, sprites.size());
        assertEquals(130, actions.size());
        assertEquals("TrioEft.spm", sprites.get(155).getSpriteFileName());
        assertEquals("Genha_eft.spm", sprites.get(133).getSpriteFileName());
        assertEquals(0, sprites.get(134).getExistFlag());
        assertEquals(-1L, Files.mismatch(MEDIA.resolve("genha-v2/genha_eft.spm"), out.resolve("Genha_eft.spm")));
        var program = read(out, "ProgramMaterial.grp", ProgramMaterialGrp.class);
        assertEquals(161, program.getArray1().size());
        assertEquals(51, program.getArray3().size());
        int soundGroups = read(out, "SeGroup.grp", SeGroupGrp.class).getSeList().size();
        var oldMaps = read(tooru, "MapGroup.grp", MapGroupGrp.class).getGroupList();
        var maps = read(out, "MapGroup.grp", MapGroupGrp.class).getGroupList();
        assertEquals(oldMaps.size(), maps.size());
        for (int i = 0; i < maps.size(); i++) {
            var before = oldMaps.get(i);
            var map = maps.get(i);
            assertEquals(before.getExistFlag(), map.getExistFlag());
            if (map.getExistFlag() == 0) continue;
            assertEquals(before.getGroupName(), map.getGroupName());
            assertEquals(before.getGroupResourceName(), map.getGroupResourceName());
            if (i == 506) {
                // Hell Gate 02 retains the BHE geometry but runs the DX ROADARK apparatus.
                // Compare all three preload tables against native map 35, not the unbound BHE row.
                assertRoadarkBinding(before, map, maps.get(35));
                continue;
            }
            // Other inherited BHE maps keep their original arrays, including any 208-lane hosts.
            assertEquals(Math.max(161, before.getArray1().size()), map.getArray1().size(), map.getGroupName());
            assertEquals(before.getArray1(), map.getArray1().subList(0, before.getArray1().size()));
            var oldSounds = before.getArray2();
            var sounds = map.getArray2();
            boolean imported = before.getGroupResourceName().toLowerCase(Locale.ROOT).startsWith("bhe_");
            assertEquals(imported ? Math.max(soundGroups, oldSounds.size()) : oldSounds.size(), sounds.size(), map.getGroupName());
            assertEquals(oldSounds, sounds.subList(0, oldSounds.size()), map.getGroupName());
            assertTrue(sounds.subList(oldSounds.size(), sounds.size()).stream().allMatch(lane -> lane.getValues().isEmpty()));
            assertEquals(Math.max(51, before.getArray3().size()), map.getArray3().size(), map.getGroupName());
            assertEquals(before.getArray3(), map.getArray3().subList(0, before.getArray3().size()));
        }
        Set<Integer> replaced = new HashSet<>();
        for (Player actor : PLAYERS) {
            replaced.add(actor.id);
            assertEquals(List.of(List.of(actor.id, 150)),
                    stats.stream().filter(r -> r.get(0).equals(actor.id)).toList(), actor.name);
        }
        assertEquals(oldStats.stream().filter(r -> !replaced.contains(r.get(0))).toList(),
                stats.stream().filter(r -> !replaced.contains(r.get(0))).toList());
        for (int id = 0; id < roster.size(); id++) {
            String name = roster.get(id).getMekaName();
            var mek = read(out, name + ".mek", Mek.class);
            var materials = mek.getMekMaterialBlock().getEntries();
            for (var entry : materials) {
                assertEquals(51, entry.getVoiceGroups().size(), name);
                assertEquals(0, entry.getVoiceGroups().get(50).length, name);
            }
            if (replaced.contains(id)) {
                assertEquals(oldBudget.get(114), budget.get(id), name);
                for (var entry : materials) {
                    assertEquals(161, entry.getSpriteGroups().size(), name);
                    assertEquals(82, entry.getSeGroups().size(), name);
                }
            } else {
                assertEquals(old.get(id), roster.get(id), name);
                assertEquals(oldGear.get(id), gear.get(id), name);
                assertEquals(oldBudget.get(id), budget.get(id), name);
                var previous = read(tooru, name + ".mek", Mek.class);
                assertEquals(previous.getMekBasicInfo(), mek.getMekBasicInfo(), name);
                assertEquals(previous.getMekWeaponInfoMap(), mek.getMekWeaponInfoMap(), name);
                assertEquals(previous.getMekVoiceInfo(), mek.getMekVoiceInfo(), name);
                var existing = previous.getMekMaterialBlock().getEntries();
                assertEquals(existing.size(), materials.size(), name);
                for (int row = 0; row < existing.size(); row++) {
                    var a = existing.get(row);
                    var b = materials.get(row);
                    unchangedLanes(a.getSpriteGroups(), b.getSpriteGroups(), 161, name);
                    unchangedLanes(a.getVoiceGroups(), b.getVoiceGroups(), 51, name);
                    unchangedLanes(a.getSeGroups(), b.getSeGroups(), 82, name);
                }
            }
        }
        for (String shared : List.of("Tama02.waz", "Tama04.waz", "Laser.waz")) {
            for (Path ancestor : List.of(tooru, trio, second)) {
                Path input = ancestor.resolve(shared);
                assertEquals(Files.size(input), Files.mismatch(input, out.resolve(shared)), input.toString());
            }
        }
    }

    private static void assertRoadarkBinding(MapGroupGrp.MapGroup before, MapGroupGrp.MapGroup gate,
                                             MapGroupGrp.MapGroup nativeMap) {
        assertEquals("bhe_mapB06_HellGate02", gate.getGroupResourceName());
        assertEquals("mapRoadARK_L01", nativeMap.getGroupResourceName());
        assertEquals(1, before.getItems().size());
        var old = before.getItems().get(0);
        assertEquals(List.of(0, 0, 8, 148), List.of(old.getInt1(), old.getInt2(), old.getInt3(), old.getInt4()));
        assertEquals(1, gate.getItems().size());
        var item = gate.getItems().get(0);
        assertEquals(List.of(43, 8, 107, 1), List.of(item.getInt1(), item.getInt2(), item.getInt3(), item.getInt4()));
        assertEquals(nativeMap.getItems(), gate.getItems());
        assertEquals(nativeMap.getArray1(), gate.getArray1());
        assertEquals(nativeMap.getArray2(), gate.getArray2());
        assertEquals(nativeMap.getArray3(), gate.getArray3());
    }

    @Test
    void selectedBheArenasResolveFlatSlotsAndSpriteImages() throws Exception {
        Path images = Path.of(System.getProperty("bhe.staticResourceRoot", MEDIA.resolveSibling("bhe_resources").toString()));
        Map<String, Path> originals = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        try (var files = Files.list(images)) {
            files.forEach(file -> originals.put(file.getFileName().toString(), file));
        }
        Set<String> overrides = new HashSet<>();
        Set<String> sprites = new HashSet<>();
        var maps = read(tooru, "MapGroup.grp", MapGroupGrp.class).getGroupList();
        for (var group : maps) {
            if (group.getExistFlag() == 0) continue;
            String name = group.getGroupResourceName();
            if (!name.startsWith("bhe_") || !Files.isRegularFile(tooru.resolve("T_" + name + ".bmp"))) continue;
            // HellGate02 uses the verified ROADARK preload and still needs its slot paths flattened.
            if (!name.equals("bhe_mapB06_HellGate02") && List.of(group.getArray1(), group.getArray2(), group.getArray3()).stream()
                    .anyMatch(lanes -> lanes.stream().anyMatch(lane -> !lane.getValues().isEmpty()))) continue;
            String file = name + ".map";
            var map = read(tooru, file, MapData.class);
            if (name.equals("bhe_mapB06_HellGate03")) {
                assertEquals("../../00：オブジェクト素材/03：設置物/bhe_設置物.spm", map.getSpriteMap().replace('\\', '/'));
                map.setSpriteMap("bhe_設置物.spm");
                assertTrue(Files.isRegularFile(tooru.resolve(map.getSpriteMap())));
                overrides.add(file);
            }
            if (List.of(map.getForegroundImage(), map.getSpriteMap()).stream().anyMatch(ref ->
                    !ref.isEmpty() && (ref.contains("/") || ref.contains("\\") || !Files.isRegularFile(tooru.resolve(ref))))) {
                continue;
            }
            if (!map.getSpriteMap().isEmpty()) sprites.add(map.getSpriteMap());
            for (var slot : map.getNamedResourceSlotBlocks()) {
                String text = slot.getSlotText();
                if (text.isEmpty()) continue;
                String flat = Path.of(text.replace('\\', '/')).getFileName().toString();
                assertTrue(Files.isRegularFile(tooru.resolve(flat)), file + " · " + flat);
                if (!flat.equals(text)) {
                    slot.setSlotText(flat);
                    overrides.add(file);
                }
            }
            if (overrides.contains(file)) assertEquals(map, read(out, file, MapData.class), file);
        }
        assertTrue(overrides.containsAll(Set.of("bhe_mapB06_HellGate02.map", "bhe_mapB06_HellGate03.map")));
        try (var files = Files.list(out)) {
            Set<String> actual = new HashSet<>();
            files.map(file -> file.getFileName().toString())
                    .filter(name -> name.startsWith("bhe_") && name.endsWith(".map")).forEach(actual::add);
            assertEquals(overrides, actual);
        }

        Set<String> required = new HashSet<>();
        for (String sprite : sprites) {
            for (var image : read(tooru, sprite, Spm.class).getImageData()) {
                String name = image.getImageName();
                if (name.toLowerCase(Locale.ROOT).endsWith(".png") && !Files.isRegularFile(tooru.resolve(name))) {
                    required.add(name);
                }
            }
        }
        assertFalse(required.isEmpty());
        for (String image : required) {
            Path original = originals.get(image);
            assertNotNull(original, image);
            assertEquals(-1L, Files.mismatch(original, out.resolve(original.getFileName())), image);
        }
    }

    private static void unchangedLanes(List<int[]> old, List<int[]> current, int width, String name) {
        assertEquals(Math.max(width, old.size()), current.size(), name);
        for (int i = 0; i < old.size(); i++) assertArrayEquals(old.get(i), current.get(i), name);
        for (int i = old.size(); i < current.size(); i++) assertEquals(0, current.get(i).length, name);
    }

    @Test
    void catalogEquipmentResolvesToFinalActionsSpritesAndVoiceFiles() throws IOException {
        var gear = rows(out, "WeaponEquip.dat");
        var se = read(out, "SeGroup.grp", SeGroupGrp.class).getSeList();
        for (int i = 0; i < PLAYERS.size(); i++) {
            var player = PLAYERS.get(i);
            // Eight rebuilds the two bosses from full-resolution cuts.
            // Compare combat resources to this managed input, while menu
            // portraits and audio still have to match the original media.
            Path combatSource = player.wave.equals("leviathan")
                    ? file(build, "buildRoot").resolve("boss/leviathan") : player.source();
            var spec = JSON.readTree(combatSource.resolve("actions/actions.json").toFile())
                    .required("characters").required(player.lower());
            var group = roster.get(player.id);
            assertEquals(player.name, group.getMekaName());
            assertEquals(player.code(), group.getMekaCodeName());
            var mek = read(out, group.getMekaName() + ".mek", Mek.class);
            var basic = mek.getMekBasicInfo();
            assertEquals(player.sprite, basic.getSpmFileSequence());
            assertEquals(122 + i, basic.getWazFileSequence());
            assertEquals(42 + i, mek.getMekVoiceInfo().getVersion());
            var binding = actions.get(basic.getWazFileSequence());
            assertEquals(player.name, binding.getWazaDisplayName());
            assertEquals(player.code(), binding.getWazaCodeName());
            var skills = read(out, binding.getWazaDisplayName() + ".waz", Waz.class).getSkillList();
            assertEquals(skills.size(), binding.getParam());
            var bank = voices.getVoiceList().get(mek.getMekVoiceInfo().getVersion());
            assertEquals(player.code(), bank.getCharacterCodeName());
            assertEquals(basic.getPilotNameKanji(), bank.getCharacterName());
            // DX 对第 10 行按伤害档直接下标访问。武装预览已经回到待机后仍可能发出请求。
            assertEquals("COMBOEND", voices.getVoiceTypeList().get(10).getVoiceTypeCodeName());
            var endings = mek.getMekVoiceInfo().getTable().get(10);
            assertEquals(player.id == 115 ? 1 : 3, endings.size());
            for (var choices : endings) {
                assertEquals(4, choices.size(), player.name);
                for (var choice : choices) {
                    assertEquals(-1, choice.getVoiceType());
                    assertTrue(choice.getGroupId() >= 0 && choice.getGroupId() < bank.getVoices().size());
                }
            }
            assertEquals(List.of(21, 15, 22, 16, 16, 25, 15, 14).get(i).intValue(), bank.getVoices().size());
            Path audio = player.id == 115 ? MEDIA.resolve("genha-v2") : player.source().resolve("media").resolve(player.name);
            for (var voice : bank.getVoices()) {
                String file = voice.getVoiceFileName() + ".ogg";
                assertEquals(-1L, Files.mismatch(audio.resolve(file),
                        out.resolve(file)), file);
            }
            String atlas = sprites.get(player.sprite).getSpriteFileName();
            assertEquals(player.name + ".spm", atlas);
            Path original = player.id == 115 ? MEDIA.resolve("genha-v2") : combatSource.resolve("sprites").resolve(player.code());
            assertEquals(-1L, Files.mismatch(original.resolve(atlas), out.resolve(atlas)), atlas);
            var spm = read(out, atlas, Spm.class);
            for (var sheet : spm.getImageData()) {
                String name = sheet.getImageName();
                assertEquals(-1L, Files.mismatch((player.id == 115 ? original : original.resolve("png")).resolve(name),
                        out.resolve(name)), name);
            }
            int count = spec.required("weapons").size();
            var expected = new ArrayList<Integer>();
            spec.required("loadout").forEach(slot -> expected.add(slot.asInt()));
            expected.add(spec.required("fc").asInt());
            expected.add(count);
            assertEquals(14, new HashSet<>(expected).size(), player.name);
            assertEquals(expected, gear.get(player.id), player.name);
            assertEquals(count + 1, mek.getMekWeaponInfoMap().size(), player.name);
            assertEquals(count + 1, mek.getMekMaterialBlock().getTrailingEntries().size(), player.name);
            assertEquals(count + 13, skills.size(), player.name);
            for (int row = 0; row <= count; row++) {
                String label = player.name + "/" + row;
                var weapon = mek.getMekWeaponInfoMap().get(row);
                assertEquals(12 + row, weapon.getWazSequence(), label);
                var skill = skills.get(weapon.getWazSequence());
                if (row == count) {
                    assertEquals(2, weapon.getWeaponCategory(), label);
                    assertEquals("INITIALIZER", skill.getSkillNameEnglish(), label);
                } else {
                    var item = spec.required("weapons").get(row);
                    assertEquals(item.required("name").asText(), weapon.getWeaponName(), label);
                    assertEquals(player.id == 115 ? String.format(Locale.ROOT, "GENHA%02d", row)
                            : item.required("code").asText(), skill.getSkillNameEnglish(), label);
                    assertEquals(weapon.getWeaponName(), skill.getSkillNameJapanese(), label);
                    assertEquals(item.required("fc").asBoolean() ? 1 : 0, weapon.getWeaponCategory(), label);
                }
                var material = mek.getMekMaterialBlock().getTrailingEntries().get(row);
                int[] images = material.getSpriteGroups().get(player.sprite);
                assertTrue(images.length > 0, label);
                for (int other = 0; other < material.getVoiceGroups().size(); other++) {
                    if (other != 42 + i) assertEquals(0, material.getVoiceGroups().get(other).length, label);
                }
                for (int image : images) assertTrue(image >= 0 && image < spm.getImageData().size(), label);
                for (int sound : material.getSeGroups().get(37)) {
                    assertTrue(sound >= 0 && sound < se.get(37).getSeItems().size(), label);
                    String soundName = se.get(37).getSeItems().get(sound).getSeFileName();
                    if (soundName.startsWith("BFE")) {
                        assertTrue(Files.isRegularFile(out.resolve(soundName + ".ogg"))
                                || Files.isRegularFile(tooru.resolve(soundName + ".ogg")), soundName);
                    }
                }
                // Follow actual WAZ references, including all eight directional pages.
                for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection()) {
                    for (var event : unit.getSkillInfoObjectList()) {
                        if (event instanceof CEventSprite sprite && sprite.getSpmFileSequence() == -1) {
                            var pat = spm.getAnimData().get(sprite.getActionGroupNumber()).getPatData()
                                    .get(sprite.getActionNumber());
                            int base = pat.getPageNo().get(0);
                            for (int d = 0; d < 8; d++) for (var chip : spm.getPageData().get(base + d).getChipData()) {
                                assertTrue(Arrays.stream(images).anyMatch(id -> id == chip.getImageNo()), label);
                            }
                        }
                        if (event instanceof CEventVoice call) for (byte[] bytes : call.getByteDataList()) {
                            var tuple = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                            int target = tuple.getInt(), index = tuple.getInt();
                            assertEquals(42 + i, target, label);
                            assertTrue(index >= 0 && index < bank.getVoices().size(), label);
                            assertTrue(Arrays.stream(material.getVoiceGroups().get(target)).anyMatch(v -> v == index), label);
                        }
                    }
                }
            }
        }
    }

    private static String picture(Spm spm, int anim, int state) {
        var frames = spm.getAnimData().get(anim).getPatData();
        assertEquals(2, frames.size());
        var chips = spm.getPageData().get(frames.get(state).getPageNo().get(0)).getChipData();
        assertEquals(1, chips.size());
        return spm.getImageData().get(chips.get(0).getImageNo()).getImageName();
    }

    @Test
    void pickerAndPortraitTablesAppendTwentyPlayersAndPreserveBothStates() throws IOException {
        var original = rows(tooru, "SelectMekaMenu.dat");
        var menu = rows(out, "SelectMekaMenu.dat");
        var pilots = rows(out, "MekaPilot.dat");
        var grid = read(out, "SelectMekaMenuMeka.spm", Spm.class);
        var portraits = read(out, "MekaPilot.spm", Spm.class);
        assertEquals(90, pilots.size());
        assertEquals(90, portraits.getAnimData().size());
        assertEquals(119, menu.size());
        assertEquals(menu.size(), menu.stream().map(r -> r.get(0)).distinct().count());
        assertEquals(pilots.stream().map(r -> (Integer) r.get(0)).sorted().toList(),
                menu.subList(0, 90).stream().map(r -> (Integer) r.get(0)).sorted().toList());
        var stock = rows(DX.resolve("dat"), "SelectMekaMenu.dat");
        assertEquals(stock.subList(0, 70), menu.subList(0, 70));
        assertEquals(stock.subList(70, 99), menu.subList(90, 119));
        assertEquals(rows(DX.resolve("dat"), "MekaPilot.dat"), pilots.subList(0, 70));
        for (int i = 0; i < 20; i++) {
            assertEquals(103 + i, menu.get(70 + i).get(0));
            assertEquals(List.of(103 + i), pilots.get(70 + i));
        }
        var expected = new ArrayList<>(original);
        for (int i = 0; i < PLAYERS.size(); i++) {
            var player = PLAYERS.get(i);
            int row = 82 + i;
            expected.add(row, List.of(player.id, 110 + i, -1));
            assertEquals(List.of(player.id), pilots.get(player.pilot));
            var media = player.source().resolve("media").resolve(player.name);
            for (int state = 0; state < 2; state++) {
                String art = picture(portraits, player.pilot, state);
                assertEquals(player.code() + (state == 0 ? "_STAND.png" : "_MEKA.png"), art);
                assertEquals(-1L, Files.mismatch(media.resolve(art), out.resolve(art)), art);
            }
        }
        assertEquals(expected, menu);
        // Resolve the installed image with the actual overlay order. The 22
        // inherited Akao/BHE pictures already had borders. The 18 BFE pictures
        // must resolve in the new pack, including Tooru from the oldest stage.
        for (int row = 70; row < 90; row++) {
            int animation = (Integer) menu.get(row).get(1);
            for (int state = 0; state < 2; state++) {
                String name = picture(grid, animation, state);
                Path effective = Files.exists(out.resolve(name)) ? out.resolve(name) : tooru.resolve(name);
                if (row < 81) {
                    assertEquals(-1L, Files.mismatch(tooru.resolve(name), effective), name);
                } else {
                    String code = row == 81 ? "tooru" : PLAYERS.get(row - 82).lower();
                    assertEquals("s_" + code + "_" + (state + 1) + ".png", name);
                    assertEquals(out.resolve(name), effective);
                }
                try (var stream = Files.newInputStream(effective)) {
                    var image = ImageIO.read(new MemoryCacheImageInputStream(stream));
                    assertNotNull(image, name);
                    assertTrue(MenuOutlines.outlined(image), name);
                }
            }
        }
    }

    @Test
    void originalEnemyPoolsAreNotRedirected() throws IOException {
        for (String file : List.of("SurvivalMekaZako.dat", "SurvivalMekaRare.dat", "TournamentMekaData.dat", "BQUnit.dat")) {
            for (Path layer : List.of(tooru, out)) {
                if (Files.exists(layer.resolve(file))) {
                    assertEquals(rows(DX.resolve("dat"), file), rows(layer, file), file);
                }
            }
        }
        assertEquals(read(DX.resolve("grp"), "MekaGroup.grp", MekaGroupGrp.class).getMekaList(),
                roster.subList(0, 103));
        for (String file : List.of("WeaponEquip.dat", "BQMekaMemory.dat", "Meka.dat")) {
            var vanilla = rows(DX.resolve("dat"), file);
            assertEquals(vanilla, rows(out, file).subList(0, vanilla.size()), file);
        }
    }
}
