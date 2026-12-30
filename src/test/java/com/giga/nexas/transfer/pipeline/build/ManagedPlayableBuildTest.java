package com.giga.nexas.transfer.pipeline.build;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.nio.file.StandardOpenOption.READ;
import static java.nio.file.StandardOpenOption.WRITE;
import static org.junit.jupiter.api.Assertions.*;

/** Text-only policy fixtures. Tests deliberately stay under this checkout's target, never OS temp/C. */
class ManagedPlayableBuildTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private Path sandbox, project;
    private final List<Path> links = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private String fixtureOwner;

    @BeforeEach
    void fixture() throws Exception {
        Path checkout = Path.of("").toAbsolutePath().normalize().toRealPath();
        Path target = checkout.resolve("target");
        Files.createDirectories(target);
        sandbox = Files.createTempDirectory(target, "managed-build-policy-");
        fixtureOwner = UUID.randomUUID().toString();
        Files.writeString(sandbox.resolve(".test-owned"), fixtureOwner);
        project = Files.createDirectory(sandbox.resolve("repo"));
        Files.writeString(project.resolve("pom.xml"), "policy fixture");
    }

    @AfterEach
    void discardOnlyThisOwnedTextFixture() throws Exception {
        if (sandbox == null) return;
        assertEquals(fixtureOwner, Files.readString(sandbox.resolve(".test-owned")));
        assertEquals(Path.of("").toAbsolutePath().normalize().resolve("target"), sandbox.getParent());
        for (Path link : links) Files.deleteIfExists(link); // Unlink the test-created alias before walking.
        Files.walkFileTree(sandbox, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (!dir.normalize().startsWith(sandbox) || Files.isSymbolicLink(dir) || attrs.isOther())
                    throw new IOException("fixture alias/outside path: " + dir);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!file.normalize().startsWith(sandbox) || Files.isSymbolicLink(file) || attrs.isOther())
                    throw new IOException("fixture alias/outside file: " + file);
                Files.delete(file); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir); return FileVisitResult.CONTINUE;
            }
        });
    }

    @Test
    void rejectsExternalInputAndEscapingRootsBeforeCreatingAnyOutputDirectory() throws Exception {
        for (String override : List.of("C:/NeXAS_DX_runs/builds", project.toString(),
                project.resolve("src").toString(), project.resolve("target/../../outside").toString(),
                project.resolve("target").toString(), sandbox.resolve("foreign").toString(),
                project.resolve("target/bhe-playable-runtime/case/builds").toString(),
                project.resolve("target/Save/builds").toString())) {
            assertThrows(IOException.class, () -> ManagedPlayableBuild.start(project, override, warnings::add));
            assertFalse(Files.exists(project.resolve("target")), "root validation must precede mkdir/lock creation");
        }
        assertEquals(project.resolve("target/bhe-playable-builds"), ManagedPlayableBuild.validateRoot(project, null));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void realWindowsJunctionCannotRedirectTheOutputRoot() throws Exception {
        Files.createDirectories(project.resolve("target"));
        Path destination = Files.createDirectory(sandbox.resolve("junction-destination"));
        Path junction = project.resolve("target/alias");
        Process process = new ProcessBuilder("cmd.exe", "/c", "mklink", "/J", junction.toString(), destination.toString())
                .directory(project.toFile()).redirectErrorStream(true).start();
        String detail = new String(process.getInputStream().readAllBytes(), java.nio.charset.Charset.defaultCharset());
        assertEquals(0, process.waitFor(), detail);
        links.add(junction);
        assertThrows(IOException.class, () -> ManagedPlayableBuild.start(project, junction.resolve("builds").toString(), warnings::add));
        assertFalse(Files.exists(destination.resolve("builds")));
    }

    @Test
    void oneProjectLockAlsoExcludesAnotherConfiguredBuildRoot() throws Exception {
        try (ManagedPlayableBuild first = open(null)) {
            assertThrows(IOException.class, () -> open(project.resolve("target/other-builds").toString()));
            assertFalse(Files.exists(project.resolve("target/other-builds")));
            first.failed(new IOException("intentional text-fixture failure"));
        }
    }

    @Test
    void anotherBuildRootCannotBeNestedInsideThePreviousOwnedRun() throws Exception {
        Path old = completed(null, "old");
        Path nested = old.resolve("new-build-root");
        assertThrows(IOException.class, () -> open(nested.toString()));
        assertFalse(Files.exists(nested));
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
    }

    @Test
    void successPublishesValidatedReceiptThenRetiresOnlyThePreviousOwnedRun() throws Exception {
        Path old = completed(null, "old");
        Path fresh = completed(null, "new");
        assertFalse(Files.exists(old));
        assertTrue(Files.isRegularFile(fresh.resolve("build.json")));
        Map<?, ?> latest = JSON.readValue(project.resolve("target/bhe-playable-build-latest.json").toFile(), Map.class);
        assertEquals(fresh.toString(), latest.get("buildRoot"));
    }

    @Test
    void failedNewBuildKeepsOldCompleteAndOnlyOneBoundedFailureText() throws Exception {
        Path old = completed(null, "old");
        for (int i = 0; i < 2; i++) {
            Path partial;
            try (ManagedPlayableBuild run = open(null)) {
                partial = run.runRoot();
                text(partial.resolve("sou/intermediate.txt"), "partial");
                run.failed(new IOException("failure " + i));
            }
            assertFalse(Files.exists(partial));
            assertTrue(Files.exists(old));
        }
        Path failure = project.resolve("target/bhe-playable-builds/last-failure.txt");
        assertTrue(Files.size(failure) <= 8192);
        assertTrue(Files.readString(failure).contains("failure 1"));
    }

    @Test
    void wrongHashesOrOutsideArtifactPathsCannotPublishAndDoNotDeleteTheOldBuild() throws Exception {
        Path old = completed(null, "old");
        for (boolean outside : List.of(false, true)) {
            try (ManagedPlayableBuild run = open(null)) {
                Map<String, Object> receipt = receipt(run.runRoot(), "new");
                if (outside) receipt.put("pac", project.resolve("pom.xml").toString());
                else receipt.put("exeSha256", "0".repeat(64));
                assertThrows(IOException.class, () -> run.complete(receipt));
                run.failed(new IOException("invalid output receipt"));
            }
            assertTrue(Files.exists(old));
        }
    }

    @Test
    void unknownOrIncorrectlyOwnedRunIsPreservedWithAWarning() throws Exception {
        Path root = project.resolve("target/bhe-playable-builds");
        Path unknown = Files.createDirectories(root.resolve("run_old_unowned"));
        text(unknown.resolve("keep.txt"), "not ours");
        text(unknown.resolve(ManagedPlayableBuild.MARKER_NAME), "{\"schema\":\"different-tool\"}");
        completed(null, "new");
        assertEquals("not ours", Files.readString(unknown.resolve("keep.txt")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("run_old_unowned")));
    }

    @Test
    void sharedRuntimeLeasePreventsAnyOldPayloadDeletion() throws Exception {
        Path old = completed(null, "old");
        try (FileChannel usage = FileChannel.open(old.resolve(ManagedPlayableBuild.USAGE_LOCK_NAME), READ, WRITE);
             FileLock ignored = usage.lock(0, 1, true);
             ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
            assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
            assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
        }
    }

    @Test
    void preparedCaseReferenceProtectsBuildEvenWithoutAnActiveLeaseOrProcess() throws Exception {
        Path old = completed(null, "old");
        Path caseRoot = Files.createDirectories(project.resolve("target/bhe-playable-runtime/prepared-case"));
        text(caseRoot.resolve("manifest.json"), JSON.writeValueAsString(Map.of("exe_source", old.resolve("sou/game.exe").toString())));
        text(caseRoot.resolve("state.json"), "{\"status\":\"prepared\",\"cleanup_pending\":false}");
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void preparingOtherCaseCanRetireWithoutAManifestButOwnInputsStayPinned() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/preparing"));
        Path state = consumer.resolve("state.json");
        var fixture = JSON.createObjectNode();
        fixture.put("status", "preparing");
        fixture.put("case", consumer.toString());
        fixture.put("owned_directory", consumer.toString());
        var inputs = fixture.putArray("preparing_inputs");
        inputs.add(project.resolve("game").toString()).add(project.resolve("game/game.exe").toString())
                .add(project.resolve("save").toString());
        text(state, JSON.writeValueAsString(fixture));
        Path current = completed(null, "current");
        assertFalse(Files.exists(old));
        inputs.add(current.resolve("sou/Update3.pac").toString());
        Files.writeString(state, JSON.writeValueAsString(fixture));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(current.resolve("sou/Update3.pac")));
    }

    @Test
    void incompletePreparationStillBlocksRetirement() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/incomplete"));
        text(consumer.resolve("state.json"), JSON.writeValueAsString(Map.of("status", "preparing",
                "case", consumer.toString(), "owned_directory", consumer.toString(),
                "preparing_inputs", List.of(project.toString(), project.toString(), "relative"))));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/Update3.pac")));
    }

    @Test
    void terminalCaseCanReleaseItsReference() throws Exception {
        Path old = completed(null, "old");
        Path caseRoot = Files.createDirectories(project.resolve("target/bhe-playable-runtime/previous-case"));
        text(caseRoot.resolve("manifest.json"), JSON.writeValueAsString(Map.of("source_files", Map.of(old.resolve("sou/Update3.pac").toString(), Map.of()))));
        text(caseRoot.resolve("state.json"), "{\"status\":\"stopped\",\"cleanup_pending\":false}");
        completed(null, "new");
        assertFalse(Files.exists(old));
    }

    @Test
    void lockedPayloadFailsPreflightWithoutPartiallyDeletingOtherFiles() throws Exception {
        Path old = completed(null, "old");
        Path protectedFile = old.resolve("sou/Update3.pac");
        try (ManagedPlayableBuild fresh = open(null)) {
            try (FileChannel file = FileChannel.open(protectedFile, READ, WRITE);
                 FileLock ignored = file.lock()) {
                assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
                assertTrue(Files.exists(old.resolve("sou/game.exe")), "all files are probed before any payload deletion");
                assertTrue(Files.exists(protectedFile));
            }
        }
        assertEquals("old pac", Files.readString(protectedFile));
        Path recovered = completed(null, "recovered");
        assertFalse(Files.exists(old), "unlocking the old payload permits a later build to retire it");
        assertEquals("recovered pac", Files.readString(recovered.resolve("sou/Update3.pac")));
    }

    @Test
    void bfeBuildsKeepTheirOwnReceiptsAndNeverConsumeAnOutstandingBheRetirement() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/user-validation"));
        text(consumer.resolve("manifest.json"), JSON.writeValueAsString(Map.of("exe_source", old.resolve("sou/game.exe").toString())));
        text(consumer.resolve("state.json"), "{\"status\":\"prepared\",\"cleanup_pending\":false}");
        assertThrows(IOException.class, () -> completed(null, "next"));
        Path pending = project.resolve("target/.bhe-playable-retirement.json");
        Path latest = project.resolve("target/bhe-playable-build-latest.json");
        String oldPending = Files.readString(pending);
        String oldLatest = Files.readString(latest);
        for (String folder : List.of("bhe-standalone-builds", "bfe-playable-builds", "bfe-overlay-builds")) {
            Path root = project.resolve("target").resolve(folder);
            Path first = completed(root.toString(), "first");
            Path second = completed(root.toString(), "second");
            assertFalse(Files.exists(first));
            assertEquals(second.toString(), JSON.readTree(root.resolve("latest.json").toFile()).get("buildRoot").asText());
        }
        assertEquals(oldPending, Files.readString(pending));
        assertEquals(oldLatest, Files.readString(latest));
        assertTrue(Files.isRegularFile(old.resolve("sou/game.exe")));
        assertThrows(IOException.class, () -> completed(null, "still protected"));
    }

    @Test
    void anotherBuildRootPreservesThePreparedUserBuildAndRetiresOnlyItsOwnRuns() throws Exception {
        Path old = completed(null, "old");
        Path caseRoot = Files.createDirectories(project.resolve("target/bhe-playable-runtime/user-validation"));
        text(caseRoot.resolve("manifest.json"), JSON.writeValueAsString(Map.of("exe_source", old.resolve("sou/game.exe").toString())));
        text(caseRoot.resolve("state.json"), "{\"status\":\"prepared\",\"cleanup_pending\":false}");
        String alternate = project.resolve("target/alternate-builds").toString();
        Path first = assertDoesNotThrow(() -> completed(alternate, "first"));
        Path second = completed(alternate, "second");
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
        assertFalse(Files.exists(first), "normal retirement still applies within the selected root");
        assertEquals("second pac", Files.readString(second.resolve("sou/Update3.pac")));
        assertFalse(Files.exists(project.resolve("target/.bhe-playable-retirement.json")));
    }

    @Test
    void obsoleteCrossRootRetirementIsCancelledBeforeStartingAnotherRun() throws Exception {
        Path old = completed(null, "old");
        String alternate = project.resolve("target/alternate-builds").toString();
        Path replacement = completed(alternate, "new");
        assertTrue(Files.isRegularFile(old.resolve("sou/Update3.pac")), "another root must preserve the old output");
        Path pending = project.resolve("target/.bhe-playable-retirement.json");
        text(pending, JSON.writeValueAsString(Map.of(
                "schema", "nexas.bhe-playable-managed/v1", "projectRoot", project.toString(),
                "replacementRun", replacement.toString(),
                "runs", List.of(Map.of("path", old.toString(), "partial", false)))));
        try (ManagedPlayableBuild next = open(alternate)) {
            assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
            assertFalse(Files.exists(pending));
            assertTrue(warnings.stream().anyMatch(w -> w.contains("another build root")));
            next.failed(new IOException("intentional text-fixture failure"));
        }
    }

    @Test
    void partialCrossRootRetirementStillRequiresReview() throws Exception {
        Path old = completed(null, "old");
        String alternate = project.resolve("target/alternate-builds").toString();
        Path replacement = completed(alternate, "new");
        assertTrue(Files.isRegularFile(old.resolve("sou/Update3.pac")), "another root must preserve the old output");
        Path pending = project.resolve("target/.bhe-playable-retirement.json");
        text(pending, JSON.writeValueAsString(Map.of(
                "schema", "nexas.bhe-playable-managed/v1", "projectRoot", project.toString(),
                "replacementRun", replacement.toString(),
                "runs", List.of(Map.of("path", old.toString(), "partial", true)))));
        assertThrows(IOException.class, () -> open(alternate));
        assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
        assertTrue(Files.exists(pending));
    }

    @Test
    void malformedPartialFlagsCannotCancelCrossRootRetirement() throws Exception {
        Path old = completed(null, "old");
        String alternate = project.resolve("target/alternate-builds").toString();
        Path replacement = completed(alternate, "new");
        Path pending = project.resolve("target/.bhe-playable-retirement.json");
        for (String flag : List.of("\"false\"", "0", "null", "absent")) {
            ObjectNode journal = JSON.createObjectNode();
            journal.put("schema", "nexas.bhe-playable-managed/v1").put("projectRoot", project.toString())
                    .put("replacementRun", replacement.toString());
            ObjectNode row = journal.putArray("runs").addObject().put("path", old.toString());
            if (!flag.equals("absent")) row.set("partial", JSON.readTree(flag));
            String original = JSON.writeValueAsString(journal);
            text(pending, original);
            assertThrows(IOException.class, () -> open(alternate), "only literal false permits retirement recovery");
            assertEquals(original, Files.readString(pending));
            assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
        }
    }

    @Test
    void thirdRootRecoveryCancelsForeignIntentButStillBlocksProtectedReplacementRoot() throws Exception {
        Path foreign = completed(null, "foreign");
        String alternate = project.resolve("target/alternate-builds").toString();
        Path old = completed(alternate, "old");
        Path caseRoot = Files.createDirectories(project.resolve("target/bhe-playable-runtime/prepared-b"));
        text(caseRoot.resolve("manifest.json"), JSON.writeValueAsString(Map.of("exe_source", old.resolve("sou/game.exe").toString())));
        text(caseRoot.resolve("state.json"), "{\"status\":\"prepared\",\"cleanup_pending\":false}");
        try (ManagedPlayableBuild fresh = open(alternate)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        Path pending = project.resolve("target/.bhe-playable-retirement.json");
        ObjectNode journal = (ObjectNode) JSON.readTree(pending.toFile());
        ((com.fasterxml.jackson.databind.node.ArrayNode) journal.path("runs")).addObject()
                .put("path", foreign.toString()).put("partial", false);
        text(pending, JSON.writeValueAsString(journal));
        Path third = project.resolve("target/third-builds");
        assertThrows(IOException.class, () -> open(third.toString()));
        var remaining = JSON.readTree(pending.toFile()).path("runs");
        assertEquals(1, remaining.size(), "foreign cancellation must persist despite the later blocked row");
        assertEquals(old.toString(), remaining.get(0).path("path").asText());
        assertEquals("foreign pac", Files.readString(foreign.resolve("sou/Update3.pac")));
        assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
        try (var entries = Files.list(third)) { assertTrue(entries.findAny().isEmpty()); }
    }

    @Test
    void unknownCrossRootOwnersCannotCancelThePendingRecord() throws Exception {
        Path old = completed(null, "old");
        String alternate = project.resolve("target/alternate-builds").toString();
        Path replacement = completed(alternate, "new");
        Path markerPath = old.resolve(ManagedPlayableBuild.MARKER_NAME);
        String originalMarker = Files.readString(markerPath);
        Path pending = project.resolve("target/.bhe-playable-retirement.json");
        String originalJournal = JSON.writeValueAsString(Map.of(
                "schema", "nexas.bhe-playable-managed/v1", "projectRoot", project.toString(),
                "replacementRun", replacement.toString(),
                "runs", List.of(Map.of("path", old.toString(), "partial", false))));
        for (String state : List.of("FAILED", "BUILDING", "unknown")) {
            ObjectNode marker = (ObjectNode) JSON.readTree(originalMarker);
            marker.put("state", state);
            text(markerPath, JSON.writeValueAsString(marker)); text(pending, originalJournal);
            assertThrows(IOException.class, () -> open(alternate));
            assertEquals(originalJournal, Files.readString(pending));
            assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
        }
        text(markerPath, "{broken");
        assertThrows(IOException.class, () -> open(alternate));
        assertEquals(originalJournal, Files.readString(pending));
    }

    @Test
    void addedUninventoriedFilesOrGitDataMakeCleanupFailClosed() throws Exception {
        Path old = completed(null, "old");
        text(old.resolve(".git/user-data.txt"), "unique");
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertEquals("unique", Files.readString(old.resolve(".git/user-data.txt")));
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void sameSizeEditedIntermediateWithRestoredMtimeIsStillRetained() throws Exception {
        Path old = completed(null, "old");
        Path data = old.resolve("sou/intermediate.txt");
        var time = Files.getLastModifiedTime(data);
        long length = Files.size(data);
        Files.writeString(data, "new intermediate");
        Files.setLastModifiedTime(data, time);
        assertEquals(length, Files.size(data));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertEquals("new intermediate", Files.readString(data));
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void directoryMtimeOnlyDriftDoesNotPreventRetiringUnchangedPayloads() throws Exception {
        Path old = completedWithEmptyDirectory("old");
        String inventoryHash = ManagedPlayableBuild.sha256(old.resolve(".bhe-playable-files.json"));
        String payloadHash = ManagedPlayableBuild.sha256(old.resolve("sou/intermediate.txt"));
        FileTime payloadTime = Files.getLastModifiedTime(old.resolve("sou/intermediate.txt"));
        for (Path directory : List.of(old.resolve("sou"), old.resolve("sou/.nexas-tools"),
                old.resolve("sou/.nexas-tools/owned-empty"))) {
            FileTime before = Files.getLastModifiedTime(directory);
            Files.setLastModifiedTime(directory, FileTime.fromMillis(before.toMillis() + 86_400_000));
            assertNotEquals(before, Files.getLastModifiedTime(directory));
        }
        assertEquals(inventoryHash, ManagedPlayableBuild.sha256(old.resolve(".bhe-playable-files.json")));
        assertEquals(payloadHash, ManagedPlayableBuild.sha256(old.resolve("sou/intermediate.txt")));
        assertEquals(payloadTime, Files.getLastModifiedTime(old.resolve("sou/intermediate.txt")));

        Path fresh = assertDoesNotThrow(() -> completed(null, "new"));

        assertFalse(Files.exists(old), "directory timestamps alone do not change the owned payload tree");
        assertEquals("new pac", Files.readString(fresh.resolve("sou/Update3.pac")));
    }

    @Test
    void newlyAddedEmptyDirectoryStillPreventsAnyPayloadRetirement() throws Exception {
        Path old = completed(null, "old");
        Path unknown = Files.createDirectory(old.resolve("sou/uninventoried-empty"));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.isDirectory(unknown));
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
        assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
    }

    @Test
    void missingInventoriedEmptyDirectoryStillPreventsAnyPayloadRetirement() throws Exception {
        Path old = completedWithEmptyDirectory("old");
        Files.delete(old.resolve("sou/.nexas-tools/owned-empty"));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
        assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
    }

    @Test
    void inventoriedDirectoryReplacedByARegularFileRemainsProtected() throws Exception {
        Path old = completedWithEmptyDirectory("old");
        Path replaced = old.resolve("sou/.nexas-tools/owned-empty");
        Files.delete(replaced);
        text(replaced, "replacement user text");
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertEquals("replacement user text", Files.readString(replaced));
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
    }

    @Test
    void inventoriedDirectoryReplacedByALinkCannotRedirectRetirement() throws Exception {
        Path old = completedWithEmptyDirectory("old");
        Path foreign = Files.createDirectory(sandbox.resolve("foreign-owned-directory"));
        Path sentinel = text(foreign.resolve("keep.txt"), "not a managed output");
        Path replaced = old.resolve("sou/.nexas-tools/owned-empty");
        Files.delete(replaced);
        Files.createSymbolicLink(replaced, foreign);
        links.add(replaced);
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertEquals("not a managed output", Files.readString(sentinel));
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
    }

    @Test
    void fileMtimeOnlyDriftStillPreventsRetiringIdenticalBytes() throws Exception {
        Path old = completed(null, "old");
        Path file = old.resolve("sou/intermediate.txt");
        String hash = ManagedPlayableBuild.sha256(file);
        FileTime before = Files.getLastModifiedTime(file);
        Files.setLastModifiedTime(file, FileTime.fromMillis(before.toMillis() + 86_400_000));
        assertNotEquals(before, Files.getLastModifiedTime(file));
        assertEquals(hash, ManagedPlayableBuild.sha256(file));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertEquals("old intermediate", Files.readString(file));
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
    }

    @Test
    void preparationFailureBeforeManifestDoesNotPinOtherBuilds() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/failed-before-start"));
        Path retained = consumer.resolve("existing-copy.bin");
        text(retained, "preserve");
        text(consumer.resolve("state.json"), JSON.writeValueAsString(Map.of(
                "status", "prepare_failed", "case", consumer.toString(), "owned_directory", consumer.toString(),
                "finished_at", "2026-12-12T07:26:44.447560+00:00", "source_files_deleted", false)));
        completed(null, "new");
        assertFalse(Files.exists(old));
        assertEquals("preserve", Files.readString(retained));
    }

    @Test
    void failedPreparationWithAProcessStillNeedsAValidManifest() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/failed-with-process"));
        text(consumer.resolve("state.json"), JSON.writeValueAsString(Map.of(
                "status", "prepare_failed", "case", consumer.toString(), "owned_directory", consumer.toString(),
                "finished_at", "2026-12-12T07:26:44.447560+00:00", "source_files_deleted", false,
                "process", Map.of("pid", ProcessHandle.current().pid()))));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.isRegularFile(old.resolve("sou/game.exe")));
    }

    @Test
    void missingConsumerStateDoesNotPermitDeletingItsPreparedSource() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/missing-state"));
        text(consumer.resolve("manifest.json"), JSON.writeValueAsString(Map.of("pac_sources", List.of(old.resolve("sou/Update3.pac").toString()))));
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/Update3.pac")));
    }

    @Test
    void preparedSeedDirectoryAlsoPinsTheManagedRun() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/prepared-seed"));
        text(consumer.resolve("manifest.json"), JSON.writeValueAsString(Map.of("seed_source", old.resolve("sou").toString())));
        text(consumer.resolve("state.json"), "{\"status\":\"prepared\",\"cleanup_pending\":false}");
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void malformedOrNonBooleanCleanupStateIsNotTreatedAsTerminal() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/wrong-state-type"));
        text(consumer.resolve("manifest.json"), JSON.writeValueAsString(Map.of("exe_source", old.resolve("sou/game.exe").toString())));
        text(consumer.resolve("state.json"), "{\"status\":\"stopped\",\"cleanup_pending\":\"false\"}");
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void fullyReclaimedCancelledCaseNoLongerBlocksTheNextRun() throws Exception {
        Path old = completed(null, "old");
        Path cancelled = cancelledConsumer(old);
        completed(null, "new");
        assertFalse(Files.exists(old));
        assertTrue(Files.isRegularFile(cancelled.resolve("manifest.json")));
        assertTrue(Files.isDirectory(cancelled.resolve("game")));
    }

    @Test
    void cancellationWithPayloadStillKeepsTheOldRun() throws Exception {
        Path old = completed(null, "old");
        Path cancelled = cancelledConsumer(old);
        text(cancelled.resolve("game/pending"), "retain");
        try (var fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
        assertEquals("retain", Files.readString(cancelled.resolve("game/pending")));
    }

    @Test
    void cancellationWithoutFullRemovalReceiptStillKeepsTheOldRun() throws Exception {
        Path old = completed(null, "old");
        var statePath = cancelledConsumer(old).resolve("state.json");
        var state = (ObjectNode) JSON.readTree(statePath.toFile());
        ((ObjectNode) state.get("input_copy_cleanup")).put("removed_bytes", 0);
        Files.writeString(statePath, JSON.writeValueAsString(state));
        try (var fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void evenACompletePrelaunchReceiptCannotReleaseAnActiveLauncher() throws Exception {
        Path old = completed(null, "old");
        var folder = cancelledConsumer(old);
        Files.writeString(folder.resolve("launch.lock"), JSON.writeValueAsString(
                Map.of("launcher_pid", ProcessHandle.current().pid())));
        try (var fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    private Path cancelledConsumer(Path source) throws Exception {
        var folder = Files.createDirectories(project.resolve("target/bhe-playable-runtime/prelaunch"));
        Files.createDirectory(folder.resolve("game"));
        text(folder.resolve("launch.lock"), "{\"launcher_pid\":2147483647}");
        var manifest = folder.resolve("manifest.json");
        text(manifest, JSON.writeValueAsString(Map.of("schema", 1, "case", folder.toString(),
                "exe_source", source.resolve("sou/game.exe").toString(),
                "game_files", Map.of("game.exe", Map.of("size", 3)))));
        text(folder.resolve("state.json"), JSON.writeValueAsString(Map.of(
                "status", "cancelled_before_launch", "case", folder.toString(),
                "owned_directory", folder.toString(), "source_files_deleted", false,
                "finished_at", "2026-12-30T03:57:10Z", "manifest_sha256", ManagedPlayableBuild.sha256(manifest),
                "input_copy_cleanup", Map.of("removed", List.of("game.exe"), "removed_bytes", 3,
                        "errors", List.of(), "retained_changed_or_unique", List.of()))));
        return folder;
    }

    private Path interruptedConsumer(Path source) throws Exception {
        Path folder = Files.createDirectories(project.resolve("target/bhe-playable-runtime/interrupted"));
        Files.createDirectory(folder.resolve("game"));
        Files.write(folder.resolve("state.json"), new byte[128]);
        text(folder.resolve("launch.lock"), "{\"launcher_pid\":2147483647}");
        text(folder.resolve("manifest.json"), JSON.writeValueAsString(Map.of("schema", 1, "case", folder.toString(),
                "base_dir", project.resolve("playable").toString(), "original_save", project.resolve("save").toString(),
                "exe_source", project.resolve("playable/game.exe").toString(), "pac_sources", List.of(source.toString()),
                "source_files", Map.of(source.toString(), Map.of("size", 1)))));
        return folder;
    }

    @Test
    void zeroedCrashStateDoesNotBlockUnrelatedBuildsOrRewriteEvidence() throws Exception {
        Path old = completed(null, "old");
        Path consumer = interruptedConsumer(project.resolve("playable/game.pac"));
        completed(null, "new");
        assertFalse(Files.exists(old));
        assertArrayEquals(new byte[128], Files.readAllBytes(consumer.resolve("state.json")));
    }

    @Test
    void zeroedCrashStateStillProtectsReferencedBuilds() throws Exception {
        Path old = completed(null, "old");
        interruptedConsumer(old.resolve("sou/Update3.pac"));
        try (var fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void zeroedStateNeverUnlocksACaseWithRetainedPayload() throws Exception {
        Path old = completed(null, "old");
        Path consumer = interruptedConsumer(project.resolve("playable/game.pac"));
        text(consumer.resolve("game/mystery"), "not empty");
        try (var fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void malformedActiveConsumerManifestCannotBeAssumedUnrelated() throws Exception {
        Path old = completed(null, "old");
        Path consumer = Files.createDirectories(project.resolve("target/bhe-playable-runtime/malformed-manifest"));
        text(consumer.resolve("state.json"), "{\"status\":\"running\",\"cleanup_pending\":false}");
        text(consumer.resolve("manifest.json"), "{not valid JSON");
        try (ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        assertTrue(Files.exists(old.resolve("sou/game.exe")));
    }

    @Test
    void lastFailureTextHasARealUtf8ByteBudgetEvenForMultilineJapanese() throws Exception {
        try (ManagedPlayableBuild run = open(null)) {
            run.failed(new IOException("失敗\n".repeat(6000)));
        }
        Path failure = project.resolve("target/bhe-playable-builds/last-failure.txt");
        assertTrue(Files.size(failure) <= 8192);
        assertTrue(Files.readString(failure).contains("失敗"));
    }

    @Test
    void busyRetirementPreventsAnotherRunUntilTheLeaseIsReleased() throws Exception {
        Path old = completed(null, "old");
        try (FileChannel channel = FileChannel.open(old.resolve(ManagedPlayableBuild.USAGE_LOCK_NAME), READ, WRITE);
             FileLock ignored = channel.lock(0, 1, true)) {
            try (ManagedPlayableBuild fresh = open(null)) {
                assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
            }
            long before;
            try (var paths = Files.list(project.resolve("target/bhe-playable-builds"))) { before = paths.count(); }
            assertThrows(IOException.class, () -> open(null));
            try (var paths = Files.list(project.resolve("target/bhe-playable-builds"))) { assertEquals(before, paths.count()); }
        }
        try (ManagedPlayableBuild next = open(null)) { next.failed(new IOException("finish test")); }
        assertFalse(Files.exists(old));
    }

    @Test
    void failedRunWithoutFinalInventoryCannotClaimFilesAddedWhileItWasBlocked() throws Exception {
        Path old = completed(null, "old");
        try (FileChannel channel = FileChannel.open(old.resolve(ManagedPlayableBuild.USAGE_LOCK_NAME), READ, WRITE);
             FileLock ignored = channel.lock(0, 1, true);
             ManagedPlayableBuild fresh = open(null)) {
            assertThrows(IOException.class, () -> fresh.complete(receipt(fresh.runRoot(), "new")));
        }
        // Simulate a producer failure that never sealed an output inventory; new remains the valid latest.
        Path markerPath = old.resolve(ManagedPlayableBuild.MARKER_NAME);
        ObjectNode marker = (ObjectNode) JSON.readTree(markerPath.toFile());
        marker.put("state", "FAILED"); marker.put("endedAt", java.time.Instant.now().toString());
        marker.remove("inventorySha256");
        Files.writeString(markerPath, JSON.writeValueAsString(marker));
        Path inventory = old.resolve(".bhe-playable-files.json");
        Files.delete(inventory);
        Path sentinel = text(old.resolve("do-not-claim.txt"), "user evidence added after failure");

        assertThrows(IOException.class, () -> open(null));

        assertFalse(Files.exists(inventory), "cleanup must not create an inventory after the failure");
        assertEquals("user evidence added after failure", Files.readString(sentinel));
        assertEquals("old exe", Files.readString(old.resolve("sou/game.exe")));
        assertEquals("old pac", Files.readString(old.resolve("sou/Update3.pac")));
    }

    private ManagedPlayableBuild open(String root) throws IOException {
        return ManagedPlayableBuild.start(project, root, warnings::add);
    }

    private Path completed(String root, String label) throws Exception {
        try (ManagedPlayableBuild run = open(root)) {
            Path path = run.runRoot(); run.complete(receipt(path, label)); return path;
        }
    }

    private Path completedWithEmptyDirectory(String label) throws Exception {
        try (ManagedPlayableBuild run = open(null)) {
            Path path = run.runRoot();
            Files.createDirectories(path.resolve("sou/.nexas-tools/owned-empty"));
            run.complete(receipt(path, label));
            return path;
        }
    }

    private Map<String, Object> receipt(Path run, String label) throws Exception {
        Path exe = text(run.resolve("sou/game.exe"), label + " exe");
        Path pac = text(run.resolve("sou/Update3.pac"), label + " pac");
        text(run.resolve("sou/intermediate.txt"), label + " intermediate");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("buildRoot", run.toString()); result.put("assetRoot", run.resolve("sou").toString());
        result.put("exe", exe.toString()); result.put("pac", pac.toString());
        result.put("exeSha256", ManagedPlayableBuild.sha256(exe)); result.put("pacSha256", ManagedPlayableBuild.sha256(pac));
        return result;
    }

    private static Path text(Path path, String value) throws IOException {
        Files.createDirectories(path.getParent()); Files.writeString(path, value); return path;
    }
}
