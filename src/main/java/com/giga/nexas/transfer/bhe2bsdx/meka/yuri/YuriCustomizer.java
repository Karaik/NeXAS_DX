package com.giga.nexas.transfer.bhe2bsdx.meka.yuri;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventValRandom;

import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

public final class YuriCustomizer implements FollowupMekaCustomizer {

    public static final YuriCustomizer INSTANCE = new YuriCustomizer();

    private YuriCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        var mek = requireMek(context, "Yuri");
        var waz = requireWaz(context, "Yuri");
        var movement = movement(mek, List.of(4, 12, 22, 20));
        var dagger = skill(waz, "アサシンダガー", "STRAIGHT04", 4);
        var sidestep = skill(waz, "サイドステップキック", "SIDESTEPKICK04", 2);
        var daggerWeapon = weapon(mek, waz, dagger, "アサシンダガー", "0004");
        var sidestepWeapon = weapon(mek, waz, sidestep, "サイドステップキック", "NAGE");
        List<Runnable> edits = new ArrayList<>();
        edits.add(attack(event(dagger, 3, 41, CEventHit.class, 46, 48, 44, 50), 44, 50, 140));
        CEventChange hitExit = event(dagger, 3, 71, CEventChange.class, 46, 48, 44, 50);

        edits.add(() -> {
            hitExit.setStartFrame(44);
            hitExit.setEndFrame(50);
        });
        edits.add(speed(event(sidestep, 1, 18, CEventValRandom.class, 14, 28, 14, 28), List.of(0, 40, 0, 0, 8, 0)));
        edits.add(weaponCost(daggerWeapon, 16, "踏み込みから鋭く刺し込む一撃。攻撃の有効時間と単発威力を強化し、近距離での反撃に向く。"));
        edits.add(weaponCost(sidestepWeapon, 6, "側方へ踏み込みながら蹴り上げる攻撃。位置と高さを変え、相手との間合いを見て次の攻めを選ぶ。"));

        // 編集対象を揃えてから、攻撃と武装情報の変更をまとめて適用する。
        edits.forEach(Runnable::run);
        mek.getMekBasicInfo().setMekDescription(
                "ダガーとエネルギーガンを使い分ける高速戦闘型。サイドステップキックで位置を変え、アサシンダガーで鋭く刺し込む。近距離の切り返しと射撃による牽制を組み合わせ、同じ場所に留まらず戦いたい。");
        YuriAdditionalVariants.append(mek, waz);
        movement.run();
    }

}
