package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStageCompiler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import static com.giga.nexas.stage.studio.StudioControls.*;

/** 编辑时只改变工程。发布动作显式导出到新目录，不覆盖已安装的游戏。 */
final class StudioFiles {
    private final Stage window;
    private final StudioView editor;
    private Path file;

    StudioFiles(Stage window, StudioView editor) {
        this.window = window;
        this.editor = editor;
    }

    private <T> Dialog<T> dialog(String title, double width) {
        Dialog<T> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.initOwner(window);
        dialog.getDialogPane().setPrefWidth(width);
        dialog.getDialogPane().getStylesheets().add(StageStudioApplication.stylesheet());
        dialog.getDialogPane().getStyleClass().add("studio-dialog");
        return dialog;
    }

    private FileChooser projectChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("NeXAS 关卡工程", "*.json"));
        if (file != null && Files.isDirectory(file.getParent())) chooser.setInitialDirectory(file.getParent().toFile());
        return chooser;
    }

    boolean mayDiscard() {
        if (!editor.dirty()) return true;
        var dialog = this.<ButtonType>dialog("工程有未保存的更改", 425);
        dialog.setContentText("是否保存「" + editor.project().name() + "」的修改？");
        var save = new ButtonType("保存", ButtonBar.ButtonData.YES);
        var discard = new ButtonType("不保存", ButtonBar.ButtonData.NO);
        dialog.getDialogPane().getButtonTypes().addAll(save, discard, ButtonType.CANCEL);
        var answer = dialog.showAndWait().orElse(ButtonType.CANCEL);
        return answer == discard || answer == save && save(false);
    }

    void open() {
        var path = projectChooser("打开关卡工程").showOpenDialog(window);
        if (path != null) open(path.toPath());
    }

    void open(Path path) {
        if (path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pac")) {
            importPac(path);
            return;
        }
        if (!mayDiscard()) return;
        try {
            var project = StageProject.read(path);
            editor.load(project);
            file = path.toAbsolutePath();
            editor.message("已打开 " + file.getFileName(), false);
        } catch (IOException | IllegalArgumentException e) {
            editor.message("工程无法打开 · " + e.getMessage(), true);
        }
    }

    void importPac(Path selected) {
        if (editor.library() == null) {
            editor.message("请先连接角色 MOD 所在的游戏目录", true);
            return;
        }
        if (selected == null) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("读取关卡版 05ModBfe.pac");
            chooser.setInitialDirectory(editor.library().game().toFile());
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("NeXAS PAC", "*.pac"));
            var choice = chooser.showOpenDialog(window);
            if (choice == null) return;
            selected = choice.toPath();
        }
        if (!mayDiscard()) return;
        var source = selected;
        var game = editor.library();
        var before = editor.project();
        editor.submit("正在读取关卡和增援脚本…",
                () -> StageImporter.read(game, source, Path.of(System.getProperty("java.io.tmpdir"))), value -> {
                    if (!before.equals(editor.project()) && !mayDiscard()) return;
                    file = null;
                    editor.load(value.project());
                    editor.append(value.append());
                    editor.message("已从 PAC 恢复 " + value.project().stages().size() + " 关。保存时将另存为 JSON", false);
                });
    }

    void example() {
        if (!mayDiscard()) return;
        try {
            editor.load(StageProject.example());
            file = null;
            editor.append(true);
            editor.message("示例已恢复，保存时请选择自己的工程路径", false);
        } catch (IOException e) {
            editor.message(e.getMessage(), true);
        }
    }

    void create() {
        if (!mayDiscard()) return;
        file = null;
        editor.load(new StageProject("新建工程", List.of(StageEdit.empty(1))));
        editor.append(true);
        rename();
    }

    void rename() {
        var d = dialog("重命名工程", 390);
        var input = new TextField(editor.project().name());
        d.getDialogPane().setContent(input);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        d.setOnShown(e -> { input.requestFocus(); input.selectAll(); });
        if (d.showAndWait().orElse(null) == ButtonType.OK) editor.rename(input.getText().strip());
    }

    boolean save(boolean as) {
        Path output = file;
        if (as || output == null) {
            var chooser = projectChooser("保存关卡工程");
            String stem = editor.project().name().replaceAll("[^\\p{L}\\p{N}_. -]", "_");
            chooser.setInitialFileName(stem + ".json");
            var chosen = chooser.showSaveDialog(window);
            if (chosen == null) return false;
            output = chosen.toPath().toAbsolutePath();
        }
        try {
            editor.project().save(output);
            file = output;
            editor.markSaved();
            editor.message("已保存 " + file, false);
            return true;
        } catch (Exception ex) {
            editor.message("保存失败 · " + ex.getMessage(), true);
            return false;
        }
    }

    void connect() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("选择含有 05ModBfe.pac 的游戏目录");
        if (editor.library() != null) chooser.setInitialDirectory(editor.library().game().toFile());
        var chosen = chooser.showDialog(window);
        if (chosen != null) editor.attach(chosen.toPath());
    }

    void export() {
        if (editor.library() == null) {
            connect();
            return;
        }
        var snapshot = editor.project();
        var dlg = this.<ButtonType>dialog("导出关卡包", 475);
        var modes = new ToggleGroup();
        var append = new RadioButton("追加到原版 100 关之后");
        var replace = new RadioButton("覆盖工程指定的原版位置");
        append.setToggleGroup(modes);
        replace.setToggleGroup(modes);
        modes.selectToggle(editor.append() ? append : replace);
        var destination = new ButtonType("选择导出位置", ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(destination, ButtonType.CANCEL);
        var pane = new VBox(12, label(snapshot.name() + "     " + snapshot.stages().size() + " 关", "scene-title"),
                append, note("保留全部原始关卡。工程序号从 1 连续排列，最多追加 " + HellStageCompiler.MAX_APPENDED_STAGES + " 关。"),
                replace, note("以原版 100 关为基础，将工程中的关卡写入对应位置。会沿用这些位置的成绩记录。"),
                new Separator(), note("导出一份完整的 05ModBfe.pac，自动包含本工程和角色资源。上一次导出的关卡会由本工程整体取代。当前安装保持不变。"));
        pane.setPrefWidth(429);
        dlg.getDialogPane().setContent(pane);
        if (dlg.showAndWait().orElse(ButtonType.CANCEL) != destination) return;
        boolean add = append.isSelected();
        editor.append(add);
        var compiler = new HellStageCompiler();
        var issues = add ? compiler.validateAppended(snapshot.stages()) : compiler.validate(snapshot.stages());
        if (!issues.isEmpty()) {
            editor.message(String.join("   ", issues), true);
            return;
        }
        var chooser = new DirectoryChooser();
        chooser.setTitle("选择导出位置，将自动创建独立的关卡目录");
        var chosen = chooser.showDialog(window);
        if (chosen == null) return;
        Path out = chosen.toPath().resolve("NeXAS-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        GameLibrary source = editor.library();
        editor.submit("正在编译、回读并验证关卡包…", () -> StageExporter.export(source, snapshot, out, add), path -> {
            editor.message("关卡包已导出 · " + path, false);
            var done = this.<ButtonType>dialog("关卡包已通过校验", 490);
            var location = new TextField(path.toString());
            location.setEditable(false);
            done.getDialogPane().setContent(new VBox(12, label("05ModBfe.pac", "scene-title"), location,
                    note("关闭游戏并备份旧的 05，再将上面的文件放入同一版角色 MOD 的 game 目录。其他文件保持原样。")));
            done.getDialogPane().getButtonTypes().add(ButtonType.OK);
            done.showAndWait();
        });
    }

    void chooseMap() {
        GameLibrary library = editor.library();
        if (library == null) {
            connect();
            return;
        }
        var dialog = this.<GameLibrary.Arena>dialog("更换地图", 745);
        var input = new TextField();
        input.setPromptText("查找地图编号、名称或文件名");
        var choices = new TilePane(10, 10);
        choices.setPrefColumns(4);
        choices.setPadding(new Insets(4));
        Runnable filter = () -> {
            choices.getChildren().clear();
            String text = input.getText().strip().toLowerCase(Locale.ROOT);
            for (var map : library.maps()) {
                if (!(map + " " + map.key()).toLowerCase(Locale.ROOT).contains(text)) continue;
                var icon = new ImageView(editor.preview(map.id()));
                icon.setPreserveRatio(true);
                icon.setFitHeight(58);
                icon.setFitWidth(125);
                var tile = new Button(map.toString(), icon);
                tile.setContentDisplay(ContentDisplay.TOP);
                tile.setAlignment(Pos.CENTER);
                tile.setGraphicTextGap(9);
                tile.setPrefSize(159, 102);
                tile.setTooltip(new Tooltip(map.key()));
                if (editor.stage().mapId() == map.id()) style(tile, "active");
                tile.setOnAction(e -> { dialog.setResult(map); dialog.close(); });
                choices.getChildren().add(tile);
            }
        };
        input.textProperty().addListener((o, a, b) -> filter.run());
        filter.run();
        var scroll = scroll(choices);
        scroll.setPrefViewportHeight(463);
        dialog.getDialogPane().setContent(new VBox(12, input, scroll,
                note("切换地图会把部署中心移到新地图中部。可再拖动玩家位置微调。")));
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        dialog.setResultConverter(button -> null);
        dialog.showAndWait().ifPresent(map -> {
            if (map.id() == editor.stage().mapId()) return;
            try {
                var terrain = library.terrain(map);
                editor.change(e -> {
                    e.mapId = map.id();
                    e.centerX = (terrain.left() + terrain.right()) / 2;
                    e.centerY = (terrain.top() + terrain.bottom()) / 2 - 200;
                });
                editor.fitMap();
            } catch (IOException ex) {
                editor.message(ex.getMessage(), true);
            }
        });
    }

    void help() {
        var dlg = this.<ButtonType>dialog("关卡工坊 · 操作说明", 505);
        dlg.getDialogPane().getButtonTypes().add(ButtonType.OK);
        var content = new VBox(11,
                label("01    选择关卡", "section-title"),
                note("从左侧选择示例，或新建关卡。关卡设置可修改名称、难度、BGM 和部署中心。游戏文字按 Windows-31J 校验。"),
                label("02    在地图上布阵", "section-title"),
                note("拖动敌机调整位置，按住 Shift 吸附到 16 格。拖动 P 平移整组。双击空地添加敌机。滚轮缩放，拖动空地平移。"),
                label("03    设置增援", "section-title"),
                note("底部选中某一批，右侧编辑触发条件、等待帧数和编队。每关最多 8 种敌机、11 台后备。玩家自由选机。"),
                label("04    保存和导出", "section-title"),
                note("Ctrl+S 保存 JSON 工程，Ctrl+Z / Ctrl+Y 撤销或重做。导出使用已连接的组合版，关卡只能写入新的导出目录。"));
        content.setPrefWidth(450);
        dlg.getDialogPane().setContent(content);
        dlg.showAndWait();
    }
}
