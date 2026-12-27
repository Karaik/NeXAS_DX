package com.giga.nexas.controller;

import com.giga.nexas.controller.model.BsdxOverlayResourceSession;
import com.giga.nexas.controller.model.HellStageDescriptor;
import com.giga.nexas.controller.support.HellEditorUi;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Window;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Hell 内嵌脚本编辑器生命周期控制器。
 *
 * <p>负责脚本编辑器的创建、切换、脏状态确认和清理。
 */
public class HellEmbeddedScriptController {

    private final StackPane editorHost;
    private final Label placeholderLabel;
    private final Label editorStatusLabel;
    private final Consumer<String> logAppender;
    private final Supplier<BsdxOverlayResourceSession> sessionSupplier;
    private final Consumer<BsdxOverlayResourceSession> sessionUpdater;
    private final Supplier<String> charsetSupplier;
    private final Runnable afterCompileCallback;
    private final Supplier<Window> ownerWindowSupplier;
    private final BiConsumer<String, String> infoShower;

    private BinPseudoEditorController.EmbeddedEditorHandle embeddedEditorHandle;
    private Path documentRoot;
    private String documentCharset;
    private long revision;
    private LeaveScriptConfirmationHandler leaveScriptConfirmationHandler = this::showLeaveScriptConfirmation;

    public HellEmbeddedScriptController(
            StackPane editorHost,
            Label placeholderLabel,
            Label editorStatusLabel,
            Consumer<String> logAppender,
            Supplier<BsdxOverlayResourceSession> sessionSupplier,
            Consumer<BsdxOverlayResourceSession> sessionUpdater,
            Supplier<String> charsetSupplier,
            Runnable afterCompileCallback,
            Supplier<Window> ownerWindowSupplier,
            BiConsumer<String, String> infoShower
    ) {
        this.editorHost = editorHost;
        this.placeholderLabel = placeholderLabel;
        this.editorStatusLabel = editorStatusLabel;
        this.logAppender = logAppender;
        this.sessionSupplier = sessionSupplier;
        this.sessionUpdater = sessionUpdater;
        this.charsetSupplier = charsetSupplier;
        this.afterCompileCallback = afterCompileCallback;
        this.ownerWindowSupplier = ownerWindowSupplier;
        this.infoShower = infoShower;
    }

    /**
     * 把内嵌脚本编辑器同步到指定关卡。
     */
    public void syncToStage(HellStageDescriptor stage, boolean forceReload) {
        String file = stage == null ? null : stage.getScriptFileName();
        var session = sessionSupplier.get();
        if (session == null || file == null || file.isBlank()) {
            clear("Selected stage has no script file.");
            return;
        }
        if ("__GLOBAL.bin".equalsIgnoreCase(file) || "Hell.bin".equalsIgnoreCase(file)) {
            clear("The selected entry is not a stage script.");
            return;
        }
        if (sameDocument(file)) {
            if (forceReload) {
                if (embeddedEditorHandle.controller().reloadAfterConfirmation()) {
                    HellEditorUi.status(editorStatusLabel, "Reloaded " + file + ".", HellEditorUi.READY);
                } else {
                    HellEditorUi.status(editorStatusLabel, "Could not reload " + file + ".", HellEditorUi.ERROR);
                }
            }
            return;
        }
        // Partial flat folders are supported. Selecting a missing script must not open a modal error.
        if (session.resolveReadPath(file).isEmpty()) {
            clear("Script not found: " + file);
            return;
        }

        try {
            long token = ++revision;
            documentRoot = session.getRootDirectory();
            documentCharset = charsetSupplier.get();
            embeddedEditorHandle = BinPseudoEditorController.createEmbeddedEditor(
                    file,
                    () -> resolveScriptReadPath(token, file),
                    () -> resolveScriptCompileOutputPath(token, file),
                    documentCharset,
                    logAppender,
                    () -> refreshOverlay(token)
            );
            if (embeddedEditorHandle.controller().getLoadedPath() == null) {
                clear("Could not read " + file + ".");
                return;
            }
            editorHost.getChildren().setAll(embeddedEditorHandle.root());
            HellEditorUi.status(editorStatusLabel, "Loaded " + file + ".", HellEditorUi.READY);
        } catch (Exception ex) {
            clear("Failed to load current stage script.");
            infoShower.accept("Hell Script Editor", "Failed to load stage script: " + ex.getMessage());
        }
    }

    private boolean sameDocument(String name) {
        var session = sessionSupplier.get();
        return embeddedEditorHandle != null && session != null && name != null
                && session.getRootDirectory().equals(documentRoot)
                && Objects.equals(charsetSupplier.get(), documentCharset)
                && name.equalsIgnoreCase(embeddedEditorHandle.controller().getDocumentLogicalName());
    }

    /**
     * 把脚本编辑区恢复成占位状态。
     */
    public void clear(String message) {
        revision++;
        documentRoot = null;
        documentCharset = null;
        embeddedEditorHandle = null;
        placeholderLabel.setText(message);
        editorHost.getChildren().setAll(placeholderLabel);
    }

