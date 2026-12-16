package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 选人格、驾驶员行、小图动画和机体 ID 使用不同的编号空间。 */
public record PlayerMenu(Dat menu, Dat pilots, Spm icons, Spm portraits) {
    private static final Path VANILLA = Path.of("src/main/resources/game/bsdx");
    private static final String ENCODING = "windows-31j";

    public static PlayerMenu read(BsdxBinService io, Path assets) throws IOException {
        return read(io, assets, assets);
    }

    private static PlayerMenu read(BsdxBinService io, Path dat, Path spm) throws IOException {
        return new PlayerMenu((Dat) io.parse(dat.resolve("SelectMekaMenu.dat").toString(), ENCODING).getData(),
                (Dat) io.parse(dat.resolve("MekaPilot.dat").toString(), ENCODING).getData(),
                (Spm) io.parse(spm.resolve("SelectMekaMenuMeka.spm").toString(), ENCODING).getData(),
                (Spm) io.parse(spm.resolve("MekaPilot.spm").toString(), ENCODING).getData());
    }

    /** 旧的 JINKI/BHE 中间层按供体槽产生画面。保留这些画面，在原装菜单尾部重新登记。 */
    public PlayerMenu appendToVanilla(BsdxBinService io, int capacity) throws IOException {
        int base = BfeRoster.VANILLA_PLAYERS;
        var original = read(io, VANILLA.resolve("dat"), VANILLA.resolve("spm"));
        if (pilots.getData().size() != base || portraits.getAnimData().size() != base) {
            throw new IllegalStateException("Unexpected pre-BFE pilot count");
        }
        for (int id = BfeRoster.VANILLA_COUNT; id < capacity; id++) {
            int actor = id;
            var slot = menu.getData().stream().limit(base).filter(r -> r.get(0).equals(actor)).toList();
            int pilot = pilots.getData().indexOf(List.of(id));
            if (slot.size() != 1 || pilot < 0 || pilots.getData().lastIndexOf(List.of(id)) != pilot) {
                throw new IllegalStateException("Inconsistent source selection for " + id);
            }
            var row = slot.get(0);
            int image = copyAnimation(original.icons, icons, (int) row.get(1));
            int targetPilot = copyAnimation(original.portraits, portraits, pilot);
            if (targetPilot != original.pilots.getData().size()) throw new IllegalStateException("Pilot order mismatch");
            original.menu.getData().add(targetPilot, List.of(id, image, row.get(2)));
            original.pilots.addRow(List.of(id));
        }
        if (capacity == BfeRoster.VANILLA_COUNT && !original.pilots.getData().equals(pilots.getData())) {
            throw new IllegalStateException("Original pilot list changed");
        }
        return original;
    }

    // 每次从单独解析的中间 SPM 转移新增动画，保留原版全部页面和尾部敌人索引。
    static int copyAnimation(Spm target, Spm source, int index) {
        if (!target.getSpmVersion().equals(source.getSpmVersion()) || target.getPatPageNum() != 1
                || source.getPatPageNum() != 1) throw new IllegalArgumentException("Menu sprite layout mismatch");
        var anim = source.getAnimData().get(index);
        for (var pattern : anim.getPatData()) {
            var page = source.getPageData().get(pattern.getPageNo().get(0));
            for (var chip : page.getChipData()) {
                var image = source.getImageData().get(chip.getImageNo());
                int next = target.getImageData().indexOf(image);
                if (next < 0) {
                    next = target.getImageData().size();
                    target.getImageData().add(image);
                }
                chip.setImageNo(next);
            }
            pattern.setPageNo(List.of(target.getPageData().size()));
            target.getPageData().add(page);
        }
        int next = target.getAnimData().size();
        target.getAnimData().add(anim);
        counts(target);
        return next;
    }

    static void counts(Spm spm) {
        spm.setNumAnimData(spm.getAnimData().size());
        spm.setNumPageData(spm.getPageData().size());
        spm.setNumImageData(spm.getImageData().size());
    }

    public static Spm.SPMAnimData newPortrait(Spm portraits, String name) {
        var anim = new Spm.SPMAnimData();
        anim.setAnimName(name);
        anim.setNumPat(2);
        anim.setAnimRotateDirection(0);
        anim.setAnimReverseDirection(0);
        var patterns = new ArrayList<Spm.SPMPatData>();
        for (int i = 0; i < 2; i++) {
            var pat = new Spm.SPMPatData();
            pat.setWaitFrame(0);
            patterns.add(pat);
        }
        anim.setPatData(patterns);
        portraits.getAnimData().add(anim);
        return anim;
    }
}
