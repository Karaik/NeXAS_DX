package com.giga.nexas.stage.studio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 选机顺序与 MekaGroup 序号不同。常用的新增机体优先，原版机体名从当前游戏读取。 */
final class PilotCatalog {
    private static final Map<Integer, String> PILOTS = new LinkedHashMap<>();
    static {
        PILOTS.put(103, "柊 赤緒");
        PILOTS.put(104, "月詠");
        PILOTS.put(105, "三納岸 ユーリ");
        PILOTS.put(106, "フレイア");
        PILOTS.put(107, "鈴宮 凪");
        PILOTS.put(108, "みさき");
        PILOTS.put(109, "海東 直翔");
        PILOTS.put(110, "カトウ");
        PILOTS.put(111, "ヴィルヘルム");
        PILOTS.put(112, "岩永 礎");
        PILOTS.put(113, "瀧沢 蒼");
        PILOTS.put(10, "相馬 透");
        PILOTS.put(77, "ゲンハ");
        PILOTS.put(76, "八木澤 宗次");
        PILOTS.put(65, "バチェラ");
        PILOTS.put(56, "クーウォン");
        PILOTS.put(33, "紫藤 彩音");
        PILOTS.put(39, "笹桐 月菜");
        PILOTS.put(53, "橘 玲佳");
        PILOTS.put(35, "水坂 憐");
    }

    private PilotCatalog() {}

    static String label(GameLibrary game, int id) {
        if (PILOTS.containsKey(id)) return PILOTS.get(id);
        if (game != null && id < game.units().size()) return game.units().get(id);
        return "机体 " + id;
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
