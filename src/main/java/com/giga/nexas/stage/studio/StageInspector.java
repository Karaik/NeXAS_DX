package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.ai.NightmareRoster;
import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.campaign.bfe.Ps2Encounter;
import com.giga.nexas.stage.campaign.dx.DxNightmares;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.edit.Formation;
import com.giga.nexas.stage.studio.names.PilotCatalog;
import com.giga.nexas.stage.studio.names.StageLabels;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.util.StringConverter;

import java.nio.charset.Charset;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.UnaryOperator;

import static com.giga.nexas.stage.studio.controls.StudioControls.*;

/** 按当前选择只显示一组字段。开场机和引擎分配的增援采用不同的编辑表单。 */
final class StageInspector extends VBox {
    private final StudioView editor;
    private final VBox body = new VBox(13);
    private final ScrollPane scroll = scroll(body);
    private final Button units;
    private final Button level;
    private boolean stageTab, rebuilding;

    StageInspector(StudioView editor) {
        this.editor = editor;
        style(this, "inspector");
        setPrefWidth(306);
        setMinWidth(267);
        units = stretch(button("Enemies", "Edit units and wave triggers", () -> choose(false), "tab-choice"));
        level = stretch(button("Stage", "Edit the title, map and difficulty", () -> choose(true), "tab-choice"));
        var tabs = style(row(4, units, level), "tabs");
        VBox.setMargin(tabs, new Insets(15, 15, 2, 15));
        body.setPadding(new Insets(14, 17, 18, 17));
        getChildren().addAll(tabs, scroll);
    }

    void selectTab(boolean levelMode) {
        stageTab = levelMode;
        scroll.setVvalue(0);
    }

    void choose(boolean levelMode) {
        selectTab(levelMode);
        refresh();
    }

    void refresh() {
        rebuilding = true;
        try {
            units.getStyleClass().remove("active");
            level.getStyleClass().remove("active");
            (stageTab ? level : units).getStyleClass().add("active");
            body.getChildren().clear();
            if (stageTab) stageFields(editor.stage());
            else unitFields(editor.stage());
        } finally {
            rebuilding = false;
        }
    }

    private void add(Node... nodes) { body.getChildren().addAll(nodes); }

    private HBox title(String text, String count) {
        return row(8, label(text, "section-title"), spacer(), label(count, "mono", "subtle"));
    }

    private void stageFields(HellStage row) {
        add(title("Stage details", "STAGE"));
        var title = editor.names().title(row);
        var briefing = editor.names().briefing(row);
        var preview = new VBox(7, label(title, "section-title"), note(briefing.replace("@n", "\n")));
        var original = new VBox(9, string("In-game title", row.title(), 30, value -> editor.field(e -> e.setTitle(value))),
                string("In-game briefing", row.description(), 210, value -> editor.field(e -> e.setDescription(value))),
                note("Use @n for a line break. The game uses Windows-31J."));
        if (!row.title().equals(StageLabels.title(row)) || !row.description().equals(StageLabels.briefing(row))) {
            var edit = button("Edit in-game text", "Edit the original title and briefing stored in the game", () -> {
                body.getChildren().set(body.getChildren().indexOf(preview), original);
            }, "outline");
            edit.setMaxWidth(Double.MAX_VALUE);
            preview.getChildren().add(edit);
            add(preview);
        } else {
            add(original);
        }
        add(
                pair(number("Stage slot", row.slot(), v -> editor.field(e -> e.setSlot(v))),
                        number("Hell level  0–101", row.level(), v -> editor.field(e -> e.setLevel(v)))),
                pair(number("BGM  0–124", row.bgm(), v -> editor.field(e -> e.setBgm(v))),
                        number("Player EN  0–200", row.playerEnergy(), v -> editor.field(e -> e.setPlayerEnergy(v)))),
                number("Enemy attack (%)", row.enemyAttackPercent(), v -> editor.field(e -> e.setEnemyAttackPercent(v))),
                new Separator(), title("Formation center", "MAP"),
                pair(number("Center X", row.centerX(), v -> editor.field(e -> e.setCenterX(v))),
                        number("Center Y", row.centerY(), v -> editor.field(e -> e.setCenterY(v)))),
                note(editor.sfw() ? "The player starts 400 units below the center. Edit the center to move the formation."
                        : "The player spawns 400 units below the center in their chosen unit. Drag P to move the entire formation."));
        if (editor.append() && Ps2Encounter.v3Finale(row)) {
            add(note("V3 finale. Movement +20%, melee speed +10%, ranged speed +40%. Enemy attack controls damage."));
        } else if (editor.append() && Ps2Encounter.splitPower(row)) {
            add(note("PS2 Hell 35 uses 147% melee and 200% ranged power. Change Enemy attack to override both."));
        }
        var choose = button("Choose Map", "Browse maps", editor::chooseMap);
        choose.setMaxWidth(Double.MAX_VALUE);
        var reset = button("Reset Formation Position", "Keep the offsets and find a clear starting position",
                () -> editor.placeOnMap(row.mapId()));
        reset.setMaxWidth(Double.MAX_VALUE);
        reset.setDisable(editor.library() == null);
        add(choose, reset);
    }

