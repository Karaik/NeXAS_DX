package com.giga.nexas.stage.studio;

import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.MekaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MapGroupGrpParser;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MekaGroupGrpParser;
import com.giga.nexas.dto.bsdx.map.parser.MapDataParser;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
    private final List<Arena> maps = new ArrayList<>();
    private final Map<Integer, Terrain> terrain = new ConcurrentHashMap<>();
    private final List<String> units;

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
        for (int id : HellPilotAi.mekaIds()) {
            if (units.size() <= id || !HellPilotAi.fileName(id).equalsIgnoreCase(units.get(id) + ".mek")) {
                throw new IOException("The character mod does not match the roster at unit ID " + id);
            }
        }
        for (int id = 1; id <= 70; id++) {
            var row = mapGroups.getGroupList().get(id);
            if (row.getExistFlag() == 0) throw new IOException("Missing map " + id);
            maps.add(new Arena(id, StageLabels.map(id), row.getGroupResourceName()));
        }
    }

    public Path game() { return game; }
    public PacIndex mod() { return mod; }
    public PacIndex update() { return update; }
    public List<Arena> maps() { return List.copyOf(maps); }
    public Arena map(int id) { return maps.get(id - 1); }
    public List<String> units() { return units; }

    public byte[] preview(Arena map) throws IOException {
        String name = "T_" + map.key() + ".bmp";
        return system.contains(name) ? system.read(name) : null;
    }

    public byte[] background(Terrain data) throws IOException {
        return bmp.contains(data.image()) ? bmp.read(data.image()) : null;
    }

    public byte[] portrait(int id) throws IOException {
        String key = id == 103 ? "moribito_2" : units.get(id).toLowerCase(Locale.ROOT);
        String name = "c_" + key + ".png";
        for (var layer : visuals) if (layer.contains(name)) return layer.read(name);
        return null;
    }

    public Terrain terrain(Arena arena) throws IOException {
        var cached = terrain.get(arena.id());
        if (cached != null) return cached;
        String filename = arena.key() + ".map";
        var data = new MapDataParser().parse(bmp.read(filename), filename, ENCODING);
        var rect = data.getCameraRectBlock().getEntries().get(0);
        var tiles = new byte[data.getTileRecords().size()];
        var textureX = new int[tiles.length];
        var textureY = new int[tiles.length];
        for (int i = 0; i < tiles.length; i++) {
            var t = data.getTileRecords().get(i);
            textureX[i] = t.getPackedValue0();
            textureY[i] = t.getPackedValue1();
            tiles[i] = (byte) (t.getByte0() | t.getByte1() << 4);
        }
        var result = new Terrain(data.getWidth(), data.getHeight(), rect.getLeft(), rect.getTop(),
                rect.getRight(), rect.getBottom(), tiles, data.getForegroundImage(),
                textureX, textureY);
        terrain.put(arena.id(), result);
        return result;
    }
}
