package com.giga.nexas.controller;

import com.giga.nexas.controller.HellEmbeddedScriptController.LeaveScriptDecision;
import com.giga.nexas.controller.model.BsdxOverlayResourceSession;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.HellEditorReferenceData;
import com.giga.nexas.controller.model.HellStageDescriptor;
import com.giga.nexas.controller.model.HellStageMetadataDraft;
import com.giga.nexas.controller.model.MainViewMode;
import com.giga.nexas.controller.model.WorkspaceState;
import com.giga.nexas.controller.support.HellEditorReferenceService;
import com.giga.nexas.controller.support.HellEditorUi;
import com.giga.nexas.controller.support.HellMapPreviewChooser;
import com.giga.nexas.controller.support.HellModPackService;
import com.giga.nexas.controller.support.HellScriptDataLoader;
import com.giga.nexas.controller.support.HellScriptEditorService;
import com.giga.nexas.controller.support.HellStageStatusFormatter;
import javafx.concurrent.Task;
import javafx.beans.property.ObjectProperty;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ButtonBar;
import javafx.stage.Window;
import javafx.scene.Node;
import lombok.RequiredArgsConstructor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

/**
 * MainView 内嵌 Hell Script Editor 的模式控制器。
 *
 * <p>这个控制器把主界面切换成 Hell 关卡编辑工作区。
 *
 * <p>控制范围包括：
 * 1. Hell 关卡编辑模式切换
 * 2. `root + mod` 覆盖会话下的关卡树加载
 * 3. 元数据、机体速查、地图预览和内嵌脚本编辑器的联动
 * 4. 关卡元数据保存、追加关卡和脚本回编入口
 */
@RequiredArgsConstructor
public class HellScriptEditorModeController implements ModeController {

    private static final String UPDATE4_PAC_FILE_NAME = "Update4.pac";
    private static final String DEFAULT_PAC_COMPRESS_MODE = "4";

    private final MainViewController view;
    private final WorkspaceState state;
    private final HellScriptDataLoader loader = new HellScriptDataLoader();
    private final HellScriptEditorService editorService = new HellScriptEditorService();
    private final HellEditorReferenceService referenceService = new HellEditorReferenceService();
    private final HellMapPreviewChooser mapPreviewChooser = new HellMapPreviewChooser(referenceService);
    private HellModPackService modPackService = new HellModPackService();

    /**
     * 地图预览控制器，负责预览显示和选择器调用。
     */
    private HellMapPreviewController mapPreviewController;

    /**
     * 机体速查控制器，负责速查表和敌机输入框联动。
     */
    private HellMekaLookupController mekaLookupController;

    /**
     * 元数据表单控制器，负责右侧面板显示、校验和追加关卡区域。
     */
    private HellStageDetailController stageDetailController;

    /**
     * 关卡树控制器，负责树构建、选中状态机和 suppress 逻辑。
     */
    private HellStageTreeController stageTreeController;

    /**
     * 内嵌脚本编辑器控制器，负责脚本生命周期和脏状态确认。
     */
    private HellEmbeddedScriptController embeddedScriptController;

    /**
     * 8 个敌机类型输入框，对应 `HellConfig[3..10]`。
     */
    private List<TextField> enemyTypeFields;

    /**
     * 8 个敌机编号旁边的机体名称标签。
     */
    private List<Label> enemyTypeNameLabels;

    /**
     * 8 个敌机附加参数输入框，对应 `HellConfig[11..18]`。
     */
    private List<TextField> enemyCountFields;

    /**
     * 当前会话下加载到的机体/地图引用快照。
     */
    private HellEditorReferenceData referenceData;
    private boolean restoringInput;
    private String sessionCharset;
    private boolean sfw;
    private volatile boolean packaging;
    private Function<String, MetadataDecision> metadataConfirmation = this::askAboutMetadata;

