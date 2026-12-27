package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;

import java.util.List;

/**
 * 各机体的主动出招、反应和追击距离。使用最终 MEK 的独立动作，不依赖玩家手动装备，
 * 也不把 SCRIPT 入口、持续形态的内部步骤或隐藏等级交给 CPU 直接发动。
 */
final class HellPilotTactics {
    private HellPilotTactics() {}

    static List<CCpuEvent> build(HellPilotAi.Pilot pilot, Mek mek, boolean campaign) {
        var cpu = new HellCpuEvents(mek);
        switch (pilot) {
            case TOORU -> {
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
            case AKAO -> {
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
            case TSUKUYOMI -> {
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
            case YURI -> {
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
            case FREJA -> {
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
            case NAGI -> {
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
            case MISAKI -> {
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
            case NAOTO -> {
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
            case KATOU -> {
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
            case WILHELM -> {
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
            case MOTOKI -> {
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
            case SOU -> {
                // 工坊还可连接旧 127 机体包。无榜单时保留旧战术，按动作名定位，不能沿用换位前的编号。
                boolean ranked = mek.getMekWeaponInfoMap().values().stream().anyMatch(w -> w != null
                        && "EX_HAMMER".equals(w.getWeaponSequence()) && (w.getWeaponIdentifier() & 2) == 0);
                cpu.spacing(90, 235);
                cpu.melee(115, "アームストレート", "ビームソード", "アサシンリッパー");
                cpu.advance(85, 320, "スライディングキック", ranked ? "タックル" : "ランサーチャージ");
                cpu.shoot(155, 650, "拡散ショット", "ラインレーザー");
                cpu.track(280, 1000, "ロックオンミサイル", "多弾頭ミサイル", "ホーミングレーザー");
                cpu.antiAir(395, "対空スプレッドキャノン");
                cpu.follow(170, "サマーソルトキック", "ショックハンマー");
                cpu.counter(185, "スウェーバックナイフ");
                cpu.intercept(110, 330, "煙玉");
                cpu.desperation(210, 845, "フレアシーカー");
                cpu.finisher(0, 145, ranked ? "ゴライアスハンマー" : "雷神電光烈閃掌");
                cpu.finisher(190, 700, ranked ? "トライバレル４６" : "朱血染のエッジレギオン");
            }
            case GENHA -> {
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
            case YAGISAWA -> {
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
            case BACHELOR -> {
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
            case QUWON -> {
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
            case AYANE -> {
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
            case TUKINA -> {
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
            case SHINDOU -> {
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
            case KIYOKA -> {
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
            case HIYORI -> {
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
            case FAU -> {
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
            case LEVIATHAN -> {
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
            case LEVIATHAN2 -> {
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
        return cpu.events(campaign);
    }
}