    private void unitFields(HellStage stage) {
        int wave = editor.wave();
        if (wave > 0) {
            var rule = stage.waves().get(wave - 1);
            var left = button("‹", "Move wave earlier", () -> editor.moveWave(-1), "compact");
            var right = button("›", "Move wave later", () -> editor.moveWave(1), "compact");
            left.setDisable(wave == 1);
            right.setDisable(wave == stage.waves().size());
            add(row(7, label("Wave rules", "section-title"), spacer(), left, right,
                    button("Delete Wave", "Remove this wave and all its units", editor::removeWave, "compact", "danger")));
            var mode = new ComboBox<String>();
            mode.getItems().addAll("On clear", "Timer");
            for (int i = 1; i <= 8; i++) mode.getItems().add("Left ≤ " + i);
            mode.getSelectionModel().select(rule.remaining() == 99 ? 1 :
                    rule.remaining() == 0 ? 0 : rule.remaining() + 1);
            mode.setMaxWidth(Double.MAX_VALUE);
            mode.setOnAction(ev -> {
                int n = mode.getSelectionModel().getSelectedIndex();
                int remaining = n == 1 ? 99 : Math.max(0, n - 1);
                editor.change(e -> e.setRemaining(wave, remaining));
            });
            add(pair(new VBox(4, label("Trigger", "hint"), mode),
                    number("Delay (frames)", rule.delay(),
                            v -> editor.field(e -> e.setDelay(wave, v)))),
                    note("Waves run in order. The delay starts when the trigger fires. The game places the entire wave at once."),
                    new Separator());
        }
        var members = editor.members();
        add(title(wave == 0 ? "Starting enemies" : "Wave " + wave, members.size() + " / 8"));
        var list = new VBox(4);
        var selectedHealth = new Label();
        for (int i = 0; i < members.size(); i++) {
            var health = i == editor.unit() ? selectedHealth : new Label();
            list.getChildren().add(unitRow(i, members.get(i), health));
        }
        add(list);
        var plus = button("+ Add Enemy", "Add an enemy to this group", editor::addUnit, "outline");
        plus.setMaxWidth(Double.MAX_VALUE);
        plus.setDisable(members.size() == 8);
        if (wave == 0 && members.size() == 4) {
            var formations = new MenuButton("Formation");
            formations.setTooltip(new Tooltip("Apply a mirrored DiveX layout to the four starting enemies."));
            for (var layout : Formation.values()) {
                var item = new MenuItem(layout.toString());
                item.setOnAction(e -> {
                    editor.change(layout::arrange);
                    editor.fitMap();
                });
                formations.getItems().add(item);
            }
            add(row(7, stretch(plus), formations));
        } else {
            add(plus);
        }
        add(new Separator());
        if (editor.unit() < 0) return;
        int index = editor.unit();
        var current = members.get(index);
        var del = button("Remove", "Remove the selected enemy", editor::removeUnit, "danger", "compact");
        del.setDisable(members.size() == 1);
        add(row(6, label("Unit " + (index + 1), "section-title"), spacer(), del));
        var combo = new ComboBox<Integer>();
        combo.getItems().setAll(PilotCatalog.ids(editor.library()));
        if (!combo.getItems().contains(current.mekaId())) combo.getItems().add(current.mekaId());
        combo.setConverter(new StringConverter<>() {
            @Override public String toString(Integer id) {
                return id == null ? "" : "%03d    %s".formatted(id, editor.unitName(id));
            }
            @Override public Integer fromString(String value) { throw new UnsupportedOperationException(); }
        });
        combo.setValue(current.mekaId());
        combo.setMaxWidth(Double.MAX_VALUE);
        combo.setVisibleRowCount(12);
        combo.setOnAction(e -> {
            int id = combo.getValue();
            editor.change(draft -> {
                var old = draft.enemy(wave, index);
                draft.enemy(wave, index, new Enemy(id, old.x(), old.y(), old.health(), old.energy()));
            });
        });
        var durability = number("Durability", current.health(), value -> {
            updateUnit(old -> new Enemy(old.mekaId(), old.x(), old.y(), value, old.energy()));
            selectedHealth.setText(Integer.toString(value));
        });
        durability.getChildren().get(1).setId("unit-health");
        add(combo, pair(durability,
                number("Initial EN", current.energy(), value -> updateUnit(old ->
                        new Enemy(old.mekaId(), old.x(), old.y(), old.health(), value)))));
        if (wave == 0) {
            add(pair(number("X offset", current.x(), v -> updateUnit(old ->
                            new Enemy(old.mekaId(), v, old.y(), old.health(), old.energy()))),
                    number("Y offset", current.y(), v -> updateUnit(old ->
                            new Enemy(old.mekaId(), old.x(), v, old.health(), old.energy())))));
        }
        add(row(8, label("CPU   10", "small-tag"),
                label(cpuLabel(editor.stage(), editor.append(), current.mekaId()), "hint")));
    }

