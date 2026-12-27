package com.giga.nexas.controller;

import com.giga.nexas.controller.model.*;
import javafx.collections.ListChangeListener;
import javafx.scene.control.TreeItem;
import javafx.scene.input.MouseButton;
import lombok.RequiredArgsConstructor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the workspace tree and keeps its status separate from the Hell editor. */
@RequiredArgsConstructor
public class ModeTreeController {

    private final MainViewController view;
    private final WorkspaceState state;
    private final BranchGridController gridController;
    private final Map<String, TreeItem<WorkspaceTreeNode>> categoryItems = new HashMap<>();

    public void setup() {
        var tree = view.getTree();
        tree.setFixedCellSize(26);
        tree.getSelectionModel().selectedItemProperty().addListener((obs, previous, item) -> {
            var node = item == null ? null : item.getValue();
            gridController.highlightCategory(node == null || node.getCategory() == null
                    ? null : node.getCategory().getId());
        });
        tree.setOnMouseClicked(event -> {
            if (event.getButton() != MouseButton.PRIMARY || event.getClickCount() != 2) return;
            var selected = tree.getSelectionModel().getSelectedItem();
            if (selected == null || selected.getValue() == null) return;
            var kind = selected.getValue().getKind();
            if (kind == WorkspaceNodeKind.FILE_BINARY || kind == WorkspaceNodeKind.FILE_JSON) {
                view.getActionButton().fire();
            }
        });

        state.getCategories().addListener((ListChangeListener<WorkspaceCategory>) change -> rebuildTree());
        state.scanningProperty().addListener((obs, previous, now) -> {
            if (state.isClosed()) return;
            if (now) {
                if (state.getMainViewMode().get() == MainViewMode.WORKSPACE) {
                    view.getProgressLabel().setText("");
                    view.getProgressBar().setProgress(0);
                    view.getStatusLabel().setText("Scanning directory");
                }
                return;
            }
            // An empty-to-empty scan does not fire a list change.
            Path current = state.getInputDirectory().get();
            if (state.getCategories().isEmpty() && !java.util.Objects.equals(
                    current, tree.getRoot().getValue().getFilePath())) rebuildTree();
            else refreshViewState();
        });
        state.getCharset().addListener((obs, previous, charset) -> refreshViewState());
        rebuildTree();
    }

    public void selectCategory(String categoryId) {
        var item = categoryItems.get(categoryId);
        if (item != null) view.getTree().getSelectionModel().select(item);
    }

    /** Called again when returning from another mode. */
    public void refreshViewState() {
        if (state.getMainViewMode().get() != MainViewMode.WORKSPACE || state.isBusy()) return;
        int groups = state.getCategories().size();
        long files = 0;
        for (var group : state.getCategories()) files += (long) group.getBinaryFiles().size() + group.getJsonFiles().size();
        String summary = state.getInputDirectory().get() == null ? "Choose a directory"
                : files == 0 ? "No supported files"
                : files + (files == 1 ? " file" : " files") + " · " + groups + (groups == 1 ? " group" : " groups");
        view.getTreeSummaryLabel().setText(summary);
        String charset = state.getCharset().get();
        if (charset == null || charset.isBlank()) charset = state.getEngineType().get().getDefaultCharset();
        String status = state.getScanError() == null ? "Encoding · " + charset : state.getScanError();
        view.getStatusLabel().setText(state.isScanning() ? "Scanning directory" : status);
    }

    private void rebuildTree() {
        Path directory = state.getInputDirectory().get();
        String label = directory == null ? "" : directory.toString();
        if (directory != null && directory.getFileName() != null) label = directory.getFileName().toString();
        var root = new TreeItem<>(new WorkspaceTreeNode(label, null, directory, WorkspaceNodeKind.ROOT));
        categoryItems.clear();
        for (var category : state.getCategories()) {
            var item = new TreeItem<>(new WorkspaceTreeNode(category.getTitle(), category, null, WorkspaceNodeKind.CATEGORY));
            if (!category.getBinaryFiles().isEmpty()) item.getChildren().add(group(category, true));
            if (!category.getJsonFiles().isEmpty()) item.getChildren().add(group(category, false));
            item.setExpanded(true);
            categoryItems.put(category.getId(), item);
            root.getChildren().add(item);
        }
        root.setExpanded(true);
        view.getTree().setShowRoot(directory != null);
        view.getTree().setRoot(root);
        if (!state.isScanning()) refreshViewState();
    }

    private TreeItem<WorkspaceTreeNode> group(WorkspaceCategory category, boolean binary) {
        List<Path> files = binary ? category.getBinaryFiles() : category.getJsonFiles();
        var kind = binary ? WorkspaceNodeKind.GROUP_BINARY : WorkspaceNodeKind.GROUP_JSON;
        var fileKind = binary ? WorkspaceNodeKind.FILE_BINARY : WorkspaceNodeKind.FILE_JSON;
        String label = (binary ? "Binary" : "JSON") + " (" + files.size() + ")";
        var group = new TreeItem<>(new WorkspaceTreeNode(label, category, null, kind));

        // A single real child gives JavaFX a disclosure arrow. Allocate the rest
        // only on first expansion, in one change instead of thousands of events.
        group.getChildren().add(fileItem(category, fileKind, files.get(0)));
        if (files.size() > 1) {
            group.expandedProperty().addListener((obs, previous, expanded) -> {
                if (!expanded || group.getChildren().size() > 1) return;
                var rest = new ArrayList<TreeItem<WorkspaceTreeNode>>(files.size() - 1);
                for (int i = 1; i < files.size(); i++) rest.add(fileItem(category, fileKind, files.get(i)));
                group.getChildren().addAll(rest);
            });
        }
        return group;
    }

    private TreeItem<WorkspaceTreeNode> fileItem(WorkspaceCategory category, WorkspaceNodeKind kind, Path file) {
        return new TreeItem<>(new WorkspaceTreeNode(file.getFileName().toString(), category, file, kind));
    }
}
