package com.giga.nexas.controller;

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

    public void bind() {
        view.getWorkspaceModeButton().setOnAction(event -> request(WORKSPACE));
        view.getHellEditorModeButton().setOnAction(event -> request(HELL_SCRIPT_EDITOR));
        view.getHellEditorModeButton().disableProperty().bind(state.getLocked());
        state.getMainViewMode().addListener((o, old, target) -> request(target));
        request(state.getMainViewMode().get());
    }

    boolean canLeave(String reason) {
        return active == WORKSPACE || view.getHellScriptEditorModeController().canLeave(reason);
    }

    private void request(MainViewMode requested) {
        if (switching) return;
        switching = true;
        try {
            var next = requested == null ? WORKSPACE : requested;
            if (next == active || state.isBusy() || state.isClosed() || !canLeave("mode-switch")) return;
            var hell = view.getHellScriptEditorModeController();
            boolean workspace = next == WORKSPACE;
            if (workspace) hell.deactivate();
            active = next;
            state.getMainViewMode().set(active);
            view.getWorkspacePane().setVisible(workspace);
            view.getWorkspacePane().setManaged(workspace);
            hell.content().setVisible(!workspace);
            hell.content().setManaged(!workspace);
            if (workspace) treeController.refreshViewState();
            else hell.activate();
        } finally {
            // ToggleButton has already toggled before its action is fired, including a rejected request.
            state.getMainViewMode().set(active);
            view.getWorkspaceModeButton().setSelected(active == WORKSPACE);
            view.getHellEditorModeButton().setSelected(active == HELL_SCRIPT_EDITOR);
            switching = false;
        }
    }
}
