package com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu;

public enum MenuLayoutPolicy {
    MEKA_PILOT_MEDIAN_ANCHOR,
    FIT_DONOR_BOX_BOTTOM_CENTER,
    ORIGIN_CENTER,

    // MekaPilot 的前两帧分别是驾驶员和机体。人物只给左上角，按原图像素绘制。
    // 后四个数是机体的左、上、宽、高。按头部和躯干取景，武器和翼尖允许越出画面。
    HELL_TSUKUYOMI(-182, -466, -295, -493, 496, 633), // 月詠按双眼居中，机体让出左侧背架。
    HELL_YURI(-98, -456, -210, -480, 363, 607), // ユーリ略低，头盔对中。
    HELL_FREJA(-210, -472, -438, -521, 702, 609), // フレイア朝右，斧柄可以出框。
    HELL_NAGI(-302, -460, -186, -501, 421, 590), // 凪的长发在左，盾在右，分别对准脸和头盔。
    HELL_MISAKI(-250, -447, -416, -491, 832, 465), // みさき个子较矮，机体对准发光的核心。
    HELL_NAOTO(-128, -470, -281, -553, 552, 636), // 直翔的手可以出框，机体以胸甲为准。
    HELL_KATOU(-98, -455, -496, -490, 996, 598), // カトウ俯首，机体忽略两边伸出的长刃。
    HELL_WILHELM(-211, -467, -456, -510, 853, 575), // ヴィルヘルム对准红眼，机体以座舱为准。
    HELL_MOTOKI(-218, -460, -313, -490, 654, 584), // 礎对准眉心，机体两侧肩甲可以出框。
    HELL_SOU(-190, -469, -226, -490, 459, 618); // 蒼保留发梢，机体突出胸口。

    record Portrait(int left, int top, int mekaLeft, int mekaTop, int mekaWidth, int mekaHeight) {}

    final Portrait portrait;

    MenuLayoutPolicy() {
        portrait = null;
    }

    MenuLayoutPolicy(int left, int top, int mekaLeft, int mekaTop, int mekaWidth, int mekaHeight) {
        portrait = new Portrait(left, top, mekaLeft, mekaTop, mekaWidth, mekaHeight);
    }
}
