package com.giga.nexas.transfer.bfe2bsdx.menu.plugins;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** 组装普通「機能拡張」。保留原始表顺序、存档位置与 ES 的独立清单。 */
public final class BattlePlugins {
    private static final Path BASE = Path.of("src/main/resources/game/bsdx/dat");
    private static final String ENCODING = "windows-31j";

    private BattlePlugins() {}

    public static void install(Path output) throws IOException {
        var io = new BsdxBinService();
        var plugins = read(io, "PlugIn.dat");
        var menu = read(io, "PlugInList.dat");
        var order = menu.getData();
        if (plugins.getData().size() != BattlePlugin.EARLY_EXIT.id() || order.size() != 302
                || !"オーバーキラー".equals(plugins.getData().get(36).get(6))
                || !"戦闘速度変更".equals(plugins.getData().get(42).get(6))) {
            throw new IOException("Unexpected DiveX 1.08 plug-in table");
        }
        var pictures = new LinkedHashMap<String, byte[]>();
        Path system = Path.of(System.getProperty("bsdx.systemPac", "src/main/resources/bsdx_game/System.pac"));
        var archive = Files.isRegularFile(system) ? PacIndex.open(system) : null;
        for (var item : BattlePlugin.values()) {
            int after = order.indexOf(List.of(item.after()));
            if (item.id() != plugins.getData().size() || after < 0 || order.contains(List.of(item.id()))) {
                throw new IOException("Invalid menu anchor or duplicate plug-in " + item);
            }
            if (item.parent() != null) {
                // 原生 453BE0 从当前行向前跳过连续子项，取最近的非子项作为父节点。
                int index = after;
                while (index >= 0 && row(plugins, order, index).get(0).equals(3)) index--;
                if (index < 0 || !item.parent().equals(row(plugins, order, index).get(6))) {
                    throw new IOException("Unexpected parent of " + item);
                }
            }
            plugins.addRow(item.row());
            order.add(after + 1, new ArrayList<>(List.of(item.id())));
            if (pictures.put(item.image(), picture(item, archive)) != null) {
                throw new IOException("Duplicate menu picture " + item.image());
            }
        }
        for (String file : pictures.keySet()) {
            if (Files.exists(output.resolve(file))) throw new IOException("Conflicting plug-in picture " + file);
        }
        write(io, output, "PlugIn.dat", plugins);
        write(io, output, "PlugInList.dat", menu);
        for (var entry : pictures.entrySet()) {
            Files.write(output.resolve(entry.getKey()), entry.getValue(), StandardOpenOption.CREATE_NEW);
        }
    }

    private static List<Object> row(Dat plugins, List<List<Object>> order, int index) {
        return plugins.getData().get((Integer) order.get(index).get(0));
    }

    /** 使用本机 DX 自带的说明图。父项和独立项为 80×60，子项为 64×48，不重画扫描线。 */
    private static byte[] picture(BattlePlugin item, PacIndex archive) throws IOException {
        String source = item.sourceImage();
        byte[] data = archive == null
                ? Files.readAllBytes(Path.of(System.getProperty("bsdx.staticResourceRoot",
                        "D:/BDY/NeXAS_Resources/bsdx_resources")).resolve(source))
                : archive.read(source);
        int width = item.parent() == null ? 80 : 64;
        var png = ByteBuffer.wrap(data);
        if (data.length < 24 || png.getLong(0) != 0x89504e470d0a1a0aL || png.getInt(12) != 0x49484452
                || png.getInt(16) != width || png.getInt(20) != width * 3 / 4) {
            throw new IOException("Unexpected DiveX plug-in artwork " + source);
        }
        return data;
    }

    private static Dat read(BsdxBinService io, String name) throws IOException {
        return (Dat) io.parse(BASE.resolve(name).toString(), ENCODING).getData();
    }

    private static void write(BsdxBinService io, Path output, String name, Dat data) throws IOException {
        var path = output.resolve(name);
        if (Files.exists(path)) throw new IOException("Conflicting plug-in table " + name);
        io.generate(path.toString(), data, ENCODING);
        var actual = (Dat) io.parse(path.toString(), ENCODING).getData();
        if (!actual.getData().equals(data.getData())) throw new IOException("Plug-in readback differs " + name);
    }
}
