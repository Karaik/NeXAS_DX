package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import com.giga.nexas.dto.bsdx.mek.Mek;

import java.util.Locale;
import java.util.Map;

/** Full-width names that exceed the 124-pixel System09B combat label. */
public final class CombatWeaponLabels {
    private static final Map<String, Map<String, String>> LABELS = Map.of(
            "motoki.mek", Map.of("飛行形態：タイラントクラッシュ", "飛行：タイラントクラッシュ"),
            "yuri.mek", Map.of("スモークディスチャージャー", "スモーク発射器"),
            "nagi.mek", Map.of(
                    "シールド：対打撃シールドタックル", "対打撃シールドタックル",
                    "シールド：対射撃シールドタックル", "対射撃シールドタックル",
                    "シールド：単発リフレクション", "単発リフレクション",
                    "シールド：多発リフレクション", "多発リフレクション"));

    private CombatWeaponLabels() { }

    public static void apply(String fileName, Mek mek) {
        var names = LABELS.get(fileName.toLowerCase(Locale.ROOT));
        if (names == null) return;
        for (var weapon : mek.getMekWeaponInfoMap().values()) {
            if (weapon == null || weapon.getWeaponName() == null) continue;
            String shortName = names.get(weapon.getWeaponName());
            if (shortName != null) weapon.setWeaponName(shortName);
        }
    }
}
