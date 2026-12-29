package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.bfe.Ps2Opponents;
import com.giga.nexas.stage.ai.io.MekProfileWriter;
import com.giga.nexas.stage.ai.tactics.Ps2EnemyTactics;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Set;
import java.util.TreeSet;

/**
 * Shared by the pipeline and Stage Studio. DEFAULT remains the ordinary
 * Survival profile. HELL_EX and BFE_HELL are selected by each stage script.
 */
public final class CampaignProfiles {
    public static final String BFE_PROFILE = "BFE_HELL";

    private CampaignProfiles() {}

    public static Set<Integer> actors(boolean nightmare) {
        var actors = new TreeSet<>(HellPilotAi.mekaIds());
        if (nightmare) actors.addAll(NightmareRoster.extraIds());
        return actors;
    }

    public static String fileName(int id) {
        return HellPilotAi.supports(id) ? HellPilotAi.fileName(id) : NightmareRoster.fileName(id);
    }

    public static int bfeIndex(int id) {
        Ps2Opponents.forActor(id);
        int elite = NightmareRoster.profile(id);
        if (elite < 1) throw new IllegalArgumentException("Expected HELL_EX for " + id);
        return elite + 1;
    }

    public static byte[] patch(int id, byte[] input, boolean bfe) throws IOException {
        boolean hasSource = Ps2Opponents.actors().contains(id);
        byte[] base = hasSource ? removeBfeIfPresent(id, input) : input;
        byte[] elite = HellPilotAi.supports(id) ? HellPilotAi.patch(id, base) : NightmareRoster.patch(id, base);
        if (!bfe || !hasSource) return elite;

        var mek = parse(id, elite);
        var previous = mek.getMekAiInfoList();
        int slot = bfeIndex(id);
        if (previous.size() != slot || !"HELL_EX".equals(previous.get(slot - 1).getAiTypeEnglish())) {
            throw new IOException("Unexpected HELL_EX slot for " + fileName(id));
        }
        var originalStyle = new Mek.MekAiInfo();
        originalStyle.setAiTypeJapanese("ＢＦＥ地獄");
        originalStyle.setAiTypeEnglish(BFE_PROFILE);
        originalStyle.setCpuEventList(new Ps2EnemyTactics(id, mek).translate());
        var tables = new ArrayList<>(previous);
        tables.add(originalStyle);
        mek.setMekAiInfoList(tables);
        return MekProfileWriter.writeLast(elite, mek, previous, slot);
    }

    private static byte[] removeBfeIfPresent(int id, byte[] input) throws IOException {
        var mek = parse(id, input);
        int slot = bfeIndex(id);
        if (mek.getMekAiInfoList().size() <= slot) return input;
        return MekProfileWriter.removeLast(input, mek, slot, BFE_PROFILE);
    }

    private static Mek parse(int id, byte[] bytes) throws IOException {
        return new MekParser().parse(bytes, fileName(id), "windows-31j");
    }
}
