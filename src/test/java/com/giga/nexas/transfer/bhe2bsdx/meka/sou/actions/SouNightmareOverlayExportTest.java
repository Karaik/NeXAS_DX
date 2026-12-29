package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiConvertedBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGrpAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiRawSourceBundle;
import com.giga.nexas.util.PacUtil;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import static java.nio.file.StandardOpenOption.READ;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in export from the sealed nine-character build, including its existing private skills. */
@EnabledIfEnvironmentVariable(named = "BHE_NIGHTMARE_RECEIPT", matches = ".+")
class SouNightmareOverlayExportTest {
    private static final String CHARSET = "windows-31j";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final BsdxBinService dx = new BsdxBinService();
    private final BheBinService bhe = new BheBinService();
    private final Map<Path, Fact> inputs = new LinkedHashMap<>();

    @Test
    void exportFromSealedBuild(@TempDir Path work) throws Exception {
        Path project = Path.of("").toRealPath(), target = project.resolve("target").toRealPath();
        assertTrue(work.toRealPath().startsWith(target.resolve("bhe-tmp")), "Use Invoke-BheChecks.ps1 for repository-local temporary files");
        Path root = target.resolve("bhe-background-tests").toRealPath();
        String name = System.getenv("BHE_NIGHTMARE_OUTPUT");
        assertNotNull(name, "Specify a fresh candidate directory name");
        Path output = root.resolve(name).normalize();
        assertEquals(root, output.getParent());
        assertFalse(Files.exists(output), "Output already exists");
        Path receipt = Path.of(System.getenv("BHE_NIGHTMARE_RECEIPT")).toRealPath(), run = receipt.getParent();
        assertTrue(run.startsWith(target) && receipt.getFileName().toString().equals("build.json"));
        try (var channel = FileChannel.open(run.resolve(".artifact-use.lock"), READ);
             var lease = channel.tryLock(0, 1, true)) {
            assertNotNull(lease, "Sealed build is being retired");
            JsonNode owner = JSON.readTree(input(run.resolve(".bhe-playable-owned.json")).toFile());
            assertEquals("COMPLETE", owner.path("state").asText());
            JsonNode build = JSON.readTree(input(receipt).toFile());
            assertEquals(run, Path.of(build.path("buildRoot").asText()).toRealPath());
            assertEquals(owner.path("receiptSha256").asText(), inputs.get(receipt).sha256());
            Path inventory = input(run.resolve(".bhe-playable-files.json"));
            assertEquals(owner.path("inventorySha256").asText(), inputs.get(inventory).sha256());
            Path exe = input(Path.of(build.path("exe").asText())), pac = input(Path.of(build.path("pac").asText()));
            assertTrue(exe.startsWith(run) && pac.startsWith(run));
            assertEquals(build.path("exeSha256").asText(), inputs.get(exe).sha256());
            assertEquals(build.path("pacSha256").asText(), inputs.get(pac).sha256());

            Path assets = Path.of(build.path("assetRoot").asText()).toRealPath();
            assertTrue(assets.startsWith(run));
            Path akao = stageAssets(run, "akao"), moon = stageAssets(run, "tsukuyomi");
            Path source = project.resolve("src/main/resources/game/bhe");
            WazaGroupGrp initialGroups = groups(akao), appendedGroups = groups(moon), groups = groups(assets);
            var rawGroups = (com.giga.nexas.dto.bhe.grp.groupmap.WazaGroupGrp) bhe.parse(
                    input(source.resolve("grp/WazaGroup.grp")).toString(), CHARSET).getData();
            var plan = new BheCommonProjectileAppendPlan();
            Map<String, Object> routes = new LinkedHashMap<>();
            List<String> sourceNames = BheCommonProjectileResources.commonProjectileWazFiles();
            for (int i = 0; i < sourceNames.size(); i++) {
                String file = sourceNames.get(i), stem = file.substring(0, file.length() - 4);
                var raw = rawGroups.getWazaList().get(i);
                assertTrue(stem.equalsIgnoreCase(raw.getWazaCodeName()) || stem.equalsIgnoreCase(raw.getWazaDisplayName()));
                // This exporter uses the actual JINKI same-name hosts, as delivered by this build.
                int group = groupIndex(initialGroups, stem);
                assertEquals(group, groupIndex(appendedGroups, stem));
                assertEquals(group, groupIndex(groups, stem));
                int base = initialGroups.getWazaList().get(group).getParam(), count = raw.getParam();
                String hostFile = initialGroups.getWazaList().get(group).getWazaDisplayName() + ".waz";
                assertEquals(base + count, appendedGroups.getWazaList().get(group).getParam());
                assertTrue(groups.getWazaList().get(group).getParam() >= base + count);
                plan.getSourceWazIndexToTargetIndex().put(i, group);
                plan.getSourceWazIndexToTargetFileName().put(i, hostFile);
                plan.getSourceWazIndexToTargetSkillBase().put(i, base);
                plan.getSourceWazIndexToTargetSkillCount().put(i, count);
                routes.put(file, Map.of("sourceGroup", i, "hostGroup", group, "hostFile", hostFile, "base", base, "count", count));
            }

            var raw = new TsukuyomiRawSourceBundle();
            raw.getWazByFileName().put("sou.waz", rawWaz(source.resolve("waz/sou/sou.waz")));
            var rawTama = rawWaz(source.resolve("waz/tama05.waz"));
            raw.getCommonProjectileWazByFileName().put("tama05.waz", rawTama);
            int sourceTama = sourceNames.indexOf("tama05.waz"), base = plan.getSourceWazIndexToTargetSkillBase().get(sourceTama);
            int count = plan.getSourceWazIndexToTargetSkillCount().get(sourceTama), group = plan.getSourceWazIndexToTargetIndex().get(sourceTama);
            String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceTama);
            Waz host = (Waz) dxData(assets.resolve(hostName)), main = (Waz) dxData(assets.resolve("sou.waz"));
            Mek mek = (Mek) dxData(assets.resolve("Sou.mek"));
            assertEquals(base, ((Waz) dxData(akao.resolve(hostName))).getSkillList().size());
            assertEquals(count, rawTama.getSkillList().size());
            for (int i = 0; i < count; i++) {
                var original = rawTama.getSkillList().get(i);
                var actual = host.getSkillList().get(base + i);
                // BHE absent rows carry null names. Their converted DX rows can encode empty strings.
                assertEquals(Objects.toString(original.getSkillNameJapanese(), ""), Objects.toString(actual.getSkillNameJapanese(), ""), "Source slice identity " + i);
                assertEquals(Objects.toString(original.getSkillNameEnglish(), ""), Objects.toString(actual.getSkillNameEnglish(), ""), "Source slice identity " + i);
            }
            int mainGroup = groupIndex(groups, "SOU"), oldCount = host.getSkillList().size();
            assertEquals(mainGroup, mek.getMekBasicInfo().getWazFileSequence());
            assertEquals(main.getSkillList().size(), groups.getWazaList().get(mainGroup).getParam());
            assertEquals(oldCount, groups.getWazaList().get(group).getParam());
            List<String> oldTail = host.getSkillList().subList(base + count, oldCount).stream().map(Waz.Skill::getSkillNameEnglish).toList();
            var baseline = new TsukuyomiBsdxBaselineBundle();
            baseline.setWazaGroupGrp(groups);
            baseline.getWazByFileName().put(hostName, host);
            var converted = new TsukuyomiConvertedBundle();
            converted.setPreparedBaselineBundle(baseline);
            converted.setRawSourceBundle(raw);
            converted.setCommonProjectileAppendPlan(plan);
            var privatePlan = new TsukuyomiGrpAppendPlan();
            privatePlan.setWazaGroupIndex(mainGroup);
            var context = new FollowupMekaContext();
            context.setConvertedBundle(converted);
            context.setBaseline(baseline);
            context.setGrpAppendPlan(privatePlan);
            context.setReboundMek(mek);
            context.setReboundWaz(main);

            Map<String, Bsdx> payload = Map.of("sou.waz", main, hostName, host, "WazaGroup.grp", groups);
            Path replay = Files.createDirectory(work.resolve("roundtrip")), flat = Files.createDirectory(work.resolve("flat"));
            for (var item : payload.entrySet()) {
                Path generated = replay.resolve(item.getKey());
                dx.generate(generated.toString(), item.getValue(), CHARSET);
                assertEquals(-1L, Files.mismatch(assets.resolve(item.getKey()), generated), item.getKey() + " input roundtrip");
            }
            SouNightmarePartyMotionFixer.fix(context);
            assertEquals(oldCount + 1, host.getSkillList().size());
            assertEquals("DX_SOU_NIGHTMARE_BAT_RETURN", host.getSkillList().get(oldCount).getSkillNameEnglish());
            assertEquals(oldCount + 1, groups.getWazaList().get(group).getParam());

            var changed = new TreeMap<String, Object>();
            for (var item : payload.entrySet()) {
                String file = item.getKey();
                Path result = flat.resolve(file);
                dx.generate(result.toString(), item.getValue(), CHARSET);
                dx.generate(replay.resolve(file).toString(), (Bsdx) dx.parse(result.toString(), CHARSET).getData(), CHARSET);
                assertEquals(-1L, Files.mismatch(result, replay.resolve(file)), file + " output roundtrip");
                Fact before = inputs.get(assets.resolve(file).toRealPath()), after = fact(result);
                assertNotEquals(before.sha256(), after.sha256(), file + " should change");
                changed.put(file, Map.of("before", before, "after", after));
            }
            byte[] oldHost = Files.readAllBytes(assets.resolve(hostName)), newHost = Files.readAllBytes(flat.resolve(hostName));
            assertEquals(-1, Arrays.mismatch(oldHost, 0, oldHost.length, newHost, 0, oldHost.length), "Entire prior host prefix including private tail");

            PacUtil.pack(flat.toString(), "4", work);
            Path candidate = work.resolve("flat.pacNew");
            PacDeliveryVerifier.verify(flat, candidate);
            Map<String, JsonNode> sealed = new TreeMap<>();
            for (JsonNode row : JSON.readTree(inventory.toFile())) sealed.put(row.path("path").asText().replace('\\', '/'), row);
            var sourceFiles = new TreeMap<String, Fact>();
            for (var entry : inputs.entrySet()) {
                Path path = entry.getKey();
                assertEquals(entry.getValue(), fact(path), "Input changed: " + path);
                if (path.startsWith(run) && !path.getParent().equals(run)) {
                    JsonNode row = sealed.get(run.relativize(path).toString().replace('\\', '/'));
                    assertNotNull(row, "Missing sealed input: " + path);
                    assertEquals(entry.getValue().sha256(), row.path("sha256").asText());
                    assertEquals(entry.getValue().bytes(), row.path("size").asLong());
                }
                sourceFiles.put(project.relativize(path).toString().replace('\\', '/'), entry.getValue());
            }
            var manifest = new LinkedHashMap<String, Object>();
            manifest.put("baseReceipt", run.resolve("build.json").toString());
            manifest.put("baseExe", inputs.get(exe));
            manifest.put("basePac", inputs.get(pac));
            manifest.put("commonAppendRoutes", routes);
            manifest.put("souMainGroup", mainGroup);
            manifest.put("preservedPrivateTail", oldTail);
            manifest.put("privateBat", Map.of("group", group, "index", oldCount, "name", "DX_SOU_NIGHTMARE_BAT_RETURN"));
            manifest.put("changedAssets", changed);
            manifest.put("sourceFiles", sourceFiles);
            manifest.put("sourceHashesUnchanged", true);
            manifest.put("existingHostBytePrefixPreserved", true);
            manifest.put("pacUnpackedPathsAndHashesMatch", true);
            manifest.put("runtimeValidated", false);
            manifest.put("Update4.pac", fact(candidate));
            Path ready = Files.createDirectory(work.resolve("verified"));
            Files.move(candidate, ready.resolve("Update4.pac"));
            String text = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(manifest).replace("\r\n", "\n");
            Files.writeString(ready.resolve("manifest.json"), (text + "\n").replace("\n", "\r\n"), StandardCharsets.UTF_8);
            Files.move(ready, output);
        }
        assertTrue(Files.isRegularFile(output.resolve("Update4.pac")), "Verified candidate PAC must be published");
        assertTrue(Files.isRegularFile(output.resolve("manifest.json")), "Export manifest must be published");
    }

    private Path input(Path path) throws Exception {
        Path actual = path.toRealPath();
        if (!inputs.containsKey(actual)) inputs.put(actual, fact(actual));
        return actual;
    }

    private Bsdx dxData(Path path) throws Exception {
        return (Bsdx) dx.parse(input(path).toString(), CHARSET).getData();
    }

    private com.giga.nexas.dto.bhe.waz.Waz rawWaz(Path path) throws Exception {
        return (com.giga.nexas.dto.bhe.waz.Waz) bhe.parse(input(path).toString(), CHARSET).getData();
    }

    private WazaGroupGrp groups(Path assets) throws Exception {
        return (WazaGroupGrp) dxData(assets.resolve("WazaGroup.grp"));
    }

    private static int groupIndex(WazaGroupGrp groups, String stem) {
        int found = -1;
        for (int i = 0; i < groups.getWazaList().size(); i++) {
            var row = groups.getWazaList().get(i);
            if (Objects.equals(row.getExistFlag(), 0) || !(stem.equalsIgnoreCase(row.getWazaCodeName()) || stem.equalsIgnoreCase(row.getWazaDisplayName()))) continue;
            assertEquals(-1, found, "Duplicate WAZ group " + stem);
            found = i;
        }
        assertTrue(found >= 0, "Missing WAZ group " + stem);
        return found;
    }

    private static Path stageAssets(Path run, String stage) throws Exception {
        try (var children = Files.list(run.resolve(stage))) {
            var matches = children.filter(Files::isDirectory).filter(dir -> Files.isRegularFile(dir.resolve("WazaGroup.grp"))).toList();
            assertEquals(1, matches.size(), "Ambiguous sealed stage " + stage);
            return matches.get(0);
        }
    }

    private static Fact fact(Path path) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        long bytes;
        try (var stream = new DigestInputStream(Files.newInputStream(path), digest)) {
            bytes = stream.transferTo(OutputStream.nullOutputStream());
        }
        return new Fact(bytes, HexFormat.of().formatHex(digest.digest()));
    }

    private record Fact(long bytes, String sha256) { }
}
