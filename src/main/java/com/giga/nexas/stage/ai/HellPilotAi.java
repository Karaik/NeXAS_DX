package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.io.MekProfileWriter;
import com.giga.nexas.stage.ai.tactics.ImportedPilot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 追加机体的默认 AI 与地狱专用 AI。LoadMek 和 EraseMek 的第三个参数必须与 SetMekAi 的表号一致。
 * DX 在装卸机体时逐条遍历该表的攻击动作，加载与释放相应素材，单改出场后的表号会漏装。
 */
public final class HellPilotAi {
    private static final String PROFILE = "HELL_EX";
    private static final String CHARSET = "windows-31j";

    private static final Map<Integer, ImportedPilot> PILOTS;
    private static final Set<Integer> EXTRA_PROFILES;
    static {
        var pilots = new LinkedHashMap<Integer, ImportedPilot>();
        for (ImportedPilot pilot : ImportedPilot.values()) {
            if (pilots.put(pilot.id(), pilot) != null) {
                throw new IllegalStateException("Duplicate imported pilot " + pilot.id());
            }
        }
        PILOTS = Collections.unmodifiableMap(pilots);
        var extra = new java.util.LinkedHashSet<Integer>();
        for (ImportedPilot pilot : pilots.values()) if (pilot.profileIndex() > 0) extra.add(pilot.id());
        EXTRA_PROFILES = Collections.unmodifiableSet(extra);
    }

    private HellPilotAi() {}

    /** Existing campaign AI overrides persisted separately in the stage overlay. */
    public static Set<Integer> mekaIds() {
        return EXTRA_PROFILES;
    }

    /** All imported actors, including those using the regular CPU directly. */
    public static Set<Integer> allIds() {
        return PILOTS.keySet();
    }

    public static boolean supports(int mekaId) {
        return EXTRA_PROFILES.contains(mekaId);
    }

    public static String fileName(int mekaId) {
        return pilot(mekaId).name().toLowerCase(Locale.ROOT) + ".mek";
    }

    public static int profileIndex(int mekaId) {
        return pilot(mekaId).profileIndex();
    }

    private static ImportedPilot pilot(int id) {
        var pilot = PILOTS.get(id);
        if (pilot == null) throw new IllegalArgumentException("No Hell AI profile for unit ID " + id);
        return pilot;
    }

    /** 向已加载的 MEK 添加专用表。重复运行只更新自己的末表，不改装备及其它 AI。 */
    public static int apply(int mekaId, Mek mek) {
        ImportedPilot pilot = pilot(mekaId);
        if (!supports(mekaId)) throw new IllegalArgumentException("Unit uses DEFAULT only: " + mekaId);
        var tables = new ArrayList<>(mek.getMekAiInfoList());
        if (tables.size() == pilot.profileIndex() + 1 && PROFILE.equals(tables.get(pilot.profileIndex()).getAiTypeEnglish())) {
            tables.remove(pilot.profileIndex());
        }
        if (tables.size() != pilot.profileIndex() || tables.stream().anyMatch(t -> PROFILE.equals(t.getAiTypeEnglish()))) {
            throw new IllegalArgumentException(fileName(mekaId) + " · AI table does not match the required profile slot " + pilot.profileIndex());
        }
        var profile = new Mek.MekAiInfo();
        profile.setAiTypeJapanese("地獄");
        profile.setAiTypeEnglish(PROFILE);
        profile.setCpuEventList(pilot.elite(mek));
        tables.add(profile);
        mek.setMekAiInfoList(tables);
        return pilot.profileIndex();
    }

    /**
     * 只改 MEK 序列 5、6，AI 表数量及新表所在的尾段。
     * 保留发行包中原有字符串编码、稀疏行、装备、语音和素材的每一个字节。
     */
    public static byte[] patch(int mekaId, byte[] original) throws IOException {
        var mek = new MekParser().parse(original, fileName(mekaId), CHARSET);
        var legacy = mek.getMekAiInfoList();
        int slot = apply(mekaId, mek);
        return MekProfileWriter.writeLast(original, mek, legacy, slot);
    }

    /** 新加入机体的 0 号 CPU。原版机体和其它模式专用的 PARTNER、WARP 等表保持原样。 */
    public static void installDefaults(Path directory) throws IOException {
        for (int id : allIds()) {
            Path file = directory.resolve(fileName(id));
            byte[] original = Files.readAllBytes(file);
            byte[] updated = patchDefault(id, original);
            if (!Arrays.equals(original, updated)) Files.write(file, updated);
        }
    }

    /** Only replace the bytes of the first AI table. Preserve hidden equipment,
     * the later profiles and both material and voice blocks verbatim. */
    public static byte[] patchDefault(int id, byte[] original) throws IOException {
        var mek = new MekParser().parse(original, fileName(id), CHARSET);
        if (mek.getMekAiInfoList().isEmpty()) throw new IOException("Missing default slot " + fileName(id));
        var first = mek.getMekAiInfoList().get(0);
        // V3 DEFAULT carries the original movement and combo rules. Only HELL_EX uses the
        // locally authored tactics for these four pilots. Never replace their imported table.
        if (pilot(id).usesImportedDefault()) {
            var attacks = first.getCpuEventList().stream().filter(CCpuEventAttack.class::isInstance)
                    .map(CCpuEventAttack.class::cast).toList();
            if (!"DEFAULT".equals(first.getAiTypeEnglish()) || attacks.isEmpty()
                    || attacks.stream().noneMatch(a -> a.getActivationProbability() > 0)
                    || attacks.stream().anyMatch(a -> !mek.getMekWeaponInfoMap().containsKey(a.getMekWeaponInfoMapNo()))) {
                throw new IOException("Invalid imported CPU " + fileName(id));
            }
            return original;
        }
        var replacement = new Mek.MekAiInfo();
        replacement.setAiTypeEnglish("DEFAULT");
        replacement.setAiTypeJapanese(first.getAiTypeJapanese());
        replacement.setCpuEventList(pilot(id).events(mek, false));
        return MekProfileWriter.replaceDefault(original, mek, replacement);
    }
}
