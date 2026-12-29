package com.giga.nexas.stage.studio.map;

import com.giga.nexas.stage.game.GameLibrary;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TerrainLoaderTest {
    private static GameLibrary library;

    @BeforeAll static void start() throws Exception {
        var folder = Path.of("target/bhe-user-playable/game");
        assumeTrue(Files.isRegularFile(folder.resolve("05ModBfe.pac")));
        library = GameLibrary.open(folder);
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException running) {
            // The test suite shares a toolkit. No game window is required.
        }
    }

    private static <T> T fx(Callable<T> code) throws Exception {
        var task = new FutureTask<>(code);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void queuedCallbackCannotLeakAcrossModeChangeOrReattachToTheSameMap() throws Exception {
        var worker = Executors.newSingleThreadExecutor();
        try {
            var loader = new TerrainLoader(worker);
            var events = new ArrayList<String>();
            fx(() -> {
                // Keep the FX queue occupied until each worker has posted its result.
                // The first and last requests are equal but have distinct lifetimes.
                for (boolean textOnly : List.of(true, false, true)) {
                    loader.request(library, 373, textOnly,
                            (terrain, image) -> events.add(image == null ? "flags" : "art"),
                            ex -> events.add(ex.toString()));
                    worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
                }
                return null;
            });
            assertEquals(List.of("flags"), fx(() -> List.copyOf(events)));
            fx(() -> {
                loader.request(library, 374, true, (t, i) -> events.add("late"), e -> events.add("failure"));
                worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
                loader.cancel();
                return null;
            });
            assertEquals(List.of("flags"), fx(() -> List.copyOf(events)));
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    void aFailedMapCanBeRequestedAgain() throws Exception {
        var worker = Executors.newSingleThreadExecutor();
        try {
            var loader = new TerrainLoader(worker);
            var errors = new ArrayList<Exception>();
            for (int attempt = 1; attempt <= 2; attempt++) {
                fx(() -> {
                    loader.request(library, -22, true, (t, i) -> fail("Unknown map"), errors::add);
                    return null;
                });
                worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
                assertEquals(attempt, fx(errors::size));
            }
        } finally {
            worker.shutdownNow();
        }
    }
}
