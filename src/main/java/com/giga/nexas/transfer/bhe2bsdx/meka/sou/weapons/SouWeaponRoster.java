package com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** 蒼的全国使用次数只用于决定入选名单。DX 存档和 CPU 都按 MEK 编号引用，不能整表按人气重排。 */
public final class SouWeaponRoster {
    static final int BANK_SIZE = 153;
    private static final String RESOURCE = "/stage/sou-weapon-usage.tsv";
    private static final List<Usage> ORIGINAL = readSnapshot();
    private static final List<Usage> RANKED = select(ORIGINAL);

    private SouWeaponRoster() {}

    private record Usage(int source, long count, String code, int category) {}

    private static List<Usage> readSnapshot() {
        var stream = SouWeaponRoster.class.getResourceAsStream(RESOURCE);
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
                if (columns[2].isBlank() || !codes.add(columns[2]) || category < 0 || category > 3)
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

    private static List<Usage> select(List<Usage> rows) {
        // 138 件普通武装和 36 件 FC 共用 153 格。初始器和 36 件支援动作仍留在后台。
        var eligible = rows.stream().filter(row -> row.category() < 2).toList();
        if (eligible.size() != 174 || !rows.subList(0, eligible.size()).equals(eligible))
            throw new IllegalStateException("Unexpected BHE weapon categories");
        var chosen = eligible.stream().sorted(Comparator.comparingLong(Usage::count).reversed()
                        .thenComparingInt(Usage::source))
                .limit(BANK_SIZE).collect(Collectors.toSet());
        // 本次新入选的全部是 FC。优先复用落选的 FC 位置，其余按原号填空，尽量不改变槽位类别。
        var holes = IntStream.range(0, BANK_SIZE).filter(i -> !chosen.contains(rows.get(i))).boxed()
                .sorted(Comparator.comparingInt((Integer i) -> rows.get(i).category()).reversed()
                        .thenComparingInt(i -> i)).iterator();
        var result = new ArrayList<>(rows);
        for (int i = BANK_SIZE; i < eligible.size(); i++) {
            if (chosen.contains(rows.get(i))) Collections.swap(result, holes.next(), i);
        }
        return List.copyOf(result);
    }

    /** 同时支持本次从 BHE 转出的文件，以及按旧顺序排列的 Eight 续建输入。拒绝不明版本。 */
    public static void install(Mek mek) {
        var weapons = mek.getMekWeaponInfoMap();
        if (weapons.size() <= BANK_SIZE) return;
        var block = mek.getMekMaterialBlock();
        if (weapons.size() != ORIGINAL.size() || block == null || block.getTrailingEntries() == null
                || block.getTrailingEntries().size() != weapons.size())
            throw new IllegalStateException("Expected one material per filtered Sou weapon");

        boolean original = true, ranked = true;
        int index = 0;
        for (var entry : weapons.entrySet()) {
            if (entry.getKey() != index) throw new IllegalStateException("Non-contiguous Sou weapon table");
            original &= matches(entry.getValue(), ORIGINAL.get(index));
            ranked &= matches(entry.getValue(), RANKED.get(index));
            index++;
        }
        if (ranked) return;
        if (!original) throw new IllegalStateException("Sou weapon table differs from the BHE ranking source");

        var oldToNew = new LinkedHashMap<Integer, Integer>();
        var ordered = new LinkedHashMap<Integer, Mek.MekWeaponInfo>();
        var materials = new ArrayList<Mek.MekMaterialBlock.PluginEntry>();
        for (int to = 0; to < RANKED.size(); to++) {
            int from = ORIGINAL.indexOf(RANKED.get(to));
            oldToNew.put(from, to);
            ordered.put(to, weapons.get(from));
            materials.add(block.getTrailingEntries().get(from));
        }
        remapAi(mek, oldToNew);
        oldToNew.forEach((from, to) -> {
            // 只切换跨越菜单边界的隐藏位。已有的其它标志、WAZ 动作和素材组编号不能变。
            var weapon = weapons.get(from);
            int flags = weapon.getWeaponIdentifier();
            if (from >= BANK_SIZE && to < BANK_SIZE) weapon.setWeaponIdentifier(flags & ~2);
            if (from < BANK_SIZE && to >= BANK_SIZE) weapon.setWeaponIdentifier(flags | 2);
        });
        mek.setMekWeaponInfoMap(ordered);
        block.setTrailingEntries(materials);
        var all = new ArrayList<>(block.getRegularEntries());
        all.addAll(materials);
        block.setEntries(all);
    }

    private static boolean matches(Mek.MekWeaponInfo weapon, Usage source) {
        return weapon != null && source.code().equals(weapon.getWeaponSequence())
                && Integer.valueOf(source.category()).equals(weapon.getWeaponCategory())
                && weapon.getWeaponIdentifier() != null;
    }

    /** 先校验全部攻击事件，再一次性重绑。WARP 等专用 AI 可以继续调用已退出玩家菜单的动作。 */
    static void remapAi(Mek mek, Map<Integer, Integer> oldToNew) {
        if (mek.getMekAiInfoList() == null) return;
        var changes = new IdentityHashMap<CCpuEventAttack, Integer>();
        for (var profile : mek.getMekAiInfoList()) {
            if (profile == null || profile.getCpuEventList() == null) continue;
            for (var event : profile.getCpuEventList()) {
                if (!(event instanceof CCpuEventAttack attack)) continue;
                Integer old = attack.getMekWeaponInfoMapNo();
                if (old == null || old < 0) continue;
                Integer slot = oldToNew.get(old);
                if (slot == null) throw new IllegalStateException("Sou AI 引用了缺失或已删除的武装: " + old);
                changes.put(attack, slot);
            }
        }
        changes.forEach(CCpuEventAttack::setMekWeaponInfoMapNo);
    }
}
