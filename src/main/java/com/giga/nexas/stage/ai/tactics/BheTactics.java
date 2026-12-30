package com.giga.nexas.stage.ai.tactics;

/** Movement, action ranges and counters for the ten BHE pilots. */
final class BheTactics {
    private BheTactics() {}

    static void tsukuyomi(HellCpuEvents cpu) {
        cpu.spacing(40, 145);
        cpu.melee(125, "袈裟・一閃", "薙払");
        cpu.advance(85, 275, "打突・留め", "一威・止刃");
        cpu.shoot(210, 900, "銃撃・離脱");
        cpu.advance(170, 375, "打突");
        cpu.shoot(350, 1300, "銃撃");
        cpu.antiAir(210, "逆風・返し");
        cpu.follow(185, "逆風・返し", "切返・二連");
        cpu.counter(280, "切返");
        cpu.intercept(180, 1000, "回避");
        cpu.desperation(235, 900, "疾風");
        cpu.finisher(0, 200, "煉撃");
        cpu.finisher(325, 1150, "穿心");
    }

    static void yuri(HellCpuEvents cpu) {
        cpu.spacing(265, 530);
        cpu.melee(120, "ダガー・刻み", "アサシンダガー・速刺");
        cpu.advance(75, 260, "サイドステップ・地走");
        cpu.shoot(120, 450, "マイン・援護射撃", "バスターブリッジ");
        cpu.shoot(230, 785, "パルス・三点射");
        cpu.shoot(410, 1250, "狙撃・一射離脱");
        cpu.shoot(750, 1850, "スナイパーライフル");
        cpu.antiAir(265, "サマーソルト");
        cpu.follow(195, "ネックハント");
        cpu.counter(260, "マインスイーパ：避");
        cpu.intercept(265, 1200, "スモーク発射器");
        cpu.desperation(0, 320, "マインスイーパ：攻");
        cpu.finisher(0, 295, "リベリオンホーク");
        cpu.finisher(295, 990, "エクサマイン");
    }

    static void freja(HellCpuEvents cpu) {
        cpu.spacing(105, 290);
        cpu.melee(135, "斬り上げ・低空", "スイング・双薙ぎ");
        cpu.advance(80, 315, "スピア・留め突き", "ラッシュ");
        cpu.shoot(180, 675, "火炎弾・扇射");
        cpu.shoot(245, 1050, "ジャベリン・二段投擲");
        cpu.antiAir(820, "ジャベリン");
        cpu.follow(165, "叩き付け", "スイング・双薙ぎ");
        cpu.counter(190, "バックキック・火線");
        cpu.intercept(200, 465, "スピア");
        cpu.desperation(260, 1450, "必殺ジャベリン");
        cpu.finisher(0, 225, "叛天轟瀑斧");
        cpu.finisher(95, 335, "武幻剛乱舞");
    }

    static void nagi(HellCpuEvents cpu) {
        cpu.spacing(75, 210);
        cpu.melee(155, "斬上げ・接続", "踏み込み斬り");
        cpu.advance(90, 275, "盾打ち・突進");
        cpu.shoot(125, 625, "シールドショット");
        cpu.track(220, 1050, "転移突き・追撃", "転移ケイジブレイド");
        cpu.antiAir(950, "転移突き");
        cpu.follow(185, "乱れ突き・三連", "斬り上げ");
        cpu.counter(225, "対打撃シールドタックル");
        cpu.intercept(175, 720, "対射撃シールドタックル");
        cpu.desperation(235, 850, "防壁展開");
        cpu.finisher(0, 510, "エクスカリバー");
    }

    static void misaki(HellCpuEvents cpu) {
        cpu.spacing(175, 390);
        cpu.melee(155, "掴む", "転移手・連打");
        cpu.advance(85, 325, "転移手・挟撃", "血晶剣・帰着");
        cpu.shoot(180, 595, "鉱石・二拍射", "血晶槍・短束");
        cpu.track(285, 990, "床召還・重ね置き", "転移手：サーチビターン");
        cpu.antiAir(270, "上昇体当たり");
        cpu.follow(150, "抱きしめる", "転移手・連打");
        cpu.counter(225, "転移手：全方位ビターン");
        cpu.intercept(130, 655, "転移手・挟撃");
        cpu.desperation(220, 835, "本気：血水晶のヤリ");
        cpu.finisher(0, 350, "永遠の愛の誓い");
        cpu.finisher(220, 900, "運命の赤い糸");
    }

