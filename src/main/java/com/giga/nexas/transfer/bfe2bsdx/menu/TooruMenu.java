package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Merge only the player selection slot. The original opponent and its resources stay registered. */
public final class TooruMenu {
    private static final int TOORU = 10;
    private static final int SENTENCE = 67;
    private static final int MENU_ROW = 35;
    private static final int PILOT_ROW = 26;
    private static final String ENCODING = "windows-31j";
    private static final List<String> PORTRAITS = List.of("TOORU_STAND.png", "TOORU_MEKA.png");
    private static final String PILOT = "相馬　透";
    private static final List<String> THUMBNAILS = List.of("s_tooru_1.png", "s_tooru_2.png");

    private TooruMenu() {}

    public static void apply(Path baseline, Path donor, Path imageDir, Path output) throws IOException {
        if (Files.exists(output)) {
            for (Path input : List.of(baseline, donor, imageDir)) {
                require(!Files.isSameFile(input, output), "output overlaps source");
                for (String file : List.of("Meka.dat", "WeaponEquip.dat", "MekaPilot.dat", "SelectMekaMenu.dat",
                        "MekaPilot.spm", "SelectMekaMenuMeka.spm", PORTRAITS.get(0), PORTRAITS.get(1))) {
                    Path existing = output.resolve(file);
                    Path original = input.resolve(file);
                    if (Files.exists(existing) && Files.exists(original)) {
                        require(!Files.isSameFile(existing, original), "output aliases source " + original);
                    }
                }
            }
        }
        BsdxBinService io = new BsdxBinService();
        Dat meka = dat(io, baseline, "Meka.dat");
        Dat equip = dat(io, baseline, "WeaponEquip.dat");
        Dat selection = dat(io, baseline, "SelectMekaMenu.dat");
        Dat pilots = dat(io, baseline, "MekaPilot.dat");
        Spm menu = spm(io, baseline, "SelectMekaMenuMeka.spm");
        Spm portraits = spm(io, baseline, "MekaPilot.spm");
        Spm source = spm(io, donor, "SelectMekaMenuMeka.spm");
        List<Object> donorMeka = uniqueRow(dat(io, donor, "Meka.dat"), TOORU);
        List<Object> donorMenu = uniqueRow(dat(io, donor, "SelectMekaMenu.dat"), TOORU);
        List<Object> donorEquip = dat(io, donor, "WeaponEquip.dat").getData().get(TOORU);
        require(donorMeka.equals(List.of(TOORU, 150)) && donorMenu.get(2).equals(-1), "unexpected donor layout");
        require(donorEquip.size() == 14 && donorEquip.get(12).equals(66) && donorEquip.get(13).equals(87),
                "unexpected donor loadout");
        BufferedImage pilotImage = readImage(imageDir.resolve(PORTRAITS.get(0)));
        BufferedImage mekaImage = readImage(imageDir.resolve(PORTRAITS.get(1)));
        checkImage(donor.resolve(THUMBNAILS.get(0)), 72, 96);
        checkImage(donor.resolve(THUMBNAILS.get(1)), 80, 96);

        int sourceAnim = (Integer) donorMenu.get(1);
        require(images(source, sourceAnim).equals(THUMBNAILS), "unexpected donor thumbnails");
        List<Object> slot = selection.getData().get(MENU_ROW);
        boolean installed = slot.get(0).equals(TOORU);
        int expected = installed ? TOORU : SENTENCE;
        require(uniqueRow(selection, expected) == slot && uniqueRow(pilots, expected) == pilots.getData().get(PILOT_ROW),
                "selection and pilot indices no longer match");
        uniqueRow(meka, SENTENCE);
        if (!installed) {
            require(slot.equals(List.of(SENTENCE, 67, 119)), "occupied menu slot");
            require(!contains(selection, TOORU) && !contains(pilots, TOORU), "duplicate Tooru slot");
        }
        if (contains(meka, TOORU)) {
            require(uniqueRow(meka, TOORU).equals(donorMeka), "occupied Meka.dat entry");
        } else {
            meka.addRow(new ArrayList<>(donorMeka));
        }
        List<Object> current = equip.getData().get(TOORU);
        require(current.equals(donorEquip) || (current.size() == 14 && current.stream().allMatch(v -> v.equals(-1))),
                "occupied WeaponEquip.dat entry");
        equip.getData().set(TOORU, new ArrayList<>(donorEquip));

        if (installed) {
            require(slot.get(2).equals(-1) && images(menu, (Integer) slot.get(1)).equals(THUMBNAILS),
                    "existing Tooru menu binding differs");
            require(images(portraits, PILOT_ROW).equals(PORTRAITS),
                    "existing Tooru pilot binding differs");
        } else {
            int animation = menu.getAnimData().size();
            appendMenuAnimation(menu, source, sourceAnim);
            selection.getData().set(MENU_ROW, List.of(TOORU, animation, -1));
            pilots.getData().set(PILOT_ROW, List.of(TOORU));
            installPortrait(portraits, pilotImage, mekaImage);
        }
        Files.createDirectories(output);
        io.generate(output.resolve("Meka.dat").toString(), meka, ENCODING);
        io.generate(output.resolve("WeaponEquip.dat").toString(), equip, ENCODING);
        io.generate(output.resolve("MekaPilot.dat").toString(), pilots, ENCODING);
        io.generate(output.resolve("SelectMekaMenu.dat").toString(), selection, ENCODING);
        io.generate(output.resolve("MekaPilot.spm").toString(), portraits, ENCODING);
        io.generate(output.resolve("SelectMekaMenuMeka.spm").toString(), menu, ENCODING);
        for (String file : PORTRAITS) {
            Files.copy(imageDir.resolve(file), output.resolve(file), StandardCopyOption.REPLACE_EXISTING);
        }
        // DX loads these small panels by mecha name, independently of the selection grid.
        installPanel(io, imageDir, output, "C", List.of("C_TOORU.png"));
        installPanel(io, imageDir, output, "G", List.of("SG_Tooru.png", "MG_Tooru.png"));
        installPanel(io, imageDir, output, "M", List.of("M_Tooru.png"));
    }

