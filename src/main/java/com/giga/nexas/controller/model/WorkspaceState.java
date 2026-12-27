package com.giga.nexas.controller.model;

import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import lombok.AccessLevel;
import lombok.Getter;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Window-owned state. Submit work, replace scans and close on the JavaFX thread. */
@Getter
public class WorkspaceState implements AutoCloseable {

    private final ObjectProperty<Path> inputDirectory = new SimpleObjectProperty<>();
    private final ObjectProperty<Path> outputDirectory = new SimpleObjectProperty<>();
    private final ObjectProperty<EngineType> engineType = new SimpleObjectProperty<>(EngineType.BSDX);
    private final ObjectProperty<String> charset = new SimpleObjectProperty<>(EngineType.BSDX.getDefaultCharset());
    private final ObjectProperty<MainViewMode> mainViewMode = new SimpleObjectProperty<>(MainViewMode.WORKSPACE);
    private final ObjectProperty<BsdxOverlayResourceSession> bsdxOverlaySession = new SimpleObjectProperty<>();
    private final ObservableList<WorkspaceCategory> categories = FXCollections.observableArrayList();

    // An edited field may no longer describe the last committed directory.
    private final BooleanProperty inputCommitted = new SimpleBooleanProperty();
    private final BooleanProperty outputCommitted = new SimpleBooleanProperty();
    @Getter(AccessLevel.NONE) private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper();
    @Getter(AccessLevel.NONE) private final ReadOnlyBooleanWrapper scanning = new ReadOnlyBooleanWrapper();
    @Getter(AccessLevel.NONE) private final ReadOnlyBooleanWrapper closed = new ReadOnlyBooleanWrapper();
    private final BooleanBinding locked = busy.or(closed);
    private final BooleanBinding unavailable = locked.or(scanning)
            .or(inputCommitted.not()).or(outputCommitted.not())
            .or(inputDirectory.isNull()).or(outputDirectory.isNull())
            .or(mainViewMode.isNotEqualTo(MainViewMode.WORKSPACE));

    private String scanError;
    @Getter(AccessLevel.NONE) private Task<?> active;
    @Getter(AccessLevel.NONE) private final ThreadPoolExecutor worker = new ThreadPoolExecutor(
            0, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
                var thread = new Thread(runnable, "nexas-workspace");
                thread.setDaemon(true);
                return thread;
            });

    public boolean isBusy() { return busy.get(); }
    public boolean isScanning() { return scanning.get(); }
    public boolean isClosed() { return closed.get(); }
    public ReadOnlyBooleanProperty busyProperty() { return busy.getReadOnlyProperty(); }
    public ReadOnlyBooleanProperty scanningProperty() { return scanning.getReadOnlyProperty(); }

    public void clearCategories() {
        categories.clear();
    }

    /** At most one scan can be awaiting execution. Its predecessor may finish late. */
    public void scan(Task<List<WorkspaceCategory>> task, Consumer<List<WorkspaceCategory>> success,
                     Consumer<Throwable> failure) {
        if (locked.get()) return;
        cancelActive();
        scanError = null;
        submit(task, scanning, success, error -> {
            scanError = "Scan failed · " + error.getMessage();
            failure.accept(error);
        });
    }

    public <T> void convert(Task<T> task, Consumer<T> success, Consumer<Throwable> failure) {
        if (!unavailable.get()) submit(task, busy, success, failure);
    }

    private <T> void submit(Task<T> task, ReadOnlyBooleanWrapper running, Consumer<T> success,
                            Consumer<Throwable> failure) {
        active = task;
        task.setOnSucceeded(event -> finish(task, running, () -> success.accept(task.getValue())));
        task.setOnFailed(event -> finish(task, running, () -> failure.accept(task.getException())));
        task.setOnCancelled(event -> finish(task, running, () -> {}));
        running.set(true);
        // A state listener may close the window synchronously.
        if (active == task) worker.execute(task);
    }

    private void finish(Task<?> task, ReadOnlyBooleanWrapper running, Runnable done) {
        if (active != task) return;
        active = null;
        try {
            done.run();
        } finally {
            if (active == null) running.set(false);
        }
    }

    private void cancelActive() {
        Task<?> previous = active;
        active = null;
        if (previous != null) {
            previous.cancel(true);
            worker.remove(previous);
        }
    }

    @Override public void close() {
        if (isClosed()) return;
        closed.set(true);
        cancelActive();
        worker.shutdownNow();
        scanning.set(false);
        busy.set(false);
    }
}
