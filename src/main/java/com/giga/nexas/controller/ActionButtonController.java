package com.giga.nexas.controller;

import com.giga.nexas.controller.model.*;
import com.giga.nexas.service.engine.BinaryEngineAdapter;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.concurrent.Task;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/** All workspace actions, including double clicks, use the same permission check and batch. */
@RequiredArgsConstructor
public class ActionButtonController {

    private final MainViewController view;
    private final WorkspaceState state;
    private final BranchGridController gridController;
    private final Function<EngineType, BinaryEngineAdapter> adapterFactory;

    private record Job(WorkspaceCategory category, BranchActionType type, Path file) {}

    public void bind() {
        var selection = view.getTree().getSelectionModel().selectedItemProperty();
        var action = view.getActionButton();
        var all = view.getProcessAllButton();
        action.disableProperty().bind(state.getUnavailable().or(Bindings.createBooleanBinding(
                () -> selectedJobs().findAny().isEmpty(), selection, state.getCategories(), state.getEngineType())));
        all.disableProperty().bind(state.getUnavailable().or(Bindings.createBooleanBinding(
                () -> allJobs().findAny().isEmpty(), state.getCategories(), state.getEngineType())));

        action.setOnAction(event -> start(selectedJobs().toList()));
        all.setOnAction(event -> runAll());
        gridController.setActionHandler((category, type, files) -> start(jobs(category, type, files).toList()));
    }

    private Stream<Job> selectedJobs() {
        var item = view.getTree().getSelectionModel().getSelectedItem();
        if (item == null || item.getValue() == null) return Stream.empty();
        var node = item.getValue();
        var group = node.getCategory();
        if (group == null || !state.getCategories().contains(group)) return Stream.empty();
        return switch (node.getKind()) {
            case ROOT -> Stream.empty();
            case CATEGORY -> categoryJobs(group);
            case GROUP_BINARY -> jobs(group, BranchActionType.PARSE, null);
            case GROUP_JSON -> jobs(group, BranchActionType.GENERATE, null);
            case FILE_BINARY -> jobs(group, BranchActionType.PARSE, List.of(node.getFilePath()));
            case FILE_JSON -> jobs(group, BranchActionType.GENERATE, List.of(node.getFilePath()));
        };
    }

    private Stream<Job> allJobs() {
        return state.getCategories().stream().flatMap(this::categoryJobs);
    }

    private Stream<Job> categoryJobs(WorkspaceCategory category) {
        return Stream.concat(jobs(category, BranchActionType.PARSE, null),
                jobs(category, BranchActionType.GENERATE, null));
    }

    private Stream<Job> jobs(WorkspaceCategory category, BranchActionType type, List<Path> selection) {
        var engine = state.getEngineType().get();
        boolean parse = type == BranchActionType.PARSE;
        if (parse ? !category.isCanParse() : !category.isCanGenerate()) return Stream.empty();
        var files = selection != null ? selection : parse ? category.getBinaryFiles() : category.getJsonFiles();
        return files.stream().filter(file -> engine.supports(category, type, file))
                .map(file -> new Job(category, type, file));
    }

    private void runAll() {
        if (state.getUnavailable().get()) return;
        var jobs = allJobs().toList();
        if (jobs.isEmpty()) return;
        int groups = (int) jobs.stream().map(Job::category).distinct().count();
        if (confirmRunAll(jobs.size(), groups)) start(jobs);
    }

    protected boolean confirmRunAll(int operations, int categories) {
        var confirm = new Alert(Alert.AlertType.CONFIRMATION,
                operations + " files in " + categories + " groups. Existing pairs in the input folder "
                + "will be preserved. Results in the output folder may be replaced.", ButtonType.OK, ButtonType.CANCEL);
        confirm.setTitle("Run all");
        confirm.setHeaderText("Convert all supported files?");
        if (view.getRoot().getScene() != null) confirm.initOwner(view.getRoot().getScene().getWindow());
        view.getSfwMode().theme().follow(confirm.getDialogPane());
        return confirm.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private void start(List<Job> jobs) {
        if (state.getUnavailable().get() || jobs.isEmpty()) return;
        // An open confirmation dialog runs a nested event loop. Never run a stale selection.
        if (!state.getCategories().contains(jobs.get(0).category())) return;
        var engine = state.getEngineType().get();
        String selected = state.getCharset().get();
        String charset = selected == null || selected.isBlank() ? engine.getDefaultCharset() : selected;
        var input = state.getInputDirectory().get().toAbsolutePath().normalize();
        var output = state.getOutputDirectory().get().toAbsolutePath().normalize();

        var task = new Task<Integer>() {
            @Override protected Integer call() throws IOException {
                if (!Files.isDirectory(output)) throw new IOException("Output directory unavailable · " + output);
                var adapter = adapterFactory.apply(engine);
                var parseTypes = adapter.supportedParseExtensions();
                var generateTypes = adapter.supportedGenerateExtensions();
                int failed = 0;
                int done = 0;
                var log = new StringBuilder();
                for (var job : jobs) {
                    if (isCancelled()) break;
                    String name = job.file().getFileName().toString();
                    try {
                        var types = job.type() == BranchActionType.PARSE ? parseTypes : generateTypes;
                        Path result = convert(adapter, job, input, output, charset, types);
                        log.append(name).append(" → ").append(result);
                    } catch (Exception failure) {
                        failed++;
                        log.append("Failed · ").append(name).append(" · ").append(failure.getMessage());
                    }
                    log.append(System.lineSeparator());
                    if (isCancelled()) break;
                    done++;
                    updateProgress(done, jobs.size());
                    updateMessage(done + " / " + jobs.size() + " · " + name);
                    // Avoid a JavaFX event and text-area layout pass for every small file.
                    if (done % 32 == 0 || done == jobs.size()) {
                        String chunk = log.toString();
                        log.setLength(0);
                        Platform.runLater(() -> {
                            if (!state.isClosed()) LogContextMenuController.append(view.getLogArea(), chunk);
                        });
                    }
                }
                return failed;
            }
        };
        view.getProgressBar().setProgress(0);
        view.getProgressLabel().setText("0 / " + jobs.size());
        view.getStatusLabel().setText("Converting files");
        task.progressProperty().addListener((obs, previous, progress) -> {
            if (!task.isDone()) view.getProgressBar().setProgress(progress.doubleValue());
        });
        task.messageProperty().addListener((obs, previous, text) -> {
            if (!task.isDone()) view.getProgressLabel().setText(text);
        });
        state.convert(task, failed -> {
            view.getProgressBar().setProgress(1);
            finish((jobs.size() - failed) + " converted" + (failed == 0 ? "" : " · " + failed + " failed"));
        }, failure -> finish("Conversion failed · " + failure.getMessage()));
    }

    private static Path convert(BinaryEngineAdapter adapter, Job job, Path input, Path output, String charset,
                                Set<String> supported) throws IOException {
        var file = job.file();
        // DirectoryScanner only lists regular files immediately under the workspace.
        if (!input.equals(file.toAbsolutePath().normalize().getParent())
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Input changed since the scan · " + file);
        }
        boolean parse = job.type() == BranchActionType.PARSE;
        if (!supported.contains(job.category().getExtension())) {
            throw new IOException("Unsupported conversion for " + file);
        }
        return parse ? adapter.parse(file, output, charset) : adapter.generate(file, output, charset);
    }

    private void finish(String message) {
        view.getProgressLabel().setText(message);
        view.getStatusLabel().setText(message);
        LogContextMenuController.append(view.getLogArea(), message + System.lineSeparator());
    }
}
