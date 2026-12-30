package com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** 按 BHE 原盘稀疏编号保留全部有效项。使用次数仅作来源记录。 */
final class SouWeaponCatalog {
    private static final String RESOURCE = "/stage/sou-weapon-usage.tsv";
    private static final int NORMAL = 0, FC = 1, INITIALIZER = 2, FEI = 3;

    record Usage(int source, long count, String code, int category) {
        boolean isFei() { return category == FEI; }
        int dxCategory() { return isFei() ? NORMAL : category; }
    }

    static final List<Usage> ORIGINAL = readSnapshot();
    static final List<Usage> PREVIOUS = previousRelease();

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
        // 原盘内各组已连续。过滤空号、脚本和占位后不再按使用次数换位。
        for (int i = 0; i < rows.size(); i++) {
            int category = i < 138 ? NORMAL : i < 174 ? FC : i == 174 ? INITIALIZER : FEI;
            if (rows.get(i).category() != category) throw new IllegalStateException("Unexpected Sou category at " + i);
        }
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
}
