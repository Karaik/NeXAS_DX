package com.giga.nexas.transfer.bfe2bsdx.campaign;

import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.map.MapData;
import com.giga.nexas.dto.bsdx.map.generator.MapDataGenerator;
import com.giga.nexas.dto.bsdx.map.parser.MapDataParser;
import com.giga.nexas.dto.bsdx.spm.generator.SpmGenerator;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;
import com.giga.nexas.stage.model.StageMaps;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/** Resolve only the resources used by selectable BHE arenas in the cumulative player pack. */
public final class BheArenaAssets {
    private static final String ENCODING = "windows-31j";

    private BheArenaAssets() {}

    public static void install(MapGroupGrp maps, int sounds, Path inherited, Path media, Path output) throws IOException {
        var available = files(inherited);
        available.putAll(files(output));
        Set<String> sprites = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        var originals = files(media);
        for (int id = 0; id < maps.getGroupList().size(); id++) {
            var group = maps.getGroupList().get(id);
            if (group.getExistFlag() == 0) continue;
            String name = group.getGroupResourceName();
            if (!name.toLowerCase(Locale.ROOT).startsWith("bhe_")) continue;

            // DX indexes the SE lanes by the final SeGroup width even for a silent map.
            while (group.getArray2().size() < sounds) group.getArray2().add(new MapGroupGrp.IntArray());
            boolean gate = id == 506 || id == 507;
            if (id == 506) bindRoadark(maps);
            if (id != 506 && hasMaterialReferences(group)) {
                if (gate) throw new IOException("Unexpected Hell Gate materials " + id);
                continue;
            }
            Path source = available.get(name + ".map");
            if (source == null || !available.containsKey("T_" + name + ".bmp")) {
                if (gate) throw new IOException("Missing Hell Gate map or thumbnail " + id);
                continue;
            }
            var map = new MapDataParser().parse(Files.readAllBytes(source), name, ENCODING);
            boolean lotus = id == 507 && flattenLotusSprite(map);
            if (!present(available, map.getForegroundImage()) || !present(available, map.getSpriteMap())) {
                if (gate) throw new IOException("Missing Hell Gate foreground or sprite " + id);
                continue;
            }
            if (!map.getSpriteMap().isEmpty()) sprites.add(map.getSpriteMap());
            if (StageMaps.isBhe(id)) installRadar(id, name, originals, output);

            if (flattenSlots(map, available) || lotus) {
                Path target = output.resolve(source.getFileName());
                new MapDataGenerator().generate(target.toString(), map, ENCODING);
            }
        }

        // A shared SPM can serve several maps. Unused SPMs may refer to media outside the import.
        Set<String> missing = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String sprite : sprites) {
            var spm = new SpmParser().parse(Files.readAllBytes(available.get(sprite)), sprite, ENCODING);
            for (var image : spm.getImageData()) {
                String name = image.getImageName();
                if (name.toLowerCase(Locale.ROOT).endsWith(".png") && !available.containsKey(name)) missing.add(name);
            }
        }
        for (String name : missing) {
            Path source = originals.get(name);
            if (source == null) throw new IOException("Missing BHE arena image " + name + " in " + media);
            Files.copy(source, output.resolve(source.getFileName()));
        }
    }

    // DiveX builds "R_" + MapGroup.resource + ".spm" at runtime (5FAF50).
    // No .map field refers to this HUD layer. Keep DX's own RadarMap.spm,
    // blips and camera rectangle. Only import the frame and terrain pair.
    private static void installRadar(int id, String resource, Map<String, Path> originals, Path output)
            throws IOException {
        if (!StageMaps.find(id).resource().equalsIgnoreCase(resource)) {
            throw new IOException("Unexpected BHE radar map " + id + ": " + resource);
        }
        // Do not trim the file stem. NogamiN02 (470) has a space before its extension.
        String stem = resource.substring("bhe_".length());
        String sourceName = "R_" + stem + ".spm";
        Path source = originals.get(sourceName);
        if (source == null) throw new IOException("Missing BHE radar " + sourceName);
        var radar = new SpmParser().parse(Files.readAllBytes(source), sourceName, ENCODING);
        if (radar.getPageData().size() != 1 || radar.getImageData().size() != 2
                || radar.getPageData().get(0).getChipData().size() != 2 || radar.getAnimData().size() != 1) {
            throw new IOException("Unexpected BHE radar geometry " + sourceName);
        }
        // Preserve the original chips, offsets and PNG bytes. Rename both
        // images in the same namespace as the map, without touching DX files.
        for (int i = 0; i < 2; i++) {
            var image = radar.getImageData().get(i);
            String prefix = i == 0 ? "R_" : "S_";
            String expected = prefix + stem + ".png";
            Path original = originals.get(expected);
            if (original == null || !expected.equalsIgnoreCase(image.getImageName())) {
                throw new IOException("Invalid radar image " + expected);
            }
            image.setImageName(prefix + resource + ".png");
            Files.copy(original, output.resolve(image.getImageName()));
        }
        String target = "R_" + resource + ".spm";
        if (Files.exists(output.resolve(target))) throw new IOException("Duplicate radar " + target);
        new SpmGenerator().generate(output.resolve(target).toString(), radar, ENCODING);
    }

    /** BHE #148 and DX #107 are ROADARK, the same six-phase security apparatus.
     * The BHE materials contain page pairs and bank 197. DX must preload its own
     * object, sprites, and sounds. Retain the Hell Gate name and geometry. */
    static void bindRoadark(MapGroupGrp maps) throws IOException {
        var nativeMap = maps.getGroupList().get(35);
        var gate = maps.getGroupList().get(506);
        if (!"mapRoadARK_L01".equalsIgnoreCase(nativeMap.getGroupResourceName())
                || !"bhe_mapB06_HellGate02".equalsIgnoreCase(gate.getGroupResourceName())
                || !object(nativeMap, 43, 8, 107, 1) || !hasMaterialReferences(nativeMap)) {
            throw new IOException("Missing DX ROADARK map object or preload data");
        }
        if (nativeMap.getItems().equals(gate.getItems()) && nativeMap.getArray1().equals(gate.getArray1())
                && nativeMap.getArray2().equals(gate.getArray2()) && nativeMap.getArray3().equals(gate.getArray3())) return;
        // The legacy importer retained the first four fields of the five-word BHE row.
        if (!object(gate, 0, 0, 8, 148) || !hasMaterialReferences(gate)) {
            throw new IOException("Unknown Hell Gate object data");
        }
        var item = new MapGroupGrp.Item();
        item.setInt1(43);
        item.setInt2(8);
        item.setInt3(107);
        item.setInt4(1);
        gate.setItems(new ArrayList<>(List.of(item)));
        gate.setArray1(copyLanes(nativeMap.getArray1()));
        gate.setArray2(copyLanes(nativeMap.getArray2()));
        gate.setArray3(copyLanes(nativeMap.getArray3()));
    }

    private static boolean object(MapGroupGrp.MapGroup group, int page, int waz, int action, int flag) {
        if (group.getItems().size() != 1) return false;
        var item = group.getItems().get(0);
        return item.getInt1() == page && item.getInt2() == waz && item.getInt3() == action && item.getInt4() == flag;
    }

    private static List<MapGroupGrp.IntArray> copyLanes(List<MapGroupGrp.IntArray> source) {
        var copy = new ArrayList<MapGroupGrp.IntArray>(source.size());
        for (var lane : source) {
            var next = new MapGroupGrp.IntArray();
            next.setValues(new ArrayList<>(lane.getValues()));
            copy.add(next);
        }
        return copy;
    }

    /** HellGate03 places page 367 of a shared SPM. The editor's source path cannot be mounted in a PAC. */
    static boolean flattenLotusSprite(MapData map) throws IOException {
        String name = map.getSpriteMap().replace('\\', '/');
        if ("bhe_設置物.spm".equals(name)) return false;
        if (!"../../00：オブジェクト素材/03：設置物/bhe_設置物.spm".equals(name)) {
            throw new IOException("Unexpected Hell Gate Lotus sprite path");
        }
        map.setSpriteMap("bhe_設置物.spm");
        return true;
    }

    private static boolean hasMaterialReferences(MapGroupGrp.MapGroup group) {
        return Stream.of(group.getArray1(), group.getArray2(), group.getArray3())
                .flatMap(java.util.Collection::stream).anyMatch(lane -> !lane.getValues().isEmpty());
    }

    private static boolean present(Map<String, Path> files, String name) {
        return name.isEmpty() || files.containsKey(name);
    }

    /** The source maps contain authoring paths. NeXAS resolves flat PAC member names. */
    private static boolean flattenSlots(MapData map, Map<String, Path> available) throws IOException {
        boolean changed = false;
        for (var slot : map.getNamedResourceSlotBlocks()) {
            String name = slot.getSlotText();
            int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
            if (slash < 0) continue;
            String file = name.substring(slash + 1);
            if (!available.containsKey(file)) {
                throw new IOException("Missing BHE arena slot image " + file + " for " + map.getFileName());
            }
            slot.setSlotText(file);
            changed = true;
        }
        return changed;
    }

    /** Look up by the spelling in the resource, copy with the spelling on disk. */
    private static Map<String, Path> files(Path directory) throws IOException {
        Map<String, Path> names = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        try (var files = Files.list(directory)) {
            files.filter(Files::isRegularFile).forEach(file -> names.put(file.getFileName().toString(), file));
        }
        return names;
    }
}
