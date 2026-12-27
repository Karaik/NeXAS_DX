package com.giga.nexas.controller;

import com.giga.nexas.SfwMode;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.HellStageDescriptor;
import com.giga.nexas.controller.model.MekaLookupEntry;
import com.giga.nexas.controller.model.WorkspaceState;
import com.giga.nexas.controller.model.WorkspaceTreeNode;
import com.giga.nexas.controller.support.DirectoryScanner;
import com.giga.nexas.service.engine.BinaryEngineFactory;
import com.giga.nexas.stage.studio.StageStudioApplication;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.fxml.FXMLLoader;
import javafx.beans.binding.Bindings;
import javafx.scene.layout.VBox;
import java.io.UncheckedIOException;
import java.util.stream.Collectors;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import lombok.Getter;

@Getter
public class MainViewController {

    @FXML private BorderPane root;
    @FXML private ToggleButton sfwToggle;
    @FXML private ToggleButton themeToggle;
    private Stage studioWindow;
    private Stage converterWindow;
    private Runnable detachMode;
    private final SfwMode sfwMode;

    public MainViewController() {
        this(new SfwMode(java.util.List.of()));
    }

    public MainViewController(SfwMode sfwMode) {
        this.sfwMode = sfwMode;
    }

    public void configureWindow(Stage window) {
        if (converterWindow == window) return;
        converterWindow = window;
        window.setMinHeight(620);
        window.setMinWidth(1000);
        window.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, event -> {
            if (workspaceState.isBusy()) {
                statusLabel.setText("Wait for the current conversion to finish.");
                event.consume();
            } else if (!BinPseudoEditorController.canCloseOwnedBy(window)
                    || !mainModeManager.canLeave("close the editor")) {
                event.consume();
            }
        });
        window.addEventHandler(WindowEvent.WINDOW_HIDDEN, event -> {
            detachMode.run();
            workspaceState.close();
            converterWindow = null;
        });
        refreshTitle(window);
    }

    private void refreshTitle(Stage window) {
        sfwMode.updateIcon(window);
        window.setTitle(sfwMode.active() ? "NeXAS DX Converter [SFW]" : "NeXAS DX Converter");
    }

    @FXML
    private void openStageStudio() {
        if (studioWindow != null && studioWindow.isShowing()) {
            studioWindow.setIconified(false);
            studioWindow.toFront();
            return;
        }
        try {
            studioWindow = new Stage();
            StageStudioApplication.open(studioWindow, null, sfwMode);
            studioWindow.addEventHandler(WindowEvent.WINDOW_HIDDEN, e -> studioWindow = null);
        } catch (java.io.IOException e) {
            var alert = new Alert(Alert.AlertType.ERROR, e.getMessage());
            alert.initOwner(root.getScene().getWindow());
            alert.showAndWait();
        }
    }

    @FXML private VBox emptyWorkspace;
    @FXML private Label emptyHeading;
    @FXML private Label emptyHint;
    @FXML private Label emptyFormats;
    @FXML private TreeView<WorkspaceTreeNode> tree;
    @FXML private Button inputBrowse;
    @FXML private Button outputBrowse;
    @FXML private TextField inputField;
    @FXML private TextField outputField;
    @FXML private TextArea logArea;
    @FXML private Button reloadButton;
    @FXML private Button actionButton;
    @FXML private Button processAllButton;
    @FXML private HBox mainModeBar;
    @FXML private ToggleButton workspaceModeButton;
    @FXML private ToggleButton hellEditorModeButton;
    @FXML private CheckBox alwaysOnTop;
    @FXML private CheckBox lockOutPutPath;
    @FXML private ProgressBar progressBar;
    @FXML private Label progressLabel;
    @FXML private ComboBox<EngineType> engineSelector;
    @FXML private ComboBox<String> charsetSelector;
    @FXML private Label statusLabel;
    @FXML private Label treeSummaryLabel;
    @FXML private TilePane branchGrid;
    @FXML private ScrollPane branchScroll;
    @FXML private SplitPane workspacePane;
    @FXML private BorderPane hellScriptEditorPane;
    @FXML private VBox hellPrompt;
    @FXML private Label hellPromptText;
    @FXML private BorderPane hellContent;
    @FXML private BorderPane hellDetails;
    @FXML private ToggleButton hellDetailsTab;
    @FXML private ToggleButton hellEnemiesTab;
    @FXML private ScrollPane detailsScroll;
    @FXML private ScrollPane enemyScroll;
    @FXML private TreeView<HellStageDescriptor> hellStageTree;
    @FXML private Label hellAppendBlueprintLabel;
    @FXML private TextField hellAppendTitleField;
    @FXML private Label hellAppendScriptHintLabel;
    @FXML private Button appendHellStageButton;
    @FXML private Button packageHellModButton;
    @FXML private Label hellSessionRootLabel;
    @FXML private Label hellSessionModLabel;
    @FXML private Label hellEditorStatusLabel;
    @FXML private TextField hellStageTitleField;
    @FXML private Label hellStageScriptLabel;
    @FXML private Label hellStageLayerLabel;
    @FXML private TextField hellStageMapField;
    @FXML private Label hellMapNameLabel;
    @FXML private Label hellMapResourceLabel;
    @FXML private Button chooseHellMapButton;
    @FXML private ImageView hellMapPreviewImageView;
    @FXML private Label hellMapPreviewStatusLabel;
    @FXML private TextField hellStageHellLevelField;
    @FXML private TextField hellStageShopField;
    @FXML private TextField hellStagePortraitField;
    @FXML private TextField hellStageBalloonField;
    @FXML private TextArea hellStageDescriptionArea;
    @FXML private TextField hellEnemyType0Field;
    @FXML private TextField hellEnemyType1Field;
    @FXML private TextField hellEnemyType2Field;
    @FXML private TextField hellEnemyType3Field;
    @FXML private TextField hellEnemyType4Field;
    @FXML private TextField hellEnemyType5Field;
    @FXML private TextField hellEnemyType6Field;
    @FXML private TextField hellEnemyType7Field;
    @FXML private Label hellEnemyType0NameLabel;
    @FXML private Label hellEnemyType1NameLabel;
    @FXML private Label hellEnemyType2NameLabel;
    @FXML private Label hellEnemyType3NameLabel;
    @FXML private Label hellEnemyType4NameLabel;
    @FXML private Label hellEnemyType5NameLabel;
    @FXML private Label hellEnemyType6NameLabel;
    @FXML private Label hellEnemyType7NameLabel;
    @FXML private TextField hellEnemyCount0Field;
    @FXML private TextField hellEnemyCount1Field;
    @FXML private TextField hellEnemyCount2Field;
    @FXML private TextField hellEnemyCount3Field;
    @FXML private TextField hellEnemyCount4Field;
    @FXML private TextField hellEnemyCount5Field;
    @FXML private TextField hellEnemyCount6Field;
    @FXML private TextField hellEnemyCount7Field;
    @FXML private Button saveHellMetadataButton;
    @FXML private TextField hellMekaLookupFilterField;
    @FXML private Label hellMekaLookupHintLabel;
    @FXML private TableView<MekaLookupEntry> hellMekaLookupTable;
    @FXML private Button openSelectedHellScriptButton;
    @FXML private StackPane hellScriptEditorHost;
    @FXML private Label hellScriptEditorPlaceholderLabel;

    private final WorkspaceState workspaceState = new WorkspaceState();
    private HellScriptEditorModeController hellScriptEditorModeController;
    private MainModeManager mainModeManager;

    @FXML
    private void initialize() {
        // The separate HellView.fxml injects the fields below on demand into the same window.
        if (hellContent != null) return;
        WorkspaceState state = workspaceState;
        progressBar.setProgress(0);

        ToggleModeController modeController = new ToggleModeController(this, state);
        modeController.bind();

        BranchGridController gridController = new BranchGridController(this, state);
        gridController.setup();

        ModeTreeController treeController = new ModeTreeController(this, state, gridController);
        treeController.setup();
        gridController.setTreeController(treeController);

        TreeContextMenuController treeContextMenuController = new TreeContextMenuController(this, state);
        treeContextMenuController.setup();

        FilePickerController pickerController = new FilePickerController(this, state, new DirectoryScanner());
        pickerController.setup();

        DragAndDropController dragAndDropController = new DragAndDropController(this, pickerController);
        dragAndDropController.setup();

        LogContextMenuController logContextMenuController = new LogContextMenuController(this);
        logContextMenuController.setup();

        AlwaysOnTopController alwaysOnTopController = new AlwaysOnTopController(this);
        alwaysOnTopController.bind();

        ActionButtonController actionController = new ActionButtonController(this, state, gridController, BinaryEngineFactory::create);
        actionController.bind();

        root.getStylesheets().add(getClass().getResource("/stage/converter.css").toExternalForm());
        sfwMode.theme().install(root, themeToggle);
        detachMode = sfwMode.install(root, sfwToggle, sfw -> {
            if (converterWindow != null) refreshTitle(converterWindow);
            if (hellScriptEditorModeController != null) hellScriptEditorModeController.setSfw(sfw);
        });
        configureWorkspace();
        mainModeManager = new MainModeManager(this, state, treeController);
        mainModeManager.bind();
    }

    private void configureWorkspace() {
        emptyWorkspace.visibleProperty().bind(Bindings.isEmpty(workspaceState.getCategories()));
        emptyWorkspace.managedProperty().bind(emptyWorkspace.visibleProperty());
        workspaceState.getEngineType().addListener((o, a, b) -> describeInput());
        workspaceState.getInputDirectory().addListener((o, a, b) -> describeInput());
        workspaceState.scanningProperty().addListener((o, a, b) -> describeInput());
        describeInput();
        // Keep equal columns with no horizontal scrolling, including while resizing the file tree.
        branchScroll.viewportBoundsProperty().addListener((o, a, bounds) -> {
            double gap = branchGrid.getHgap();
            double width = bounds.getWidth();
            int columns = Math.max(1, (int) ((width + gap) / (310 + gap)));
            branchGrid.setPrefTileWidth(Math.max(280, Math.floor((width - gap * (columns - 1)) / columns)));
        });
        progressBar.visibleProperty().bind(workspaceState.busyProperty().or(workspaceState.scanningProperty()));
        progressBar.managedProperty().bind(progressBar.visibleProperty());
        var status = new Tooltip();
        status.textProperty().bind(statusLabel.textProperty());
        statusLabel.setTooltip(status);
    }

    private void describeInput() {
        var engine = workspaceState.getEngineType().get();
        if (engine == null) return;
        boolean scanning = workspaceState.isScanning();
        boolean chosen = workspaceState.getInputDirectory().get() != null;
        emptyHeading.setText(scanning ? "Scanning folder…" : chosen ? "No supported files" : "Choose an input folder");
        emptyHint.setText(chosen ? "Check the selected engine and the files in this folder."
                : "Select your game engine, then drag a folder here or use Browse.");
        emptyHint.setVisible(!scanning);
        emptyFormats.setText(engine.getParseExtensions().stream().sorted()
                .map(ext -> ext.toUpperCase(java.util.Locale.ROOT)).collect(Collectors.joining("   ·   ")));
    }

    @FXML private void clearLog() { logArea.clear(); }

    // Only the converter owns the overlay and its listeners. Reopening the tab cannot duplicate them.
    public HellScriptEditorModeController getHellScriptEditorModeController() {
        if (hellScriptEditorModeController != null) return hellScriptEditorModeController;
        var loader = new FXMLLoader(getClass().getResource("/fxml/HellView.fxml"));
        loader.setController(this);
        try {
            loader.load();
        } catch (java.io.IOException error) {
            throw new UncheckedIOException("Cannot load Hell Script", error);
        }
        hellDetailsTab.setOnAction(event -> showDetails(false));
        hellEnemiesTab.setOnAction(event -> showDetails(true));
        // A loaded BIN has its own Reload button. Only show the retry toolbar on an empty pane.
        var retry = openSelectedHellScriptButton.getParent();
        retry.visibleProperty().bind(Bindings.createBooleanBinding(
                () -> hellScriptEditorHost.getChildren().contains(hellScriptEditorPlaceholderLabel),
                hellScriptEditorHost.getChildren()));
        retry.managedProperty().bind(retry.visibleProperty());
        var controller = new HellScriptEditorModeController(this, workspaceState);
        hellScriptEditorModeController = controller;
        controller.setup();
        controller.setSfw(sfwMode.active());
        return controller;
    }

    public ImageView getHellMapPreviewImageView() {
        getHellScriptEditorModeController();
        return hellMapPreviewImageView;
    }

    private void showDetails(boolean enemies) {
        hellDetailsTab.setSelected(!enemies);
        hellEnemiesTab.setSelected(enemies);
        hellDetails.setCenter(enemies ? enemyScroll : detailsScroll);
    }

    void openHellContent() {
        getHellScriptEditorModeController();
        hellScriptEditorPane.setCenter(hellContent);
    }

    void promptForHell() {
        boolean bsdx = workspaceState.getEngineType().get() == EngineType.BSDX;
        String text = bsdx ? "Choose an unpacked folder containing HellConfig.dat, Hell.bin and the stage scripts."
                : "Hell Script uses BALDR SKY DIVEX files. Choose a folder to switch engines.";
        hellPromptText.setText(text);
        statusLabel.setText("Hell Script · Waiting for a BSDX folder");
        hellScriptEditorPane.setCenter(hellPrompt);
    }

    @FXML private void chooseHellFolder() {
        if (workspaceState.getEngineType().get() != EngineType.BSDX) {
            workspaceState.getEngineType().set(EngineType.BSDX);
        }
        inputBrowse.fire();
    }
}
