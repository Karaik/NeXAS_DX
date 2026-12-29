package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Match the DX picker outline on both states of the imported player icons. */
public final class MenuOutlines {
    private static final String ENCODING = "windows-31j";
    private static final int FIRST_BFE_SLOT = BfeRoster.VANILLA_PLAYERS + BfeRoster.TOORU - BfeRoster.VANILLA_COUNT;
    private static final List<String> BFE = List.of("tooru", "genha", "yagisawa", "bachelor", "quwon",
            "ayane", "tukina", "leviathan", "leviathan2", "shindou", "kiyoka", "hiyori", "fau");

    private MenuOutlines() {}

    public static void install(Path tooruBaseline, Path output) throws IOException {
        Path base = tooruBaseline.toRealPath(), out = output.toRealPath();
        require(out.equals(output.toAbsolutePath().normalize()) && !out.startsWith(base) && !base.startsWith(out),
                "expected a separate build directory");
        var io = new BsdxBinService();
        var rows = ((Dat) io.parse(out.resolve("SelectMekaMenu.dat").toString(), ENCODING).getData()).getData();
        var grid = (Spm) io.parse(out.resolve("SelectMekaMenuMeka.spm").toString(), ENCODING).getData();
        var portraits = (Spm) io.parse(out.resolve("MekaPilot.spm").toString(), ENCODING).getData();
        int players = portraits.getAnimData().size();
        int count = players - FIRST_BFE_SLOT;
        require((count == 9 || count == BFE.size()) && rows.size() >= players && grid.getPatPageNum() == 1,
                "unexpected menu layout");
        Set<String> occupied = new HashSet<>();
        for (var image : portraits.getImageData()) occupied.add(image.getImageName().toLowerCase(Locale.ROOT));
        Map<Path, byte[]> replacements = new LinkedHashMap<>();
        // Eight owns the first 40 images. The next batch inherits them unchanged.
        int start = count == BFE.size() ? BfeRoster.SHINDOU : BfeRoster.VANILLA_COUNT;
        for (int id = start; id < BfeRoster.TOORU + count; id++) {
            int row = BfeRoster.VANILLA_PLAYERS + id - BfeRoster.VANILLA_COUNT;
            var selection = rows.get(row);
            require(selection.get(0).equals(id), "unexpected player at row " + row);
            int animation = (Integer) selection.get(1);
            var patterns = grid.getAnimData().get(animation).getPatData();
            require(patterns.size() == 2, "expected normal and selected states at row " + row);
            for (int state = 0; state < 2; state++) {
                var page = grid.getPageData().get(patterns.get(state).getPageNo().get(0));
                require(page.getChipData().size() == 1, "expected a standalone icon at row " + row);
                var chip = page.getChipData().get(0);
                String name = grid.getImageData().get(chip.getImageNo()).getImageName();
                String key = name.toLowerCase(Locale.ROOT);
                boolean known = row < FIRST_BFE_SLOT ? key.matches("mod_001_selectmekamenumeka_[a-z0-9_]+_00" + (state + 1) + "\\.png")
                        : key.equals("s_" + BFE.get(row - FIRST_BFE_SLOT) + "_" + (state + 1) + ".png");
                require(known && occupied.add(key), "unexpected or shared menu bitmap " + name);
                Path target = out.resolve(name);
                Path source = row <= FIRST_BFE_SLOT && Files.notExists(target, LinkOption.NOFOLLOW_LINKS) ? base.resolve(name) : target;
                require(Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS), "missing or linked icon " + source);
                var image = read(source);
                var crop = chip.getSrcRect();
                require(crop.getLeft() == 0 && crop.getTop() == 0 && crop.getRight() == image.getWidth()
                        && crop.getBottom() == image.getHeight(), "unexpected sprite sheet " + name);
                if (!outlined(image)) replacements.put(target, encode(stroke(image)));
            }
        }
        // Validate the full set before publishing anything. Replacing the directory
        // entry also protects the original artwork if an input was hard-linked.
        for (var replacement : replacements.entrySet()) {
            Path temp = Files.createTempFile(out, ".outline-", ".tmp");
            try {
                Files.write(temp, replacement.getValue());
                Files.move(temp, replacement.getKey(), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
    }

    private static BufferedImage read(Path file) throws IOException {
        try (var stream = Files.newInputStream(file)) {
            var image = ImageIO.read(new MemoryCacheImageInputStream(stream));
            require(image != null && image.getColorModel().hasAlpha(), "invalid transparent PNG " + file);
            return image;
        }
    }

    private static byte[] encode(BufferedImage image) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(bytes)) {
            require(ImageIO.write(image, "png", stream), "PNG encoder unavailable");
        }
        return bytes.toByteArray();
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight() ? 0 : image.getRGB(x, y) >>> 24;
    }

    public static boolean outlined(BufferedImage image) throws IOException {
        // Count only the visible silhouette, including cut-outs. The existing
        // Akao/BHE edges are 78..97% white. Unoutlined BFE edges are at most 11%.
        int edge = 0, white = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (alpha(image, x, y) < 128 || (alpha(image, x - 1, y) >= 128 && alpha(image, x + 1, y) >= 128
                        && alpha(image, x, y - 1) >= 128 && alpha(image, x, y + 1) >= 128)) continue;
                edge++;
                int rgb = image.getRGB(x, y);
                if (((rgb >> 16) & 255) > 232 && ((rgb >> 8) & 255) > 232 && (rgb & 255) > 232) white++;
            }
        }
        require(edge > 0, "empty icon");
        return white * 3 >= edge * 2;
    }

    static BufferedImage stroke(BufferedImage source) {
        int w = source.getWidth(), h = source.getHeight();
        var result = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = source.getRGB(x, y), a = argb >>> 24;
                // Dilate by sqrt(2) pixels, so a diagonal neighbour is covered
                // and the next axial pixel fades. Ignore faint resampling noise.
                double cover = 0;
                for (int dy = -2; dy <= 2 && a < 255; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        int opacity = alpha(source, x + dx, y + dy);
                        if (opacity < 24) continue;
                        cover = Math.max(cover, opacity / 255.0 + Math.sqrt(2) - Math.hypot(dx, dy));
                    }
                }
                // Composite the source over white. Opaque artwork remains byte exact.
                int added = (int) Math.round(Math.min(1, cover) * (255 - a));
                if (added != 0) {
                    int sum = a + added;
                    int rgb = sum << 24;
                    for (int shift = 0; shift <= 16; shift += 8) {
                        int channel = (argb >> shift) & 255;
                        rgb |= ((channel * a + 255 * added + sum / 2) / sum) << shift;
                    }
                    argb = rgb;
                }
                result.setRGB(x, y, argb);
            }
        }
        return result;
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException("Menu outlines - " + message);
    }
}
