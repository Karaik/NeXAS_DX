package com.giga.nexas.stage.ai;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.stage.ai.io.MekProfileWriter;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** DX 悪夢的特别战术。只追加到原机体的末表，原关卡仍使用 DEFAULT 和原有专用表。 */
public final class NightmareAi {
    private static final String PROFILE = "HELL_EX";
    private record Pilot(String file, String unitName, List<String> stock) {}
    private static final Map<Integer, Pilot> PILOTS = Map.of(
            0, new Pilot("kou.mek", "SHADOW WOLF", List.of("DEFAULT", "TAKKLE_ONLY")),
            26, new Pilot("muramasa.mek", "MURAMASA", List.of("DEFAULT")),
            18, new Pilot("tranquilizer.mek", "TRANQUILIZER", List.of("DEFAULT", "AKI_HACK", "LIGHT")),
            19, new Pilot("neunzehn.mek", "NEUNZEHN", List.of("DEFAULT", "DECOI")));

    private NightmareAi() {}

    public static Set<Integer> mekaIds() { return PILOTS.keySet(); }
    public static boolean supports(int id) { return PILOTS.containsKey(id); }
    public static String fileName(int id) { return pilot(id).file(); }
    public static int profileIndex(int id) { return pilot(id).stock().size(); }

    private static Pilot pilot(int id) {
        var pilot = PILOTS.get(id);
        if (pilot == null) throw new IllegalArgumentException("No Nightmare AI for unit " + id);
        return pilot;
    }

    /** Reject a mismatched actor or another mod's extra table before changing the MEK. */
    public static byte[] patch(int id, byte[] original) throws IOException {
        var pilot = pilot(id);
        var mek = new MekParser().parse(original, pilot.file(), "windows-31j");
        var legacy = mek.getMekAiInfoList();
        var expected = pilot.stock();
        int slot = expected.size();
        var profiles = new ArrayList<>(legacy);
        if (profiles.size() == slot + 1 && PROFILE.equals(profiles.get(slot).getAiTypeEnglish())) {
            profiles.remove(slot);
        }
        if (!pilot.unitName().equals(mek.getMekBasicInfo().getMekNameEnglish())
                || !expected.equals(profiles.stream().map(Mek.MekAiInfo::getAiTypeEnglish).toList())) {
            throw new IOException("Unexpected unit or original CPU profiles in " + pilot.file());
        }
        var extra = new Mek.MekAiInfo();
        extra.setAiTypeJapanese("地獄");
        extra.setAiTypeEnglish(PROFILE);
        extra.setCpuEventList(tactics(id, mek));
        profiles.add(extra);
        mek.setMekAiInfoList(profiles);
        return MekProfileWriter.writeLast(original, mek, legacy, slot);
    }

    private static List<CCpuEvent> tactics(int id, Mek mek) {
        var cpu = new HellCpuEvents(mek);
        switch (id) {
            case 0 -> {
                // 甲先贴身，命中后才追击。对方后退时用追踪弹逼走位。
                cpu.spacing(45, 180);
                cpu.melee(115, "アームストレート", "門倉コレダー");
                cpu.advance(90, 365, "タックル", "サーベル");
                cpu.shoot(190, 680, "ライフル", "バズーカ砲");
                cpu.track(320, 1200, "ホーミングミサイル");
                cpu.antiAir(220, "ブーストアッパー");
                cpu.follow(180, "パイルバンカー", "カイザーキック");
                cpu.counter(150, "ビームソード");
                cpu.intercept(230, 900, "ブロックバリア");
                cpu.desperation(140, 740, "フォトンブラスター");
                cpu.finisher(0, 100, "メガブーストアッパー");
                cpu.finisher(250, 980, "スペクトラルミサイル");
            }
            case 26 -> {
                // 村正负责追击浮空和侧移目标，钢丝覆盖对手脱离近战的路径。
                cpu.spacing(35, 155);
                cpu.melee(115, "掌打", "迅雷");
                cpu.advance(95, 335, "虎徹", "双輪懸");
                cpu.shoot(180, 680, "飛蝗");
                cpu.track(290, 1150, "鋼糸連擲・貫", "鋼糸追擲・襲");
                cpu.antiAir(280, "磁気加速");
                cpu.follow(300, "昇竜", "辰気加速");
                cpu.counter(250, "違の形");
                cpu.intercept(110, 475, "眩惑の剣");
                cpu.desperation(80, 320, "月片");
                cpu.finisher(0, 340, "電磁抜刀・禍");
                cpu.finisher(310, 1200, "電磁抜刀・穿");
            }
            case 18 -> {
                // 镇定剂拉开距离交替压制。避开同名的レーヴァテイン内部准备和循环段。
                cpu.spacing(275, 590);
                cpu.melee(230, "ヘヴィヘッド", "ジャイアントバンカー");
                cpu.advance(150, 610, "ギガンティックラム");
                cpu.shoot(225, 900, "トリプルガトリング", "パラレルランチャー");
                cpu.track(280, 1500, "連装爆撃ミサイル", "収束弾幕ミサイル");
                cpu.antiAir(900, "メテオストライク");
                cpu.follow(740, "サテライトレーザーType1");
                cpu.counter(225, "ヘヴィヘッド");
                cpu.intercept(250, 1100, "サテライトレーザーType2");
                cpu.desperation(400, 960, "ジェノサイドレーザー");
                cpu.finisher(280, 1350, "グングニールイミテイト");
            }
            case 19 -> {
                // ノインツェーン以中距离封锁为主。保留原 DECOI 表，不直接调用隐藏分身技能。
                cpu.spacing(180, 410);
                cpu.melee(185, "ホーリーランス", "ホーリーシュラウド");
                cpu.advance(100, 420, "テンタクルゴースト", "オクトゴースト");
                cpu.shoot(240, 805, "ブラックレイン", "ダブルアトミックランチャー");
                cpu.track(500, 1400, "ダブルシウコアトル", "プリズナーゴースト");
                cpu.antiAir(730, "ダークサマーサン");
                cpu.follow(450, "コロナ・フェッレア", "トゥルーブレイカー");
                cpu.counter(205, "ウィザードハイロゥ");
                cpu.intercept(120, 690, "ブルーレイトラップ");
                cpu.desperation(600, 1500, "ナノプラズマウェイブ");
                cpu.finisher(255, 995, "イェヒー・オール");
                cpu.finisher(550, 1320, "沈黙の空");
            }
            default -> throw new IllegalArgumentException("No Nightmare AI for unit " + id);
        }

        // 概率单位为万分之一。使用原生条件筛选，只增强合格攻击，不绕过热量、FC 或开场保护。
        var events = cpu.events(true);
        for (var event : events) {
            if (event instanceof CCpuEventAttack) {
                event.setActivationProbability(Math.min(10_000, event.getActivationProbability() * 8));
            }
            event.setActivationProbabilityWhenCounter(Math.min(10_000, event.getActivationProbabilityWhenCounter() * 4));
        }
        return events;
    }
}
