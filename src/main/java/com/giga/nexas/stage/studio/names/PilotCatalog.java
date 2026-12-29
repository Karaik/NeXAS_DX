package com.giga.nexas.stage.studio.names;

import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 选机顺序与 MekaGroup 序号不同。常用的新增机体优先，原版机体名从当前游戏读取。 */
public final class PilotCatalog {
    private record Names(String english, String japanese) {}
    private static final Map<Integer, Names> PILOTS = new LinkedHashMap<>();
    static {
        PILOTS.put(103, new Names("Akao Hiiragi", "柊 赤緒"));
        PILOTS.put(104, new Names("Tsukuyomi", "月詠"));
        PILOTS.put(105, new Names("Yuri Minagishi", "三納岸 ユーリ"));
        PILOTS.put(106, new Names("Freja", "フレイア"));
        PILOTS.put(107, new Names("Nagi Suzumiya", "鈴宮 凪"));
        PILOTS.put(108, new Names("Misaki", "みさき"));
        PILOTS.put(109, new Names("Naoto Kaito", "海東 直翔"));
        PILOTS.put(110, new Names("Kato", "カトウ"));
        PILOTS.put(111, new Names("Wilhelm", "ヴィルヘルム"));
        PILOTS.put(112, new Names("Motoki Iwanaga", "岩永 礎"));
        PILOTS.put(113, new Names("Sou Takizawa", "瀧沢 蒼"));
        PILOTS.put(BfeRoster.TOORU, new Names("Tooru Souma", "相馬 透"));
        PILOTS.put(BfeRoster.GENHA, new Names("Genha", "ゲンハ"));
        PILOTS.put(BfeRoster.YAGISAWA, new Names("Soji Yagisawa", "八木澤 宗次"));
        PILOTS.put(BfeRoster.BACHELOR, new Names("Bachelor", "バチェラ"));
        PILOTS.put(BfeRoster.QUWON, new Names("Quwon", "クーウォン"));
        PILOTS.put(BfeRoster.AYANE, new Names("Ayane Shido", "紫藤 彩音"));
        PILOTS.put(BfeRoster.TUKINA, new Names("Tsukina Sasagiri", "笹桐 月菜"));
        PILOTS.put(BfeRoster.LEVIATHAN, new Names("Reika Tachibana", "橘 玲佳"));
        PILOTS.put(BfeRoster.LEVIATHAN2, new Names("Ren Mizusaka", "水坂 憐"));
        PILOTS.put(BfeRoster.SHINDOU, new Names("Yakama Shindou", "やかま進藤"));
        PILOTS.put(BfeRoster.KIYOKA, new Names("Kiyoka", "清香"));
        PILOTS.put(BfeRoster.HIYORI, new Names("Magical Hiyorin", "まじかるひよりん"));
        PILOTS.put(BfeRoster.FAU, new Names("Fou", "ファウ"));
    }

    private PilotCatalog() {}

    public static String label(GameLibrary game, int id) {
        return label(game, id, NameMode.EN);
    }

    public static String label(GameLibrary game, int id, NameMode mode) {
        Names name = PILOTS.get(id);
        if (name != null) return mode == NameMode.JP ? name.japanese() : name.english();
        if (mode == NameMode.JP && game != null) return game.japaneseUnit(id);
        if (game != null && id < game.units().size()) return game.units().get(id);
        return "Unit " + id;
    }

    public static List<Integer> ids(GameLibrary game) {
        var ids = new ArrayList<>(PILOTS.keySet());
        if (game != null) {
            ids.removeIf(id -> id >= game.units().size());
            for (int id = 0; id < game.units().size(); id++) {
                if (!ids.contains(id) && !game.units().get(id).isBlank()) ids.add(id);
            }
        }
        return ids;
    }
}
