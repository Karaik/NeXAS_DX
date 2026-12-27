package com.giga.nexas.controller;

import com.giga.nexas.controller.model.HellEditorReferenceData;
import com.giga.nexas.controller.model.MekaLookupEntry;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * 机体速查表的独立控制器。
 *
 * 负责：
 * 1. 构建速查表列和数据绑定
 * 2. 过滤逻辑
 * 3. 双击填值到当前焦点的 enemyType 字段
 * 4. enemyType 文本变化后实时刷新旁边的名称标签
 * 5. 焦点追踪（activeEnemyTypeField）
 */
public class HellMekaLookupController {

    private static final String DEFAULT_HINT_TEXT = "Select an enemy type, then double-click a unit or press Enter.";
    private static final String ACTIVE_SLOT = "hell-active-slot";

    private final TableView<MekaLookupEntry> mekaLookupTable;
    private final TextField mekaLookupFilterField;
    private final Label mekaLookupHintLabel;
    private final List<TextField> enemyTypeFields;
    private final List<Label> enemyTypeNameLabels;
    private final List<TextField> enemyCountFields;
    private final Supplier<HellEditorReferenceData> referenceDataSupplier;

    private final ObservableList<MekaLookupEntry> mekaLookupItems = FXCollections.observableArrayList();
    private final FilteredList<MekaLookupEntry> filteredMekaEntries = new FilteredList<>(mekaLookupItems, entry -> true);
    private final SortedList<MekaLookupEntry> sortedMekaEntries = new SortedList<>(filteredMekaEntries);

    private TextField activeEnemyTypeField;

    public HellMekaLookupController(
            TableView<MekaLookupEntry> mekaLookupTable,
            TextField mekaLookupFilterField,
            Label mekaLookupHintLabel,
            List<TextField> enemyTypeFields,
            List<Label> enemyTypeNameLabels,
            List<TextField> enemyCountFields,
            Supplier<HellEditorReferenceData> referenceDataSupplier
    ) {
        this.mekaLookupTable = mekaLookupTable;
        this.mekaLookupFilterField = mekaLookupFilterField;
        this.mekaLookupHintLabel = mekaLookupHintLabel;
        this.enemyTypeFields = enemyTypeFields;
        this.enemyTypeNameLabels = enemyTypeNameLabels;
        this.enemyCountFields = enemyCountFields;
        this.referenceDataSupplier = referenceDataSupplier;
    }

    /**
     * 初始化速查表和敌机输入框联动。
     */
    public void setup() {
        configureMekaLookupTable();
        bindEnemyTypeFields();
    }

    /**
     * 用新的机体引用数据刷新速查表。
     */
    public void setMekaEntries(List<MekaLookupEntry> entries) {
        mekaLookupItems.setAll(entries);
        refreshMekaLookupFilter();
    }

    /**
     * 清空速查表数据。
     */
    public void clearMekaEntries() {
        mekaLookupItems.clear();
    }

    /**
     * 刷新全部敌机名称标签。
     */
    public void refreshAllEnemyTypeNames() {
        for (int i = 0; i < enemyTypeFields.size(); i++) {
            refreshEnemyTypeName(i);
        }
    }

    /**
     * 清空全部敌机名称标签。
     */
    public void clearEnemyTypeNames() {
        for (Label label : enemyTypeNameLabels) {
            label.setText("-");
        }
    }

    /**
     * 刷新过滤。
     */
    public void refreshMekaLookupFilter() {
        String filter = mekaLookupFilterField.getText();
        String keyword = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        filteredMekaEntries.setPredicate(entry -> keyword.isEmpty() || entry.getSearchText().contains(keyword));
    }

