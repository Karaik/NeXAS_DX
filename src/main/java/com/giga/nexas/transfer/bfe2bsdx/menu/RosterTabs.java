package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** 选机画面的两个页签共用一张透明图，居中放在姓名栏上方。 */
final class RosterTabs {
    private static final String SHEET = "RosterPages.png";
    private static final int WIDTH = 164, HEIGHT = 24;

    private RosterTabs() {}

    static void writePanel(BsdxBinService io, Path output) throws IOException {
        String name = "SelectMekaMenu.spm";
        var src = Path.of("src/main/resources/game/bsdx/spm").resolve(name);
        var panel = (Spm) io.parse(src.toString(), "windows-31j").getData();
        if (panel.getAnimData().size() != 12 || panel.getPatPageNum() != 1) {
            throw new IOException("Unexpected selection panel animations");
        }
        var image = new Spm.SPMImageData();
        image.setImageName(SHEET);
        int index = panel.getImageData().size();
        panel.getImageData().add(image);
        var sheet = new BufferedImage(WIDTH, HEIGHT * 2, BufferedImage.TYPE_INT_ARGB);
        for (int page = 0; page < 2; page++) {
            addPlate(panel, index, page);
            drawTabs(sheet, page);
        }
        PlayerMenu.counts(panel);
        io.generate(output.resolve(name).toString(), panel, "windows-31j");
        try (var file = Files.newOutputStream(output.resolve(SHEET));
             var out = new MemoryCacheImageOutputStream(file)) {
            if (!ImageIO.write(sheet, "png", out)) throw new IOException("Unable to write selection tabs");
        }
    }

    private static void addPlate(Spm panel, int image, int page) throws IOException {
        var pattern = panel.getAnimData().get(6).getPatData().get(0);
        var original = panel.getPageData().get(pattern.getPageNo().get(0));
        if (original.getPageWidth() != 48 || original.getPageHeight() != 48 || original.getChipData().size() != 1) {
            throw new IOException("Unexpected selection baseplate");
        }
        // 以本页首格 (310,65) 为锚点。只追加绘制芯片，原 48×48 点击框不动。
        // 页签坐标 (53,450) 和宽高同时见 selector.asm 的 poll 分支。
        var tabs = new Spm.SPMChipData();
        tabs.setImageNo(image);
        tabs.setChipWidth(WIDTH);
        tabs.setChipHeight(HEIGHT);
        tabs.setSrcRect(rect(0, page * HEIGHT));
        tabs.setDstRect(rect(53 - 310, 450 - 65));
        tabs.setDrawOption(0L);
        tabs.setDrawOptionValue(256L);
        tabs.setOption(0);
        var group = new Spm.SPMPageData();
        group.setNumChipData(2);
        group.setPageWidth(original.getPageWidth());
        group.setPageHeight(original.getPageHeight());
        group.setPageRect(original.getPageRect());
        group.setPageOption(original.getPageOption());
        group.setRotateCenterX(original.getRotateCenterX());
        group.setRotateCenterY(original.getRotateCenterY());
        group.setHitFlag(original.getHitFlag());
        group.setHitRects(original.getHitRects());
        group.setChipData(List.of(original.getChipData().get(0), tabs));
        var pat = new Spm.SPMPatData();
        pat.setWaitFrame(0);
        pat.setPageNo(List.of(panel.getPageData().size()));
        panel.getPageData().add(group);
        var anim = new Spm.SPMAnimData();
        anim.setAnimName("Roster " + (page + 1));
        anim.setAnimRotateDirection(0);
        anim.setAnimReverseDirection(0);
        anim.setNumPat(1);
        anim.setPatData(List.of(pat));
        panel.getAnimData().add(anim);
    }

    private static Spm.SPMRect rect(int x, int y) {
        var r = new Spm.SPMRect();
        r.setLeft(x);
        r.setTop(y);
        r.setRight(x + WIDTH);
        r.setBottom(y + HEIGHT);
        return r;
    }

    // 固定 5×7 点阵消除字体、DPI 和抗锯齿差异，确保重复封包得到相同 PNG。
    private static void drawTabs(BufferedImage sheet, int page) {
        Graphics2D g = sheet.createGraphics();
        try {
            g.translate(0, page * HEIGHT);
            for (int i = 0; i < 2; i++) {
                int x = i * (WIDTH / 2);
                boolean on = page == i;
                g.setColor(new Color(on ? 0x92dfff : 0x6a7790));
                g.drawRect(x + 1, 1, 79, 20);
                for (int y = 2; y <= 20; y++) {
                    int light = (y <= 10 ? 22 : 11) - y / 2;
                    g.setColor(new Color((on ? 0x185282 : 0x172239) + 0x010101 * light));
                    g.drawLine(x + 2, y, x + 79, y);
                }
                g.setColor(new Color(on ? 0x91f6ff : 0xa2b4d2));
                g.fillRect(x + 4, 5, 2, 12);
                String label = i == 0 ? "01 DX" : "02 EXTRA";
                int start = x + (i == 0 ? 21 : 10);
                for (int j = 0; j < label.length(); j++) {
                    if (j == 3) g.setColor(new Color(on ? 0xffffff : 0xc3cfdf));
                    glyph(g, start + j * 8, label.charAt(j));
                }
                if (on) g.fillRect(x + 2, 20, 78, 1);
            }
        } finally {
            g.dispose();
        }
    }

    private static void glyph(Graphics2D g, int x, char c) {
        int[] rows = switch (c) {
            case '0' -> new int[]{14, 17, 19, 21, 25, 17, 14};
            case '1' -> new int[]{4, 12, 4, 4, 4, 4, 14};
            case '2' -> new int[]{14, 17, 1, 2, 4, 8, 31};
            case 'D' -> new int[]{30, 17, 17, 17, 17, 17, 30};
            case 'X' -> new int[]{17, 17, 10, 4, 10, 17, 17};
            case 'E' -> new int[]{31, 16, 16, 30, 16, 16, 31};
            case 'T' -> new int[]{31, 4, 4, 4, 4, 4, 4};
            case 'R' -> new int[]{30, 17, 17, 30, 20, 18, 17};
            case 'A' -> new int[]{14, 17, 17, 31, 17, 17, 17};
            case ' ' -> new int[0];
            default -> throw new IllegalArgumentException("Unknown tab label");
        };
        for (int y = 0; y < rows.length; y++) {
            for (int bit = 0; bit < 5; bit++) {
                if ((rows[y] & (16 >> bit)) != 0) g.fillRect(x + bit, 6 + y * 3 / 2, 2, 2);
            }
        }
    }
}