    static String cpuLabel(HellStage stage, boolean appended, int id) {
        if (appended && Ps2Encounter.usesDonorDefault(stage, id)) return "DEFAULT  ·  V3 AI";
        if (appended && Ps2Encounter.recognises(stage)) return "BFE_HELL  ·  PS2 AI";
        if (appended && DxNightmares.matches(stage) && stage.slot() == 100) {
            return id == 8 ? "LIGHT  ·  Original AI" : "Default AI";
        }
        boolean custom = HellPilotAi.supports(id) || appended && NightmareStages.usesSpecialAi(stage)
                && NightmareRoster.profile(id) > 0;
        return custom ? "HELL_EX  ·  Custom AI" : "Default AI";
    }

    private void updateUnit(UnaryOperator<Enemy> op) {
        int wave = editor.wave(), index = editor.unit();
        editor.field(e -> e.enemy(wave, index, op.apply(e.enemy(wave, index))));
    }

    private HBox unitRow(int index, Enemy unit, Label health) {
        var key = label("%02d".formatted(index + 1), "mono", "subtle");
        var name = stretch(label(editor.unitName(unit.mekaId()), "unit-name"));
        name.setMinWidth(42);
        health.setText(Integer.toString(unit.health()));
        var item = style(row(8, key, name, style(health, "mono", "subtle")), "unit-row");
        if (!editor.sfw()) {
            var icon = new ImageView(editor.portrait(unit.mekaId()));
            icon.setPreserveRatio(true);
            icon.setFitHeight(27);
            icon.setFitWidth(40);
            var thumbnail = new StackPane(icon);
            thumbnail.setMinSize(32, 29);
            item.getChildren().add(1, thumbnail);
        }
        if (index == editor.unit()) style(item, "selected");
        item.setFocusTraversable(true);
        item.setAccessibleText(name.getText());
        item.setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
        item.setOnMouseClicked(e -> editor.pickUnit(index));
        item.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER || e.getCode() == javafx.scene.input.KeyCode.SPACE) {
                editor.pickUnit(index);
                e.consume();
            }
        });
        return item;
    }

    private static HBox pair(VBox left, VBox right) {
        left.setPrefWidth(112);
        right.setPrefWidth(112);
        left.setMinWidth(68);
        right.setMinWidth(68);
        return row(10, stretch(left), stretch(right));
    }

    private VBox number(String name, int current, IntConsumer changed) {
        var field = new TextField(String.valueOf(current));
        field.setPrefColumnCount(5);
        style(field, "numeric");
        commit(field, value -> changed.accept(Integer.parseInt(value.strip())));
        return new VBox(4, label(name, "hint"), field);
    }

    private VBox string(String name, String current, int maxBytes, Consumer<String> changed) {
        TextInputControl field;
        if (maxBytes > 30) {
            var area = new TextArea(current);
            area.setWrapText(true);
            area.setPrefRowCount(3);
            area.setPrefColumnCount(13);
            field = area;
        } else field = new TextField(current);
        var count = label("", "mono", "subtle");
        Runnable update = () -> count.setText(field.getText().getBytes(Charset.forName("windows-31j")).length + "/" + maxBytes);
        update.run();
        field.textProperty().addListener((o, a, b) -> update.run());
        commit(field, text -> changed.accept(text.replace("\r\n", "\n").replace("\n", "@n")));
        return new VBox(4, row(4, label(name, "hint"), spacer(), count), field);
    }

    private void commit(TextInputControl input, Consumer<String> apply) {
        final String[] last = {input.getText()};
        Runnable submit = () -> {
            if (rebuilding || last[0].equals(input.getText())) return;
            try {
                apply.accept(input.getText());
                last[0] = input.getText();
            } catch (IllegalArgumentException ex) {
                input.setText(last[0]);
                editor.message(ex instanceof NumberFormatException ? "Enter a whole number." : errorText(ex), true);
            }
        };
        input.focusedProperty().addListener((obs, a, focused) -> { if (!focused) submit.run(); });
        if (input instanceof TextField field) field.setOnAction(e -> submit.run());
    }
}