    private void configureMekaLookupTable() {
        TableColumn<MekaLookupEntry, Number> idColumn = new TableColumn<>("ID");
        idColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getMekaIndex()));
        idColumn.setPrefWidth(70);

        TableColumn<MekaLookupEntry, String> nameColumn = new TableColumn<>("Name");
        nameColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getDisplayTitle()));
        nameColumn.setPrefWidth(180);

        TableColumn<MekaLookupEntry, String> codeColumn = new TableColumn<>("Code");
        codeColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getMekaCodeName()));
        codeColumn.setPrefWidth(140);

        TableColumn<MekaLookupEntry, String> fileColumn = new TableColumn<>(".mek");
        fileColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getMekFileName()));
        fileColumn.setPrefWidth(160);

        mekaLookupTable.getColumns().setAll(List.of(idColumn, nameColumn, codeColumn, fileColumn));
        mekaLookupTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        mekaLookupTable.setPlaceholder(new Label("No meka reference data loaded."));
        mekaLookupTable.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);

        sortedMekaEntries.comparatorProperty().bind(mekaLookupTable.comparatorProperty());
        mekaLookupTable.setItems(sortedMekaEntries);
        mekaLookupTable.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                fillFocusedEnemyTypeFromLookup();
            }
        });
        mekaLookupTable.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                fillFocusedEnemyTypeFromLookup();
                event.consume();
            }
        });
    }

    private void bindEnemyTypeFields() {
        for (int i = 0; i < enemyTypeFields.size(); i++) {
            final int slotIndex = i;
            TextField field = enemyTypeFields.get(i);
            field.textProperty().addListener((obs, oldValue, newValue) -> refreshEnemyTypeName(slotIndex));
            field.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
                if (isFocused) selectSlot(slotIndex);
            });
            field.setOnAction(event -> {
                selectSlot(slotIndex);
                mekaLookupTable.requestFocus();
                if (mekaLookupTable.getSelectionModel().isEmpty()) mekaLookupTable.getSelectionModel().selectFirst();
            });
        }
        mekaLookupHintLabel.setText(DEFAULT_HINT_TEXT);
    }

    private void selectSlot(int slotIndex) {
        activeEnemyTypeField = enemyTypeFields.get(slotIndex);
        activateSlotHighlight(slotIndex);
        mekaLookupHintLabel.setText(buildFocusedHint(slotIndex));
        syncLookupSelectionToEnemyTypeField(activeEnemyTypeField);
    }

    /**
     * 给指定 slot 增加高亮，其它 slot 去掉高亮。
     */
    private void activateSlotHighlight(int slotIndex) {
        for (int i = 0; i < enemyTypeFields.size(); i++) {
            boolean active = i == slotIndex;
            applySlotHighlight(i, active);
        }
    }

    private void applySlotHighlight(int slotIndex, boolean active) {
        if (slotIndex < 0 || slotIndex >= enemyTypeFields.size()) {
            return;
        }
        highlight(enemyTypeFields.get(slotIndex), active);
        if (slotIndex < enemyTypeNameLabels.size()) highlight(enemyTypeNameLabels.get(slotIndex), active);
        if (enemyCountFields != null && slotIndex < enemyCountFields.size()) {
            highlight(enemyCountFields.get(slotIndex), active);
        }
    }

    private void highlight(Node node, boolean active) {
        node.getStyleClass().remove(ACTIVE_SLOT);
        if (active) node.getStyleClass().add(ACTIVE_SLOT);
    }

    /**
     * 清除全部 enemy slot 高亮和提示。
     */
    public void clearActiveEnemySlotHighlight() {
        for (int i = 0; i < enemyTypeFields.size(); i++) {
            applySlotHighlight(i, false);
        }
        activeEnemyTypeField = null;
        mekaLookupHintLabel.setText(DEFAULT_HINT_TEXT);
    }

    private String buildFocusedHint(int slotIndex) {
        return "Enemy slot " + slotIndex + " · Double-click a unit or press Enter to fill this slot.";
    }

    private void fillFocusedEnemyTypeFromLookup() {
        MekaLookupEntry selectedEntry = mekaLookupTable.getSelectionModel().getSelectedItem();
        if (selectedEntry == null || activeEnemyTypeField == null || activeEnemyTypeField.isDisabled()) {
            return;
        }
        activeEnemyTypeField.setText(Integer.toString(selectedEntry.getMekaIndex()));
        activeEnemyTypeField.requestFocus();
        activeEnemyTypeField.positionCaret(activeEnemyTypeField.getText().length());
    }

    private void refreshEnemyTypeName(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= enemyTypeFields.size()) {
            return;
        }
        TextField field = enemyTypeFields.get(slotIndex);
        Label label = enemyTypeNameLabels.get(slotIndex);
        Integer mekaIndex = parseOptionalInteger(field.getText());
        HellEditorReferenceData refData = referenceDataSupplier.get();
        MekaLookupEntry entry = mekaIndex == null || refData == null ? null : refData.getMekaByIndex().get(mekaIndex);
        label.setText(entry == null ? "-" : formatMekaEntryInline(entry));
        if (field == activeEnemyTypeField) {
            syncLookupSelectionToEnemyTypeField(field);
        }
    }

    private void syncLookupSelectionToEnemyTypeField(TextField field) {
        Integer mekaIndex = parseOptionalInteger(field.getText());
        if (mekaIndex == null) {
            mekaLookupTable.getSelectionModel().clearSelection();
            return;
        }

        for (int i = 0; i < sortedMekaEntries.size(); i++) {
            MekaLookupEntry entry = sortedMekaEntries.get(i);
            if (entry.getMekaIndex() == mekaIndex) {
                mekaLookupTable.getSelectionModel().select(i);
                mekaLookupTable.scrollTo(i);
                return;
            }
        }
        mekaLookupTable.getSelectionModel().clearSelection();
    }

    private String formatMekaEntryInline(MekaLookupEntry entry) {
        if (entry == null) {
            return "-";
        }
        String display = entry.getDisplayTitle();
        String code = entry.getMekaCodeName();
        if (code == null || code.isBlank()) {
            return display;
        }
        return display + " [" + code + "]";
    }

    private Integer parseOptionalInteger(String text) {
        String normalized = text == null ? "" : text.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(normalized);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
