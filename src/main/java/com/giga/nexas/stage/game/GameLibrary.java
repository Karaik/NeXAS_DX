package com.giga.nexas.stage.game;

import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.MekaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MapGroupGrpParser;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MekaGroupGrpParser;
import com.giga.nexas.dto.bsdx.map.parser.MapDataParser;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 只取本地游戏的原表、地图和图像。无需把原版或角色包解到编辑器目录。 */
public final class GameLibrary {
    private static final String ENCODING = "windows-31j";
    public record Arena(int id, String label, String key) {
        @Override public String toString() { return "%02d   %s".formatted(id, label); }
    }

    /** 原版地图一个格子等于 16 个世界坐标单位。标志仅供观察，不能据此推断不可通行。 */
    public record Terrain(int cols, int rows, int left, int top, int right, int bottom, byte[] tiles,
                          String image, int[] textureX, int[] textureY) {
        public boolean contains(int x, int y) {
            return x >= left && y >= top && x < right && y < bottom;
        }
        public int width() { return cols * 16; }
        public int height() { return rows * 16; }
        public int flag(int x, int y) {
            return x < 0 || y < 0 || x >= width() || y >= height() ? -1 : tiles[(y / 16) * cols + x / 16] & 255;
        }
    }

    private final Path game;
    private final PacIndex mod, bmp, system, update;
    private final List<PacIndex> visuals;
    private final Map<Integer, Arena> maps = new LinkedHashMap<>();
    private final Map<Integer, String> jpUnits = new ConcurrentHashMap<>();
    // Bound the preview cache by actual tile storage and by map count. Do not
    // hold its monitor across disk I/O or block the FX thread on a worker.
    private final LinkedHashMap<Integer, Terrain> terrain = new LinkedHashMap<>(8, .75f, true);
    private static final int CACHED_TILES = 800_000;
    private int cachedTiles;
    private final List<String> units;
    private final GameCompatibility compatibility;

    public static GameLibrary open(Path directory) throws IOException {
        var root = Files.isRegularFile(directory.resolve("05ModBfe.pac")) ? directory : directory.resolve("game");
        return new GameLibrary(root.toRealPath());
    }

    private GameLibrary(Path game) throws IOException {
        this.game = game;
        mod = PacIndex.open(game.resolve("05ModBfe.pac"));
        bmp = PacIndex.open(game.resolve("Bmp.pac"));
        system = PacIndex.open(game.resolve("System.pac"));
        update = PacIndex.open(game.resolve("Update.pac"));
        var layers = new ArrayList<PacIndex>();
        layers.add(mod);
        for (String file : List.of("03ModBfe.pac", "02ModBhe.pac", "01ModBhe.pac")) {
            if (Files.isRegularFile(game.resolve(file))) layers.add(PacIndex.open(game.resolve(file)));
        }
        visuals = List.copyOf(layers);
        var mapGroups = (MapGroupGrp) new MapGroupGrpParser().parse(new BinaryReader(mod.read("MapGroup.grp"), ENCODING));
        var meka = (MekaGroupGrp) new MekaGroupGrpParser().parse(new BinaryReader(mod.read("MekaGroup.grp"), ENCODING));
        units = meka.getMekaList().stream().map(m -> m.getMekaName()).toList();
        // A mixed installation can be browsed. Publication always repeats these checks.
        compatibility = GameCompatibility.inspect(game, mod, units, visuals);
        // MapGroup is sparse. Old character packs can advertise BHE maps while still
        // missing their resources or the SE lanes used by the native loader.
        int seCount = java.nio.ByteBuffer.wrap(mod.read("SeGroup.grp"))
                .order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt();
        for (var entry : StageMaps.all()) {
            int id = entry.id();
            if (id >= mapGroups.getGroupList().size()) continue;
            // Keep the 01-only copies out of the stage picker. Hell Gate II requires
            // DX's ROADARK material table and III needs the flattened object SPM.
            if (GameCompatibility.isHellGate(id)) {
                if (!GameCompatibility.completeHellGate(mod, entry.resource())) continue;
                if (id == 506 && !sameRoadark(mapGroups)) continue;
            }
            var row = mapGroups.getGroupList().get(id);
            if (row.getExistFlag() == 0 || !entry.resource().equalsIgnoreCase(row.getGroupResourceName())) continue;
            if (row.getArray2().size() < seCount || source(entry.resource() + ".map", bmp) == null) continue;
            maps.put(id, new Arena(id, entry.english(), row.getGroupResourceName()));
        }
    }

    private static boolean sameRoadark(MapGroupGrp maps) {
        var nativeMap = maps.getGroupList().get(35);
        var gate = maps.getGroupList().get(506);
        return nativeMap.getItems().size() == 1 && nativeMap.getItems().get(0).getInt3() == 107
                && nativeMap.getItems().equals(gate.getItems()) && nativeMap.getArray1().equals(gate.getArray1())
                && nativeMap.getArray2().equals(gate.getArray2()) && nativeMap.getArray3().equals(gate.getArray3());
    }

    private PacIndex source(String name, PacIndex fallback) {
        for (var layer : visuals) if (layer.contains(name)) return layer;
        return fallback.contains(name) ? fallback : null;
    }

