package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouBoostProcterDashContinuationFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouCoolGainReturnProtocolFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouPlayerActions;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouHumanCannonCounterFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouNightmarePartyMotionFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.flare.SouFlareSeekerSingleTargetFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.snowmoon.SouSnowMoonSingleTargetFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouCursedBladeSecondTargetFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouCursedBladeSingleTargetFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouHomingLaserLockFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouLockOnMissileFixer;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons.SouSkillGlitchFixer;

import java.util.function.Consumer;

/**
 * 蒼的动作安装顺序。私有动作追加在宿主尾部，调换顺序会改变动作号和封包内容。
 * 原盘顺序贯穿绑定和动作修复，最终由配套扩容的 Neko 开放高编号。
 */
enum SouRepair {
    WEAPON_BINDINGS(SouSkillGlitchFixer.INSTANCE::fix),
    HUMAN_CANNON(SouHumanCannonCounterFixer::fix),
    CURSED_BLADE(SouCursedBladeSingleTargetFixer::fix),
    SECOND_BLADE_TARGET(SouCursedBladeSecondTargetFixer::fix),
    SNOW_MOON(SouSnowMoonSingleTargetFixer::fix),
    FLARE_SEEKER(SouFlareSeekerSingleTargetFixer::fix),
    COOL_GAIN(SouCoolGainReturnProtocolFixer::fix),
    BOOST_PROCTER(SouBoostProcterDashContinuationFixer::fix),
    NIGHTMARE_PARTY(SouNightmarePartyMotionFixer::fix),
    HOMING_LASER(SouHomingLaserLockFixer::fix),
    // 雪月的首次安装与后续锁定分两步。先保留激光的动作编号，再追加捕获和导弹采样。
    SNOW_MOON_CAPTURE(SouSnowMoonSingleTargetFixer::installTargetCapture),
    LOCK_ON_MISSILE(SouLockOnMissileFixer::fix),
    PLAYER_ACTIONS(context -> {
        if (context != null) SouPlayerActions.install(context.getReboundMek(), context.getReboundWaz());
    });

    private final Consumer<FollowupMekaContext> installer;

    SouRepair(Consumer<FollowupMekaContext> installer) {
        this.installer = installer;
    }

    void apply(FollowupMekaContext context) {
        installer.accept(context);
    }
}
