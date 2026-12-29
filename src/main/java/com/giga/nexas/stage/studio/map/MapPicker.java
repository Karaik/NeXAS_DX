package com.giga.nexas.stage.studio.map;

import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.stage.studio.names.NameMode;

import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static com.giga.nexas.stage.studio.controls.StudioControls.*;

/** Virtualized rows. Searching only changes the index. SFW never starts a thumbnail worker. */
public final class MapPicker extends VBox implements AutoCloseable {
    @FunctionalInterface public interface Preview { byte[] read(GameLibrary.Arena arena) throws IOException; }
    private record Choice(GameLibrary.Arena map, String origin, String caption, String key) {}

    private final TextField search = new TextField();
    private final ComboBox<String> source = new ComboBox<>();
    private final ListView<List<Choice>> list = new ListView<>();
    private final List<Choice> choices;
    private final int current;
    private final int columns;
    private final Consumer<GameLibrary.Arena> select;
    private final Preview preview;
    private final LinkedHashMap<Integer, Image> cache = new LinkedHashMap<>(32, .75f, true);
    private final ThreadPoolExecutor loader;

    public MapPicker(List<GameLibrary.Arena> maps, int current, NameMode names, boolean textOnly,
              Preview preview, Consumer<GameLibrary.Arena> select) {
        super(12);
        this.current = current;
        this.select = select;
        this.preview = preview;
        columns = textOnly ? 1 : 4;
        loader = textOnly ? null : new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), job -> {
                    var thread = new Thread(job, "stage-thumbnails");
                    thread.setDaemon(true);
                    return thread;
                });
        choices = maps.stream().map(map -> {
            String title = "%03d   %s".formatted(map.id(), names.map(map.id()));
            String key = title + " " + NameMode.JP.map(map.id()) + " " + NameMode.EN.map(map.id()) + " " + map.key();
            String origin = StageMaps.isBhe(map.id()) ? "BHE" : StageMaps.isBfe(map.id()) ? "BFE" : "DiveX";
            return new Choice(map, origin, title, (origin + " " + key).toLowerCase(Locale.ROOT));
        }).toList();
        search.setPromptText("Find a map by ID, name or filename");
        search.setId("map-search");
        source.setId("map-source");
        source.getItems().addAll("All maps", "BHE", "DiveX");
        if (choices.stream().anyMatch(c -> c.origin().equals("BFE"))) source.getItems().add("BFE");
        source.getSelectionModel().select(StageMaps.isBhe(current) ? 1 : StageMaps.isBfe(current) ? 3 : 0);
        list.setId("map-list");
        list.setFixedCellSize(textOnly ? 41 : 116);
        list.setCellFactory(view -> new MapRow());
        list.setPlaceholder(note("No matching maps"));
        list.setPrefHeight(464);
        list.setMinHeight(116);
        VBox.setVgrow(list, Priority.ALWAYS);
        getChildren().addAll(row(8, stretch(search), source), list,
                note("Formation offsets stay the same. Fine-tune the center under Stage."));
        search.textProperty().addListener((o, a, b) -> filter());
        source.valueProperty().addListener((o, a, b) -> filter());
        search.setOnAction(e -> {
            if (list.getItems().size() == 1 && list.getItems().get(0).size() == 1) {
                select.accept(list.getItems().get(0).get(0).map());
            } else list.requestFocus();
        });
        list.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER && columns == 1 && e.getTarget() == list) {
                var item = list.getSelectionModel().getSelectedItem();
                if (item != null) select.accept(item.get(0).map());
                e.consume();
            }
        });
        filter();
    }

    private void filter() {
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        int group = source.getSelectionModel().getSelectedIndex();
        var rows = new ArrayList<List<Choice>>();
        List<Choice> line = new ArrayList<>(columns);
        for (var option : choices) {
            if (group > 0 && !option.origin().equals(source.getValue()) || !option.key().contains(query)) continue;
            if (line.isEmpty()) rows.add(line);
            line.add(option);
            if (line.size() == columns) line = new ArrayList<>(columns);
        }
        list.getItems().setAll(rows);
        if (!rows.isEmpty()) list.scrollTo(0);
    }

    private final class MapRow extends ListCell<List<Choice>> {
        private final HBox row = row(9);
        private final List<Task<Image>> pending = new ArrayList<>();

        MapRow() {
            row.prefWidthProperty().bind(widthProperty().subtract(10));
            row.setMinWidth(0);
        }

        @Override protected void updateItem(List<Choice> group, boolean empty) {
            super.updateItem(group, empty);
            for (var task : pending) {
                task.cancel(false);
                loader.remove(task);
            }
            pending.clear();
            row.getChildren().clear();
            if (empty || group == null) {
                setGraphic(null);
                return;
            }
            for (var item : group) row.getChildren().add(tile(item));
            setGraphic(row);
        }

        private Button tile(Choice item) {
            var map = item.map();
            String origin = item.origin();
            String details = item.caption() + "    ·    " + origin + "    ·    " + map.key();
            var tile = button(item.caption(), details, () -> select.accept(map), "map-choice");
            tile.setId("map-" + map.id());
            tile.setMinWidth(0);
            tile.prefWidthProperty().bind(row.widthProperty().subtract(9 * (columns - 1)).divide(columns));
            if (map.id() == current) style(tile, "active");
            if (loader == null) {
                tile.setText(details);
                tile.setAlignment(Pos.CENTER_LEFT);
                tile.setPrefHeight(36);
                return tile;
            }
            var image = new ImageView();
            image.setPreserveRatio(true);
            image.setFitWidth(139);
            image.setFitHeight(57);
            tile.setGraphic(image);
            tile.setContentDisplay(ContentDisplay.TOP);
            tile.setGraphicTextGap(6);
            tile.setPrefHeight(108);
            tile.setWrapText(true);
            tile.setTextAlignment(TextAlignment.CENTER);
            thumbnail(map, image);
            return tile;
        }

        private void thumbnail(GameLibrary.Arena map, ImageView target) {
            if (cache.containsKey(map.id())) {
                target.setImage(cache.get(map.id()));
                return;
            }
            if (loader.isShutdown()) return;
            var task = new Task<Image>() {
                @Override protected Image call() throws IOException {
                    byte[] bytes = preview.read(map);
                    if (bytes == null || isCancelled()) return null;
                    var decoded = new Image(new ByteArrayInputStream(bytes), 150, 70, true, true);
                    return decoded.isError() ? null : decoded;
                }
            };
            pending.add(task);
            task.setOnSucceeded(event -> {
                if (loader.isShutdown() || !pending.remove(task)) return;
                cache.put(map.id(), task.getValue());
                if (cache.size() > 32) cache.remove(cache.keySet().iterator().next());
                target.setImage(task.getValue());
            });
            // A missing thumbnail must not prevent choosing an otherwise valid map.
            task.setOnFailed(event -> pending.remove(task));
            loader.execute(task);
        }
    }

    @Override public void close() {
        if (loader != null) loader.shutdownNow();
        list.getItems().clear();
        cache.clear();
    }
}
