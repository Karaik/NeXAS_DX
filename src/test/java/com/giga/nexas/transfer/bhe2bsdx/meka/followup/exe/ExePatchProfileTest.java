package com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class ExePatchProfileTest {

    private final PatchBytesVerifier verifier = new PatchBytesVerifier();

    @Test
    @DisplayName("验证 ExePatchProfile 的所有位点匹配实际 BaldrSky.exe 基线")
    void testExePatchProfileSitesMatchBaselineExe() throws Exception {
        Path exePath = Paths.get("src/main/resources/ida-reverse/BaldrSky.exe");
        assertTrue(Files.exists(exePath), "BaldrSky.exe baseline must exist");

        byte[] exeBytes = Files.readAllBytes(exePath);
        ExePatchProfile profile = ExePatchProfile.forCapacities(104, 104);

        assertNotNull(profile.getSites());
        assertFalse(profile.getSites().isEmpty());

        for (ExePatchSite site : profile.getSites()) {
            verifier.verifySiteInRange(exeBytes, site);
            boolean matchExpected = verifier.matches(exeBytes, site.getOffset(), site.getExpectedBytes());
            boolean matchTarget = verifier.matches(exeBytes, site.getOffset(), site.getTargetBytes());

            assertTrue(
                    matchExpected || matchTarget,
                    String.format("Patch site 0x%06X (%s) failed to match expected or target bytes", site.getOffset(), site.getLabel())
            );
        }
    }

    @Test
    @DisplayName("扩展机体容量时保留153格玩家武装及原生范围检查")
    void mekaCapacityExpansionPreservesWeaponBankAndNativeBoundsChecks() throws Exception {
        ExePatchProfile profile = ExePatchProfile.forCapacities(104, 104);
        byte[] original = Files.readAllBytes(Path.of("src/main/resources/ida-reverse/BaldrSky.exe"));
        byte[] expanded = original.clone();
        for (ExePatchSite site : profile.getSites()) {
            verifier.verifySiteInRange(expanded, site);
            assertTrue(verifier.matches(expanded, site.getOffset(), site.getExpectedBytes())
                    || verifier.matches(expanded, site.getOffset(), site.getTargetBytes()));
            System.arraycopy(site.getTargetBytes(), 0, expanded, site.getOffset(), site.getTargetBytes().length);
        }
        assertFalse(Arrays.equals(original, expanded), "The real meka-capacity profile must perform its edits");
        // These are native weapon-bank/lookup sites from the retired 512-weapon patch,
        // independent of the dynamically sized meka table. Keep their original code.
        for (int offset : new int[]{0x056CBB, 0x056F51, 0x056FD1, 0x05BC09, 0x057081,
                0x0570E1, 0x053DF1, 0x055129, 0x0559D1, 0x052AF0, 0x215D6B}) {
            assertArrayEquals(Arrays.copyOfRange(original, offset, offset + 8),
                    Arrays.copyOfRange(expanded, offset, offset + 8),
                    String.format("Preserve native weapon capacity/range check at 0x%06X", offset));
        }
    }
}
