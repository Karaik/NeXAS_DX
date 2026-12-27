package com.giga.nexas.controller;

import com.giga.nexas.controller.model.BranchActionType;
import com.giga.nexas.controller.model.WorkspaceCategory;
import com.giga.nexas.controller.model.WorkspaceState;
import com.giga.nexas.controller.support.BranchActionHandler;
import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Conversion cards keep selection local and share the tree's action policy. */
@RequiredArgsConstructor
public class BranchGridController {

    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
    // Match .branch-files in converter.css so the virtual flow need not measure every row.
    private static final int ROW_HEIGHT = 25;
    private final MainViewController view;
    private final WorkspaceState state;
    private final Map<String, VBox> cardById = new HashMap<>();

    @Setter private BranchActionHandler actionHandler;
    @Setter private ModeTreeController treeController;

    public void setup() {
        state.getCategories().addListener((ListChangeListener<WorkspaceCategory>) change -> rebuildCards());
        rebuildCards();
    }

    public void highlightCategory(String categoryId) {
        cardById.forEach((id, card) -> card.pseudoClassStateChanged(ACTIVE, Objects.equals(id, categoryId)));
    }

    public void selectCategoryFromCard(String categoryId, ModeTreeController treeController) {
        if (cardById.containsKey(categoryId) && treeController != null) {
            treeController.selectCategory(categoryId);
        }
    }

    private void rebuildCards() {
        var cards = new ArrayList<VBox>(state.getCategories().size());
        cardById.clear();
        for (var category : state.getCategories()) {
            var card = buildCard(category);
            cardById.put(category.getId(), card);
            cards.add(card);
        }
        view.getBranchGrid().getChildren().setAll(cards);
    }

    private VBox buildCard(WorkspaceCategory category) {
        var binaries = category.getBinaryFiles();
        var json = category.getJsonFiles();
        boolean mixed = !binaries.isEmpty() && !json.isEmpty();
        Label title = new Label(binaries.isEmpty()
                ? category.getExtension().toUpperCase(Locale.ROOT) + " JSON"
                : category.getTitle());
        title.getStyleClass().add("branch-card-title");
        title.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(title, Priority.ALWAYS);
        Label count = new Label(Integer.toString(binaries.size() + json.size()));
        count.getStyleClass().add("branch-count");
        HBox header = new HBox(8, title, count);
        header.getStyleClass().add("branch-card-header");
        header.setAlignment(Pos.CENTER_LEFT);

        // A scan is immutable. A missing side has no selectable files or actions
        // until Reload, so it needs neither a list skin nor a disabled toolbar.
        var box = new VBox(12, header);
        if (!binaries.isEmpty()) box.getChildren().add(section(category, BranchActionType.PARSE, binaries, mixed));
        if (!json.isEmpty()) box.getChildren().add(section(category, BranchActionType.GENERATE, json, mixed));
        box.getStyleClass().add("branch-card");
        box.setMinWidth(280);
        box.setPrefWidth(320);
        box.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) selectCategoryFromCard(category.getId(), treeController);
        });
        return box;
    }

    private VBox section(WorkspaceCategory category, BranchActionType type, List<Path> files, boolean mixed) {
        boolean parse = type == BranchActionType.PARSE;
        String action = parse ? "Parse" : "Generate";
        var engine = state.getEngineType().get();
        boolean allowed = (parse ? category.isCanParse() : category.isCanGenerate())
                && files.stream().anyMatch(path -> engine.supports(category, type, path));
        var section = new VBox(6);
        section.getStyleClass().add("branch-section");
        if (mixed || !allowed) {
            String label = (parse ? "Binary" : "JSON") + " · " + files.size();
            var title = new Label(!mixed ? "Read only" : allowed ? label : label + " · Read only");
            title.getStyleClass().add("branch-section-label");
            section.getChildren().add(title);
        }

        // Categories are immutable scan snapshots. Share them with the virtualized list.
        var list = new ListView<>(FXCollections.observableList(files));
        list.getStyleClass().addAll("branch-files", parse ? "binary-files" : "json-files");
        list.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        list.setAccessibleText(category.getTitle() + (parse ? " · Binary" : " · JSON"));
        list.setFixedCellSize(ROW_HEIGHT);
        int rows = Math.max(2, Math.min(files.size(), mixed ? 4 : 5));
        list.setPrefHeight(rows * ROW_HEIGHT + 6);
        list.setCellFactory(ignored -> new ListCell<>() {
            @Override protected void updateItem(Path path, boolean empty) {
                super.updateItem(path, empty);
                setText(empty || path == null ? null : path.getFileName().toString());
            }
        });
        VBox.setVgrow(list, Priority.ALWAYS);

        var all = new Button(action + " all");
        all.getStyleClass().add("branch-all");
        if (allowed) all.disableProperty().bind(state.getUnavailable());
        else all.setDisable(true);
        all.setOnAction(event -> triggerAction(category, type, null));

        var selected = new Button(action + " selected");
        selected.getStyleClass().add("branch-selected");
        var selection = list.getSelectionModel().getSelectedItems();
        if (allowed) {
            selected.disableProperty().bind(state.getUnavailable().or(Bindings.createBooleanBinding(
                    () -> selection.stream().noneMatch(path -> engine.supports(category, type, path)), selection)));
        } else {
            selected.setDisable(true);
        }
        selected.setOnAction(event -> triggerAction(category, type, List.copyOf(selection)));
        var menuAction = new MenuItem(selected.getText());
        menuAction.disableProperty().bind(selected.disableProperty());
        menuAction.setOnAction(event -> selected.fire());
        list.setContextMenu(new ContextMenu(menuAction));
        list.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                var path = list.getSelectionModel().getSelectedItem();
                if (engine.supports(category, type, path)) triggerAction(category, type, List.of(path));
            }
        });

        var actions = new HBox(8, all, selected);
        actions.getStyleClass().add("branch-actions");
        actions.setAlignment(Pos.CENTER_RIGHT);
        section.getChildren().addAll(list, actions);
        VBox.setVgrow(section, Priority.ALWAYS);
        return section;
    }

    private void triggerAction(WorkspaceCategory category, BranchActionType type, List<Path> files) {
        if (actionHandler != null && !state.getUnavailable().get() && state.getCategories().contains(category)) {
            actionHandler.handle(category, type, files);
        }
    }
}
