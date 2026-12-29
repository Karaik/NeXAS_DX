package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.studio.names.StageLabels;

import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import static com.giga.nexas.stage.studio.controls.StudioControls.*;

/** Keep the same focus targets while an enemy or the wave timing is edited. */
final class WaveTimeline extends ScrollPane {
    private final HBox steps = row(9);
    private final List<Step> cells = new ArrayList<>();
    private final IntConsumer select;

    WaveTimeline(IntConsumer select) {
        this.select = select;
        setContent(steps);
        setHbarPolicy(ScrollBarPolicy.AS_NEEDED);
        setVbarPolicy(ScrollBarPolicy.NEVER);
        setFitToHeight(true);
        setPannable(true);
        setPrefViewportHeight(70);
        setMinHeight(68);
        setId("waves");
    }

    int update(HellStage stage, int selected) {
        int count = 1 + stage.waves().size();
        if (cells.size() > count) {
            steps.getChildren().remove(count * 2 - 1, steps.getChildren().size());
            cells.subList(count, cells.size()).clear();
        }
        while (cells.size() < count) {
            int index = cells.size();
            if (index > 0) steps.getChildren().add(label("›", "divider-arrow"));
            var step = new Step(index, select);
            cells.add(step);
            steps.getChildren().add(step);
        }
        if (selected == 0) setHvalue(0);
        int total = stage.opening().size();
        cells.get(0).show(total, null, selected == 0);
        for (int i = 1; i < count; i++) {
            var wave = stage.waves().get(i - 1);
            total += wave.enemies().size();
            cells.get(i).show(wave.enemies().size(), wave, selected == i);
        }
        return total;
    }

    private static final class Step extends VBox {
        private final Label title = label("", "wave-title");
        private final Label rule = label("", "wave-rule");
        private final int index;

        Step(int index, IntConsumer select) {
            super(3);
            this.index = index;
            getChildren().addAll(title, rule);
            style(this, "wave");
            setMaxHeight(Region.USE_PREF_SIZE);
            setFocusTraversable(true);
            setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
            setOnMouseClicked(e -> select.accept(index));
            setOnKeyPressed(e -> {
                if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                    select.accept(index);
                    e.consume();
                }
            });
        }

        void show(int size, HellStage.Wave wave, boolean selected) {
            title.setText((index == 0 ? "Start" : "Wave " + index) + "    " + StageLabels.count(size, "unit"));
            if (wave == null) rule.setText("On entry");
            else {
                String trigger = wave.remaining() == 99 ? "Timer" :
                        wave.remaining() == 0 ? "On clear" : "Left ≤ " + wave.remaining();
                rule.setText(trigger + "    " + wave.delay() + " f");
            }
            setAccessibleText(title.getText() + ", " + rule.getText());
            if (selected && !getStyleClass().contains("selected")) style(this, "selected");
            else if (!selected) getStyleClass().remove("selected");
        }
    }
}
