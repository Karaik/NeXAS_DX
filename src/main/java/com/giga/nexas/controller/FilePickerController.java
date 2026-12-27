package com.giga.nexas.controller;

import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.WorkspaceCategory;
import com.giga.nexas.controller.model.WorkspaceState;
import com.giga.nexas.controller.support.DirectoryScanner;
import javafx.concurrent.Task;
import javafx.stage.DirectoryChooser;
import lombok.RequiredArgsConstructor;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.prefs.Preferences;

/** Keep the displayed input, destination and engine in sync with one cancellable scan. */
@RequiredArgsConstructor
public class FilePickerController {
    private static final String PREF_INPUT_PATH = "lastInputPath";
    private static final String PREF_OUTPUT_PATH = "lastOutputPath";
    private static final String PREF_LOCK_OUTPUT = "lockOutputPath";

    private final MainViewController view;
    private final WorkspaceState state;
    private final DirectoryScanner scanner;
    private final Preferences prefs = Preferences.userNodeForPackage(FilePickerController.class);

    public void setup() {
        var input = view.getInputField();
        var output = view.getOutputField();
        var lock = view.getLockOutPutPath();
        var destinationLocked = state.getLocked().or(lock.selectedProperty());
        output.disableProperty().bind(destinationLocked);
        view.getOutputBrowse().disableProperty().bind(destinationLocked);
        input.disableProperty().bind(state.getLocked());
        view.getInputBrowse().disableProperty().bind(state.getLocked());
        view.getReloadButton().disableProperty().bind(state.getLocked());
        view.getEngineSelector().disableProperty().bind(state.getLocked());
        lock.disableProperty().bind(state.getLocked());

        input.textProperty().addListener((obs, previous, text) -> state.getInputCommitted().set(false));
        output.textProperty().addListener((obs, previous, text) -> state.getOutputCommitted().set(false));
        input.setOnAction(event -> commitInput(true));
        input.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused && !state.getInputCommitted().get()) commitInput(false);
        });
        output.setOnAction(event -> commitOutput());
        output.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused && !state.getOutputCommitted().get()) commitOutput();
        });

        view.getInputBrowse().setOnAction(event -> {
            Path selected = chooseDirectory("Select workspace directory", input.getText());
            if (selected != null) loadDirectory(selected);
        });
        view.getOutputBrowse().setOnAction(event -> {
            Path selected = chooseDirectory("Select output directory", output.getText());
            if (selected != null) updateOutput(selected);
        });
        view.getReloadButton().setOnAction(event -> commitInput(true));
        lock.setOnAction(event -> prefs.putBoolean(PREF_LOCK_OUTPUT, lock.isSelected()));
        state.getEngineType().addListener((obs, previous, engine) -> {
            Path root = state.getInputDirectory().get();
            if (root != null && engine != null) scanWorkspace(root, engine);
        });
        loadPreferences();
    }

    protected Path chooseDirectory(String title, String current) {
        var chooser = new DirectoryChooser();
        chooser.setTitle(title);
        Path previous = resolveDirectory(current);
        if (previous != null) chooser.setInitialDirectory(previous.toFile());
        var selected = chooser.showDialog(view.getRoot().getScene().getWindow());
        return selected == null ? null : selected.toPath();
    }

    private void loadPreferences() {
        String lastInput = prefs.get(PREF_INPUT_PATH, "");
        String lastOutput = prefs.get(PREF_OUTPUT_PATH, "");
        view.getLockOutPutPath().setSelected(prefs.getBoolean(PREF_LOCK_OUTPUT, false));
        view.getOutputField().setText(lastOutput);
        Path output = resolveDirectory(lastOutput);
        if (output != null) updateOutput(output);
        view.getInputField().setText(lastInput);
        Path input = resolveDirectory(lastInput);
        if (input != null) acceptDirectory(input, lastOutput.isBlank());
    }

    public void loadDirectory(Path directory) {
        tryLoadDirectory(directory);
    }

    boolean tryLoadDirectory(Path directory) {
        if (directory == null || state.getLocked().get()) return false;
        if (!Files.isDirectory(directory)) {
            appendLog("Input directory unavailable · " + directory);
            return false;
        }
        boolean changed = !directory.equals(state.getInputDirectory().get());
        return acceptDirectory(directory, changed && !view.getLockOutPutPath().isSelected());
    }

    private boolean acceptDirectory(Path directory, boolean followInput) {
        state.getInputDirectory().set(directory);
        // Hell Script may have declined to leave an unsaved draft.
        Path accepted = state.getInputDirectory().get();
        view.getInputField().setText(accepted == null ? "" : accepted.toString());
        state.getInputCommitted().set(accepted != null);
        if (!directory.equals(accepted)) return false;
        remember(PREF_INPUT_PATH, directory);
        if (followInput || view.getOutputField().getText().isBlank() && state.getOutputDirectory().get() == null) {
            updateOutput(directory);
        }
        scanWorkspace(directory, state.getEngineType().get());
        return true;
    }

    private void commitInput(boolean reload) {
        if (state.getLocked().get()) return;
        String text = view.getInputField().getText();
        Path directory = resolveDirectory(text);
        if (directory == null) {
            state.getInputCommitted().set(false);
            appendLog("Input directory unavailable · " + text);
        } else if (reload || !directory.equals(state.getInputDirectory().get())) {
            tryLoadDirectory(directory);
        } else {
            view.getInputField().setText(directory.toString());
            state.getInputCommitted().set(true);
        }
    }

    private void commitOutput() {
        if (state.getLocked().get() || view.getLockOutPutPath().isSelected()) return;
        String text = view.getOutputField().getText();
        Path path = resolveDirectory(text);
        if (path == null) {
            state.getOutputCommitted().set(false);
            appendLog("Output directory unavailable · " + text);
        } else {
            updateOutput(path);
        }
    }

    private static Path resolveDirectory(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            Path path = Path.of(text.strip());
            return Files.isDirectory(path) ? path : null;
        } catch (InvalidPathException | SecurityException invalid) {
            return null;
        }
    }

    private void remember(String key, Path path) {
        String text = path.toString();
        if (text.length() <= Preferences.MAX_VALUE_LENGTH && !text.equals(prefs.get(key, ""))) {
            prefs.put(key, text);
        }
    }

    private void updateOutput(Path path) {
        view.getOutputField().setText(path.toString());
        state.getOutputDirectory().set(path);
        state.getOutputCommitted().set(true);
        remember(PREF_OUTPUT_PATH, path);
    }

    private void scanWorkspace(Path directory, EngineType engine) {
        if (state.getLocked().get()) return;
        appendLog("Scanning " + directory + " · " + engine.getDisplayName());
        state.scan(new Task<>() {
            @Override protected List<WorkspaceCategory> call() throws Exception {
                return scanner.scan(directory, engine);
            }
        }, categories -> {
            if (!directory.equals(state.getInputDirectory().get()) || engine != state.getEngineType().get()) return;
            state.getCategories().setAll(categories);
            appendLog("Found " + categories.size() + " file groups.");
        }, failure -> {
            state.clearCategories();
            appendLog(state.getScanError());
        });
    }

    private void appendLog(String line) {
        LogContextMenuController.append(view.getLogArea(), line + System.lineSeparator());
    }
}
