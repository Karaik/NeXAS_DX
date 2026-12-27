package com.giga.nexas.controller.support;

import com.giga.nexas.controller.model.BsdxOverlayResourceSession;
import com.giga.nexas.controller.model.HellEditorReferenceData;
import com.giga.nexas.controller.model.MapLookupEntry;
import com.giga.nexas.controller.model.MapPreviewDescriptor;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Hell 编辑器的地图预览选择窗口。
 *
 * <p>这个类只负责展示 MapGroup 里的全部地图预览，并把用户双击的地图条目返回给调用方。
 * 它不修改关卡数据，也不写 HellConfig.dat。</p>
 */
public class HellMapPreviewChooser {

    private static final double TILE_WIDTH = 220.0;
    private static final double TILE_HEIGHT = 250.0;
    private static final double TILE_PREVIEW_HEIGHT = 150.0;
    private static final double IMAGE_FIT_WIDTH = 200.0;
    private static final double IMAGE_FIT_HEIGHT = 120.0;
    private static final int PREVIEW_LOADER_THREADS = 4;
    private final HellEditorReferenceService referenceService;

    public HellMapPreviewChooser(HellEditorReferenceService referenceService) {
        this.referenceService = referenceService;
    }

    /**
     * 打开地图预览选择窗口。
     *
     * @param ownerNode 用于继承主窗口 owner，可为空
     * @param referenceData 当前覆盖会话解析出的地图引用数据
     * @param session 当前 BSDX 覆盖资源会话
     * @param charset 资源解析字符集
     * @return 用户双击选中的地图；取消时为空
     */
    public Optional<MapLookupEntry> choose(
            Node ownerNode,
            HellEditorReferenceData referenceData,
            BsdxOverlayResourceSession session,
            String charset
    ) {
        if (referenceData == null || referenceData.getMapEntries() == null || referenceData.getMapEntries().isEmpty()) {
            return Optional.empty();
        }
        if (session == null) {
            return Optional.empty();
        }

        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Choose Map Preview");
        dialog.setHeaderText("Double-click a preview or press Enter to use it for the current stage.");
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CANCEL);
        dialog.setResultConverter(buttonType -> null);
        HellEditorUi.attach(dialog, resolveOwner(ownerNode).orElse(null));

