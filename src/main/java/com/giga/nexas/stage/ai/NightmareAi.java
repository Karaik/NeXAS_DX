package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.io.MekProfileWriter;
import com.giga.nexas.stage.ai.tactics.DxBossTactics;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** DX 悪夢的特别战术。只追加到原机体的末表，原关卡仍使用 DEFAULT 和原有专用表。 */
public final class NightmareAi {
    private static final String PROFILE = "HELL_EX";
    private record Pilot(String file, String unitName, List<String> stock) {}
    private static final Map<Integer, Pilot> PILOTS = Map.of(
            0, new Pilot("kou.mek", "SHADOW WOLF", List.of("DEFAULT", "TAKKLE_ONLY")),
            26, new Pilot("muramasa.mek", "MURAMASA", List.of("DEFAULT")),
            18, new Pilot("tranquilizer.mek", "TRANQUILIZER", List.of("DEFAULT", "AKI_HACK", "LIGHT")),
            19, new Pilot("neunzehn.mek", "NEUNZEHN", List.of("DEFAULT", "DECOI")));

    private NightmareAi() {}

    public static Set<Integer> mekaIds() { return PILOTS.keySet(); }
    public static boolean supports(int id) { return PILOTS.containsKey(id); }
    public static String fileName(int id) { return pilot(id).file(); }
    public static int profileIndex(int id) { return pilot(id).stock().size(); }

    private static Pilot pilot(int id) {
        var pilot = PILOTS.get(id);
        if (pilot == null) throw new IllegalArgumentException("No Nightmare AI for unit " + id);
        return pilot;
    }

    /** Reject a mismatched actor or another mod's extra table before changing the MEK. */
    public static byte[] patch(int id, byte[] original) throws IOException {
        var pilot = pilot(id);
        var mek = new MekParser().parse(original, pilot.file(), "windows-31j");
        var legacy = mek.getMekAiInfoList();
        var expected = pilot.stock();
        int slot = expected.size();
        var profiles = new ArrayList<>(legacy);
        if (profiles.size() == slot + 1 && PROFILE.equals(profiles.get(slot).getAiTypeEnglish())) {
            profiles.remove(slot);
        }
        if (!pilot.unitName().equals(mek.getMekBasicInfo().getMekNameEnglish())
                || !expected.equals(profiles.stream().map(Mek.MekAiInfo::getAiTypeEnglish).toList())) {
            throw new IOException("Unexpected unit or original CPU profiles in " + pilot.file());
        }
        var extra = new Mek.MekAiInfo();
        extra.setAiTypeJapanese("地獄");
        extra.setAiTypeEnglish(PROFILE);
        extra.setCpuEventList(DxBossTactics.build(id, mek));
        profiles.add(extra);
        mek.setMekAiInfoList(profiles);
        return MekProfileWriter.writeLast(original, mek, legacy, slot);
    }
}