    /**
     * 初始化 Hell 编辑模式的所有交互。
     */
    public void setup() {
        enemyTypeFields = List.of(
                view.getHellEnemyType0Field(),
                view.getHellEnemyType1Field(),
                view.getHellEnemyType2Field(),
                view.getHellEnemyType3Field(),
                view.getHellEnemyType4Field(),
                view.getHellEnemyType5Field(),
                view.getHellEnemyType6Field(),
                view.getHellEnemyType7Field()
        );
        enemyTypeNameLabels = List.of(
                view.getHellEnemyType0NameLabel(),
                view.getHellEnemyType1NameLabel(),
                view.getHellEnemyType2NameLabel(),
                view.getHellEnemyType3NameLabel(),
                view.getHellEnemyType4NameLabel(),
                view.getHellEnemyType5NameLabel(),
                view.getHellEnemyType6NameLabel(),
                view.getHellEnemyType7NameLabel()
        );
        enemyCountFields = List.of(
                view.getHellEnemyCount0Field(),
                view.getHellEnemyCount1Field(),
                view.getHellEnemyCount2Field(),
                view.getHellEnemyCount3Field(),
                view.getHellEnemyCount4Field(),
                view.getHellEnemyCount5Field(),
                view.getHellEnemyCount6Field(),
                view.getHellEnemyCount7Field()
        );

        mekaLookupController = new HellMekaLookupController(
                view.getHellMekaLookupTable(),
                view.getHellMekaLookupFilterField(),
                view.getHellMekaLookupHintLabel(),
                enemyTypeFields,
                enemyTypeNameLabels,
                enemyCountFields,
                () -> referenceData
        );
        mekaLookupController.setup();
        mapPreviewController = new HellMapPreviewController(
                view.getHellMapPreviewImageView(),
                view.getHellMapPreviewStatusLabel(),
                view.getHellStageMapField(),
                view.getHellMapNameLabel(),
                view.getHellMapResourceLabel(),
                view.getHellEditorStatusLabel(),
                referenceService,
                mapPreviewChooser,
                () -> referenceData,
                () -> state.getBsdxOverlaySession().get(),
                () -> sessionCharset
        );
        mapPreviewController.setup();
        mapPreviewController.setSfw(sfw);
        stageDetailController = new HellStageDetailController(
                view.getHellStageTitleField(),
                view.getHellStageScriptLabel(),
                view.getHellStageLayerLabel(),
                view.getHellStageMapField(),
                view.getHellStageHellLevelField(),
                view.getHellStageShopField(),
                view.getHellStagePortraitField(),
                view.getHellStageBalloonField(),
                view.getHellStageDescriptionArea(),
                enemyTypeFields,
                enemyCountFields,
                view.getOpenSelectedHellScriptButton(),
                view.getSaveHellMetadataButton(),
                view.getAppendHellStageButton(),
                view.getHellAppendBlueprintLabel(),
                view.getHellAppendTitleField(),
                view.getHellAppendScriptHintLabel(),
                mekaLookupController,
                mapPreviewController,
                () -> stageTreeController.getStageCount(),
                this::updateEditorStatusBar
        );
        stageTreeController = new HellStageTreeController(
                view.getHellStageTree(),
                this::onStageSelectionApplied,
                this::confirmCanSwitchToStage
        );
        stageTreeController.setup();
        embeddedScriptController = new HellEmbeddedScriptController(
                view.getHellScriptEditorHost(),
                view.getHellScriptEditorPlaceholderLabel(),
                view.getHellEditorStatusLabel(),
                text -> view.getLogArea().appendText(text + System.lineSeparator()),
                () -> state.getBsdxOverlaySession().get(),
                session -> state.getBsdxOverlaySession().set(session),
                () -> sessionCharset,
                this::refreshAfterEmbeddedCompile,
                this::owner,
                this::showInfo
        );
        embeddedScriptController.clear("Select a stage to edit pseudo code here.");
        stageDetailController.showStageDetails(null);

        view.getOpenSelectedHellScriptButton().setOnAction(event -> reloadCurrentSelectedStageScript());
        view.getSaveHellMetadataButton().setOnAction(event -> saveSelectedStageMetadata());
        view.getAppendHellStageButton().setOnAction(event -> appendSelectedStage());
        view.getPackageHellModButton().setOnAction(event -> packageModDirectory());
        view.getChooseHellMapButton().setOnAction(event -> mapPreviewController.requestOpenChooser());
        view.getHellMekaLookupFilterField().textProperty().addListener((obs, oldValue, newValue) -> mekaLookupController.refreshMekaLookupFilter());
        guardSourceChange(state.getInputDirectory(), "switch resource folders");
        guardSourceChange(state.getEngineType(), "switch engines");
        guardSourceChange(state.getCharset(), "change the character encoding");
    }

