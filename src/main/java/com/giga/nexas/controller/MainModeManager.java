package com.giga.nexas.controller;

import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.MainViewMode;
import com.giga.nexas.controller.model.WorkspaceState;
import lombok.RequiredArgsConstructor;

import static com.giga.nexas.controller.model.MainViewMode.HELL_SCRIPT_EDITOR;
import static com.giga.nexas.controller.model.MainViewMode.WORKSPACE;

/** Toolbar and programmatic changes follow the same draft and conversion guards. */
@RequiredArgsConstructor
public final class MainModeManager {
    private final MainViewController view;
    private final WorkspaceState state;
    private final ModeTreeController treeController;
    private MainViewMode active = WORKSPACE;
    private boolean switching;
    private HellScriptEditorModeController editor;

    public void bind() {
        view.getWorkspaceModeButton().setOnAction(event -> request(WORKSPACE));
        view.getHellEditorModeButton().setOnAction(event -> request(HELL_SCRIPT_EDITOR));
        view.getHellEditorModeButton().disableProperty().bind(state.getLocked());
        state.getMainViewMode().addListener((o, old, target) -> request(target));
        state.getInputDirectory().addListener((o, old, target) -> checkInput());
        state.getEngineType().addListener((o, old, target) -> checkInput());
        request(state.getMainViewMode().get());
    }

    boolean canLeave(String reason) {
        return editor == null || editor.canLeave(reason);
    }

    private void checkInput() {
        // Once open, the editor itself guards dirty drafts before reloading a changed source.
        if (active != HELL_SCRIPT_EDITOR || editor != null) return;
        var folder = state.getInputDirectory().get();
        if (state.getEngineType().get() != EngineType.BSDX || folder == null || !java.nio.file.Files.isDirectory(folder)) {
            view.promptForHell();
            return;
        }
        view.openHellContent();
        editor = view.getHellScriptEditorModeController();
        editor.activate();
    }

    private void request(MainViewMode requested) {
        if (switching) return;
        switching = true;
        try {
            var next = requested == null ? WORKSPACE : requested;
            if (next == active || state.isBusy() || state.isClosed() || !canLeave("mode-switch")) return;
            boolean workspace = next == WORKSPACE;
            if (workspace && editor != null) {
                editor.deactivate();
                editor = null;
            }
            active = next;
            state.getMainViewMode().set(active);
            view.getWorkspacePane().setVisible(workspace);
            view.getWorkspacePane().setManaged(workspace);
            view.getHellScriptEditorPane().setVisible(!workspace);
            view.getHellScriptEditorPane().setManaged(!workspace);
            if (workspace) treeController.refreshViewState();
            else checkInput();
        } finally {
            // ToggleButton has already toggled before its action is fired, including a rejected request.
            state.getMainViewMode().set(active);
            view.getWorkspaceModeButton().setSelected(active == WORKSPACE);
            view.getHellEditorModeButton().setSelected(active == HELL_SCRIPT_EDITOR);
            switching = false;
        }
    }
}
