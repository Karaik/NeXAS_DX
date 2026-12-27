package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.ExePatchSite;

import java.util.List;

/**
 * Sou (sou / Schwertiger) 专属移植定制器入口
 *
 * <p>作为顶层定制入口，调度专门的修复器处理 Sou 专属的完全体技能重映射与数值规整。</p>
 */
public final class SouCustomizer implements FollowupMekaCustomizer {

    public static final SouCustomizer INSTANCE = new SouCustomizer();

    private SouCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        if (context != null && context.getReboundWaz() != null
                && (context.getRequest() == null || !context.getRequest().isPlanExeCapacityPatch())) {
            throw new IllegalStateException("Sou Cool Gain victim heat requires EXE patching before resource delivery");
        }
        // 委派至专门的技能重映射器处理 138 件非占位普通武装升级至 Lv3 完全体及热量消耗规整
        SouSkillGlitchFixer.INSTANCE.fix(context);
        SouHumanCannonCounterFixer.fix(context);
        SouCursedBladeSingleTargetFixer.fix(context);
        SouCursedBladeSecondTargetFixer.fix(context);
        SouSnowMoonSingleTargetFixer.fix(context);
        SouFlareSeekerSingleTargetFixer.fix(context);
        SouCoolGainReturnProtocolFixer.fix(context);
        SouBoostProcterDashContinuationFixer.fix(context);
        SouNightmarePartyMotionFixer.fix(context);
        SouHomingLaserLockFixer.fix(context);
        SouSnowMoonSingleTargetFixer.installTargetCapture(context);
        SouLockOnMissileFixer.fix(context);
    }

    @Override
    public List<ExePatchSite> createExePatchSites(FollowupMekaContext context) {
        return SouCoolGainReturnProtocolFixer.createExePatchSites(context);
    }
}