    /** Drag-and-drop and engine selection can change the input without going through MainModeManager. */
    private <T> void guardSourceChange(ObjectProperty<T> input, String action) {
        input.addListener((observable, before, after) -> {
            if (restoringInput || state.getMainViewMode().get() != mode()) return;
            if (canLeave(action)) {
                reloadEditorData();
                return;
            }
            restoringInput = true;
            try {
                input.set(before);
            } finally {
                restoringInput = false;
            }
        });
    }

    @Override
    public MainViewMode mode() {
        return MainViewMode.HELL_SCRIPT_EDITOR;
    }

    @Override
    public Node content() {
        return view.getHellScriptEditorPane();
    }

    @Override
    public void activate() {
        reloadEditorData();
    }

    @Override
    public void deactivate() {
        // MainModeManager confirmed all pending edits. Release previews and the BIN model while hidden.
        if (stageDetailController != null) clearEditorState("No BSDX resource directory selected.");
    }

    @Override
    public boolean canLeave(String reason) {
        if (embeddedScriptController == null) return true;
        if (packaging) {
            setEditorStatus("Wait for the current package to finish.", HellEditorUi.WARNING);
            return false;
        }
        String action = "mode-switch".equals(reason) ? "switch modes" : reason;
        return confirmDrafts(action, embeddedScriptController.askBeforeLeaving(action));
    }

    private boolean confirmDrafts(String action, LeaveScriptDecision script) {
        if (script == LeaveScriptDecision.CANCEL) return false;
        MetadataDecision fields = stageDetailController.hasMetadataDraft() || stageDetailController.hasAppendTitleDraft()
                ? metadataConfirmation.apply(action) : MetadataDecision.DISCARD;
        if (fields == MetadataDecision.CANCEL || fields == null) return false;
        if (!embeddedScriptController.applyDecision(script)) return false;
        return fields != MetadataDecision.SAVE || saveSelectedStageMetadata();
    }

    public enum MetadataDecision { SAVE, DISCARD, CANCEL }

    public void setMetadataConfirmationForTest(Function<String, MetadataDecision> confirmation) {
        metadataConfirmation = confirmation == null ? this::askAboutMetadata : confirmation;
    }

