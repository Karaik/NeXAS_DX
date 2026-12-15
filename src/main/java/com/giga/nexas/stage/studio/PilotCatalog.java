package com.giga.nexas.stage.studio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 选机顺序与 MekaGroup 序号不同。常用的新增机体优先，原版机体名从当前游戏读取。 */
final class PilotCatalog {
    private static final Map<Integer, String> PILOTS = new LinkedHashMap<>();
    static {
        PILOTS.put(103, "Akao Hiiragi");
        PILOTS.put(104, "Tsukuyomi");
        PILOTS.put(105, "Yuri Minagishi");
        PILOTS.put(106, "Freja");
        PILOTS.put(107, "Nagi Suzumiya");
        PILOTS.put(108, "Misaki");
        PILOTS.put(109, "Naoto Kaito");
        PILOTS.put(110, "Kato");
        PILOTS.put(111, "Wilhelm");
        PILOTS.put(112, "Motoki Iwanaga");
        PILOTS.put(113, "Sou Takizawa");
        PILOTS.put(10, "Tooru Souma");
        PILOTS.put(77, "Genha");
        PILOTS.put(76, "Soji Yagisawa");
        PILOTS.put(65, "Bachelor");
        PILOTS.put(56, "Quwon");
        PILOTS.put(33, "Ayane Shido");
        PILOTS.put(39, "Tsukina Sasagiri");
        PILOTS.put(53, "Reika Tachibana");
        PILOTS.put(35, "Ren Mizusaka");
    }

    private PilotCatalog() {}

    static String label(GameLibrary game, int id) {
        if (PILOTS.containsKey(id)) return PILOTS.get(id);
        if (game != null && id < game.units().size()) return game.units().get(id);
        return "Unit " + id;
    }

    static List<Integer> ids(GameLibrary game) {
        var ids = new ArrayList<>(PILOTS.keySet());
        if (game != null) {
            for (int id = 0; id < game.units().size(); id++) {
                if (!ids.contains(id) && !game.units().get(id).isBlank()) ids.add(id);
            }
        }
        return ids;
    }
}
