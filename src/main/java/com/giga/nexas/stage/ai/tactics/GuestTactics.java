package com.giga.nexas.stage.ai.tactics;

/** Movement, action ranges and counters for Akao and the four selectable PS2 guests. */
final class GuestTactics {
    private GuestTactics() {}

    static void akao(HellCpuEvents cpu) {
        cpu.spacing(85, 240);
        cpu.melee(125, "パンチ", "キック", "ロッド");
        cpu.advance(110, 340, "シールドタックル", "ファントム");
        cpu.shoot(180, 640, "アームガン", "ブーメランエッジ");
        cpu.shoot(390, 870, "機銃砲", "277mm試作砲");
        cpu.antiAir(300, "シューティングスピア");
        cpu.follow(160, "パイルニー", "ハーケン");
        cpu.counter(155, "幻刃閃");
        cpu.intercept(220, 800, "マイクロプレッシャー");
        cpu.desperation(130, 450, "ファントムエッジ");
        cpu.finisher(0, 310, "クリオネルディバイダー");
        cpu.finisher(170, 600, "リバウンドプレッシャー");
    }

    static void shindou(HellCpuEvents cpu) {
        cpu.spacing(80, 240);
        cpu.melee(130, "アームジャブ", "ローズネック", "稲妻リーチ棒");
        cpu.advance(75, 265, "タックル", "MSG");
        cpu.shoot(130, 630, "やかマシンガン", "ショットガン");
        cpu.track(220, 1000, "ホーミングミサイル", "リサーチミサイル");
        cpu.antiAir(220, "ブーストアッパー");
        cpu.follow(175, "フライングV");
        cpu.counter(150, "アームストレート");
        cpu.finisher(80, 800, "メカ進藤");
    }

    static void kiyoka(HellCpuEvents cpu) {
        cpu.spacing(250, 480);
        cpu.melee(140, "アームジャブ", "ハリセン", "ビームソード");
        cpu.advance(80, 300, "タックル", "ランス");
        cpu.shoot(145, 810, "波動砲", "ハンドガン");
        cpu.track(265, 1000, "サテライトレーザー", "ホーミングミサイル");
        cpu.antiAir(300, "ブーストアッパー");
        cpu.follow(150, "アームアッパー");
        cpu.counter(130, "ハリセン");
        cpu.finisher(230, 900, "サテライトキャノン");
        cpu.finisher(0, 230, "サテライトフィールド");
    }

    static void hiyori(HellCpuEvents cpu) {
        cpu.spacing(85, 245);
        cpu.melee(145, "アームジャブ", "まじかる☆孫の手", "まじかる☆ミニハンマー");
        cpu.advance(85, 270, "ヘッドスライディング", "まじかる☆ランス");
        cpu.shoot(150, 570, "ガトリングビット", "ハンドガン");
        cpu.track(175, 950, "ボミングメカひよりん", "ホーミングミサイル");
        cpu.antiAir(610, "対空メカひよりん");
        cpu.follow(160, "まじかる☆ハンマー", "まじかる☆ロッド");
        cpu.counter(140, "まじかる☆セイバー");
        cpu.finisher(0, 275, "メガ・プーストアッパー");
    }

    static void fau(HellCpuEvents cpu) {
        cpu.spacing(100, 285);
        cpu.melee(150, "アームジャブ", "スタンランプ", "ビームメス");
        cpu.advance(85, 300, "タックル", "ニードルアッパー");
        cpu.shoot(140, 540, "ハンドガン", "ショットガン");
        cpu.track(190, 900, "レーザービット", "ボミングビット");
        cpu.antiAir(600, "対空バルカンビット");
        cpu.follow(150, "注射器クラッシュ", "体温計");
        cpu.counter(145, "メス");
        cpu.finisher(50, 785, "そよ風の贈り物");
    }
}
