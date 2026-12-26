package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.service.BsdxBinService;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/** A free, independent combat option next to Over Killer in the standard Plug-In menu.
 * Keep every original ID including the off-list tutorial and the replay switch.
 */
public final class QuickExitPlugin {
    private static final Path BASE = Path.of("src/main/resources/game/bsdx/dat");
    private static final String ENCODING = "windows-31j";
    public static final int ID = 306;
    public static final int OVER_KILLER = 36;
    public static final String TITLE = "自機の早期退場";

    // The game loads this CP932 file name directly from the plug-in caption.
    public static final String ICON = "【" + TITLE + "】.png";

    private QuickExitPlugin() {}

    public static void install(Path output) throws IOException {
        var io = new BsdxBinService();
        var plugins = read(io, "PlugIn.dat");
        var menu = read(io, "PlugInList.dat");
        int after = menu.getData().indexOf(List.of(OVER_KILLER)) + 1;
        if (plugins.getData().size() != ID || menu.getData().size() != 302 || after != 37
                || !"オーバーキラー".equals(plugins.getData().get(OVER_KILLER).get(6))
                || !menu.getData().get(after).equals(List.of(37)) || menu.getData().contains(List.of(ID))) {
            throw new IOException("Unexpected DiveX 1.08 plug-in table");
        }
        // Type 1 = standalone toggle. Unlocked and enabled, no points required.
        // The BQ-specific list and its separate purchase data are untouched.
        plugins.addRow(List.of(1, 1, 1, 1, 1, 0, TITLE,
                "自機の耐久力が０になると、@n追撃を待たずに退場します。"));
        menu.getData().add(after, new ArrayList<>(List.of(ID)));
        write(io, output, "PlugIn.dat", plugins);
        write(io, output, "PlugInList.dat", menu);
        writeIcon(output.resolve(ICON));
    }

    // Standard Plug-In pictures are 80×60. A broken red life gauge and
    // bright exit chevrons remain legible under the native scan-line overlay.
    private static void writeIcon(Path path) throws IOException {
        var picture = new BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB);
        var g = picture.createGraphics();
        try {
            for (int y = 0; y < 60; y++) {
                int shade = (30 - Math.abs(30 - y)) / 2;
                g.setColor(new Color(0x0b1626 + shade * 0x010203));
                g.drawLine(0, y, 79, y);
            }
            g.setColor(new Color(0x28455d));
            for (int x = -24; x < 80; x += 8) g.drawLine(x, 47, x + 24, 0);
            g.setColor(new Color(0xec5555));
            g.fillPolygon(new int[]{10, 21, 33, 32, 27, 21, 14, 11},
                    new int[]{13, 9, 13, 26, 34, 39, 34, 26}, 8);
            g.setColor(new Color(0x481d2c));
            g.fillPolygon(new int[]{22, 16, 22, 18, 28, 22, 26},
                    new int[]{9, 24, 24, 38, 21, 21, 9}, 7);
            for (int x : new int[]{36, 52}) {
                arrow(g, x, 11, 0x058cc3);
                arrow(g, x, 8, 0xb7faff);
            }
            g.setColor(new Color(0x9caec2));
            g.drawRect(8, 45, 63, 7);
            g.setColor(new Color(0x070b13));
            g.fillRect(9, 46, 62, 6);
            g.setColor(new Color(0xff5446));
            g.fillRect(10, 47, 3, 4);
        } finally {
            g.dispose();
        }
        try (var file = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW);
             var out = new MemoryCacheImageOutputStream(file)) {
            if (!ImageIO.write(picture, "png", out)) throw new IOException("Cannot encode plug-in picture");
        }
    }

    private static void arrow(Graphics2D g, int x, int y, int rgb) {
        g.setColor(new Color(rgb));
        g.fillPolygon(new int[]{x, x + 8, x + 21, x + 8, x, x + 13},
                new int[]{y, y, y + 15, y + 30, y + 30, y + 15}, 6);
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
