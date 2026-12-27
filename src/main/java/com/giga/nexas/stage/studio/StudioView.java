package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.UiTheme;
import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.HellStage.Enemy;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import static com.giga.nexas.stage.studio.StudioControls.*;

/** 新建、保存和预览均基于同一份关卡模型，不依赖旧的脚本编辑器和 FXML 控件。 */
final class StudioView extends BorderPane implements DeploymentCanvas.Actions {
    private final Stage window;
    private final StudioFiles files;
    private final Map<Integer, Image> portraits = new HashMap<>();
    private final Map<Integer, Image> previews = new HashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "stage-assets");
        t.setDaemon(true);
        return t;
    });
    private final Label status = label("Loading project…", "status");
    private final Label pointer = label("", "mono", "subtle");
    private final Label projectName = label("", "project-name");
    private final Label projectCount = label("", "small-tag");
    private final Label sceneTitle = label("", "scene-title");
    private final Label slotLabel = label("", "mono", "stage-no");
    private final Label rank = label("", "rank");
    private final Button mapButton = button("", "Browse available DiveX and BHE maps", this::chooseMap, "map-button");
    private final Button connect;
    private final Button export;
    private final Button undo = button("↶", "Undo  Ctrl+Z", () -> history(false), "arrow");
    private final Button redo = button("↷", "Redo  Ctrl+Y", () -> history(true), "arrow");
    private final TextField search = new TextField();
    private final VBox entries = new VBox(4);
    private final ScrollPane entryScroll = scroll(entries);
    private final HBox steps = row(10);
    private final ScrollPane timeline = new ScrollPane(steps);
    private final Label enemyCount = label("", "subtle");
    private final SfwMode mode;
    private final Runnable uninstall;
    private final ToggleButton themeToggle = new ToggleButton("Dark");
    private final ToggleButton sfwToggle = new ToggleButton("SFW");
    private final HBox branding = row(9);
    private final HBox projectActions = row(7);
    private final VBox waveBox = new VBox(9);
    private final BorderPane surface = new BorderPane();
    private DeploymentCanvas canvas;
    private ScriptEditor script;
    private DeploymentTable table;
    private Future<?> mapLoad;
    private boolean editing;
    private final StageInspector inspector;
    private ProjectHistory history;
    private GameLibrary library;
    private int rowIndex, wave, unit;
    private volatile long loadId;
    private int currentMap = -1;
    private NameMode names = NameMode.EN;
    private boolean busy;

    StudioView(Stage window, StageProject project, SfwMode mode) {
        this.window = window;
        this.mode = mode;
        history = new ProjectHistory(project);
        files = new StudioFiles(window, this);
        inspector = new StageInspector(this);
        connect = button("Connect Game", "Choose the game folder containing the character mod", files::connect, "connect");
        export = button("Export Pack", "Build a complete 05ModBfe.pac", files::export, "primary");
        setId("stage-editor");
        style(this, "studio");
        setFocusTraversable(true);
        setTop(toolbar());
        setBottom(style(row(12, stretch(status), pointer), "status-bar"));
        setLeft(sidebar());
        setCenter(workspace());
        setRight(inspector);
        setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) e.acceptTransferModes(TransferMode.COPY);
            e.consume();
        });
        setOnDragDropped(e -> {
            if (busy || editing) return;
            var items = e.getDragboard().getFiles();
            if (items.size() == 1) {
                var path = items.get(0).toPath();
                if (Files.isDirectory(path)) attach(path);
                else files.open(path);
                e.setDropCompleted(true);
            }
            e.consume();
        });
        addEventFilter(KeyEvent.KEY_PRESSED, this::shortcut);
        themeToggle.setId("theme-toggle");
        theme().install(this, themeToggle);
        themeToggle.selectedProperty().addListener((o, previous, dark) -> {
            if (canvas != null) canvas.setDark(dark);
        });
        uninstall = mode.install(this, sfwToggle, this::switchView);
    }

    private HBox toolbar() {
        branding.setMinWidth(116);
        for (var toggle : List.of(themeToggle, sfwToggle)) toggle.setMinWidth(Region.USE_PREF_SIZE);
        sfwToggle.setId("sfw-toggle");
        var menu = new MenuButton("Project");
        menu.getItems().addAll(item("New Project", files::create), item("Open JSON…", files::open),
                item("Edit Stage Script…", this::editScript), item("Import Stages from PAC…", () -> files.importPac(null)), item("Load OVERDRIVE Sample", files::example), item("Rename Project…", files::rename),
                new SeparatorMenuItem(), item("Save As…", () -> files.save(true)),
                item("Stage numbering…", files::numbering),
                item("Renumber in List Order", () -> modify(() -> history.renumber(), false)),
                new SeparatorMenuItem(), item("Game Compatibility…", files::compatibility),
                item("Recommended Equipment…", files::equipment),
                item("How to use Stage Studio", files::help));
        var save = button("Save", "Save project as JSON  Ctrl+S", () -> files.save(false));
        projectActions.getChildren().addAll(menu, button("Open", "Open project  Ctrl+O", files::open), save, undo, redo);
        var box = style(row(7, branding, projectActions, spacer(), nameSelector(), themeToggle, sfwToggle,
                button("Help", "How to use Stage Studio", files::help, "quiet"), connect, export), "top-bar");
        export.setId("export");
        return box;
    }

    private HBox nameSelector() {
        var english = new ToggleButton("EN");
        var japanese = new ToggleButton("JP");
        var group = new ToggleGroup();
        english.setToggleGroup(group);
        japanese.setToggleGroup(group);
        english.setSelected(true);
        english.setOnAction(e -> { english.setSelected(true); names(NameMode.EN); });
        japanese.setOnAction(e -> { japanese.setSelected(true); names(NameMode.JP); });
        english.setTooltip(new Tooltip("Show English stage, map and unit names"));
        japanese.setTooltip(new Tooltip("Show Japanese names. Controls and project data stay unchanged."));
        var caption = label("Names", "hint");
        caption.visibleProperty().bind(widthProperty().greaterThanOrEqualTo(1100));
        caption.managedProperty().bind(caption.visibleProperty());
        return row(4, caption, english, japanese);
    }

    NameMode names() { return names; }

    private void names(NameMode value) {
        if (value == names) return;
        names = value;
        refresh(false);
        message(value == NameMode.JP ? "Japanese display names" : "English display names", false);
    }

    @Override public String unitName(int id) { return names.unit(library, id); }

    private static MenuItem item(String name, Runnable run) {
        var item = new MenuItem(name);
        item.setOnAction(e -> run.run());
        return item;
    }

    private VBox sidebar() {
        var head = row(8, stretch(projectName), projectCount);
        search.setPromptText("Find a stage or map");
        search.textProperty().addListener((o, a, b) -> list());
        var add = stretch(button("+ New", "Add a stage after the selected stage", () -> insert(false), "outline"));
        var copy = button("Copy", "Duplicate this stage in a free slot", () -> insert(true), "compact");
        var del = button("Delete", "Remove this stage. Undo restores it.", this::delete, "compact", "danger");
        var footer = row(6, add, copy, del);
        footer.setPadding(new Insets(10, 12, 12, 12));
        var title = new VBox(13, head, search);
        title.setPadding(new Insets(19, 15, 13, 15));
        entries.setPadding(new Insets(0, 9, 0, 9));
        var pane = style(new VBox(title, entryScroll, footer), "sidebar");
        pane.setMinWidth(204);
        pane.setPrefWidth(246);
        return pane;
    }

    private VBox mapView() {
        var toggle = new ToggleButton("Grid");
        toggle.setSelected(true);
        toggle.setOnAction(e -> canvas.toggleGrid());
        var flags = new ToggleButton("Tile Flags");
        flags.setTooltip(new Tooltip("Highlight tiles with nonzero flags. Check their effects in the game."));
        flags.setOnAction(e -> canvas.toggleFlags());
        var pan = style(row(5,
                button("Fit Units", "Fit all starting units in the view", () -> canvas.fit(false), "compact"),
                button("Fit Map", "Show the full map and its bounds", () -> canvas.fit(true), "compact"),
                toggle, flags, spacer(), button("Script", "Edit high-level or low-level pseudocode  Ctrl+E", this::editScript, "compact", "outline"), button("−", "Zoom out", () -> canvas.zoom(.8), "compact"),
                button("＋", "Zoom in", () -> canvas.zoom(1.25), "compact")), "map-tools");
        var canvasPane = new StackPane(canvas);
        VBox.setVgrow(canvasPane, Priority.ALWAYS);
        var help = style(row(12, stretch(label("Drag to move   ·   Scroll to zoom   ·   Double-click to add", "hint")),
                label("Shift   Snap", "mono", "subtle")), "map-foot");
        return new VBox(pan, canvasPane, help);
    }

    private VBox workspace() {
        var header = style(row(12, slotLabel, stretch(sceneTitle), rank, mapButton), "stage-bar");
        sceneTitle.setMinWidth(70);
        mapButton.setMinWidth(112);
        mapButton.setMaxWidth(201);
        timeline.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        timeline.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        timeline.setFitToHeight(true);
        timeline.setPannable(true);
        timeline.setPrefViewportHeight(80);
        timeline.setMinHeight(80);
        timeline.setId("waves");
        var waveHeader = row(10, label("Waves", "section-title"), enemyCount, spacer(),
                button("+ Wave", "Add a reinforcement wave", this::addWave, "compact", "outline"));
        style(waveBox, "wave-box").getChildren().addAll(waveHeader, timeline);
        VBox.setVgrow(surface, Priority.ALWAYS);
        var workspace = new VBox(header, surface, waveBox);
        workspace.setMinWidth(360);
        return workspace;
    }

    UiTheme theme() { return mode.theme(); }

    boolean sfw() { return mode.active(); }

    private void switchView(boolean textOnly) {
        mode.updateIcon(window);
        branding.getChildren().clear();
        pointer.setText("");
        cancelMapLoad();
        currentMap = -1;
        if (textOnly) {
            portraits.clear();
            previews.clear();
            canvas = null;
            style(this, "sfw");
            table = new DeploymentTable(this);
            script = new ScriptEditor(this, true);
            script.setDisable(busy);
            surface.setCenter(script);
            surface.setBottom(table);
            message("SFW · Select a unit to edit its fields, or edit the script and press Ctrl+Enter.", false);
        } else {
            getStyleClass().remove("sfw");
            script = null;
            table = null;
            surface.setBottom(null);
            canvas = new DeploymentCanvas(this, this::portrait);
            canvas.setDark(theme().dark());
            surface.setCenter(mapView());
            var logo = new ImageView(new Image(getClass().getResourceAsStream("/images/head.png"), 36, 36, true, true));
            branding.getChildren().add(logo);
            message("Drag units to move them. Press F8 for text and code only.", false);
        }
        // Commit a focused inspector field only once the destination view can accept its refresh.
        requestFocus();
        branding.getChildren().add(new VBox(0, label("NeXAS", "brand"), label("STAGE STUDIO", "brand-small")));
        refresh(true);
    }

    // A draft is private until Apply. Prevent navigation, field edits and stale exports in the meantime.
    void editing(boolean pending) {
        if (editing == pending) return;
        editing = pending;
        mode.editing(pending);
        getLeft().setDisable(pending);
        projectActions.setDisable(pending);
        waveBox.setDisable(pending);
        inspector.setDisable(pending);
        table.setDisable(pending);
        mapButton.setDisable(pending);
        connect.setDisable(busy || pending);
        export.setDisable(busy || pending);
        title();
        message(pending ? "Unapplied script · Apply or Reset before switching views, saving or exporting."
                : "Draft matches the project.", false);
    }

    private void shortcut(KeyEvent e) {
        if (busy || !e.isShortcutDown()) return;
        if (editing) {
            if (e.getCode() == KeyCode.S || e.getCode() == KeyCode.O) {
                message("Apply or Reset first. Use Source > Save Source to keep the draft as text.", true);
                e.consume();
            }
            return;
        }
        if (e.getTarget() instanceof TextInputControl && e.getCode() != KeyCode.S && e.getCode() != KeyCode.O) return;
        switch (e.getCode()) {
            case S -> { requestFocus(); files.save(e.isShiftDown()); }
            case O -> files.open();
            case E -> editScript();
            case Z -> history(e.isShiftDown());
            case Y -> history(true);
            default -> { return; }
        }
        e.consume();
    }

    GameLibrary library() { return library; }
    HellStage stage() { return history.current().stages().get(rowIndex); }
    int unit() { return unit; }
    int wave() { return wave; }
    List<Enemy> members() { return wave == 0 ? stage().opening() : stage().waves().get(wave - 1).enemies(); }
    StageProject project() { return history.current(); }
    boolean dirty() { return history.dirty(); }
    boolean busy() { return busy; }
    boolean append() { return project().append(); }
    void append(boolean value) {
        if (value != append()) modify(() -> history.change(new StageProject(project().name(), project().stages(), value)), false);
    }

    void markSaved() {
        history.markSaved();
        title();
    }

    void load(StageProject value) {
        history = new ProjectHistory(value);
        rowIndex = wave = unit = 0;
        search.clear();
        inspector.choose(false);
        refresh(true);
    }

    void rename(String name) {
        modify(() -> history.change(new StageProject(name, project().stages(), append())), false);
    }

    void attach(Path game) {
        submit("Loading game resources…", () -> GameLibrary.open(game), data -> {
            library = data;
            currentMap = -1;
            portraits.clear();
            previews.clear();
            connect.setText("●  Connected");
            if (!connect.getStyleClass().contains("online")) style(connect, "online");
            connect.setTooltip(new Tooltip(game.toString()));
            refresh(true);
            var report = data.compatibility();
            message(report.summary() + " · " + data.maps().size() + " maps · Project → Game Compatibility", !report.exportable());
        });
    }

    Image portrait(int id) {
        if (sfw() || library == null) return null;
        if (!portraits.containsKey(id)) {
            try { portraits.put(id, firstPose(image(library.portrait(id)))); }
            catch (IOException ignored) { portraits.put(id, null); }
        }
        return portraits.get(id);
    }

    // C_ 图标横排两帧。只取第一帧并去掉透明边，保持每个标记只有一台机体。
    static Image firstPose(Image sheet) {
        if (sheet == null || sheet.getPixelReader() == null) return null;
        int width = (int) sheet.getWidth() / 2, height = (int) sheet.getHeight();
        var pixels = sheet.getPixelReader();
        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((pixels.getArgb(x, y) >>> 24) < 8) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        return right < left ? null : new WritableImage(pixels, left, top, right - left + 1, bottom - top + 1);
    }

    Image preview(int mapId) {
        if (sfw() || library == null) return null;
        if (!previews.containsKey(mapId)) {
            try { previews.put(mapId, image(library.preview(library.map(mapId)))); }
            catch (IOException ignored) { previews.put(mapId, null); }
        }
        return previews.get(mapId);
    }

    private static Image image(byte[] bytes) {
        return bytes == null ? null : new Image(new ByteArrayInputStream(bytes));
    }

    private String mapName(int id) {
        return names.map(id);
    }

    private void list() {
        double old = entryScroll.getVvalue();
        entries.getChildren().clear();
        String key = search.getText().strip().toLowerCase(Locale.ROOT);
        var levels = project().stages();
        for (int i = 0; i < levels.size(); i++) {
            var row = levels.get(i);
            String location = mapName(row.mapId());
            String code = "%03d".formatted(row.slot() + (append() ? 100 : 0));
            if (!(StageLabels.title(row) + " " + row.title() + " " + NameMode.JP.map(row.mapId()) + " " + NameMode.EN.map(row.mapId()) + " " + code).toLowerCase(Locale.ROOT).contains(key)) continue;
            var numeric = label(code, "mono", "entry-id");
            numeric.setMinWidth(30);
            var name = label(names.title(row), "entry-name");
            name.setTooltip(new Tooltip(names.briefing(row).replace("@n", "\n")));
            var place = label(location, "entry-map");
            var text = stretch(new VBox(4, name, place));
            text.setMinWidth(40);
            var entry = style(row(8, numeric, text), "level-entry");
            if (i == rowIndex) style(entry, "current");
            int index = i;
            entry.setOnMouseClicked(e -> navigate(index));
            entries.getChildren().add(entry);
        }
        if (entries.getChildren().isEmpty()) entries.getChildren().add(note("No matching stages"));
        entryScroll.setVvalue(old);
    }

    private void timeline() {
        steps.getChildren().clear();
        if (wave == 0) timeline.setHvalue(0);
        var rows = stage().waves();
        int total = stage().opening().size();
        for (int i = 0; i <= rows.size(); i++) {
            int index = i;
            if (i > 0) steps.getChildren().add(label("›", "divider-arrow"));
            String title, sub;
            if (i == 0) {
                title = "Start    " + StageLabels.count(stage().opening().size(), "unit");
                sub = "On entry";
            } else {
                var group = rows.get(i - 1);
                int number = group.enemies().size();
                total += number;
                title = "Wave " + i + "    " + StageLabels.count(number, "unit");
                String trigger = group.remaining() == 99 ? "Timer" :
                        group.remaining() == 0 ? "On clear" : "Left ≤ " + group.remaining();
                sub = trigger + "    " + group.delay() + " f";
            }
            var item = style(new VBox(5, label(title, "wave-title"), label(sub, "wave-rule")), "wave");
            item.setMaxHeight(Region.USE_PREF_SIZE);
            if (wave == i) style(item, "selected");
            item.setOnMouseClicked(e -> pickWave(index));
            steps.getChildren().add(item);
        }
        enemyCount.setText(total == 1 ? "1 enemy" : total + " enemies");
    }

    private void navigate(int index) {
        if (index == rowIndex) return;
        rowIndex = index;
        wave = unit = 0;
        refresh(true);
    }

    void pickUnit(int index) {
        unit = index;
        inspector.choose(false);
        if (sfw()) table.refresh();
        else canvas.show(stage(), library, wave == 0 ? unit : -2, false);
    }

    void pickWave(int index) {
        wave = index;
        unit = 0;
        inspector.choose(false);
        refresh(false);
        if (sfw()) message(wave == 0 ? "Opening positions use world coordinates. Edit offsets in Enemies."
                : "Reinforcement positions are assigned by the game.", false);
        else message(wave == 0 ? "Drag an enemy to move it. Drag the player to move the formation." : "The game places reinforcements. The map shows the starting formation.", false);
    }

    private void addWave() {
        int count = stage().waves().size();
        change(StageEdit::addWave);
        if (stage().waves().size() > count) {
            pickWave(count + 1);
            Platform.runLater(() -> { if (wave == count + 1) timeline.setHvalue(1); });
        }
    }

    void moveWave(int direction) {
        int to = wave + direction;
        change(e -> e.moveWave(wave, to));
        pickWave(to);
    }

    void removeWave() {
        if (wave == 0) return;
        change(e -> e.waves.remove(wave - 1));
        pickWave(Math.min(wave, stage().waves().size()));
    }

    void addUnit() {
        if (wave != 0) {
            var source = members().get(unit);
            int next = members().size();
            change(e -> e.addEnemy(wave, new Enemy(source.mekaId(), 0, 0, source.health(), source.energy())));
            if (next < members().size()) pickUnit(next);
            return;
        }
        // 优先空闲的近距离阵位，避免新机与已有机体重叠。
        for (int ring = 1; ring <= 3; ring++) {
            for (int i = 0; i < 8; i++) {
                int x = (int) Math.round(200 * ring * Math.cos(i * Math.PI / 4));
                int y = (int) Math.round(200 * ring * Math.sin(i * Math.PI / 4));
                if (Math.hypot(x, y - 400) < 120 || members().stream().anyMatch(e -> Math.hypot(e.x() - x, e.y() - y) < 120)) continue;
                addAt(stage().centerX() + x, stage().centerY() + y);
                return;
            }
        }
    }

    void removeUnit() {
        if (unit >= 0) change(e -> e.removeEnemy(wave, unit));
    }

    private void insert(boolean duplicate) {
        int previous = project().stages().size();
        modify(() -> history.add(rowIndex, duplicate), false);
        if (previous < project().stages().size()) {
            search.clear();
            navigate(rowIndex + 1);
            Platform.runLater(() -> entryScroll.setVvalue((double) rowIndex / Math.max(1, project().stages().size() - 1)));
        }
    }

    private void delete() {
        if (project().stages().size() < 2) {
            message("Keep at least one stage in the project.", true);
            return;
        }
        modify(() -> history.remove(rowIndex), true);
    }

    private void history(boolean forward) {
        if (forward) history.redo();
        else history.undo();
        refresh(true);
    }

    /** 输入框失焦时只刷新受影响的外层组件，避免重建正在转移焦点的表单。 */
    void field(Consumer<StageEdit> update) {
        var edit = new StageEdit(stage());
        update.accept(edit);
        history.replace(rowIndex, edit.freeze());
        updateOuter(false);
    }

    boolean change(Consumer<StageEdit> update) {
        return modify(() -> {
            var edit = new StageEdit(stage());
            update.accept(edit);
            history.replace(rowIndex, edit.freeze());
        }, false);
    }

    private boolean modify(Runnable apply, boolean refit) {
        try {
            apply.run();
            refresh(refit);
            return true;
        } catch (IllegalArgumentException ex) {
            message(errorText(ex), true);
            inspector.refresh();
            return false;
        }
    }

    private void refresh(boolean refit) {
        rowIndex = Math.min(rowIndex, project().stages().size() - 1);
        wave = Math.min(wave, stage().waves().size());
        unit = Math.min(unit, members().size() - 1);
        updateOuter(refit);
        inspector.refresh();
    }

    private void title() {
        String name = project().name() + (history.dirty() ? "  •" : "");
        window.setTitle(name + "   —   NeXAS Stage Studio" + (sfw() ? " [SFW]" : "") + (editing ? " · Draft" : ""));
        projectName.setText(name);
        projectCount.setText(StageLabels.count(project().stages().size(), "stage"));
    }

    private void updateOuter(boolean fit) {
        title();
        undo.setDisable(!history.canUndo());
        redo.setDisable(!history.canRedo());
        sceneTitle.setText(names.title(stage()));
        sceneTitle.setTooltip(new Tooltip(names.briefing(stage()).replace("@n", "\n")));
        slotLabel.setText("%03d".formatted(stage().slot() + (append() ? 100 : 0)));
        mapButton.setText(mapName(stage().mapId()) + "   ▾");
        mapButton.setTooltip(new Tooltip("Choose map · " + mapName(stage().mapId())));
        rank.setText("Hell  " + stage().level());
        list();
        timeline();
        checkPlacement();
        boolean textOnly = sfw();
        if (textOnly) {
            script.sync(stage());
            table.refresh();
        } else {
            canvas.show(stage(), library, wave == 0 ? unit : -2, fit);
        }
        int nextMap = stage().mapId();
        if (library != null && currentMap != nextMap) {
            currentMap = nextMap;
            cancelMapLoad();
            long generation = loadId;
            GameLibrary data = library;
            mapLoad = worker.submit(() -> {
                if (generation != loadId) return;
                try {
                    var arena = data.map(nextMap);
                    var terrain = data.terrain(arena);
                    if (generation != loadId) return;
                    // SFW needs tile flags for placement, never a texture or preview.
                    var image = textOnly ? null : TerrainImage.render(data, arena, terrain);
                    Platform.runLater(() -> {
                        if (generation == loadId) {
                            if (!textOnly) canvas.artwork(terrain, image);
                            checkPlacement();
                        }
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        if (generation == loadId) message("Could not load map · " + errorText(ex), true);
                    });
                }
            });
        }
    }

    private void cancelMapLoad() {
        loadId++;
        if (mapLoad != null) mapLoad.cancel(true);
        mapLoad = null;
    }

    private void editScript() {
        requestFocus();
        if (sfw()) script.focusSource();
        else new ScriptEditor(this).open();
    }

    void applyScript(HellStage result) {
        requestFocus();
        history.replace(rowIndex, result);
        wave = unit = 0;
        inspector.choose(false);
        refresh(true);
        message("Applied script to the stage. Ctrl+Z undoes this edit.", false);
        checkPlacement();
    }

    void placeOnMap(int id) {
        var data = library;
        var before = stage();
        if (data == null) return;
        submit("Looking for clear starting tiles…", () -> {
            var terrain = data.terrain(data.map(id));
            return FormationPlacement.suggest(id, terrain, before.opening());
        }, point -> {
            // A background search must never move a different stage or overwrite a newer draft.
            if (stage() != before || library != data || editing) {
                message("The stage changed. Choose the map again.", false);
                return;
            }
            applyFormation(id, point);
        });
    }

    void applyFormation(int id, FormationPlacement.Point point) {
        boolean accepted = change(edit -> {
            edit.mapId = id;
            edit.centerX = point.x();
            edit.centerY = point.y();
        });
        if (!accepted) return;
        fitMap();
        message("Formation moved · " + point.x() + ", " + point.y(), false);
        checkPlacement();
    }

    private void checkPlacement() {
        if (library == null) return;
        var terrain = library.cachedTerrain(stage().mapId());
        if (terrain == null) return;
        String note = FormationPlacement.warning(terrain, stage());
        if (!note.isEmpty()) message(note, true);
        else if (status.getText().startsWith("Check tile flags")) message("Starting tiles are clear.", false);
    }

    void chooseMap() { files.chooseMap(); }
    void fitMap() { if (canvas != null) canvas.fit(false); }

    @Override public void select(int index) {
        wave = 0;
        unit = index;
        timeline();
        inspector.choose(index < 0);
        if (sfw()) table.refresh();
        else canvas.show(stage(), library, index, false);
    }

    @Override public void move(int index, int x, int y) {
        change(edit -> {
            if (index < 0) {
                edit.centerX = x;
                edit.centerY = y - 400;
            } else {
                var old = edit.opening.get(index);
                edit.enemy(0, index, new Enemy(old.mekaId(), x - edit.centerX, y - edit.centerY, old.health(), old.energy()));
            }
        });
    }

    @Override public void addAt(int x, int y) {
        wave = 0;
        int n = stage().opening().size();
        int id = stage().opening().get(Math.max(0, Math.min(n - 1, unit))).mekaId();
        change(edit -> edit.addEnemy(0, new Enemy(id, x - edit.centerX, y - edit.centerY, 500, 0)));
        if (stage().opening().size() > n) pickUnit(n);
    }

    @Override public void status(String text) { pointer.setText(text); }

    void message(String text, boolean error) {
        status.setText(text == null ? "Operation failed" : text.replace("\n", "   "));
        status.setTooltip(new Tooltip(status.getText()));
        status.getStyleClass().remove("error");
        if (error) style(status, "error");
    }

    <T> void submit(String title, java.util.concurrent.Callable<T> action, Consumer<T> done) {
        if (busy) return;
        busy = true;
        if (script != null) script.setDisable(true);
        export.setDisable(true);
        connect.setDisable(true);
        message(title, false);
        worker.submit(() -> {
            try {
                T value = action.call();
                Platform.runLater(() -> { idle(); done.accept(value); });
            } catch (Exception ex) {
                Platform.runLater(() -> { idle(); message(errorText(ex), true); });
            }
        });
    }

    private void idle() {
        busy = false;
        if (script != null) script.setDisable(false);
        export.setDisable(editing);
        connect.setDisable(editing);
    }

    boolean requestClose() {
        if (busy) {
            message("Please wait for the file operation to finish.", true);
            return false;
        }
        return (!editing || script.allowDiscard()) && files.mayDiscard();
    }

    void close() {
        uninstall.run();
        mode.editing(false);
        cancelMapLoad();
        worker.shutdownNow();
    }
}
