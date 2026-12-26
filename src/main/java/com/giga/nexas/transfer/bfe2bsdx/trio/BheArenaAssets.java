package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.map.MapData;
import com.giga.nexas.dto.bsdx.map.generator.MapDataGenerator;
import com.giga.nexas.dto.bsdx.map.parser.MapDataParser;
import com.giga.nexas.dto.bsdx.spm.generator.SpmGenerator;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;
import com.giga.nexas.stage.compiler.StageMaps;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/** Resolve only the resources used by selectable BHE arenas in the cumulative player pack. */
final class BheArenaAssets {
    private static final String ENCODING = "windows-31j";

    private BheArenaAssets() {}

    static void install(MapGroupGrp maps, int sounds, Path inherited, Path media, Path output) throws IOException {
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
            if (!available.containsKey("T_" + name + ".bmp") || hasMaterialReferences(group)) continue;
            Path source = available.get(name + ".map");
            if (source == null) continue;
            var map = new MapDataParser().parse(Files.readAllBytes(source), name, ENCODING);
            if (!present(available, map.getForegroundImage()) || !present(available, map.getSpriteMap())) continue;
            if (!map.getSpriteMap().isEmpty()) sprites.add(map.getSpriteMap());
            if (StageMaps.isBhe(id)) installRadar(id, name, originals, output);

            if (flattenSlots(map, available)) {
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
