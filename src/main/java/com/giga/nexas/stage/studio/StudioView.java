package com.giga.nexas.stage.studio;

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
    private final Label status = label("载入工程", "status");
    private final Label pointer = label("", "mono", "subtle");
    private final Label projectName = label("", "project-name");
    private final Label projectCount = label("", "small-tag");
    private final Label sceneTitle = label("", "scene-title");
    private final Label slotLabel = label("", "mono", "stage-no");
    private final Label rank = label("", "rank");
    private final Button mapButton = button("", "浏览 70 张游戏地图", this::chooseMap, "map-button");
    private final Button connect;
    private final Button export;
    private final Button undo = button("↶", "撤销  Ctrl+Z", () -> history(false), "arrow");
    private final Button redo = button("↷", "重做  Ctrl+Y", () -> history(true), "arrow");
    private final TextField search = new TextField();
    private final VBox entries = new VBox(4);
    private final ScrollPane entryScroll = scroll(entries);
    private final HBox steps = row(10);
    private final Label enemyCount = label("", "subtle");
    private final DeploymentCanvas canvas;
    private final StageInspector inspector;
    private ProjectHistory history;
    private GameLibrary library;
    private int rowIndex, wave, unit;
    private volatile long loadId;
    private int currentMap = -1;
    private boolean append = true;
    private boolean busy;

    StudioView(Stage window, StageProject project) {
        this.window = window;
        history = new ProjectHistory(project);
        files = new StudioFiles(window, this);
        canvas = new DeploymentCanvas(this, this::portrait);
        inspector = new StageInspector(this);
        connect = button("连接游戏", "选择角色 MOD 所在的 game 目录", files::connect, "connect");
        export = button("导出关卡包", "创建可独立替换的 05ModBfe.pac", files::export, "primary");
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
            if (busy) return;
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
        refresh(true);
        message("拖入游戏目录查看地图，或直接编辑关卡工程", false);
    }

    private HBox toolbar() {
        var logo = new ImageView(new Image(getClass().getResourceAsStream("/images/head.png"), 36, 36, true, true));
        var branding = row(9, logo, new VBox(0, label("NeXAS", "brand"), label("STAGE STUDIO", "brand-small")));
        branding.setMinWidth(164);
        var menu = new MenuButton("工程");
        menu.getItems().addAll(item("新建空白工程", files::create), item("打开 JSON…", files::open),
                item("从 05 导入关卡…", () -> files.importPac(null)), item("载入 OVERDRIVE 示例", files::example), item("重命名工程…", files::rename),
                new SeparatorMenuItem(), item("另存为…", () -> files.save(true)),
                item("按列表顺序重新编号", () -> modify(() -> history.renumber(), false)),
                new SeparatorMenuItem(), item("操作说明", files::help));
        var save = button("保存", "保存 JSON  Ctrl+S", () -> files.save(false));
        var box = style(row(8, branding, menu, button("打开", "打开工程  Ctrl+O", files::open), save,
                undo, redo, spacer(), button("帮助", "操作说明", files::help, "quiet"), connect, export), "top-bar");
        export.setId("export");
        return box;
    }

    private static MenuItem item(String name, Runnable run) {
        var item = new MenuItem(name);
        item.setOnAction(e -> run.run());
        return item;
    }

    private VBox sidebar() {
        var head = row(8, stretch(projectName), projectCount);
        search.setPromptText("查找关卡或地图");
        search.textProperty().addListener((o, a, b) -> list());
        var add = stretch(button("＋  新关", "在所选关卡后创建新关", () -> insert(false), "outline"));
        var copy = button("复制", "复制这关到空闲位置", () -> insert(true), "compact");
        var del = button("移除", "移除当前关，可撤销", this::delete, "compact", "danger");
        var footer = row(6, add, copy, del);
        footer.setPadding(new Insets(10, 12, 12, 12));
        var title = new VBox(13, head, search);
        title.setPadding(new Insets(19, 15, 13, 15));
        entries.setPadding(new Insets(0, 9, 0, 9));
        var pane = style(new VBox(title, entryScroll, footer), "sidebar");
        pane.setMinWidth(204);
        pane.setPrefWidth(237);
        return pane;
    }

    private VBox workspace() {
        var header = style(row(12, slotLabel, stretch(sceneTitle), rank, mapButton), "stage-bar");
        sceneTitle.setMinWidth(70);
        mapButton.setMinWidth(112);
        mapButton.setMaxWidth(230);
        var toggle = new ToggleButton("网格");
        toggle.setSelected(true);
        toggle.setOnAction(e -> canvas.toggleGrid());
        var flags = new ToggleButton("地形标志");
        flags.setTooltip(new Tooltip("高亮地图中标志非零的格子。具体效果以游戏为准。"));
        flags.setOnAction(e -> canvas.toggleFlags());
        var pan = style(row(5,
                button("阵型", "缩放到全部开场机体", () -> canvas.fit(false), "compact"),
                button("全图", "显示地图与边界", () -> canvas.fit(true), "compact"),
                toggle, flags, spacer(), button("−", "缩小", () -> canvas.zoom(.8), "compact"),
                button("＋", "放大", () -> canvas.zoom(1.25), "compact")), "map-tools");
        var canvasPane = new StackPane(canvas);
        VBox.setVgrow(canvasPane, Priority.ALWAYS);
        var help = style(row(12, stretch(label("拖动机体布阵    ·    滚轮缩放    ·    双击空白加敌机", "hint")),
                label("Shift   吸附", "mono", "subtle")), "map-foot");
        var timeline = new ScrollPane(steps);
        timeline.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        timeline.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        timeline.setFitToHeight(true);
        timeline.setPannable(true);
        timeline.setPrefViewportHeight(80);
        timeline.setMinHeight(80);
        timeline.setId("waves");
        var waveHeader = row(10, label("登场顺序", "section-title"), enemyCount, spacer(),
                button("＋  增援", "在最后一批之后加入援军", this::addWave, "compact", "outline"));
        var bottom = style(new VBox(9, waveHeader, timeline), "wave-box");
        var workspace = new VBox(header, pan, canvasPane, help, bottom);
        workspace.setMinWidth(360);
        return workspace;
    }

    private void shortcut(KeyEvent e) {
        if (busy || !e.isShortcutDown()) return;
        if (e.getTarget() instanceof TextInputControl && e.getCode() != KeyCode.S && e.getCode() != KeyCode.O) return;
        switch (e.getCode()) {
            case S -> { requestFocus(); files.save(e.isShiftDown()); }
            case O -> files.open();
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
    boolean append() { return append; }
    void append(boolean value) { append = value; refresh(false); }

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
        modify(() -> history.change(new StageProject(name, project().stages())), false);
    }

    void attach(Path game) {
        submit("正在连接游戏目录…", () -> GameLibrary.open(game), data -> {
            library = data;
            currentMap = -1;
            portraits.clear();
            previews.clear();
            connect.setText("●  已连接游戏");
            if (!connect.getStyleClass().contains("online")) style(connect, "online");
            connect.setTooltip(new Tooltip(game.toString()));
            refresh(true);
            message("已连接 " + data.game().getFileName() + "    ·    70 张地图    ·    " + data.units().size() + " 台机体", false);
        });
    }

    Image portrait(int id) {
        if (library == null) return null;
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
        if (library == null) return null;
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
        return library == null ? "地图 " + id : library.map(id).label();
    }

    private void list() {
        double old = entryScroll.getVvalue();
        entries.getChildren().clear();
        String key = search.getText().strip().toLowerCase(Locale.ROOT);
        var levels = project().stages();
        for (int i = 0; i < levels.size(); i++) {
            var row = levels.get(i);
            String location = mapName(row.mapId());
            String code = "%03d".formatted(row.slot() + (append ? 100 : 0));
            if (!(row.title() + " " + location + " " + code).toLowerCase(Locale.ROOT).contains(key)) continue;
            var numeric = label(code, "mono", "entry-id");
            numeric.setMinWidth(30);
            var name = label(row.title(), "entry-name");
            name.setTooltip(new Tooltip(row.description().replace("@n", "\n")));
            var place = label(location, "entry-map");
            var text = stretch(new VBox(4, name, place));
            text.setMinWidth(40);
            var entry = style(row(8, numeric, text), "level-entry");
            if (i == rowIndex) style(entry, "current");
            int index = i;
            entry.setOnMouseClicked(e -> navigate(index));
            entries.getChildren().add(entry);
        }
        if (entries.getChildren().isEmpty()) entries.getChildren().add(note("没有匹配的关卡"));
        entryScroll.setVvalue(old);
    }

    private void timeline() {
        steps.getChildren().clear();
        var rows = stage().waves();
        int total = stage().opening().size();
        for (int i = 0; i <= rows.size(); i++) {
            int index = i;
            if (i > 0) steps.getChildren().add(label("›", "divider-arrow"));
            String title, sub;
            if (i == 0) {
                title = "开场    " + stage().opening().size() + " 机";
                sub = "即时部署";
            } else {
                var group = rows.get(i - 1);
                int number = group.enemies().size();
                total += number;
                title = "增援 " + i + "    " + number + " 机";
                String trigger = group.remaining() == 99 ? "计时" :
                        group.remaining() == 0 ? "清场后" : "剩余 ≤ " + group.remaining();
                sub = trigger + "    " + group.delay() + " f";
            }
            var item = style(new VBox(5, label(title, "wave-title"), label(sub, "wave-rule")), "wave");
            item.setMaxHeight(Region.USE_PREF_SIZE);
            if (wave == i) style(item, "selected");
            item.setOnMouseClicked(e -> pickWave(index));
            steps.getChildren().add(item);
        }
        enemyCount.setText("共 " + total + " 台敌机");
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
        canvas.show(stage(), library, wave == 0 ? unit : -2, false);
    }

    void pickWave(int index) {
        wave = index;
        unit = 0;
        inspector.choose(false);
        refresh(false);
        message(wave == 0 ? "拖动敌机调整位置，拖动玩家平移整个阵型" : "增援位置由游戏分配，地图仍展示开场阵型", false);
    }

    private void addWave() {
        int count = stage().waves().size();
        change(StageEdit::addWave);
        if (stage().waves().size() > count) {
            pickWave(count + 1);
            Platform.runLater(() -> ((ScrollPane) lookup("#waves")).setHvalue(1));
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
            message("工程中至少保留一关", true);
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

    void change(Consumer<StageEdit> update) {
        modify(() -> {
            var edit = new StageEdit(stage());
            update.accept(edit);
            history.replace(rowIndex, edit.freeze());
        }, false);
    }

    private void modify(Runnable apply, boolean refit) {
        try {
            apply.run();
            refresh(refit);
        } catch (IllegalArgumentException ex) {
            message(ex.getMessage(), true);
            inspector.refresh();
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
        window.setTitle(name + "   —   NeXAS Stage Studio");
        projectName.setText(name);
        projectCount.setText(project().stages().size() + " 关");
    }

    private void updateOuter(boolean fit) {
        title();
        undo.setDisable(!history.canUndo());
        redo.setDisable(!history.canRedo());
        sceneTitle.setText(stage().title());
        sceneTitle.setTooltip(new Tooltip(stage().description().replace("@n", "\n")));
        slotLabel.setText("%03d".formatted(stage().slot() + (append ? 100 : 0)));
        mapButton.setText(mapName(stage().mapId()) + "   ▾");
        rank.setText("地狱度  " + stage().level());
        list();
        timeline();
        canvas.show(stage(), library, wave == 0 ? unit : -2, fit);
        int nextMap = stage().mapId();
        if (library != null && currentMap != nextMap) {
            currentMap = nextMap;
            long generation = ++loadId;
            GameLibrary data = library;
            worker.submit(() -> {
                if (generation != loadId) return;
                try {
                    var arena = data.map(nextMap);
                    var terrain = data.terrain(arena);
                    var image = TerrainImage.render(data, arena, terrain);
                    Platform.runLater(() -> {
                        if (generation == loadId) canvas.artwork(terrain, image);
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        if (generation == loadId) message("无法读取地图 · " + ex.getMessage(), true);
                    });
                }
            });
        }
    }

    void chooseMap() { files.chooseMap(); }
    void fitMap() { canvas.fit(false); }

    @Override public void select(int index) {
        wave = 0;
        unit = index;
        timeline();
        inspector.choose(index < 0);
        canvas.show(stage(), library, index, false);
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
        change(edit -> edit.addEnemy(0, new Enemy(id, x - edit.centerX, y - edit.centerY, 500, 200)));
        if (stage().opening().size() > n) pickUnit(n);
    }

    @Override public void status(String text) { pointer.setText(text); }

    void message(String text, boolean error) {
        status.setText(text == null ? "操作失败" : text.replace("\n", "   "));
        status.setTooltip(new Tooltip(status.getText()));
        status.getStyleClass().remove("error");
        if (error) style(status, "error");
    }

    <T> void submit(String title, java.util.concurrent.Callable<T> action, Consumer<T> done) {
        if (busy) return;
        busy = true;
        export.setDisable(true);
        connect.setDisable(true);
        message(title, false);
        worker.submit(() -> {
            try {
                T value = action.call();
                Platform.runLater(() -> { idle(); done.accept(value); });
            } catch (Exception ex) {
                Platform.runLater(() -> { idle(); message(ex.getMessage(), true); });
            }
        });
    }

    private void idle() {
        busy = false;
        export.setDisable(false);
        connect.setDisable(false);
    }

    boolean requestClose() {
        if (busy) {
            message("正在处理文件，请稍候", true);
            return false;
        }
        return files.mayDiscard();
    }

    void close() { loadId++; worker.shutdownNow(); }
}
