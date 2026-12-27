package com.giga.nexas.bsdx;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.WorkspaceState;
import com.giga.nexas.service.engine.BinaryEngineFactory;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.giga.nexas.controller.model.EngineType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Drive real FXML actions on temporary copies. No original directory is ever a GUI input or output. */
class WorkspaceFormatsTest {
    private static final Path GAME = Path.of("src/main/resources/game");
    private static final String JP = "windows-31j";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> LOSSLESS_REPACKS = Set.of("4336-TOORU001.GRP", "4337-TOORU001.GRP", "TOORU.MZX");
    @TempDir Path temp;
    private MainViewController view;
    private WorkspaceState state;

    private record Sample(EngineType engine, String folder, String charset, boolean writable, String... names) {
        String extension() {
            return names[0].substring(names[0].lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        }

        List<String> files() throws Exception {
            // Opt in to the complete 2,737-file SPM corpus for release verification.
            if (extension().equals("spm") && "1".equals(System.getenv("NEXAS_WORKSPACE_FULL_SPM"))) {
                try (var stream = Files.list(GAME.resolve(folder))) {
                    var all = stream.filter(Files::isRegularFile).map(path -> path.getFileName().toString())
                            .filter(name -> name.toLowerCase(Locale.ROOT).endsWith(".spm")).sorted().toList();
                    assertTrue(all.size() >= (engine == BSDX ? 1989 : 748), folder);
                    return all;
                }
            }
            return List.of(names);
        }
    }

    @TestFactory Stream<DynamicTest> realWorkspaceFormats() {
        var samples = List.of(
                new Sample(BSDX, "bsdx/waz", JP, true, "Zako021a.waz"),
                new Sample(BSDX, "bsdx/mek", JP, true, "Zako023a.mek"),
                new Sample(BSDX, "bsdx/dat", JP, true, "BQRare.dat", "HellConfig.dat"),
                new Sample(BSDX, "bsdx/bin", JP, true, "Hell100：ノイ.bin"),
                new Sample(BSDX, "bsdx/bin", JP, false, "__GLOBAL.bin"),
                new Sample(BSDX, "bsdx/grp", JP, true, "BatVoice.grp", "MapGroup.grp", "MekaGroup.grp",
                        "ProgramMaterial.grp", "SeGroup.grp", "SpriteGroup.grp", "Term.grp", "WazaGroup.grp"),
                new Sample(BSDX, "bsdx/spm", JP, true, "QuickConfigBar.spm", "BQSelectStage.spm"),
                new Sample(BHE, "bhe/waz", JP, false, "tsukuyomi.waz"),
                new Sample(BHE, "bhe/mek", JP, false, "tsukuyomi.mek"),
                new Sample(BHE, "bhe/grp", JP, true, "batvoice.grp", "mapgroup.grp", "mekagroup.grp",
                        "programmaterial.grp", "segroup.grp", "spritegroup.grp", "term.grp", "wazagroup.grp"),
                new Sample(BHE, "bhe/spm", JP, true, "01.spm", "equipsetbutton.spm", "fei_large.spm", "zako_201a.spm"),
                new Sample(BFE, "bfe/ps2/waz", JP, true, "TOORU.WAZ"),
                new Sample(BFE, "bfe/ps2/cpu", JP, true, "TOORU.CPU"),
                new Sample(BFE, "bfe/ps2/dat", JP, true, "EquipmentInfo.DAT", "Tama.dat", "TOORU.DAT", "TOORU2.DAT"),
                new Sample(BFE, "bfe/ps2/grp", JP, true, "4336-TOORU001.GRP", "4337-TOORU001.GRP"),
                new Sample(BFE, "bfe/ps2/spr", JP, true, "TOORU.MZX"),
                new Sample(BFE, "bfe/ps2/spr", JP, true, "TOORU.SPR"),
                new Sample(BFE, "bfe/pc/waz", "GBK", true, "TOORU.WAZ"),
                new Sample(BFE, "bfe/pc/cpu", "GBK", true, "genha.cpu"),
                new Sample(BFE, "bfe/pc/dat", "GBK", true, "EquipmentInfo.DAT"),
                new Sample(BFE, "bfe/pc/grp", "GBK", true, "Font.grp", "hell_Menu03.grp"),
                new Sample(BFE, "bfe/ps2/dat", "UTF-8", true, "TOORU.DAT"),
                new Sample(CLARIAS, "clarias/dat", JP, true, "kingdomboss.dat"),
                new Sample(CLARIAS, "clarias/mek", JP, true, "zako802b.mek"),
                new Sample(CLARIAS, "clarias/grp", JP, true, "segroup.grp", "spritegroup.grp", "wazagroup.grp"),
                new Sample(KINGDOM, "kingdom/tfn", JP, false, "FONT1216.TFN", "FONT1216A.TFN", "FONT1216A_.TFN"));
        for (var engine : EngineType.values()) {
            var cases = samples.stream().filter(sample -> sample.engine() == engine).toList();
            assertEquals(engine.getParseExtensions(), cases.stream().map(Sample::extension).collect(Collectors.toSet()));
            assertEquals(engine.getGenerateExtensions(), cases.stream().filter(Sample::writable)
                    .map(Sample::extension).collect(Collectors.toSet()));
        }
        return samples.stream().map(sample -> DynamicTest.dynamicTest(
                sample.folder() + " · " + sample.names()[0] + " · " + sample.charset(), () -> exercise(sample)));
    }