    public String japaneseUnit(int id) {
        if (id < 0 || id >= units.size()) return "Unit " + id;
        return jpUnits.computeIfAbsent(id, key -> {
            String name = units.get(key);
            String filename = name + ".mek";
            if (!mod.contains(filename)) return name;
            try {
                String original = new MekParser().readBasicInfo(mod.read(filename), ENCODING).getMekName();
                return original == null || original.isBlank() ? name : original;
            } catch (IOException | RuntimeException ignored) {
                return name;
            }
        });
    }

    public GameCompatibility compatibility() { return compatibility; }

    public void requireExport(int lastStage) throws IOException {
        for (var layer : visuals) layer.verifySource();
        system.verifySource();
        bmp.verifySource();
        update.verifySource();
        GameCompatibility.inspect(game, mod, units, visuals).requireExport(lastStage);
    }

    public Path game() { return game; }
    public PacIndex mod() { return mod; }
    public PacIndex update() { return update; }
    public List<Arena> maps() { return List.copyOf(maps.values()); }
    public Arena map(int id) {
        Arena arena = maps.get(id);
        if (arena == null) throw new IllegalArgumentException("Map " + id + " is unavailable. Connect the matching BHE stage pack.");
        return arena;
    }
    public List<String> units() { return units; }

    public byte[] preview(Arena map) throws IOException {
        String name = "T_" + map.key() + ".bmp";
        var archive = source(name, system);
        return archive == null ? null : archive.read(name);
    }

    public byte[] background(Terrain data) throws IOException {
        var archive = source(data.image(), bmp);
        return archive == null ? null : archive.read(data.image());
    }

    // System.pac names the stock C_ banks after sprites. Most follow the
    // MEK stem, except for these shared chassis and the Zako prefix.
    private String portraitKey(int id) {
        String name = units.get(id).toLowerCase(Locale.ROOT);
        return "c_" + switch (name) {
            case "nanoha" -> "zako_021a";
            case "chinatsu1" -> "chinatsu_past";
            case "chinatsu2" -> "chinatsu";
            case "aki" -> "zako_003c";
            case "neunzehn2" -> "neunzehn";
            case "noi" -> "imukun";
            case "chris2" -> "chris+";
            case "yukie" -> "mayutti";
            case "akao" -> "moribito_2";
            default -> name.startsWith("zako") ? "zako_" + name.substring(4) : name;
        };
    }

    public byte[] portrait(int id) throws IOException {
        String name = portraitKey(id) + ".png";
        var layer = source(name, system);
        return layer == null ? null : layer.read(name);
    }

    public record PortraitFrame(byte[] png, int left, int top, int width, int height) {}

    /** The first native pose can be above the second one or packed beside it.
     * Read only this small bank on demand. A missing optional icon stays optional. */
    public PortraitFrame portraitFrame(int id) throws IOException {
        String bank = portraitKey(id) + ".spm";
        var layer = source(bank, system);
        if (layer == null) return null;
        var spm = new SpmParser().parse(layer.read(bank), bank, ENCODING);
        if (spm.getPageData().isEmpty()) return null;
        var chips = spm.getPageData().get(0).getChipData();
        if (chips.size() != 1) return null;
        var chip = chips.get(0);
        int index = chip.getImageNo();
        if (index < 0 || index >= spm.getImageData().size()) return null;
        String file = spm.getImageData().get(index).getImageName();
        var image = source(file, system);
        if (image == null) return null;
        var r = chip.getSrcRect();
        return new PortraitFrame(image.read(file), r.getLeft(), r.getTop(),
                r.getRight() - r.getLeft(), r.getBottom() - r.getTop());
    }

    public synchronized Terrain cachedTerrain(int map) { return terrain.get(map); }

    private synchronized Terrain cache(int map, Terrain value) {
        var existing = terrain.get(map);
        if (existing != null) return existing;
        terrain.put(map, value);
        cachedTiles += value.tiles().length;
        while (terrain.size() > 1 && (terrain.size() > 8 || cachedTiles > CACHED_TILES)) {
            var oldest = terrain.keySet().iterator().next();
            cachedTiles -= terrain.remove(oldest).tiles().length;
        }
        return value;
    }

    public Terrain terrain(Arena arena) throws IOException {
        var cached = cachedTerrain(arena.id());
        if (cached != null) return cached;
        String filename = arena.key() + ".map";
        var archive = source(filename, bmp);
        if (archive == null) throw new IOException("Missing map file · " + filename);
        var surface = new MapDataParser().readSurface(archive.read(filename), filename, ENCODING);
        var data = surface.metadata();
        // BHE BioFactory06 has no camera rectangle. A missing viewport
        // does not imply a missing tile map. Use the actual tile bounds.
        var cameras = data.getCameraRectBlock().getEntries();
        var rect = cameras.isEmpty() ? null : cameras.get(0);
        var result = new Terrain(data.getWidth(), data.getHeight(),
                rect == null ? 0 : rect.getLeft(), rect == null ? 0 : rect.getTop(),
                rect == null ? data.getWidth() * 16 : rect.getRight(),
                rect == null ? data.getHeight() * 16 : rect.getBottom(), surface.flags(), data.getForegroundImage(),
                surface.x(), surface.y());
        return cache(arena.id(), result);
    }
}