    private MetadataDecision askAboutMetadata(String action) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Unsaved stage changes");
        boolean title = stageDetailController.hasAppendTitleDraft();
        boolean fields = stageDetailController.hasMetadataDraft();
        boolean packing = action.startsWith("package");
        boolean appending = action.startsWith("append");
        String message = "You are about to " + action + ".";
        if (appending) {
            message += " The copy will use the new stage title. Save the edited title to the original stage first?";
        } else if (packing) {
            message += " Only saved files are included. Your drafts will stay open.";
        } else if (title) {
            message += " The pending copy title will be discarded, even if you save the current stage.";
        }
        alert.setHeaderText(fields ? "Save changes to the current stage?" : "Discard the pending copy title?");
        alert.setContentText(message);
        var save = new ButtonType("Save metadata");
        var discard = new ButtonType(packing ? "Use saved files" : appending ? "Copy only" : "Discard");
        var cancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().clear();
        if (fields) alert.getButtonTypes().add(save);
        alert.getButtonTypes().addAll(discard, cancel);
        HellEditorUi.attach(alert, owner());
        var result = alert.showAndWait().orElse(cancel);
        return result == save ? MetadataDecision.SAVE
                : result == discard ? MetadataDecision.DISCARD : MetadataDecision.CANCEL;
    }

    /**
     * 树选中确认后的回调入口。
     */
    private void onStageSelectionApplied(HellStageDescriptor stage, Boolean forceScriptReload) {
        stageDetailController.showStageDetails(stage);
        embeddedScriptController.syncToStage(stage, forceScriptReload);
    }

    /**
     * 刷新 Hell 编辑模式数据，并默认回到第一条关卡。
     */
    private void reloadEditorData() {
        if (state.getEngineType().get() != EngineType.BSDX) {
            clearEditorState("Select BALDR SKY DIVEX to edit Hell stages.");
            return;
        }
        Path inputDirectory = state.getInputDirectory().get();
        if (inputDirectory == null || !Files.isDirectory(inputDirectory)) {
            clearEditorState("No BSDX resource directory selected.");
            return;
        }

        try {
            sessionCharset = state.getCharset().get();
            BsdxOverlayResourceSession session = BsdxOverlayResourceSession.open(inputDirectory);
            state.getBsdxOverlaySession().set(session);
            referenceData = loadReferenceDataSafely(session);
            mekaLookupController.setMekaEntries(referenceData.getMekaEntries());

            List<HellStageDescriptor> stages = loader.loadStages(session, sessionCharset);
            view.getPackageHellModButton().setDisable(false);
            view.getChooseHellMapButton().setDisable(stages.isEmpty() || referenceData.getMapEntries().isEmpty());
            stageTreeController.populateStageTree(stages, null);
            view.getHellSessionRootLabel().setText("Root: " + session.getRootDirectory());
            view.getHellSessionModLabel().setText("Mod: " + session.getModDirectory());
            setEditorStatus("Loaded " + stages.size() + " Hell stage entries.", HellEditorUi.READY);
            updateEditorStatusBar(stages.size(), stageTreeController.getSelectedStage());
        } catch (Exception ex) {
            clearEditorState("Failed to load Hell resources: " + ex.getMessage());
        }
    }

    /**
     * 加载机体与地图引用表。
     *
     * <p>引用数据缺失时，关卡树正常显示，速查和预览区域显示空结果。
     */
    private HellEditorReferenceData loadReferenceDataSafely(BsdxOverlayResourceSession session) {
        try {
            return referenceService.loadReferenceData(session, sessionCharset);
        } catch (Exception ex) {
            view.getHellMekaLookupHintLabel().setText("Reference data unavailable: " + ex.getMessage());
            return HellEditorReferenceData.builder()
                    .mekaEntries(List.of())
                    .mekaByIndex(java.util.Map.of())
                    .mapEntries(List.of())
                    .mapById(java.util.Map.of())
                    .build();
        }
    }

    /**
     * 把当前主界面的脚本编辑区切换为选中关卡的脚本。
     */
    private void reloadCurrentSelectedStageScript() {
        if (packaging || !embeddedScriptController.canLeaveCurrentScript("reload the current script from disk")) return;
        try {
            var session = state.getBsdxOverlaySession().get();
            if (session == null) return;
            refreshDescriptors(session.refresh(), false);
            embeddedScriptController.syncToStage(stageTreeController.getSelectedStage(), true);
        } catch (Exception ex) {
            reportError("Could not reload the script", ex);
        }
    }

    /** Do not reconstruct the embedded BIN editor or overwrite a pending copy title. */
    private boolean saveSelectedStageMetadata() {
        var stage = stageTreeController.getSelectedStage();
        var session = state.getBsdxOverlaySession().get();
        if (stage == null || session == null || packaging) return false;
        try {
            var draft = stageDetailController.buildMetadataDraft(stage);
            var refreshed = editorService.saveMetadata(session, sessionCharset, draft);
            refreshDescriptors(refreshed, true);
            setEditorStatus("Saved metadata to mod/HellConfig.dat for stage " + stage.getIndex() + ".", HellEditorUi.READY);
            return true;
        } catch (Exception ex) {
            reportError("Could not save stage metadata", ex);
            return false;
        }
    }

    private void appendSelectedStage() {
        var stage = stageTreeController.getSelectedStage();
        if (stage == null || packaging) return;
        try {
            // Validate the form first. A failed append leaves both drafts and the current selection intact.
            HellStageMetadataDraft draft = stageDetailController.buildMetadataDraft(stage);
            String action = "append a stage";
            var script = embeddedScriptController.askBeforeLeaving(action);
            boolean copyTitle = stageDetailController.hasAppendTitleDraft();
            if (copyTitle && stageDetailController.hasEditedTitle()) {
                if (!confirmDrafts(action, script)) return;
            } else if (!embeddedScriptController.applyDecision(script)) {
                return;
            }
            String targetTitle = copyTitle ? stageDetailController.getAppendTitleText() : null;
            var result = editorService.duplicateStage(state.getBsdxOverlaySession().get(), sessionCharset,
                    stage, targetTitle, draft);
            var stages = loader.loadStages(result.session(), sessionCharset);
            state.getBsdxOverlaySession().set(result.session());
            stageTreeController.populateStageTree(stages, result.stageIndex());
            setEditorStatus("Appended a new stage in " + result.scriptFileName() + ".", HellEditorUi.READY);
        } catch (Exception ex) {
            reportError("Could not append stage", ex);
        }
    }

    /** A successful compile changes the source layer only, even during a pending tree selection. */
    private void refreshAfterEmbeddedCompile() {
        try {
            refreshDescriptors(state.getBsdxOverlaySession().get(), false);
        } catch (Exception ex) {
            throw new IllegalStateException("Refresh failed: " + ex.getMessage(), ex);
        }
    }

    private void refreshDescriptors(BsdxOverlayResourceSession session, boolean savedMetadata) throws Exception {
        var stages = loader.loadStages(session, sessionCharset);
        stageTreeController.refreshDescriptors(stages);
        state.getBsdxOverlaySession().set(session);
        var stage = stageTreeController.getSelectedStage();
        if (stage == null) return;
        if (savedMetadata) stageDetailController.metadataSaved(stage);
        else stageDetailController.updateSource(stage);
    }

    private boolean confirmCanSwitchToStage(HellStageDescriptor nextStage) {
        return !packaging && confirmDrafts("switch stages", embeddedScriptController.askBeforeSwitch(nextStage));
    }

    /**
     * 打包当前 `mod` 目录为 `Update4.pac`。
     *
     * <p>打包前先确认当前脚本没有未回编的脏状态。
     * 只要当前脚本仍然脏，就不会把伪代码直接打包进去。
     */
    private void packageModDirectory() {
        BsdxOverlayResourceSession session = state.getBsdxOverlaySession().get();
        if (session == null) {
            showInfo("Hell Script Editor", "No active BSDX resource session.");
            return;
        }
        if (packaging) return;
        String action = "package the current mod directory";
        var script = embeddedScriptController.askBeforeLeaving(action);
        if (script == LeaveScriptDecision.CANCEL) return;
        MetadataDecision fields = stageDetailController.hasMetadataDraft()
                ? metadataConfirmation.apply(action) : MetadataDecision.DISCARD;
        if (fields == MetadataDecision.CANCEL || fields == null) return;

        Path modDir = session.getModDirectory();
        Path outputPac = modDir.resolve("pac").resolve(UPDATE4_PAC_FILE_NAME);
        String confirmMessage = "Mod directory: " + modDir + "\n"
                + "Output: " + outputPac + "\n\n"
                + (Files.exists(outputPac) ? "The output file already exists and will be overwritten." : "A new file will be created.");
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, confirmMessage, ButtonType.OK, ButtonType.CANCEL);
        confirm.setTitle("Package Update4.pac");
        confirm.setHeaderText("Pack current mod directory into Update4.pac?");
        HellEditorUi.attach(confirm, owner());
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        if (!embeddedScriptController.applyDecision(script)) return;
        if (fields == MetadataDecision.SAVE && !saveSelectedStageMetadata()) return;

        // Only the worker touches the packer. All controls and draft state stay on the JavaFX thread.
        var packer = modPackService;
        var job = new Task<Path>() {
            @Override
            protected Path call() {
                return packer.packModDirectory(modDir, UPDATE4_PAC_FILE_NAME, DEFAULT_PAC_COMPRESS_MODE);
            }
        };
        job.setOnSucceeded(event -> finishPackaging(job.getValue(), null));
        job.setOnFailed(event -> finishPackaging(null, job.getException()));
        job.setOnCancelled(event -> finishPackaging(null, new IllegalStateException("Packaging cancelled.")));
        var worker = new Thread(job, "hell-mod-pack");
        worker.setDaemon(true);
        packaging = true;
        view.getHellScriptEditorPane().setDisable(true);
        setEditorStatus("Packing " + UPDATE4_PAC_FILE_NAME + "…", HellEditorUi.WARNING);
        try {
            worker.start();
        } catch (RuntimeException ex) {
            finishPackaging(null, ex);
        }
    }

    public boolean isPackaging() {
        return packaging;
    }

    private void finishPackaging(Path output, Throwable problem) {
        try {
            view.getHellScriptEditorPane().setDisable(false);
            if (problem == null) setEditorStatus("Packed " + output + ".", HellEditorUi.READY);
            else reportError("Could not pack the mod directory", problem);
        } finally {
            packaging = false;
        }
    }

    /**
     * 清空编辑模式状态。
     */
    private void clearEditorState(String status) {
        state.getBsdxOverlaySession().set(null);
        sessionCharset = null;
        referenceData = null;
        view.getPackageHellModButton().setDisable(true);
        view.getChooseHellMapButton().setDisable(true);
        mekaLookupController.clearMekaEntries();
        view.getHellSessionRootLabel().setText("Root: -");
        view.getHellSessionModLabel().setText("Mod: -");
        setEditorStatus(status, HellEditorUi.ERROR);
        stageTreeController.clear();
        embeddedScriptController.clear("Select a stage to edit pseudo code here.");
        stageDetailController.showStageDetails(null);
        updateEditorStatusBar(0, null);
    }

    /**
     * 同步 Hell 编辑模式顶部与底部状态栏。
     */
    private void updateEditorStatusBar(int stageCount, HellStageDescriptor selectedStage) {
        String summary = HellStageStatusFormatter.formatEditorSummary(stageCount, selectedStage);
        view.getTreeSummaryLabel().setText(summary);
        view.getStatusLabel().setText(summary);
    }

    private void setEditorStatus(String text, String style) {
        HellEditorUi.status(view.getHellEditorStatusLabel(), text, style);
    }

    private void reportError(String description, Throwable problem) {
        String text = description + ": " + problem.getMessage();
        setEditorStatus(text, HellEditorUi.ERROR);
        view.getLogArea().appendText(text + System.lineSeparator());
    }

    private Window owner() {
        return view.getRoot().getScene() == null ? null : view.getRoot().getScene().getWindow();
    }

    private void showInfo(String title, String message) {
        setEditorStatus(message, HellEditorUi.ERROR);
        view.getLogArea().appendText(title + ": " + message + System.lineSeparator());
    }

    /**
     * 暴露内嵌脚本编辑器控制器，供测试验证自动切换和脏状态提示。
     */
    public HellEmbeddedScriptController getEmbeddedScriptController() {
        return embeddedScriptController;
    }

    /**
     * 测试用覆盖打包服务。
     */
    public void setModPackServiceForTest(HellModPackService modPackService) {
        this.modPackService = modPackService == null ? new HellModPackService() : modPackService;
    }

    public void setSfw(boolean enabled) {
        sfw = enabled;
        if (mapPreviewController != null) mapPreviewController.setSfw(enabled);
    }
}