    /**
     * 判断切换到指定关卡前是否允许离开当前脚本。
     */
    public boolean canSwitchToStage(HellStageDescriptor nextStage) {
        return applyDecision(askBeforeSwitch(nextStage));
    }

    LeaveScriptDecision askBeforeSwitch(HellStageDescriptor nextStage) {
        String file = nextStage == null ? null : nextStage.getScriptFileName();
        if (sameDocument(file)) return LeaveScriptDecision.DISCARD;
        return askBeforeLeaving(file == null ? "switch stages" : "switch to " + file);
    }

    public boolean canLeaveCurrentScript(String actionDescription) {
        return applyDecision(askBeforeLeaving(actionDescription));
    }

    /** Collect both form and script decisions before saving either draft. */
    LeaveScriptDecision askBeforeLeaving(String action) {
        if (embeddedEditorHandle == null || !embeddedEditorHandle.controller().hasUnsavedChanges()) {
            return LeaveScriptDecision.DISCARD;
        }
        return leaveScriptConfirmationHandler.confirm(embeddedEditorHandle.controller().getDocumentLogicalName(), action);
    }

    boolean applyDecision(LeaveScriptDecision decision) {
        // DISCARD only gives permission. The old editor survives until the requested action succeeds.
        return decision == LeaveScriptDecision.DISCARD
                || (decision == LeaveScriptDecision.COMPILE && embeddedEditorHandle.controller().compileCurrentDocument());
    }

    /**
     * 暴露当前内嵌编辑器句柄，供测试验证自动切换和脏状态提示。
     */
    public BinPseudoEditorController.EmbeddedEditorHandle getEmbeddedEditorHandle() {
        return embeddedEditorHandle;
    }

    /**
     * 测试用覆盖离开脚本确认器。
     */
    public void setLeaveScriptConfirmationHandlerForTest(LeaveScriptConfirmationHandler handler) {
        this.leaveScriptConfirmationHandler = handler == null ? this::showLeaveScriptConfirmation : handler;
    }

    private BsdxOverlayResourceSession currentSession(long token) {
        var current = sessionSupplier.get();
        if (token != revision || current == null || !current.getRootDirectory().equals(documentRoot)) {
            throw new IllegalStateException("The selected script belongs to a different resource folder.");
        }
        return current;
    }

    private Path resolveScriptReadPath(long token, String name) {
        var session = currentSession(token);
        var indexed = session.resolveReadPath(name);
        // The BIN toolbar also has its own Reload button. An external overlay may have arrived
        // or disappeared since this folder was indexed. Only rescan when the active layer changes.
        Path mod = session.getModDirectory().resolve(indexed.map(Path::getFileName).orElse(Path.of(name)));
        if (session.isOverridden(name) != Files.isRegularFile(mod, LinkOption.NOFOLLOW_LINKS)) {
            refreshOverlay(token);
            indexed = currentSession(token).resolveReadPath(name);
        }
        return indexed.orElseThrow(() -> new IllegalStateException("Missing script file: " + name));
    }

    private Path resolveScriptCompileOutputPath(long token, String name) {
        var session = currentSession(token);
        Path output = session.getModDirectory();
        if (!Files.isDirectory(output, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Missing mod folder: " + output);
        }
        // Returning the target must not copy an uncompiled script into the overlay.
        Path source = resolveScriptReadPath(token, name);
        if (!source.equals(embeddedEditorHandle.controller().getLoadedPath())) {
            throw new IllegalStateException("The active script layer changed. Reload the script before compiling.");
        }
        Path path = output.resolve(source.getFileName());
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Expected a regular script file: " + path);
        }
        return path;
    }

    private void refreshOverlay(long token) {
        try {
            sessionUpdater.accept(currentSession(token).refresh());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        afterCompileCallback.run();
    }

    private LeaveScriptDecision showLeaveScriptConfirmation(String scriptFileName, String actionDescription) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        ButtonType compileButton = new ButtonType("Compile Back");
        ButtonType discardButton = new ButtonType(actionDescription.startsWith("package") ? "Use saved script" : "Discard");
        ButtonType cancelButton = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(compileButton, discardButton, cancelButton);
        HellEditorUi.attach(alert, ownerWindowSupplier.get());
        alert.setTitle("Unsaved script changes");
        alert.setHeaderText("The current script has unsaved changes.");
        alert.setContentText("Script: " + scriptFileName + "\nNext action: " + actionDescription);

        ButtonType chosen = alert.showAndWait().orElse(cancelButton);
        if (chosen == compileButton) {
            return LeaveScriptDecision.COMPILE;
        }
        if (chosen == discardButton) {
            return LeaveScriptDecision.DISCARD;
        }
        return LeaveScriptDecision.CANCEL;
    }

    public enum LeaveScriptDecision {
        COMPILE,
        DISCARD,
        CANCEL
    }

    @FunctionalInterface
    public interface LeaveScriptConfirmationHandler {
        LeaveScriptDecision confirm(String scriptFileName, String actionDescription);
    }
}
