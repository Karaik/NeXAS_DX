package com.giga.nexas.stage.game;

import com.giga.nexas.dto.bsdx.dat.parser.DatParser;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.BatVoiceGrpParser;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.WazaGroupGrpParser;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;
import com.giga.nexas.transfer.bfe2bsdx.runtime.WeaponBank;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.ExePatchProfile;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.PatchBytesVerifier;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Diagnose the selected installation without launching it. Never infer EXE capabilities from a PAC count. */
public record GameCompatibility(int capacity, int units, int players, int stageLimit, boolean paged,
                                boolean quickExit, boolean replayOption, int voiceGroups, int foundClips, int registeredClips,
                                int radars, int radarMaps, int mapRecords, boolean paidUpgrades, boolean combatCamera, int weaponSlots,
                                List<String> errors, List<String> warnings) {
    private static final int GRID = 0x492600, SECTION = 0x2c8, TEXT_DELTA = 0x400c00;
    private static final int LEGACY = BfeRoster.SHINDOU;
    private static final int MODERN = BfeRoster.CAPACITY;

    public GameCompatibility {
        errors = List.copyOf(errors);
        warnings = List.copyOf(warnings);
    }

    public boolean exportable() { return errors.isEmpty(); }
    public String replaySettings() {
        if (!replayOption) return "Legacy";
        return paidUpgrades ? "NX v1 + v2 · Exit, HP and boost" : "NX v1 · Early exit";
    }

    public String summary() {
        if (!errors.isEmpty()) return String.join(" · ", errors);
        return (warnings.isEmpty() ? "Compatible" : "Check installation") + " · " + units + " units · "
                + players + " selection slots · " + stageLimit + " stages · " + weaponSlots + " weapon slots";
    }

    void requireExport(int lastStage) throws IOException {
        if (!exportable()) throw new IOException("Cannot export · " + summary());
        if (lastStage > stageLimit) throw new IOException("This executable supports stages up to " + stageLimit + ".");
    }

    static GameCompatibility inspect(Path game, PacIndex mod, List<String> units) {
        // A loose 05 and EXE pair may be inspected in a rollback directory.
        return inspect(game, mod, units, List.of(mod), false);
    }

    static GameCompatibility inspect(Path game, PacIndex mod, List<String> units, List<PacIndex> layers) {
        return inspect(game, mod, units, layers, true);
    }

    private static GameCompatibility inspect(Path game, PacIndex mod, List<String> units, List<PacIndex> layers, boolean installed) {
        var errors = new ArrayList<String>();
        var warnings = new ArrayList<String>();
        var image = executable(game.resolve("BaldrSky.exe"), errors);
        int count = units.size(), players = count - BfeRoster.VANILLA_COUNT + BfeRoster.VANILLA_PLAYERS;
        if (count != LEGACY && count != MODERN) errors.add("Unsupported 05ModBfe.pac roster · " + count);
        if (image.capacity != 0 && image.capacity != count) {
            errors.add("BaldrSky.exe has " + image.capacity + " units, 05ModBfe.pac has " + count);
        }
        if (image.players != 0 && image.players != players) errors.add("Selection limits disagree with the roster");
        for (int id : HellPilotAi.allIds()) {
            if (id >= count) continue;
            String name = HellPilotAi.fileName(id);
            if (!name.equalsIgnoreCase(units.get(id) + ".mek") || !mod.contains(name)) {
                errors.add("Missing or unexpected unit " + id + " · " + name);
            }
        }
        if (installed) {
            for (String file : List.of("Config.pac", "01ModBhe.pac", "02ModBhe.pac", "03ModBfe.pac")) {
                if (!Files.isRegularFile(game.resolve(file))) errors.add("Missing " + file);
            }
            if (Files.exists(game.resolve("04ModBfe.pac"))) warnings.add("Check the obsolete 04ModBfe.pac layer");
            // Only check required objects. Historical optional SPM page images
            // are not prerequisites for browsing or exporting a stage.
            var needed = new ArrayList<>(List.of("Effect.waz", "Bomb.waz", "Laser.waz", "Tama01.waz",
                    "Tama02.waz", "Tama03.waz", "Tama04.waz", "Tama05.waz", "Tooru.spm", "Tooru_eft.spm"));
            for (int id : HellPilotAi.allIds()) {
                if (id >= count) continue;
                String name = units.get(id);
                needed.add(name + ".waz");
                if (id != BfeRoster.TOORU) needed.add((id == 103 ? "Moribito_2" : name) + ".spm");
            }
            var missing = needed.stream().filter(file -> layers.stream().noneMatch(p -> p.contains(file))).toList();
            if (!missing.isEmpty()) errors.add("Required game files missing · " + String.join(", ", missing));
        }
        checkWeaponBank(mod, "Sou", image.weaponSlots(), errors);
        checkWeaponBank(mod, "Kou", image.weaponSlots(), errors);
        checkMenu(mod, players, errors);
        checkCampaign(mod, image, errors, warnings);
        var voices = voices(mod, units, layers, warnings);
        checkMountOrder(game.resolve("Config.pac"), errors, warnings);
        int radars = 0, maps = 0;
        boolean gates = hasHellGateOverlay(mod);
        for (var entry : StageMaps.all()) {
            if (!StageMaps.isBhe(entry.id())) continue;
            if (isHellGate(entry.id())) {
                if (!gates) continue;  // Legacy 01 contains unusable authoring paths for these maps.
                if (!completeHellGate(mod, entry.resource())) {
                    errors.add("Incomplete Hell Gate map or radar " + entry.id());
                }
            }
            maps++;
            // Map 470 really has a space before the extension. Never trim a resource key.
            String key = entry.resource();
            if (mod.contains("R_" + key + ".spm") && mod.contains("R_" + key + ".png")
                    && mod.contains("S_" + key + ".png")) radars++;
        }
        if (radars != maps) warnings.add("Some BHE maps have no complete radar set");
        boolean plugin = PluginCompatibility.check(mod, image.upgrades(), image.camera(), errors);
        if (plugin != image.quickExit) errors.add("Early exit requires a matching executable and plug-in table");
        if (!image.paged && image.capacity != 0) warnings.add("Legacy single-page selection");
        if (image.stageLimit < 256 && image.capacity != 0) warnings.add("Legacy score history stops at stage 139");
        return new GameCompatibility(image.capacity, count, players, image.stageLimit, image.paged, plugin && image.quickExit,
                plugin && image.replay, voices.groups, voices.found, voices.registered, radars, maps,
                image.mapRecords(), plugin && image.upgrades(), plugin && image.camera(), image.weaponSlots(), errors, warnings);
    }

    static boolean isHellGate(int id) { return id == 506 || id == 507; }

    private static boolean hasHellGateOverlay(PacIndex mod) {
        for (int id : List.of(506, 507)) {
            String name = StageMaps.find(id).resource();
            if (mod.contains(name + ".map") || mod.contains("R_" + name + ".spm")
                    || mod.contains("R_" + name + ".png") || mod.contains("S_" + name + ".png")) return true;
        }
        return false;
    }

    static boolean completeHellGate(PacIndex mod, String name) {
        return mod.contains(name + ".map") && mod.contains("R_" + name + ".spm")
                && mod.contains("R_" + name + ".png") && mod.contains("S_" + name + ".png");
    }

    // The old MEK also contains 211 entries. Only *visible* indexes need a
    // player row. Counting records would incorrectly reject that release.
    private static void checkWeaponBank(PacIndex mod, String unit, int slots, List<String> errors) {
        String file = unit + ".mek";
        if (slots == 0 || !mod.contains(file)) return;
        try {
            var mek = new MekParser().parse(mod.read(file), file, "windows-31j");
            var weapons = mek.getMekWeaponInfoMap();
            for (var entry : weapons.entrySet()) {
                if (entry.getKey() >= WeaponBank.CAPACITY || entry.getKey() >= slots
                        && (entry.getValue().getWeaponIdentifier() & 2) == 0) {
                    errors.add(unit + " weapon " + entry.getKey() + " exceeds the " + slots
                            + "-slot player table. Use BaldrSky.exe from the same MOD.");
                    return;
                }
            }
            // The six new Kou actions are absent from the stock archive. Require
            // the paired action group, including the final level of each move.
            var extra = weapons.values().stream().filter(w -> w.getWeaponSequence().startsWith("DX_TRUE_")).toList();
            if (!extra.isEmpty()) {
                var groups = (WazaGroupGrp) new WazaGroupGrpParser().parse(
                        new BinaryReader(mod.read("WazaGroup.grp"), "windows-31j"));
                var group = groups.getWazaList().get(mek.getMekBasicInfo().getWazFileSequence());
                int levels = unit.equals("Kou") ? 3 : 1;
                if (!mod.contains(unit + ".waz") || !unit.equalsIgnoreCase(group.getWazaDisplayName())
                        || extra.size() != 2 || extra.stream().anyMatch(w -> w.getWazSequence() < 0
                        || w.getWazSequence() > group.getParam() - levels))
                    errors.add("Incomplete action bank for " + unit);
            }
        } catch (IOException | RuntimeException error) {
            errors.add("Cannot check " + unit + " weapon slots");
        }
    }

    private static void checkMenu(PacIndex mod, int players, List<String> errors) {
        try {
            var pilots = little(mod.read("MekaPilot.dat"));
            var menu = little(mod.read("SelectMekaMenu.dat"));
            if (pilots.capacity() != 8 + players * 4 || menu.capacity() != 16 + (players + 29) * 12) {
                errors.add("Selection and pilot table lengths do not match");
                return;
            }
            // The first 70 menu rows and pilot indices are not an identity map in DiveX.
            for (int i = BfeRoster.VANILLA_PLAYERS; i < players; i++) {
                int expected = BfeRoster.VANILLA_COUNT + i - BfeRoster.VANILLA_PLAYERS;
                if (menu.getInt(16 + i * 12) != expected || pilots.getInt(8 + i * 4) != expected) {
                    errors.add("Selection slot " + (i + 1) + " does not point to unit " + expected);
                }
            }
        } catch (IOException | RuntimeException e) {
            errors.add("Cannot read selection tables");
        }
    }

    private static void checkMountOrder(Path config, List<String> errors, List<String> warnings) {
        if (!Files.isRegularFile(config)) {
            warnings.add("Config.pac missing · Cannot check game mount order");
            return;
        }
        try {
            var bytes = PacIndex.open(config).read("System.dat");
            String names = String.join("\0", "Update", "Update2", "01ModBhe", "02ModBhe", "03ModBfe", "04ModBfe", "05ModBfe");
            String data = "\0" + new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (!data.contains("\0" + names + "\0")) errors.add("Config.pac does not mount the named MOD files in order");
        } catch (IOException | RuntimeException e) {
            errors.add("Cannot read the mount order in Config.pac");
        }
    }

    private record Voices(int groups, int found, int registered) {}

    private static Voices voices(PacIndex mod, List<String> units, List<PacIndex> layers, List<String> warnings) {
        try {
            var table = (BatVoiceGrp) new BatVoiceGrpParser().parse(new BinaryReader(mod.read("BatVoice.grp"), "windows-31j"));
            var banks = table.getVoiceList();
            int found = 0, registered = 0;
            int expected = units.size() == MODERN ? 55 : 51;
            if (banks.size() != expected) warnings.add("Expected " + expected + " battle voice groups");
            for (int i = 30; i < Math.min(expected, banks.size()); i++) {
                int id = i + 73 - (i > 50 ? 1 : 0);
                String code = i == 50 ? "TOORU2" : units.get(id);
                var group = banks.get(i);
                if (!code.equalsIgnoreCase(group.getCharacterCodeName()) || group.getVoices().isEmpty()) {
                    warnings.add("Check battle voice group " + i + " · " + code);
                }
                for (var voice : group.getVoices()) {
                    if (voice.getExistFlag() == 0) continue;
                    registered++;
                    String file = voice.getVoiceFileName() + ".ogg";
                    for (var layer : layers) {
                        if (layer.contains(file)) {
                            found++;
                            break;
                        }
                    }
                }
            }
            if (found != registered) warnings.add((registered - found) + " missing MOD voice files · Check 01, 03 and 05");
            return new Voices(banks.size(), found, registered);
        } catch (IOException | RuntimeException e) {
            warnings.add("Cannot read BatVoice.grp");
            return new Voices(0, 0, 0);
        }
    }

    private static void checkCampaign(PacIndex mod, Image image, List<String> errors, List<String> warnings) {
        try {
            int rows = little(mod.read("MapGroup.grp")).getInt(0);
            boolean extended = mod.contains("NXBFHELL.ogg") || rows > BfeRoster.FIRST_BFE_MAP;
            if (rows > image.mapRecords() && image.mapRecords() > 0) {
                String issue = "Map statistics need " + rows + " slots. This EXE has " + image.mapRecords() + ".";
                if (extended) errors.add(issue);
                else warnings.add(issue);
            }
            if (extended != image.upgrades()) errors.add("EXE and NIGHTMARE plug-ins do not match");
            if (!extended) return;
            if (rows != BfeRoster.MAP_CAPACITY) errors.add("Incomplete BFE map list");
            for (int id = BfeRoster.FIRST_BFE_MAP; id < BfeRoster.MAP_CAPACITY; id++) {
                String key = StageMaps.find(id).resource();
                if (!mod.contains(key + ".map") || !mod.contains(key + "_f.png") || !mod.contains("T_" + key + ".bmp"))
                    errors.add("Incomplete BFE map " + id);
            }
            checkSoundtrack(mod, errors);
            for (String file : List.of("SurvivalMap.dat",
                    "SurvivalMekaMain.dat", "SurvivalMekaZako.dat")) {
                if (!mod.contains(file)) errors.add("Missing NIGHTMARE resource " + file);
            }
        } catch (IOException | RuntimeException error) {
            errors.add("Unable to validate map statistics and installed campaign files");
        }
    }

    // BGM.dat is the actual cue order. Probe only the new indexed entries and
    // their archive names, without decoding music or touching optional SPM pages.
    private static void checkSoundtrack(PacIndex mod, List<String> errors) {
        try {
            var rows = new DatParser().parse(mod.read("BGM.dat"), "BGM.dat", "windows-31j").getData();
            if (rows.size() != NightmareStages.LAST_TRACK + 1) {
                errors.add("Incomplete NIGHTMARE soundtrack table");
                return;
            }
            var files = new java.util.HashSet<String>();
            for (int i = NightmareStages.FIRST_BHE_TRACK; i <= NightmareStages.LAST_TRACK; i++) {
                var name = (String) rows.get(i).get(0);
                var prefix = i <= NightmareStages.LAST_BHE_TRACK ? "NXBHE" : "NXBF";
                if (!name.startsWith(prefix) || !files.add(name) || !mod.contains(name + ".ogg")) {
                    errors.add("Missing or repeated NIGHTMARE music at cue " + i);
                }
            }
        } catch (IOException | RuntimeException error) {
            errors.add("Cannot read NIGHTMARE music table");
        }
    }

    private record Image(int capacity, int players, int stageLimit, boolean paged, boolean quickExit, boolean replay,
                         int mapRecords, boolean upgrades, boolean camera, int weaponSlots) {}

    private static Image executable(Path file, List<String> errors) {
        try {
            long size = Files.size(file);
            if (size < GRID || size > GRID + 4096) throw new IOException();
            var exe = little(Files.readAllBytes(file));
            if (exe.getInt(0x108) != 0x4550 || exe.get(0x1e3f3f) != 0x6a) throw new IOException();
            int count = exe.get(0x1e3f40);
            // An allocator alone does not establish save/load or equipment capacity.
            if (count == LEGACY || count == MODERN) {
                var verifier = new PatchBytesVerifier();
                for (var site : ExePatchProfile.forCapacities(count, count).getSites()) {
                    if (!verifier.matches(exe.array(), site.getOffset(), site.getTargetBytes())) {
                        errors.add("Inconsistent " + count + "-unit executable · 0x" + Integer.toHexString(site.getOffset()));
                        break;
                    }
                }
            }
            int players = 1 + exe.getInt(0x14f21f) / 12;
            int last = (697 + players - 1) * 12;
            if (exe.getInt(0x14f21f) != (players - 1) * 12 || exe.getInt(0x14e35c) != last || exe.getInt(0x14e5ad) != last) {
                errors.add("Selection loops use different lengths");
            }
            boolean paged = size > GRID;
            if (paged && (exe.getLong(SECTION) != 0x00726574736f722eL || exe.getInt(SECTION + 12) != 0x8e1000
                    || exe.getInt(SECTION + 16) != size - GRID || exe.getInt(SECTION + 20) != GRID
                    || exe.getInt(SECTION + 8) > size - GRID || exe.getInt(GRID) != players
                    || exe.getInt(SECTION + 36) != 0x60000020
                    || !branch(exe, 0x552dca, 1, false, false) || !branch(exe, 0x54ff16, 2, false, false)
                    || !branch(exe, 0x7a8d1d, 5, true, false) || !branch(exe, 0x5528da, 7, false, false)
                    || !branch(exe, 0x79add7, 4, true, false) || !branch(exe, 0x798540, 3, false, false)
                    || !branch(exe, 0x6fdd0c, 6, true, false) || !branch(exe, 0x79a515, 9, true, false))) {
                errors.add("Paged selection code does not match the grid");
            }
            boolean history = paged && branch(exe, 0x6ff1d0, 1, false, true) && branch(exe, 0x6ff260, 2, false, true);
            boolean quick = paged && branch(exe, 0x4565d1, 3, true, true) && branch(exe, 0x6225d2, 4, true, true)
                    && branch(exe, 0x51f6c0, 5, true, true);
            if (count == MODERN && (!history || !paged || !quick)) errors.add("Incomplete 127-unit runtime");
            if (count != MODERN && count != LEGACY) errors.add("Unsupported BaldrSky.exe roster");
            int capture = 0x44622d - TEXT_DELTA;
            boolean original = exe.getInt(capture) == 0x34247c8d && exe.getShort(capture + 4) == (short) 0xa5f3;
            boolean replay = quick && branch(exe, 0x44622d, 6, true, true) && exe.getInt(capture - 9) == 306;
            if (!original && !replay) errors.add("Unknown replay snapshot layout");
            int records = exe.get(0x56ffb) == 0x68 ? exe.getInt(0x56ffc) : 0;
            boolean upgrades = replay && branch(exe, 0x62d1c1, 7, true, true) && branch(exe, 0x62d210, 7, true, true)
                    && branch(exe, 0x52519a, 8, true, true) && branch(exe, 0x51fc79, 9, false, true)
                    && branch(exe, 0x51fcfa, 10, true, true);
            if (upgrades && records != BfeRoster.MAP_CAPACITY) errors.add("Incorrect map history capacity");
            boolean zoom = upgrades && branch(exe, 0x45cb4e, 11, false, true);
            boolean north = upgrades && branch(exe, 0x446638, 12, true, true);
            boolean south = upgrades && branch(exe, 0x446652, 12, true, true);
            if (zoom != north || zoom != south) errors.add("Incomplete combat camera controls");
            int slots = WeaponBank.capacity(exe.array());
            if (slots == 0) errors.add("Inconsistent player weapon tables");
            if (slots == WeaponBank.CAPACITY && (!branch(exe, 0x622fe1, 20, false, true)
                    || !branch(exe, 0x62387b, 21, false, true) || !branch(exe, 0x64c682, 22, true, true)
                    || !branch(exe, 0x614c8c, 23, false, true))) errors.add("Incomplete MOD strike handling");
            // The dialog reports support only for a complete distance and vertical tracking implementation.
            return new Image(count, players, history ? 256 : 139, paged, quick, replay, records, upgrades,
                    zoom && north && south, slots);
        } catch (IOException | RuntimeException ex) {
            errors.add("Missing or unrecognized BaldrSky.exe");
            return new Image(0, 0, 0, false, false, false, 0, false, false, 0);
        }
    }

    private static boolean branch(ByteBuffer exe, int va, int index, boolean call, boolean runtime) {
        int start = runtime ? 0x440 : 0;
        int target = exe.getInt(GRID + start + index * 4);
        int site = va - TEXT_DELTA;
        return target >= 0xce1000 + start + 24 && target < 0xce1000 + exe.getInt(SECTION + 8)
                && Byte.toUnsignedInt(exe.get(site)) == (call ? 0xe8 : 0xe9)
                && va + 5 + exe.getInt(site + 1) == target;
    }

    private static ByteBuffer little(byte[] data) {
        return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }
}