    private void exercise(Sample sample) throws Exception {
        if (sample.engine() == BFE) assumeTrue(Files.isDirectory(GAME.resolve("bfe")), "Local BFE samples required");
        var root = Files.createTempDirectory(temp, "workspace-");
        var input = Files.createDirectory(root.resolve("originals"));
        var exported = Files.createDirectory(root.resolve("json"));
        var generated = Files.createDirectory(root.resolve("binary"));
        var files = sample.files();
        for (String file : files) Files.copy(GAME.resolve(sample.folder()).resolve(file), input.resolve(file));

        scan(sample, input, exported);
        convert("Parse all", files.size());
        for (String file : files) {
            Path json = exported.resolve(file + ".json");
            assertTrue(Files.size(json) > 0, file);
            if (file.equals("TOORU.WAZ")) {
                String expected = sample.charset().equals("GBK") ? "轻拳" : "ｱｰﾑｼﾞｬﾌﾞ";
                assertEquals(expected, JSON.readTree(json.toFile()).at("/actions/0/name").asText());
            } else if (file.equals("TOORU.DAT")) {
                assertEquals("Tooru0101.wav", JSON.readTree(json.toFile()).at("/slots/0").asText());
            }
        }
        scan(sample, exported, generated);
        if (!sample.writable()) {
            ui(() -> {
                assertTrue(button("Generate all").isDisabled());
                assertTrue(view.getProcessAllButton().isDisabled());
                button("Generate all").fire();
                assertFalse(state.isBusy());
            });
            try (var results = Files.list(generated)) { assertTrue(results.findAny().isEmpty()); }
            return;
        }
        convert("Generate all", files.size());
        for (String file : files) {
            var result = generated.resolve(file);
            if (sample.engine() == BFE && LOSSLESS_REPACKS.contains(file)) {
                // Compression can change without altering the decoded image or sprite data.
                var reread = BinaryEngineFactory.create(BFE).parse(result, root.resolve("reread"), sample.charset());
                assertTrue(JSON.readTree(exported.resolve(file + ".json").toFile())
                        .equals(JSON.readTree(reread.toFile())), file);
            } else {
                assertEquals(-1L, Files.mismatch(GAME.resolve(sample.folder()).resolve(file), result), file);
            }
        }
    }

    private void scan(Sample sample, Path input, Path output) throws Exception {
        runAndWait(state.scanningProperty(), () -> {
            view.getEngineSelector().setValue(sample.engine());
            view.getCharsetSelector().setValue(sample.charset());
            assertEquals(sample.charset(), state.getCharset().get());
            if (view.getLockOutPutPath().isSelected()) view.getLockOutPutPath().fire();
            view.getInputField().setText(input.toString());
            view.getInputField().fireEvent(new ActionEvent());
            view.getOutputField().setText(output.toString());
            view.getOutputField().fireEvent(new ActionEvent());
            assertEquals(input, state.getInputDirectory().get());
            assertEquals(output, state.getOutputDirectory().get());
        });
        ui(() -> {
            assertEquals(1, state.getCategories().size());
            assertEquals(sample.extension(), state.getCategories().get(0).getExtension());
        });
    }

    private void convert(String name, int count) throws Exception {
        runAndWait(state.busyProperty(), () -> {
            view.getLogArea().clear();
            var action = button(name);
            assertFalse(action.isDisabled(), name);
            action.fire();
            assertTrue(view.getCharsetSelector().isDisabled());
        });
        ui(() -> {
            assertFalse(view.getCharsetSelector().isDisabled());
            assertEquals(1.0, view.getProgressBar().getProgress());
            assertEquals(count + " converted", view.getProgressLabel().getText(), () -> view.getLogArea().getText()
                    .lines().filter(line -> line.startsWith("Failed")).limit(10).collect(Collectors.joining("\n")));
        });
    }

    private Button button(String text) {
        return view.getBranchGrid().lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(button -> text.equals(button.getText()))
                .findFirst().orElseThrow(() -> new AssertionError(text));
    }

    private static void runAndWait(ReadOnlyBooleanProperty running, Runnable command) throws Exception {
        var done = new CountDownLatch(1);
        ChangeListener<Boolean> finish = (obs, before, now) -> { if (!now) done.countDown(); };
        ui(() -> {
            command.run();
            assertTrue(running.get());
            running.addListener(finish);
        });
        try {
            assertTrue(done.await(180, TimeUnit.SECONDS), "Workspace task timed out");
        } finally {
            ui(() -> running.removeListener(finish));
        }
    }

    @BeforeAll static void startToolkit() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyRunning) {
            // The other JavaFX suites share the same process.
        }
    }

    private static void ui(Runnable action) throws Exception {
        var task = new FutureTask<Void>(action, null);
        Platform.runLater(task);
        task.get(20, TimeUnit.SECONDS);
    }

    @BeforeEach void window() throws Exception {
        var load = new FutureTask<Void>(() -> {
            var loader = new FXMLLoader(getClass().getResource("/fxml/MainView.fxml"));
            Parent root = loader.load();
            view = loader.getController();
            state = view.getWorkspaceState();
            new Scene(root, 1500, 960);
            return null;
        });
        Platform.runLater(load);
        load.get(20, TimeUnit.SECONDS);
    }

    @AfterEach void close() throws Exception {
        if (state != null) ui(state::close);
    }
}