        AtomicBoolean closed = new AtomicBoolean(false);
        AtomicReference<MapLookupEntry> chosenEntry = new AtomicReference<>();
        Map<Integer, CompletableFuture<PreviewLoadResult>> previewCache = new ConcurrentHashMap<>();
        ExecutorService previewLoader = Executors.newFixedThreadPool(PREVIEW_LOADER_THREADS, runnable -> {
            Thread thread = new Thread(runnable, "hell-map-preview-loader");
            thread.setDaemon(true);
            return thread;
        });
        try {
            TilePane tilePane = new TilePane();
            tilePane.setPrefColumns(4);
            tilePane.setHgap(14.0);
            tilePane.setVgap(14.0);
            tilePane.getStyleClass().add("hell-map-grid");
            for (MapLookupEntry mapEntry : referenceData.getMapEntries()) {
                tilePane.getChildren().add(buildTile(dialog, session, charset, mapEntry,
                        previewLoader, closed, previewCache, chosenEntry));
            }

            ScrollPane scrollPane = new ScrollPane(tilePane);
            scrollPane.setPrefSize(980, 680);
            scrollPane.setFitToWidth(true);
            scrollPane.setPannable(true);
            dialog.getDialogPane().setContent(scrollPane);
            dialog.showAndWait();
            return Optional.ofNullable(chosenEntry.get());
        } finally {
            // Also stop workers if creating or showing the dialog failed.
            closed.set(true);
            previewLoader.shutdownNow();
            previewCache.clear();
        }
    }

    /** Does not create the preview executor or resolve any artwork. */
    public Optional<MapLookupEntry> chooseText(Node owner, List<MapLookupEntry> entries) {
        var dialog = new Dialog<MapLookupEntry>();
        dialog.setTitle("Choose Map");
        var search = new TextField();
        search.setPromptText("Search by map number, name or resource");
        var list = new ListView<MapLookupEntry>();
        list.setPrefSize(530, 380);
        list.setPlaceholder(new Label("No matching maps"));
        list.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(MapLookupEntry map, boolean empty) {
                super.updateItem(map, empty);
                setText(empty || map == null ? null : caption(map));
            }
        });
        list.getItems().setAll(entries);
        search.textProperty().addListener((o, old, value) -> {
            String key = value.strip().toLowerCase(Locale.ROOT);
            list.getItems().setAll(entries.stream()
                    .filter(map -> caption(map).toLowerCase(Locale.ROOT).contains(key)).toList());
        });
        var pane = dialog.getDialogPane();
        pane.setContent(new VBox(10, search, list));
        pane.getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        HellEditorUi.attach(dialog, resolveOwner(owner).orElse(null));
        var ok = (javafx.scene.control.Button) pane.lookupButton(ButtonType.OK);
        var selected = list.getSelectionModel().selectedItemProperty();
        ok.disableProperty().bind(selected.isNull());
        list.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER && !ok.isDisabled()) {
                ok.fire();
                e.consume();
            }
        });
        list.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) ok.fire();
        });
        dialog.setResultConverter(button -> button == ButtonType.OK ? selected.get() : null);
        return dialog.showAndWait();
    }

    private String caption(MapLookupEntry entry) {
        return "%03d    %s    %s".formatted(entry.getMapId(), nullToEmpty(entry.getGroupName()),
                nullToEmpty(entry.getGroupResourceName()));
    }

    private Node buildTile(
            Dialog<Void> dialog,
            BsdxOverlayResourceSession session,
            String charset,
            MapLookupEntry mapEntry,
            ExecutorService previewLoader,
            AtomicBoolean closed,
            Map<Integer, CompletableFuture<PreviewLoadResult>> previewCache,
            AtomicReference<MapLookupEntry> chosenEntry
    ) {
        StackPane previewPane = new StackPane();
        previewPane.setMinHeight(TILE_PREVIEW_HEIGHT);
        previewPane.setPrefHeight(TILE_PREVIEW_HEIGHT);
        previewPane.setMaxHeight(TILE_PREVIEW_HEIGHT);
        previewPane.setMinWidth(TILE_WIDTH - 16.0);
        previewPane.setPrefWidth(TILE_WIDTH);
        previewPane.getStyleClass().add("framed-pane");
        previewPane.getChildren().setAll(statusLabel("Loading preview..."));
        loadPreviewAsync(previewPane, session, charset, mapEntry, previewLoader, closed, previewCache);

        Label title = new Label(mapEntry.getMapId() + "  " + nullToEmpty(mapEntry.getGroupName()));
        title.setPrefWidth(TILE_WIDTH - 16.0);
        title.setMaxWidth(TILE_WIDTH - 16.0);
        title.setMinHeight(22.0);
        title.setPrefHeight(22.0);
        title.setTextOverrun(OverrunStyle.ELLIPSIS);
        title.getStyleClass().add("hell-map-title");

        Label resource = new Label(nullToEmpty(mapEntry.getGroupResourceName()));
        resource.setPrefWidth(TILE_WIDTH - 16.0);
        resource.setMaxWidth(TILE_WIDTH - 16.0);
        resource.setMinHeight(38.0);
        resource.setPrefHeight(38.0);
        resource.setWrapText(true);
        resource.setTextOverrun(OverrunStyle.ELLIPSIS);
        resource.getStyleClass().add("pane-hint");

        VBox tile = new VBox(6.0, previewPane, title, resource);
        tile.setMinWidth(TILE_WIDTH);
        tile.setPrefWidth(TILE_WIDTH);
        tile.setMaxWidth(TILE_WIDTH);
        tile.setMinHeight(TILE_HEIGHT);
        tile.setPrefHeight(TILE_HEIGHT);
        tile.setMaxHeight(TILE_HEIGHT);
        tile.getStyleClass().add("hell-map-tile");
        tile.setFocusTraversable(true);
        tile.setAccessibleText(caption(mapEntry));
        tile.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER || event.getCode() == KeyCode.SPACE) {
                chosenEntry.set(mapEntry);
                dialog.close();
                event.consume();
            }
        });
        tile.setOnMouseClicked(event -> {
            if (event.getButton() != MouseButton.PRIMARY) {
                return;
            }
            tile.requestFocus();
            if (event.getClickCount() >= 2) {
                chosenEntry.set(mapEntry);
                dialog.close();
            }
            event.consume();
        });
        return tile;
    }

    /**
     * 预览图片解析和 ImageIO 读取都可能碰到大量地图资源，不能阻塞 JavaFX UI 线程。
     */
    private void loadPreviewAsync(
            StackPane previewPane,
            BsdxOverlayResourceSession session,
            String charset,
            MapLookupEntry mapEntry,
            ExecutorService previewLoader,
            AtomicBoolean closed,
            Map<Integer, CompletableFuture<PreviewLoadResult>> previewCache
    ) {
        previewCache
                .computeIfAbsent(
                        mapEntry.getMapId(),
                        ignored -> CompletableFuture.supplyAsync(
                                () -> loadPreviewResult(session, charset, mapEntry),
                                previewLoader
                        )
                )
                .whenComplete((node, error) -> Platform.runLater(() -> {
                    if (closed.get()) {
                        return;
                    }
                    if (error != null) {
                        previewPane.getChildren().setAll(statusLabel("Failed to load preview: " + error.getMessage()));
                        return;
                    }
                    previewPane.getChildren().setAll(buildPreviewNode(node));
                }));
    }

    private PreviewLoadResult loadPreviewResult(
            BsdxOverlayResourceSession session,
            String charset,
            MapLookupEntry mapEntry
    ) {
        try {
            MapPreviewDescriptor descriptor = referenceService.resolveMapPreview(session, charset, mapEntry);
            BufferedImage preview = descriptor == null
                    ? null
                    : referenceService.renderMapPreviewImage(session, charset, descriptor);
            if (preview != null) {
                return new PreviewLoadResult(thumbnail(preview), null);
            }
            return new PreviewLoadResult(null, descriptor == null ? "No preview image." : descriptor.getStatusText());
        } catch (Exception ex) {
            return new PreviewLoadResult(null, "Failed to load preview: " + ex.getMessage());
        }
    }

    private Node buildPreviewNode(PreviewLoadResult result) {
        if (result != null && result.image() != null) {
            ImageView imageView = new ImageView(HellEditorUi.preview(result.image()));
            imageView.setPreserveRatio(true);
            imageView.setFitWidth(IMAGE_FIT_WIDTH);
            imageView.setFitHeight(IMAGE_FIT_HEIGHT);
            imageView.setSmooth(true);
            return imageView;
        }
        return statusLabel(result == null ? "No preview image." : result.statusText());
    }

    private Label statusLabel(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add("pane-hint");
        return label;
    }

    private Optional<Window> resolveOwner(Node node) {
        if (node == null) {
            return Optional.empty();
        }
        Scene scene = node.getScene();
        if (scene == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(scene.getWindow());
    }

    /** Hold only display-size images in the per-dialog cache. Resize on a preview worker. */
    private BufferedImage thumbnail(BufferedImage source) {
        double scale = Math.min(IMAGE_FIT_WIDTH / source.getWidth(), IMAGE_FIT_HEIGHT / source.getHeight());
        if (scale >= 1.0) return source;
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        var result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    private String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private record PreviewLoadResult(BufferedImage image, String statusText) {
    }
}
