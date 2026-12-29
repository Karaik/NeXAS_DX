package com.giga.nexas.transfer.bfe2bsdx.menu.plugins;

import java.util.List;

/**
 * 配置和录像按 ID 读取，菜单按 after 插入。子项的图片名由引擎拼接父、子标题。
 * 306～310 已随旧版存档发布，改变菜单位置时仍须保留这些 ID。
 */
public enum BattlePlugin {
    EARLY_EXIT(306, 36, 1, 0, "自機の早期退場", null,
            "自機の耐久力が０になると、@n追撃を待たずに退場します。", "ダウン回避"),
    ARMOR_ONE(307, 24, 3, 500, "追加耐久ゲージ１", "耐久力ブロック",
            "耐久力＋１０００", "自機のメインゲージ】【耐久力ゲージ"),
    ARMOR_TWO(308, 307, 3, 1000, "追加耐久ゲージ２", "耐久力ブロック",
            "耐久力＋１０００", "自機のメインゲージ】【残り耐久力ゲージ数"),
    BOOST_ONE(309, 15, 3, 500, "追加ブースター１", "ブースター",
            "ブースター＋１", "ブースター】【＋１ブースター"),
    BOOST_TWO(310, 309, 3, 1000, "追加ブースター２", "ブースター",
            "ブースター＋１", "自機のメインゲージ】【ブーストゲージ"),
    DISTANCE(311, 45, 2, 0, "戦闘カメラ距離", null,
            "地獄・サバイバルの視野を広げます。@nワイドか超ワイドを選択します。@nＯＦＦで通常の距離に戻ります。", "ヒットロック"),
    WIDE(312, 311, 3, 0, "ワイド", "戦闘カメラ距離",
            "通常の７５％を目安に引きます。", "レーダーマップ】【表示範囲枠"),
    WIDER(313, 312, 3, 0, "超ワイド", "戦闘カメラ距離",
            "通常の６２．５％を目安に引きます。", "レーダーマップ】【機体の位置"),
    AIRBORNE(314, 313, 1, 0, "空中の自機追従", null,
            "地獄・サバイバルで自機が浮いた時、@n画面の外に出ないようにカメラを@n上下に補正します。", "ヒートヒットバック");

    private final int id, after, type, price;
    private final String title, parent, detail, source;

    BattlePlugin(int id, int after, int type, int price, String title, String parent, String detail, String source) {
        this.id = id;
        this.after = after;
        this.type = type;
        this.price = price;
        this.title = title;
        this.parent = parent;
        this.detail = detail;
        this.source = source;
    }

    public int id() { return id; }
    public int after() { return after; }
    public int type() { return type; }
    public int price() { return price; }
    public String title() { return title; }
    public String parent() { return parent; }
    public String image() { return "【" + (parent == null ? "" : parent + "】【") + title + "】.png"; }
    String sourceImage() { return "【" + source + "】.png"; }

    List<Object> row() {
        // 1 为普通项，2 为互斥选项的父节点，3 为依照菜单次序挂在父项下的子节点。
        if (price > 0) {
            String description = "地獄・サバイバルの自機のみ@n" + detail + "（重複可）@n購入価格　" + price + "コイン";
            return List.of(type, 1, 0, 0, 0, price, title, description);
        }
        return List.of(type, 1, parent == null ? 1 : 0, 1, this == EARLY_EXIT ? 1 : 0, 0, title, detail);
    }
}