    private static void installPanel(BsdxBinService io, Path imageDir, Path output,
                                     String prefix, List<String> names) throws IOException {
        Spm panel = spm(io, Path.of("src/main/resources/game/bsdx/spm"), prefix + "_Kou.spm");
        require(panel.getImageData().size() == names.size(), "unexpected panel layout " + prefix);
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            panel.getImageData().get(i).setImageName(name);
            BufferedImage image = readImage(imageDir.resolve(name));
            for (var page : panel.getPageData()) {
                for (var chip : page.getChipData()) {
                    if (chip.getImageNo() != i) continue;
                    var src = chip.getSrcRect();
                    require(src.getRight() <= image.getWidth() && src.getBottom() <= image.getHeight(),
                            "panel crop exceeds " + name);
                }
            }
            Files.copy(imageDir.resolve(name), output.resolve(name));
        }
        Path target = output.resolve(prefix + "_Tooru.spm");
        require(Files.notExists(target), "panel already exists " + target);
        io.generate(target.toString(), panel, ENCODING);
    }

    private static void appendMenuAnimation(Spm target, Spm source, int index) {
        require(target.getSpmVersion().equals(source.getSpmVersion()), "menu SPM version mismatch");
        Spm.SPMAnimData animation = source.getAnimData().get(index);
        for (Spm.SPMPatData pattern : animation.getPatData()) {
            Spm.SPMPageData page = source.getPageData().get(pattern.getPageNo().get(0));
            Spm.SPMChipData chip = page.getChipData().get(0);
            String name = source.getImageData().get(chip.getImageNo()).getImageName();
            chip.setImageNo(appendImage(target, name));
            pattern.setPageNo(List.of(target.getPageData().size()));
            target.getPageData().add(page);
        }
        target.getAnimData().add(animation);
        updateCounts(target);
    }

    private static void installPortrait(Spm portraits, BufferedImage stand, BufferedImage meka) {
        Spm.SPMAnimData pilot = portraits.getAnimData().get(PILOT_ROW);
        require(pilot.getPatData().size() == 2 && pilot.getAnimName().contains("センテンス"),
                "pilot animation no longer belongs to Sentence");
        pilot.setAnimName(PILOT);
        // 透面朝左。眼睛在原图 (300, 115) 附近，让半身像底边略低于菜单下缘。
        addPortraitPage(portraits, pilot.getPatData().get(0), PORTRAITS.get(0), stand, rect(-316, -464, 540, 474));
        // 机体向左前方俯冲。对准面罩和胸甲，右侧伸出的手臂可以出框。
        addPortraitPage(portraits, pilot.getPatData().get(1), PORTRAITS.get(1), meka, rect(-271, -530, 870, 601));
        updateCounts(portraits);
    }

    private static void addPortraitPage(Spm spm, Spm.SPMPatData pattern, String name,
                                        BufferedImage image, Spm.SPMRect frame) {
        int width = image.getWidth();
        int height = image.getHeight();
        Spm.SPMChipData chip = new Spm.SPMChipData();
        chip.setImageNo(appendImage(spm, name));
        chip.setChipWidth(width);
        chip.setChipHeight(height);
        chip.setSrcRect(rect(0, 0, width, height));
        chip.setDstRect(frame);
        chip.setDrawOption(0L);
        chip.setDrawOptionValue(256L);
        chip.setOption(0);
        Spm.SPMPageData page = new Spm.SPMPageData();
        page.setNumChipData(1);
        page.setChipData(List.of(chip));
        page.setPageWidth(width);
        page.setPageHeight(height);
        page.setPageRect(chip.getDstRect());
        page.setPageOption(0L);
        page.setRotateCenterX(0);
        page.setRotateCenterY(0);
        page.setHitFlag(0L);
        page.setHitRects(List.of());
        pattern.setPageNo(List.of(spm.getPageData().size()));
        spm.getPageData().add(page);
    }

    private static Spm.SPMRect rect(int x, int y, int width, int height) {
        Spm.SPMRect rect = new Spm.SPMRect();
        rect.setLeft(x);
        rect.setTop(y);
        rect.setRight(x + width);
        rect.setBottom(y + height);
        return rect;
    }

    private static int appendImage(Spm spm, String name) {
        require(spm.getImageData().stream().noneMatch(entry -> name.equalsIgnoreCase(entry.getImageName())),
                "duplicate image " + name);
        Spm.SPMImageData image = new Spm.SPMImageData();
        image.setImageName(name);
        spm.getImageData().add(image);
        return spm.getImageData().size() - 1;
    }

    private static void updateCounts(Spm spm) {
        spm.setNumAnimData(spm.getAnimData().size());
        spm.setNumPageData(spm.getPageData().size());
        spm.setNumImageData(spm.getImageData().size());
    }

    private static List<String> images(Spm spm, int anim) {
        List<String> names = new ArrayList<>();
        for (Spm.SPMPatData pattern : spm.getAnimData().get(anim).getPatData()) {
            var chips = spm.getPageData().get(pattern.getPageNo().get(0)).getChipData();
            require(chips.size() == 1, "expected one thumbnail per page");
            names.add(spm.getImageData().get(chips.get(0).getImageNo()).getImageName());
        }
        return names;
    }

    private static boolean contains(Dat table, int id) {
        return table.getData().stream().anyMatch(row -> row.get(0).equals(id));
    }

    private static List<Object> uniqueRow(Dat table, int id) {
        var rows = table.getData().stream().filter(row -> row.get(0).equals(id)).toList();
        require(rows.size() == 1, "expected one row for " + id + " in " + table.getFileName());
        return rows.get(0);
    }

    private static void checkImage(Path image, int width, int height) throws IOException {
        BufferedImage decoded = readImage(image);
        require(decoded.getWidth() == width && decoded.getHeight() == height, "bad dimensions for " + image);
    }

    private static BufferedImage readImage(Path image) throws IOException {
        try (var stream = Files.newInputStream(image)) {
            BufferedImage decoded = ImageIO.read(new MemoryCacheImageInputStream(stream));
            require(decoded != null, "unreadable PNG " + image);
            return decoded;
        }
    }

    private static Dat dat(BsdxBinService io, Path root, String file) throws IOException {
        return (Dat) io.parse(root.resolve(file).toString(), ENCODING).getData();
    }

    private static Spm spm(BsdxBinService io, Path root, String file) throws IOException {
        Spm result = (Spm) io.parse(root.resolve(file).toString(), ENCODING).getData();
        require(result.getPatPageNum() == 1, "unexpected menu pattern width");
        return result;
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new IllegalStateException("Tooru menu - " + reason);
    }
}
