package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Replace three player choices in a Tooru build. The original opponent animations remain available. */
public final class TrioMenu {
    private static final String ENCODING = "windows-31j";
    private static final String SELECT = "SelectMekaMenu.dat", PILOT = "MekaPilot.dat";
    private static final String GRID = "SelectMekaMenuMeka.spm", PORTRAITS = "MekaPilot.spm";
    private record Slot(String name, String pilot, int pilotIndex, List<Integer> previous) {}
    private static final List<Slot> SLOTS = List.of(
            new Slot("Genha", "ゲンハ", 27, List.of(43, 35, 120)),
            new Slot("Yagisawa", "八木澤 宗次", 34, List.of(87, 34, 121)),
            new Slot("Bachelor", "バチェラ", 35, List.of(99, 65, 122)));

    private TrioMenu() {}

    public static void install(Path baseline, Path output, Path media, int[] ids) throws IOException {
        require(ids.length == SLOTS.size() && Arrays.stream(ids).distinct().count() == ids.length,
                "expected three distinct player IDs");
        for (String file : List.of(SELECT, PILOT, GRID, PORTRAITS)) {
            Path original = baseline.resolve(file), target = output.resolve(file);
            if (Files.exists(target)) {
                require(!Files.isSameFile(original, target) && !Files.isSymbolicLink(target)
                        && Files.mismatch(original, target) == -1, "output aliases or differs from baseline " + file);
            }
        }
        var io = new BsdxBinService();
        var menu = (Dat) io.parse(baseline.resolve(SELECT).toString(), ENCODING).getData();
        var pilots = (Dat) io.parse(baseline.resolve(PILOT).toString(), ENCODING).getData();
        var grid = spm(io, baseline, GRID);
        var portraits = spm(io, baseline, PORTRAITS);
        require(menu.getData().get(35).equals(List.of(10, 98, -1)) && pilots.getData().get(26).equals(List.of(10))
                && grid.getAnimData().size() == 99 && pilots.getData().size() == portraits.getAnimData().size(),
                "expected Tooru selection and pilot rows");
        Map<String, Spm> panels = new LinkedHashMap<>();
        List<Path> images = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            Slot slot = SLOTS.get(i);
            int id = ids[i], row = 36 + i;
            int opponent = -1;
            for (int j = 0; j < menu.getData().size(); j++) {
                if (!menu.getData().get(j).get(0).equals(id)) continue;
                require(opponent == -1 && j >= pilots.getData().size() && menu.getData().get(j).get(2).equals(-1),
                        "occupied or duplicate player ID " + id);
                opponent = j;
            }
            require(opponent >= 0 && !pilots.getData().contains(List.of(id)), "expected opponent-only ID " + id);
            require(menu.getData().get(row).equals(slot.previous)
                    && pilots.getData().get(slot.pilotIndex).equals(List.of(slot.previous.get(0))),
                    "unexpected selection or pilot row for " + slot.name);

            Path dir = media.resolve(slot.name);
            JsonNode index = new ObjectMapper().readTree(dir.resolve("media.json").toFile());
            require(slot.name.equals(index.required("role").asText()), "wrong media for " + slot.name);
            String code = slot.name.toUpperCase(Locale.ROOT);
            String thumb = "s_" + slot.name.toLowerCase(Locale.ROOT);
            int animation = grid.getAnimData().size();
            var selection = new Spm.SPMAnimData();
            selection.setAnimName(slot.pilot + "：" + code);
            selection.setAnimRotateDirection(0);
            selection.setAnimReverseDirection(0);
            selection.setNumPat(2);
            selection.setPatData(List.of(pattern(), pattern()));
            grid.getAnimData().add(selection);
            for (int p = 0; p < 2; p++) {
                int width = p == 0 ? 72 : 80;
                Path path = dir.resolve(thumb + "_" + (p + 1) + ".png");
                var image = bitmap(path, images);
                require(image.getWidth() == width && image.getHeight() == 96, "bad thumbnail " + path);
                page(grid, selection, p, path, image, rect(-width / 2, -48, width, 96));
            }
            // Move the entire old choice to the vacated opponent-only row, including its original unlock field.
            menu.getData().set(opponent, menu.getData().get(row));
            menu.getData().set(row, List.of(id, animation, -1));
            pilots.getData().set(slot.pilotIndex, List.of(id));
            var pilot = portraits.getAnimData().get(slot.pilotIndex);
            require(pilot.getPatData().size() == 2, "unexpected pilot layout " + slot.pilotIndex);
            pilot.setAnimName(slot.pilot);
            for (int p = 0; p < 2; p++) {
                String kind = p == 0 ? "stand" : "meka";
                var frame = index.required(kind);
                Path path = dir.resolve(code + "_" + kind.toUpperCase(Locale.ROOT) + ".png");
                var image = bitmap(path, images);
                require(frame.isArray() && frame.size() == 4 && image.getHeight() >= 480, "bad portrait " + path);
                int width = frame.get(2).intValue(), height = frame.get(3).intValue();
                require(width > 0 && height > 0 && Math.abs((double) width / image.getWidth()
                        - (double) height / image.getHeight()) < .01, "bad portrait scale " + path);
                page(portraits, pilot, p, path, image, rect(frame.get(0).intValue(), frame.get(1).intValue(),
                        width, height));
            }
            for (String prefix : List.of("C", "G", "M")) {
                var panel = spm(io, baseline, prefix + "_Tooru.spm");
                for (var entry : panel.getImageData()) {
                    String file = entry.getImageName().replace("TOORU", code).replace("Tooru", slot.name);
                    require(!file.equals(entry.getImageName()), "unexpected HUD template " + file);
                    entry.setImageName(file);
                    var image = bitmap(dir.resolve(file), images);
                    for (var page : panel.getPageData()) {
                        for (var chip : page.getChipData()) {
                            if (panel.getImageData().get(chip.getImageNo()) != entry) continue;
                            var src = chip.getSrcRect();
                            require(src.getLeft() >= 0 && src.getTop() >= 0 && src.getRight() <= image.getWidth()
                                    && src.getBottom() <= image.getHeight(), "HUD crop exceeds " + file);
                        }
                    }
                }
                panels.put(prefix + "_" + slot.name + ".spm", panel);
            }
        }
        require(images.size() == 24, "expected eight images per pilot");
        for (Path image : images) require(Files.notExists(output.resolve(image.getFileName())), "existing " + image);
        for (String name : panels.keySet()) require(Files.notExists(output.resolve(name)), "existing " + name);
        Files.createDirectories(output);
        for (Path image : images) Files.copy(image, output.resolve(image.getFileName()));
        panels.put(GRID, grid);
        panels.put(PORTRAITS, portraits);
        for (var entry : panels.entrySet()) {
            var model = entry.getValue();
            model.setNumAnimData(model.getAnimData().size());
            model.setNumPageData(model.getPageData().size());
            model.setNumImageData(model.getImageData().size());
            io.generate(output.resolve(entry.getKey()).toString(), model, ENCODING);
        }
        io.generate(output.resolve(SELECT).toString(), menu, ENCODING);
        io.generate(output.resolve(PILOT).toString(), pilots, ENCODING);
    }

    private static Spm spm(BsdxBinService io, Path root, String file) throws IOException {
        Spm spm = (Spm) io.parse(root.resolve(file).toString(), ENCODING).getData();
        require(spm.getPatPageNum() == 1, "unexpected pattern width in " + file);
        return spm;
    }

    private static BufferedImage bitmap(Path file, List<Path> files) throws IOException {
        try (var stream = Files.newInputStream(file)) {
            var image = ImageIO.read(new MemoryCacheImageInputStream(stream));
            require(image != null && image.getColorModel().hasAlpha(), "invalid RGBA image " + file);
            files.add(file);
            return image;
        }
    }

    private static Spm.SPMPatData pattern() {
        var pat = new Spm.SPMPatData();
        pat.setWaitFrame(0);
        return pat;
    }

    private static void page(Spm model, Spm.SPMAnimData animation, int pattern, Path image,
                             BufferedImage pixels, Spm.SPMRect frame) throws IOException {
        String file = image.getFileName().toString();
        require(model.getImageData().stream().noneMatch(i -> file.equalsIgnoreCase(i.getImageName())),
                "duplicate image " + file);
        var page = new Spm.SPMPageData();
        var chip = new Spm.SPMChipData();
        var entry = new Spm.SPMImageData();
        entry.setImageName(file);
        chip.setImageNo(model.getImageData().size());
        model.getImageData().add(entry);
        chip.setChipWidth(pixels.getWidth());
        chip.setChipHeight(pixels.getHeight());
        chip.setSrcRect(rect(0, 0, pixels.getWidth(), pixels.getHeight()));
        chip.setDstRect(frame);
        chip.setDrawOption(0L);
        chip.setDrawOptionValue(256L);
        chip.setOption(0);
        page.setNumChipData(1);
        page.setChipData(List.of(chip));
        page.setPageWidth(pixels.getWidth());
        page.setPageHeight(pixels.getHeight());
        page.setPageRect(frame);
        page.setPageOption(0L);
        page.setRotateCenterX(0);
        page.setRotateCenterY(0);
        page.setHitFlag(0L);
        page.setHitRects(List.of());
        animation.getPatData().get(pattern).setPageNo(List.of(model.getPageData().size()));
        model.getPageData().add(page);
    }

    private static Spm.SPMRect rect(int left, int top, int width, int height) {
        var rect = new Spm.SPMRect();
        rect.setLeft(left);
        rect.setTop(top);
        rect.setRight(left + width);
        rect.setBottom(top + height);
        return rect;
    }

    private static void require(boolean valid, String reason) throws IOException {
        if (!valid) throw new IOException("Trio menu - " + reason);
    }
}
