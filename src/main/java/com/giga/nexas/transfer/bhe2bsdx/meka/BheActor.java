package com.giga.nexas.transfer.bhe2bsdx.meka;

import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuLayoutPolicy;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuOverrideSpec;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * BHE 的接入顺序和中间选机表。这里的行号用于拼装素材与解锁状态，
 * 最终可玩机体另按 104～113 登记，不能把中间行号当作战斗用 ID。
 */
public enum BheActor {
    TSUKUYOMI(25, "Sakurabi", MenuLayoutPolicy.HELL_TSUKUYOMI),
    YURI(26, "GrimmTail", MenuLayoutPolicy.HELL_YURI),
    FREJA(27, "Strjeljets", MenuLayoutPolicy.HELL_FREJA),
    NAGI(28, "EdelWeiss", MenuLayoutPolicy.HELL_NAGI),
    MISAKI(29, "Misaki", MenuLayoutPolicy.HELL_MISAKI),
    NAOTO(30, "Shiden", MenuLayoutPolicy.HELL_NAOTO),
    KATOU(31, "MorgueMan", MenuLayoutPolicy.HELL_KATOU),
    WILHELM(32, "Gestoeber", MenuLayoutPolicy.HELL_WILHELM),
    MOTOKI(33, "Shinatsuhiko", MenuLayoutPolicy.HELL_MOTOKI),
    SOU(34, "Schwertiger", MenuLayoutPolicy.HELL_SOU);

    public static final List<String> ORDER = Arrays.stream(values()).map(Enum::name).toList();

    private final int row;
    private final String machine;
    private final MenuLayoutPolicy portrait;

    BheActor(int row, String machine, MenuLayoutPolicy portrait) {
        this.row = row;
        this.machine = machine;
        this.portrait = portrait;
    }

    public String code() { return name().toLowerCase(Locale.ROOT); }

    public MenuOverrideSpec menu() {
        String pilot = "MOD_001_HELL_";
        String meka = "MOD_001_SelectMekaMenuMeka_" + machine;
        return new MenuOverrideSpec(row, row - 1,
                List.of(pilot + name() + "_001.png", pilot + "MEKA_" + name() + "_001.png"),
                List.of(meka + "_001.png", meka + "_002.png"), portrait, MenuLayoutPolicy.ORIGIN_CENTER);
    }
}
