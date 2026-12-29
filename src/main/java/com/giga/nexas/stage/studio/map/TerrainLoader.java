package com.giga.nexas.stage.studio.map;

import com.giga.nexas.stage.game.GameLibrary;

import javafx.application.Platform;
import javafx.scene.image.Image;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Serial terrain requests for one editor. The owner calls request/cancel on
 * the FX thread. Only the current request may publish a result or an error.
 * Cancellation also drops already-queued callbacks after a game or mode change.
 */
public final class TerrainLoader {
    private record Request(GameLibrary game, int map, boolean textOnly) {}

    private final ExecutorService worker;
    private volatile Request active;
    private Future<?> task;

    public TerrainLoader(ExecutorService worker) {
        this.worker = worker;
    }

    public void request(GameLibrary game, int map, boolean textOnly,
                        BiConsumer<GameLibrary.Terrain, Image> ready, Consumer<Exception> error) {
        var request = new Request(game, map, textOnly);
        if (request.equals(active)) return;
        cancel();
        active = request;
        task = worker.submit(() -> {
            if (active != request) return;
            try {
                var arena = game.map(map);
                var terrain = game.terrain(arena);
                if (active != request) return;
                // SFW only needs collision flags. Never decode the image in this mode.
                var image = textOnly ? null : TerrainImage.render(game, arena, terrain);
                Platform.runLater(() -> {
                    if (active != request) return;
                    task = null;
                    ready.accept(terrain, image);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    if (active != request) return;
                    task = null;
                    active = null; // A transient read failure must not block a retry of the same map.
                    error.accept(ex);
                });
            }
        });
    }

    public void cancel() {
        active = null;
        if (task != null) task.cancel(true);
        task = null;
    }
}
