package com.giga.nexas.controller;

import com.giga.nexas.UiTheme;
import com.giga.nexas.controller.BinEditorDocument.Mode;
import com.giga.nexas.dto.bsdx.bin.Bin;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Shared standalone and embedded BIN editor. All controls and window state live on the FX thread. */
public class BinPseudoEditorController {
    private static final Map<Path, BinPseudoEditorController> OPEN_WINDOWS = new HashMap<>();
    private static final String DEFAULT_CHARSET = "windows-31j";

    @FXML private BorderPane root;
    @FXML private Label fileLabel;
    @FXML private TextArea pseudoArea;
    @FXML private Label statusLabel;
    @FXML private Label positionLabel;
    @FXML private RadioButton asmModeButton;
    @FXML private RadioButton pseudoModeButton;
    @FXML private Button reloadButton;
    @FXML private Button compileButton;
    @FXML private TextField searchField;
    @FXML private Button searchPreviousButton;
    @FXML private Button searchNextButton;
    @FXML private Label searchStatusLabel;

    private String documentLogicalName;
    private Supplier<Path> readPathSupplier;
    private Supplier<Path> compileOutputPathSupplier;
    private Runnable onSuccessfulCompile;
    private String charset;
    private Consumer<String> logger;
    private BinEditorDocument document;
    private BinEditorDialogs dialogs = new BinEditorDialogs();
    private BinEditorHelp help;
    private Stage stage;
    private boolean updatingView;
    private boolean dirty;
    private Mode currentMode = Mode.PSEUDO;
    private String status = "";
    private int[] lineStarts = {0};
    private final Map<Mode, BinEditorSearch> searches = new EnumMap<>(Mode.class);

    public record EmbeddedEditorHandle(BorderPane root, BinPseudoEditorController controller) { }

    public static void openEditor(Path binPath, String charset, Window owner, Consumer<String> logger) {
        if (binPath == null) return;
        Path normalized = binPath.toAbsolutePath().normalize();
        var existing = OPEN_WINDOWS.get(normalized);
        if (existing != null) {
            existing.stage.setIconified(false);
            existing.stage.toFront();
            existing.stage.requestFocus();
            return;
        }

        var editor = loadView();
        Stage stage = new Stage();
        if (owner != null) stage.initOwner(owner);
        if (owner instanceof Stage parent) {
            // The converter may switch to SFW while a detached BIN editor is already visible.
            javafx.beans.binding.Bindings.bindContent(stage.getIcons(), parent.getIcons());
            stage.addEventHandler(WindowEvent.WINDOW_HIDDEN, event ->
                    javafx.beans.binding.Bindings.unbindContent(stage.getIcons(), parent.getIcons()));
        }
        editor.bindStage(stage, normalized);
        stage.setScene(new Scene(editor.root, 1080, 780));
        editor.initializeDocument(normalized.getFileName().toString(), () -> normalized, () -> normalized,
                charset, logger, null);
        stage.show();
    }

    /** JavaFX hides owned windows without sending their individual close requests. */
    public static boolean canCloseOwnedBy(Window owner) {
        for (var editor : List.copyOf(OPEN_WINDOWS.values())) {
            if (editor.stage.getOwner() == owner && !editor.canClose()) return false;
        }
        return true;
    }

    public static EmbeddedEditorHandle createEmbeddedEditor(Path path, String charset, Consumer<String> logger) {
        if (path == null) throw new IllegalArgumentException("BIN path must not be null.");
        return createEmbeddedEditor(path.getFileName().toString(), () -> path, () -> path, charset, logger, null);
    }

    /** The Hell overlay supplies separate read and write paths. Merely viewing a script never checks it out. */
    public static EmbeddedEditorHandle createEmbeddedEditor(
            String logicalFileName,
            Supplier<Path> readPathSupplier,
            Supplier<Path> compileOutputPathSupplier,
            String charset,
            Consumer<String> logger,
            Runnable onSuccessfulCompile
    ) {
        if (logicalFileName == null || logicalFileName.isBlank()) {
            throw new IllegalArgumentException("BIN logical file name must not be blank.");
        }
        if (readPathSupplier == null || compileOutputPathSupplier == null) {
            throw new IllegalArgumentException("BIN paths must not be null.");
        }
        var editor = loadView();
        editor.initializeDocument(logicalFileName, readPathSupplier, compileOutputPathSupplier,
                charset, logger, onSuccessfulCompile);
        return new EmbeddedEditorHandle(editor.root, editor);
    }

