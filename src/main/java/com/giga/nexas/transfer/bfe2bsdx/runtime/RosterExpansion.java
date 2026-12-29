package com.giga.nexas.transfer.bfe2bsdx.runtime;

import com.giga.nexas.transfer.bfe2bsdx.menu.RosterGrid;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.ExePatchProfile;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.PatchBytesVerifier;

import static com.giga.nexas.transfer.bfe2bsdx.BfeRoster.*;

/** Expand a private program image. Only the completed roster receives gameplay code and branding. */
public final class RosterExpansion {
    private RosterExpansion() {}

    /** 复用 BHE 对加载器、装备和存档的完整扩容方案。新机体已在 103..126 的语音范围内。 */
    public static byte[] expand(byte[] input, int before, int after) {
        var verifier = new PatchBytesVerifier();
        var output = input.clone();
        var profile = ExePatchProfile.forCapacities(before, after, before, after);
        for (var site : profile.getSites()) {
            verifier.verifySiteInRange(output, site);
            if (verifier.matches(output, site.getOffset(), site.getTargetBytes())) continue;
            if (!verifier.matches(output, site.getOffset(), site.getExpectedBytes())) {
                throw new IllegalStateException("Unexpected executable layout at " + site.getLabel());
            }
            System.arraycopy(site.getTargetBytes(), 0, output, site.getOffset(), site.getTargetBytes().length);
        }
        int visible = before == TOORU ? VANILLA_PLAYERS : VANILLA_PLAYERS + before - VANILLA_COUNT;
        byte[] expanded = RosterGrid.expand(output, visible, VANILLA_PLAYERS + after - VANILLA_COUNT);
        if (after != CAPACITY) return expanded;
        byte[] mod = HellRuntime.install(expanded);
        ModGameIcon.install(mod);
        return mod;
    }
}
