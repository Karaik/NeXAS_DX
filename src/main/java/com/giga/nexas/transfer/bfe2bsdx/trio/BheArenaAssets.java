package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.map.MapData;
import com.giga.nexas.dto.bsdx.map.generator.MapDataGenerator;
import com.giga.nexas.dto.bsdx.map.parser.MapDataParser;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;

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
        for (var group : maps.getGroupList()) {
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
        if (missing.isEmpty()) return;
        var originals = files(media);
        for (String name : missing) {
            Path source = originals.get(name);
            if (source == null) throw new IOException("Missing BHE arena image " + name + " in " + media);
            Files.copy(source, output.resolve(source.getFileName()));
        }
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
