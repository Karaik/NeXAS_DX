package com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 以 BHE 稀疏原号匹配使用次数。榜单决定是否入选，原号决定组内顺序。 */
final class SouWeaponCatalog {
    private static final String RESOURCE = "/stage/sou-weapon-usage.tsv";
    private static final int NORMAL = 0, FC = 1, INITIALIZER = 2, FEI = 3;
    // 不装入 FEI 的后跳和固定锁定。两格交还给普通武装，保留原本的锁定导弹。
    private static final Set<String> OMITTED_FEI = Set.of("SP_BACKSTEP", "SP_LOCK");
    private static final Comparator<Usage> POPULARITY = Comparator.comparingLong(Usage::count).reversed()
            .thenComparingInt(Usage::source);

    record Usage(int source, long count, String code, int category) {
        boolean isFei() { return category == FEI; }
        int dxCategory() { return isFei() ? NORMAL : category; }
    }

    static final List<Usage> ORIGINAL = readSnapshot();
    static final List<Usage> PREVIOUS = previousRelease();
    static final List<Usage> ORDERED = select();

    private SouWeaponCatalog() {}

    private static List<Usage> readSnapshot() {
        var stream = SouWeaponCatalog.class.getResourceAsStream(RESOURCE);
        if (stream == null) throw new IllegalStateException("Missing " + RESOURCE);
        var rows = new ArrayList<Usage>();
        var codes = new HashSet<String>();
        int nextId = 0;
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] columns = line.split("\t", -1);
                if (columns.length != 4 || Integer.parseInt(columns[0]) != nextId || Long.parseLong(columns[1]) < 0)
                    throw new IllegalStateException("Invalid BHE ranking row " + nextId);
                int source = nextId++;
                if (columns[2].equals("-") && columns[3].equals("-")) continue;
                int category = Integer.parseInt(columns[3]);
                if (columns[2].isBlank() || !codes.add(columns[2]) || category < NORMAL || category > FEI)
                    throw new IllegalStateException("Invalid BHE weapon " + source);
                rows.add(new Usage(source, Long.parseLong(columns[1]), columns[2], category));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (nextId != 298 || rows.size() != 211 || !"INITIALIZER".equals(rows.get(174).code()))
            throw new IllegalStateException("Incomplete BHE weapon snapshot");
        return List.copyOf(rows);
    }

    /** 2026-12-29 版把十个 FC 交换到这些位置。复用旧 Eight 和迁移存档时才读此顺序。 */
    private static List<Usage> previousRelease() {
        var rows = new ArrayList<>(ORIGINAL);
        int[][] swaps = {{138, 153}, {144, 154}, {145, 156}, {149, 158}, {152, 162},
                {43, 163}, {71, 164}, {72, 168}, {111, 170}, {137, 172}};
        for (int[] pair : swaps) Collections.swap(rows, pair[0], pair[1]);
        return List.copyOf(rows);
    }

    private static List<Usage> select() {
        var result = new ArrayList<Usage>();
        result.addAll(group(NORMAL, 138, 116));
        result.addAll(group(FC, 36, 20));
        result.addAll(group(INITIALIZER, 1, 1));
        result.addAll(group(FEI, 36, 16));
        if (result.size() != SouWeaponRoster.BANK_SIZE || !result.get(136).code().equals("INITIALIZER"))
            throw new IllegalStateException("Invalid Sou equipment menu");
        var visible = new HashSet<>(result);
        // 未入选的 58 项留给动作引用和专用 CPU，不得占用玩家的 153 项统计表。
        for (var row : ORIGINAL) if (!visible.contains(row)) result.add(row);
        return List.copyOf(result);
    }

    private static List<Usage> group(int category, int expected, int limit) {
        var all = ORIGINAL.stream().filter(row -> row.category() == category).toList();
        if (all.size() != expected) throw new IllegalStateException("Unexpected Sou category " + category);
        return all.stream().filter(row -> !row.isFei() || !OMITTED_FEI.contains(row.code()))
                .sorted(POPULARITY).limit(limit)
                .sorted(Comparator.comparingInt(Usage::source)).toList();
    }
}
