package com.giga.nexas.stage.ai.tactics;

/** Movement, action ranges and counters for the nine BALDR FORCE units. */
final class ForceTactics {
    private ForceTactics() {}

    static void tooru(HellCpuEvents cpu) {
        cpu.spacing(65, 210);
        cpu.melee(95, "アームジャブ", "アームストレート", "ビームソード");
        cpu.advance(75, 265, "タックル", "スライディングキック");
        cpu.shoot(130, 580, "バズーカ砲", "ダブルサブマシンガン");
        cpu.track(280, 1100, "ホーミングミサイル", "リサーチミサイル");
        cpu.antiAir(360, "対空スプレッドボム");
        cpu.follow(110, "アームアッパー", "パイルバンカー");
        cpu.counter(125, "アルティメットナックル");
        cpu.intercept(125, 700, "ブロックバリア");
        cpu.desperation(160, 650, "フォトンブラスター");
        cpu.finisher(0, 110, "T・K・O");
        cpu.finisher(300, 1200, "スペクトラルリサーチミサイル");
    }

    static void genha(HellCpuEvents cpu) {
        cpu.spacing(35, 155);
        cpu.melee(105, "突き", "禍刃", "地獄突き");
        cpu.advance(65, 285, "地走り", "月輪斬・快");
        cpu.shoot(140, 530, "風車刀");
        cpu.shoot(165, 765, "ロングランチャー");
        cpu.track(280, 925, "ゴキブリ弾");
        cpu.antiAir(165, "昇天跳撃");
        cpu.follow(125, "昇天撃", "凶刃");
        cpu.counter(135, "斬手");
        cpu.intercept(140, 530, "裏・風車刀");
        cpu.desperation(130, 510, "烈風陣");
        cpu.finisher(0, 175, "神・月輪斬");
        cpu.finisher(210, 780, "ゴキブリ大量繁殖弾");
    }

    static void yagisawa(HellCpuEvents cpu) {
        cpu.spacing(35, 125);
        cpu.melee(95, "短打", "浮身掌", "徹し");
        cpu.advance(60, 245, "肩突打", "飛燕脚");
        cpu.shoot(135, 455, "爆裂扇", "一陣");
        cpu.shoot(245, 850, "気功弾", "爆龍河");
        cpu.antiAir(145, "通天撃");
        cpu.follow(115, "連拳撃", "居合連脚");
        cpu.counter(140, "翻身裏蹴り");
        cpu.intercept(105, 490, "一閃");
        cpu.desperation(0, 145, "爆砕破");
        cpu.finisher(0, 105, "五連神舞");
        cpu.finisher(105, 595, "気功連弾");
    }

    static void bachelor(HellCpuEvents cpu) {
        cpu.spacing(305, 580);
        cpu.melee(100, "手刀", "トラースキック");
        cpu.advance(70, 180, "ミサイルキック");
        cpu.shoot(90, 445, "五連装ビームガン", "コスモスフィールド");
        cpu.shoot(260, 750, "パラレルレーザー", "ビット：ガトリング");
        cpu.track(290, 995, "ビット：ラスターホーミング", "ビット：ボミング");
        cpu.antiAir(220, "ビット：真上バルカン");
        cpu.follow(175, "リングビット：吸着マイン");
        cpu.counter(155, "オーバーヘッドキック");
        cpu.intercept(75, 950, "シールド");
        cpu.desperation(210, 840, "ビット：電撃レーザー");
        cpu.finisher(0, 450, "ロードオブジェクト");
        cpu.finisher(175, 910, "スパイラルキャノンビット");
    }

    static void quwon(HellCpuEvents cpu) {
        cpu.spacing(155, 340);
        cpu.melee(125, "膝蹴り", "火槍");
        cpu.advance(85, 245, "体当たり", "薙刀");
        cpu.shoot(170, 695, "火龍砲", "グラウンドナパーム");
        cpu.track(255, 1075, "大型ニ連誘導弾", "リサーチミサイル");
        cpu.antiAir(470, "炎の雨");
        cpu.follow(190, "薙刀", "火槍");
        cpu.counter(150, "弾き飛ばし");
        cpu.intercept(180, 725, "双龍砲");
        cpu.desperation(0, 215, "火炎陣");
        cpu.finisher(0, 175, "刀神舞闘斬");
        cpu.finisher(155, 825, "太極波");
    }

    static void ayane(HellCpuEvents cpu) {
        cpu.spacing(95, 270);
        cpu.melee(125, "突き", "袈裟斬り", "スピンキック");
        cpu.advance(70, 280, "ライトタックル", "タックル");
        cpu.shoot(180, 650, "ガトリングガン", "多弾頭ミサイルポッド");
        cpu.track(285, 980, "ウェイブホーミングミサイル", "リサーチミサイル");
        cpu.antiAir(160, "飛び斬り上げ");
        cpu.follow(125, "パイルバンカー", "双手突き");
        cpu.counter(195, "モーニングスター");
        cpu.intercept(125, 580, "スィングマイン");
        cpu.desperation(145, 630, "ガトリング砲");
        cpu.finisher(0, 195, "螺旋襲");
        cpu.finisher(110, 335, "ノック・タックル");
    }

    static void tukina(HellCpuEvents cpu) {
        cpu.spacing(210, 455);
        cpu.melee(115, "スタンガン", "スラッシュソード");
        cpu.advance(75, 240, "シールドチャージ", "トゥスラッシュ");
        cpu.shoot(110, 560, "拡散ビーム", "レーザーライフル");
        cpu.track(225, 990, "リサーチレーザー", "高精度サテライトレーザー");
        cpu.antiAir(350, "対空レーザーバルカン");
        cpu.follow(125, "ダブルライズハンド", "プラズマコレダー");
        cpu.counter(125, "ストライクソード");
        cpu.intercept(195, 780, "スプレッドアロー");
        cpu.desperation(210, 850, "拡散サテライトレーザー");
        cpu.finisher(0, 135, "フルプラズマコレダー");
        cpu.finisher(155, 985, "スターダストレーザー");
    }

    static void leviathan(HellCpuEvents cpu) {
        // 玲佳以吸引光球和旋回弹限制移动，近身时用障壁反击。
        cpu.spacing(300, 625);
        cpu.melee(130, "殻", "星");
        cpu.advance(100, 295, "月");
        cpu.track(120, 895, "光", "闇", "花");
        cpu.shoot(215, 810, "虹");
        cpu.antiAir(625, "雷");
        cpu.follow(240, "魂");
        cpu.counter(185, "惑");
        cpu.intercept(110, 925, "揺");
        cpu.desperation(165, 895, "雷");
        cpu.finisher(0, 460, "輪廻");
        cpu.finisher(230, 1030, "安らぎの歌");
    }

    static void leviathan2(HellCpuEvents cpu) {
        // 憐靠近对手，以“糸”封路，近距离优先吸引收尾。
        cpu.spacing(110, 265);
        cpu.melee(145, "星", "殻");
        cpu.advance(80, 285, "月");
        cpu.shoot(130, 585, "糸", "虹");
        cpu.track(240, 885, "雷", "花");
        cpu.antiAir(570, "光");
        cpu.follow(240, "魂", "糸");
        cpu.counter(170, "惑");
        cpu.intercept(180, 645, "幻");
        cpu.desperation(0, 265, "闇");
        cpu.finisher(0, 315, "永遠の世界");
        cpu.finisher(185, 685, "輪廻");
    }
}
