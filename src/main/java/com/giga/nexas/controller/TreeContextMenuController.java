package com.giga.nexas.controller;

import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.WorkspaceNodeKind;
import com.giga.nexas.controller.model.WorkspaceState;
import com.giga.nexas.controller.model.WorkspaceTreeNode;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TreeCell;
import lombok.RequiredArgsConstructor;

import java.nio.file.Path;
import java.util.Locale;

@RequiredArgsConstructor
public class TreeContextMenuController {

    private final MainViewController view;
    private final WorkspaceState state;

    public void setup() {
        view.getTree().setCellFactory(tree -> new TreeCell<>() {
            @Override
            protected void updateItem(WorkspaceTreeNode item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getLabel());
                setContextMenu(!empty && supportsPseudoCode(item) ? menu(item) : null);
            }
        });
    }

    private ContextMenu menu(WorkspaceTreeNode node) {
        var open = new MenuItem("Open as pseudo code");
        // Reading a script does not depend on the destination selected for exports.
        open.disableProperty().bind(state.getLocked().or(state.scanningProperty()).or(state.getInputCommitted().not()));
        open.setOnAction(event -> {
            if (!open.isDisable() && state.getCategories().contains(node.getCategory()) && supportsPseudoCode(node)) {
                openPseudoEditor(node.getFilePath());
            }
        });
        return new ContextMenu(open);
    }

    protected void openPseudoEditor(Path filePath) {
        String charset = state.getCharset().get();
        if (charset == null || charset.isBlank()) charset = state.getEngineType().get().getDefaultCharset();
        BinPseudoEditorController.openEditor(filePath, charset, view.getRoot().getScene().getWindow(),
                text -> LogContextMenuController.append(view.getLogArea(), text + System.lineSeparator()));
    }

    private boolean supportsPseudoCode(WorkspaceTreeNode node) {
        if (state.getEngineType().get() != EngineType.BSDX || node == null
                || node.getKind() != WorkspaceNodeKind.FILE_BINARY || node.getFilePath() == null) return false;
        String fileName = node.getFilePath().getFileName().toString().toLowerCase(Locale.ROOT);
        return fileName.endsWith(".bin") && !"__global.bin".equals(fileName);
    }
}