    static void naoto(HellCpuEvents cpu) {
        cpu.spacing(45, 165);
        cpu.melee(110, "ワンツー・コンファーム", "ストレートパンチ");
        cpu.advance(60, 200, "フック・リターン", "クロー・起動突き");
        cpu.shoot(135, 515, "炸裂弾・交差連射");
        cpu.shoot(135, 660, "マシンガン・三点射");
        cpu.shoot(285, 845, "兆弾針");
        cpu.antiAir(225, "ライズネイル対空");
        cpu.follow(160, "ダウンネイル・収納", "Ｗアームハンマー");
        cpu.counter(145, "ステップインフック");
        cpu.intercept(140, 470, "炸裂弾");
        cpu.desperation(0, 170, "ストンプ");
        cpu.finisher(0, 290, "グラウンドトリッカー");
        cpu.finisher(100, 495, "ネイルバイティング");
    }

    static void katou(HellCpuEvents cpu) {
        cpu.spacing(50, 180);
        cpu.melee(125, "トンファー・二連打", "蹴崩し・追い肘");
        cpu.advance(85, 245, "トンファー・踏込肘");
        cpu.shoot(115, 690, "ミサイル・二段牽制");
        cpu.track(245, 950, "ミサイルランチャー");
        cpu.antiAir(215, "トンファーアッパー");
        cpu.follow(165, "トンファー・叩き納め", "ワンハンドスラム");
        cpu.counter(160, "トンファー・引き肘");
        cpu.intercept(235, 785, "キャノン砲");
        cpu.desperation(220, 680, "手榴弾");
        cpu.finisher(0, 230, "マッドハンドブレイク");
        cpu.finisher(0, 395, "グランドスラム");
    }

    static void wilhelm(HellCpuEvents cpu) {
        cpu.spacing(340, 685);
        cpu.melee(145, "キック・導弾追撃");
        cpu.melee(230, "ミサイルアサルト");
        cpu.shoot(115, 550, "交互砲撃・離脱", "集中砲火・収束");
        cpu.shoot(345, 1050, "照準砲撃・制動", "肩ミサイル・圧制");
        cpu.track(385, 1350, "サインミサイル・二拍", "ロックオンミサイル");
        cpu.antiAir(455, "対空砲火");
        cpu.follow(350, "集中砲火・収束");
        cpu.counter(175, "キック");
        cpu.intercept(200, 960, "肩ミサイル");
        cpu.desperation(415, 1200, "主砲斉射");
        cpu.finisher(0, 255, "瀧本流導弾格闘術");
        cpu.finisher(340, 1250, "ミサイルサブマリン");
    }

    static void motoki(HellCpuEvents cpu) {
        cpu.spacing(215, 475);
        cpu.melee(140, "ワンツー・離脱", "ワンツーブロー");
        cpu.advance(75, 235, "ドリル・確定突き");
        cpu.shoot(140, 530, "ガンポッド・三連点射", "排熱弾・即発");
        cpu.shoot(250, 790, "ビーム・短照射");
        cpu.track(205, 1075, "集中爆撃・直撃", "妨害ミサイル");
        cpu.antiAir(355, "吸い落とし");
        cpu.follow(230, "ドリル・確定突き", "排熱弾・即発");
        cpu.counter(185, "エグゾーストキャノン");
        cpu.intercept(275, 900, "ハリケーン");
        cpu.desperation(345, 1080, "ビーム");
        cpu.finisher(115, 910, "竜巻");
    }

    static void sou(HellCpuEvents cpu) {
        // 工坊还可连接旧 127 机体包。无榜单时保留旧战术，按动作名定位，不能沿用换位前的编号。
        boolean ranked = cpu.hasVisibleWeapon("EX_HAMMER");
        // FEI 分组版保留锁定导弹。仅在旧版仍有火虫时使用它。
        boolean flare = cpu.hasVisibleWeapon("E_MUSI");
        cpu.spacing(90, 235);
        cpu.melee(115, "アームストレート", "ビームソード", "アサシンリッパー");
        cpu.advance(85, 320, "スライディングキック", ranked ? "タックル" : "ランサーチャージ");
        cpu.shoot(155, 650, "拡散ショット", "ラインレーザー");
        String guided = cpu.hasVisibleWeapon("L_MISSILE") ? "ロックオンミサイル" : "ホーミングミサイル";
        cpu.track(280, 1000, guided, "多弾頭ミサイル", "ホーミングレーザー");
        cpu.antiAir(395, "対空スプレッドキャノン");
        cpu.follow(170, "サマーソルトキック", "ショックハンマー");
        cpu.counter(185, "スウェーバックナイフ");
        cpu.intercept(110, 330, "煙玉");
        cpu.desperation(210, 845, flare ? "フレアシーカー" : "カタパルトミサイル");
        cpu.finisher(0, 145, ranked ? "ゴライアスハンマー" : "雷神電光烈閃掌");
        cpu.finisher(190, 700, ranked ? "トライバレル４６" : "朱血染のエッジレギオン");
    }
}