    private static BinPseudoEditorController loadView() {
        var loader = new FXMLLoader(BinPseudoEditorController.class.getResource("/fxml/BinPseudoEditorView.fxml"));
        try {
            loader.load();
            return loader.getController();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load the BIN editor", ex);
        }
    }

    @FXML
    public void initialize() {
        help = new BinEditorHelp(pseudoArea);
        // Keep hints available to assistive technology from the first frame. Construct popup
        // controls only for commands the pointer actually visits.
        for (Control command : List.of(asmModeButton, pseudoModeButton, reloadButton, compileButton,
                searchPreviousButton, searchNextButton)) {
            command.addEventHandler(MouseEvent.MOUSE_ENTERED, event -> {
                if (command.getTooltip() == null) command.setTooltip(new Tooltip(command.getAccessibleHelp()));
            });
        }
        ToggleGroup modes = new ToggleGroup();
        asmModeButton.setToggleGroup(modes);
        pseudoModeButton.setToggleGroup(modes);
        pseudoModeButton.setSelected(true);
        // ToggleGroup also changes selection via arrow keys, without a mouse action.
        modes.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (!updatingView && selected != null) switchMode(selected == asmModeButton ? Mode.ASM : Mode.PSEUDO);
        });
        pseudoArea.setEditable(false);
        compileButton.setDisable(true);
        reloadButton.setOnAction(event -> requestReload());
        compileButton.setOnAction(event -> compileCurrentDocument());
        searchPreviousButton.setOnAction(event -> find(false));
        searchNextButton.setOnAction(event -> find(true));
        searchField.setOnAction(event -> find(true));
        searchField.textProperty().addListener((obs, old, value) -> {
            if (!updatingView) reindex(value);
        });
        pseudoArea.textProperty().addListener(observable -> {
            // A ChangeListener would ask TextArea to rebuild a String from all paragraphs
            // even while rendering a clean view, before the guard could run.
            if (updatingView || document == null) return;
            String value = pseudoArea.getText();
            boolean changed = !document.text(currentMode).equals(value);
            if (dirty != changed) {
                dirty = changed;
                updateLabels();
            }
            help.hide();
            indexLines(value);
            if (!search().query().isEmpty()) reindex(search().query());
        });
        pseudoArea.caretPositionProperty().addListener((obs, previous, caret) -> {
            if (!updatingView) showPosition();
        });
        root.addEventFilter(KeyEvent.KEY_PRESSED, this::shortcut);
        root.sceneProperty().addListener((obs, old, scene) -> {
            if (scene == null) help.hide();
            // The embedded Hell view inherits both palette and F7 from its host.
            if (scene != null && scene.getRoot() == root) {
                scene.getStylesheets().add(getClass().getResource("/stage/base.css").toExternalForm());
                UiTheme.forOwner(stage == null ? null : stage.getOwner()).follow(root);
            }
        });
    }

    void bindStage(Stage stage, Path path) {
        this.stage = stage;
        stage.addEventHandler(WindowEvent.WINDOW_SHOWN, event -> OPEN_WINDOWS.put(path, this));
        stage.addEventHandler(WindowEvent.WINDOW_HIDDEN, event -> {
            OPEN_WINDOWS.remove(path, this);
            help.hide();
        });
        stage.setMinWidth(560);
        stage.setMinHeight(330);
        stage.setOnCloseRequest(event -> {
            if (!canClose()) event.consume();
        });
        stage.xProperty().addListener((obs, previous, next) -> help.hide());
        stage.yProperty().addListener((obs, previous, next) -> help.hide());
        stage.widthProperty().addListener((obs, previous, next) -> help.hide());
        stage.heightProperty().addListener((obs, previous, next) -> help.hide());
        stage.focusedProperty().addListener((obs, before, focused) -> {
            if (!focused) help.hide();
        });
    }

    private void initializeDocument(String name, Supplier<Path> input, Supplier<Path> output, String charset,
                                    Consumer<String> logger, Runnable afterCompile) {
        this.documentLogicalName = name;
        this.readPathSupplier = input;
        this.compileOutputPathSupplier = output;
        this.charset = charset == null || charset.isBlank() ? DEFAULT_CHARSET : charset;
        this.logger = logger == null ? text -> { } : logger;
        this.onSuccessfulCompile = afterCompile == null ? () -> { } : afterCompile;
        reloadAfterConfirmation();
    }

    private boolean confirmLeave(String action) {
        if (!dirty) return true;
        return switch (dialogs.confirm(owner(), documentLogicalName, action)) {
            case COMPILE -> compileCurrentDocument();
            case DISCARD -> true;
            case CANCEL -> false;
        };
    }

    boolean canClose() {
        return confirmLeave("close the editor");
    }

    void setDialogs(BinEditorDialogs dialogs) {
        this.dialogs = Objects.requireNonNull(dialogs);
    }

    private void requestReload() {
        if (!dirty) {
            reloadAfterConfirmation();
            return;
        }
        switch (dialogs.confirm(owner(), documentLogicalName, "reload the file")) {
            case COMPILE -> compileCurrentDocument(); // The verified output is already read back.
            case DISCARD -> reloadAfterConfirmation();
            case CANCEL -> { }
        }
    }

    /** Used by a host that has already asked whether to discard the current draft. */
    public void discardUnsavedChangesByReload() {
        reloadAfterConfirmation();
    }

    public boolean reloadAfterConfirmation() {
        try {
            Path input = Objects.requireNonNull(readPathSupplier.get(), "No BIN input is available.");
            var next = BinEditorDocument.load(input, charset, currentMode);
            install(next, viewHint(currentMode));
            logger.accept("Opened BIN script " + next.path().getFileName());
            return true;
        } catch (Exception ex) {
            error("Could not reload the BIN script", ex);
            return false;
        }
    }

    /** Validate before resolving the MOD output. Failed compilation must not create an override. */
    public boolean compileCurrentDocument() {
        if (document == null) return false;
        BinEditorDocument next;
        try {
            Bin result = document.compile(currentMode, pseudoArea.getText());
            Path output = Objects.requireNonNull(compileOutputPathSupplier.get(), "No BIN output is available.");
            next = document.save(output, result, currentMode);
        } catch (Exception ex) {
            error("Could not compile the BIN script", ex);
            return false;
        }

        install(next, "Compiled and verified " + next.path().getFileName());
        try {
            onSuccessfulCompile.run();
            logger.accept("Compiled BIN script " + next.path().getFileName());
            return true;
        } catch (Exception ex) {
            error("Saved the BIN script, but could not refresh the workspace", ex);
            return false;
        }
    }

    public boolean hasUnsavedChanges() {
        return dirty;
    }

    public String getDocumentLogicalName() {
        return documentLogicalName;
    }

    public Path getLoadedPath() {
        return document == null ? null : document.path();
    }

    private void install(BinEditorDocument next, String message) {
        document = next;
        for (var entry : searches.entrySet()) {
            var state = entry.getValue();
            state.clearPosition();
            if (!state.query().isEmpty()) state.index(next.text(entry.getKey()), state.query());
        }
        pseudoArea.setEditable(true);
        compileButton.setDisable(false);
        showMode(currentMode, message);
    }

    private void switchMode(Mode target) {
        if (target == currentMode) return;
        if (document == null || !confirmLeave("switch to " + target.label)) {
            selectMode();
            return;
        }
        try {
            // Complete the render before changing the current document or selection.
            document.text(target);
            if (dirty) {
                search().index(document.text(currentMode), search().query());
                search().clearPosition();
            } else {
                search().remember(pseudoArea);
            }
            showMode(target, viewHint(target));
        } catch (RuntimeException ex) {
            selectMode();
            error("Could not switch script views", ex);
        }
    }

    private void selectMode() {
        updatingView = true;
        try {
            (currentMode == Mode.ASM ? asmModeButton : pseudoModeButton).setSelected(true);
        } finally {
            updatingView = false;
        }
    }

    private void showMode(Mode mode, String message) {
        String text = document.text(mode);
        updatingView = true;
        try {
            currentMode = mode;
            dirty = false;
            help.setEnabled(mode == Mode.PSEUDO);
            pseudoArea.setText(text);
            if (!search().query().equals(searchField.getText())) searchField.setText(search().query());
            search().restore(pseudoArea);
            indexLines(text);
            refreshSearch();
            status = message;
            updateLabels();
        } finally {
            updatingView = false;
        }
        selectMode();
    }

    /** Line starts make caret navigation and repeated search independent of script length. */
    private void indexLines(String text) {
        lineStarts = new int[pseudoArea.getParagraphs().size()];
        for (int i = 1; i < lineStarts.length; i++) {
            lineStarts[i] = text.indexOf('\n', lineStarts[i - 1]) + 1;
        }
        showPosition();
    }

    private void showPosition() {
        int caret = pseudoArea.getCaretPosition();
        int at = java.util.Arrays.binarySearch(lineStarts, caret);
        int row = at >= 0 ? at : -at - 2;
        positionLabel.setText("Ln " + (row + 1) + "   Col " + (caret - lineStarts[row] + 1) + "   " + charset);
    }

    private String viewHint(Mode mode) {
        return mode == Mode.PSEUDO ? "Select a function to see its signature." : "Edit an opcode and its operand.";
    }

    private void updateLabels() {
        Path parent = document == null ? null : document.path().getParent();
        String layer = parent == null ? "" : "mod".equalsIgnoreCase(String.valueOf(parent.getFileName()))
                ? " [MOD]" : " [ROOT]";
        String name = documentLogicalName + layer + (dirty ? " *" : "");
        fileLabel.setText(name);
        statusLabel.setText((dirty ? "Unsaved changes.  " : "") + status);
        if (stage != null) stage.setTitle(name + "   /   " + currentMode.label + "   /   BIN editor");
    }

    private void error(String header, Exception ex) {
        String detail = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        status = header + ".";
        updateLabels();
        logger.accept(header + " — " + detail);
        dialogs.error(owner(), header, detail);
    }

    private Window owner() {
        return stage != null ? stage : root.getScene() == null ? null : root.getScene().getWindow();
    }

    private BinEditorSearch search() {
        return searches.computeIfAbsent(currentMode, ignored -> new BinEditorSearch());
    }

    private void reindex(String query) {
        var state = search();
        state.index(pseudoArea.getText(), query);
        refreshSearch();
    }

    private void refreshSearch() {
        var state = search();
        searchStatusLabel.setText(state.status());
        searchPreviousButton.setDisable(!state.hasMatches());
        searchNextButton.setDisable(!state.hasMatches());
    }

    private void find(boolean forward) {
        var state = search();
        state.navigate(pseudoArea, forward);
        searchStatusLabel.setText(state.status());
    }

    private void shortcut(KeyEvent event) {
        KeyCode code = event.getCode();
        if (event.isAltDown()) return;
        if (event.isShortcutDown() && !event.isShiftDown()) {
            switch (code) {
                case F -> {
                    String selected = pseudoArea.getSelectedText();
                    if (!selected.isEmpty() && !selected.contains("\n")) searchField.setText(selected);
                    searchField.requestFocus();
                    searchField.selectAll();
                }
                case S -> compileCurrentDocument();
                case R -> requestReload();
                case W -> {
                    if (stage == null) return;
                    stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
                }
                default -> { return; }
            }
        } else if (code == KeyCode.F3 || (event.getTarget() == searchField && code == KeyCode.ENTER)) {
            find(!event.isShiftDown());
        } else if (code == KeyCode.ESCAPE && event.getTarget() == searchField) {
            pseudoArea.requestFocus();
        } else {
            return;
        }
        event.consume();
    }

    static String buildPseudoSourceForCompile(String currentVisibleText, String originalLosslessText) {
        return BinEditorSource.forCompile(currentVisibleText, originalLosslessText);
    }

    static int[] mapPreservedLines(String[] currentVisibleLines, String[] originalVisibleLines) {
        return BinEditorLineMapping.match(currentVisibleLines == null ? new String[0] : currentVisibleLines,
                originalVisibleLines == null ? new String[0] : originalVisibleLines);
    }

    static String stripPseudoMetadataStatic(String text) {
        return BinEditorSource.visible(text, "\r\n");
    }
}
