package com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe;

import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiExePatchPlan;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftResult;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGrpAppendPlan;

import java.util.ArrayList;
import java.util.List;

public class PatchExeStep {

    
    private final BuildExePatchPlanStep buildTsukuyomiExePatchPlanStep;

    
    private final ApplyExePatchStep applyExePatchStep;

    
    private final ExePatchProfile profile;

    public PatchExeStep() {
        this(new BuildExePatchPlanStep(), new ApplyExePatchStep(), null);
    }

    public PatchExeStep(
            BuildExePatchPlanStep buildTsukuyomiExePatchPlanStep,
            ApplyExePatchStep applyExePatchStep,
            ExePatchProfile profile
    ) {
        this.buildTsukuyomiExePatchPlanStep = buildTsukuyomiExePatchPlanStep == null ? new BuildExePatchPlanStep() : buildTsukuyomiExePatchPlanStep;
        this.applyExePatchStep = applyExePatchStep == null ? new ApplyExePatchStep() : applyExePatchStep;
        this.profile = profile;
    }

    public TsukuyomiExePatchPlan patchExe(
            TsukuyomiGraftRequest request,
            TsukuyomiBsdxBaselineBundle baseline,
            TsukuyomiGrpAppendPlan grpAppendPlan,
            TsukuyomiGraftResult result
    ) {
        return patchExe(request, baseline, grpAppendPlan, result, List.of());
    }

    public TsukuyomiExePatchPlan patchExe(
            TsukuyomiGraftRequest request,
            TsukuyomiBsdxBaselineBundle baseline,
            TsukuyomiGrpAppendPlan grpAppendPlan,
            TsukuyomiGraftResult result,
            List<ExePatchSite> customSites
    ) {
        if (!customSites.isEmpty() && (request == null || !request.isPlanExeCapacityPatch())) {
            throw new IllegalStateException("Required native resource adaptation cannot skip EXE patching");
        }
        TsukuyomiExePatchPlan plan = buildTsukuyomiExePatchPlanStep.build(
                request == null ? null : request.resolveTargetExePath(),
                baseline,
                grpAppendPlan,
                result
        );
        ExePatchProfile patchProfile = profile == null
                ? ExePatchProfile.forCapacities(plan.getRequiredMekaCapacity(), plan.getRequiredWeaponEquipRows())
                : profile;
        ExePatchProfile combined = new ExePatchProfile();
        combined.setSites(new ArrayList<>(patchProfile.getSites()));
        combined.getSites().addAll(customSites);
        applyExePatchStep.apply(request, plan, combined);
        return plan;
    }
}
