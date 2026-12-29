package com.giga.nexas.stage.campaign.bhe;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageMaps;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * BHE 原关卡的静态开场。以 Hell.bin 派发的脚本为准，保留原始出生点和方向；
 * 只在完整场景匹配时才附加其专属事件，防止编辑后把旧修正施加给别的机体。
 * 数据可用 tools/bfe_delivery/verify_bhe_mirrors.py 从原始脚本独立复核。
 */
public final class BheMirrors {
    private record Placement(int height, int angle) {}
    private record Mirror(HellStage stage, int voiceSlot, List<Placement> placements,
                          List<int[]> buffs, List<int[]> objects) {}

    private static final Map<Integer, Mirror> BY_SLOT = load();

    private BheMirrors() {}

    public static List<HellStage> stages() {
        return BY_SLOT.values().stream().map(Mirror::stage).toList();
    }

    private static Mirror find(HellStage stage) {
        var row = stage == null ? null : BY_SLOT.get(stage.slot());
        return row != null && row.stage().equals(stage) ? row : null;
    }

    public static boolean matches(HellStage stage) {
        return find(stage) != null;
    }

    /** Slot 0 is the selected player. Other slots follow the actual #611 deployment order. */
    public static int angle(HellStage stage, int slot) {
        var row = find(stage);
        return row == null ? (slot == 0 ? 180 : 0) : row.placements().get(slot).angle();
    }

    public static int height(HellStage stage, int slot) {
        var row = find(stage);
        return row == null ? (slot == 0 ? 1000 : 3000) : row.placements().get(slot).height();
    }

    /** BHE #643 and DX #585 select the voice column. Only the original Ayayaka
     * deployment uses Tsukuyomi's MAD column; the player always keeps the normal voice. */
    public static int voiceSlot(HellStage stage) {
        var row = find(stage);
        return row == null ? -1 : row.voiceSlot();
    }

    /** DX #586 and BHE #644 set the same 15-field buff vector, using layer 2. */
    public static List<int[]> buffs(HellStage stage) {
        var row = find(stage);
        return row == null ? List.of() : row.buffs().stream().map(int[]::clone).toList();
    }

    /** BHE #571 is a map object. ROADARK changes from MapObj[148] to DX MapObj[107]. */
    public static List<int[]> objects(HellStage stage) {
        var row = find(stage);
        return row == null ? List.of() : row.objects().stream().map(int[]::clone).toList();
    }

    private static Map<Integer, Mirror> load() {
        var result = new LinkedHashMap<Integer, Mirror>();
        try (var in = BheMirrors.class.getResourceAsStream("/stage/bhe-mirrors.json")) {
            if (in == null) throw new IOException("Missing BHE mirror stages");
            var json = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                    .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
            for (var row : json.readValue(in, Mirror[].class)) {
                var stage = row.stage();
                int count = stage.opening().size();
                int voice = row.voiceSlot();
                if (voice != -1 && (voice < 1 || voice > count || stage.opening().get(voice - 1).mekaId() != 104)) {
                    throw new IOException("Unexpected Ayayaka voice slot " + stage.slot());
                }
                if (count < 1 || count > 8 || !stage.waves().isEmpty() || stage.enemyAttackPercent() != 100
                        || !StageMaps.isBhe(stage.mapId()) || row.placements().size() != count + 1
                        || row.placements().stream().anyMatch(p -> p.height() < 0 || p.angle() < 0 || p.angle() >= 360)
                        || row.buffs().stream().anyMatch(b -> b.length != 3 || b[0] < 1 || b[0] > count
                            || b[1] < 0 || b[1] >= 15)
                        || row.objects().stream().anyMatch(o -> o.length != 7 || o[1] != 8 || o[2] != 107
                            || stage.mapId() != 506 || o[0] < 80 || o[0] > 83)
                        || result.containsKey(stage.slot())) {
                    throw new IOException("Invalid BHE mirror at slot " + stage.slot());
                }
                // Do not expose Jackson's mutable list through the stage record.
                var fixed = new HellStage(stage.slot(), stage.title(), stage.description(), stage.level(),
                        stage.mapId(), stage.centerX(), stage.centerY(), stage.bgm(), stage.playerEnergy(),
                        List.copyOf(stage.opening()), List.of(), stage.enemyAttackPercent());
                result.put(stage.slot(), new Mirror(fixed, voice, row.placements(), row.buffs(), row.objects()));
            }
            return Collections.unmodifiableMap(result);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
