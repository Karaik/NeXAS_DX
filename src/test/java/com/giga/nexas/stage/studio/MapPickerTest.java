package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.StageMaps;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MapPickerTest {
    private static GameLibrary library;

    @BeforeAll static void start() throws Exception {
        var folder = Path.of("target/bhe-user-playable/game");
        assumeTrue(Files.isRegularFile(folder.resolve("05ModBfe.pac")));
        library = GameLibrary.open(folder);
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException running) {
            // The desktop test JVM shares its toolkit.
        }
    }

    @Test void textModeFindsEveryMapWithoutReadingArtOrCreatingImageViews() throws Exception {
        fx(() -> {
            AtomicInteger picked = new AtomicInteger(-1);
            try (var view = new MapPicker(library.maps(), 373, NameMode.JP, true,
                    map -> { throw new AssertionError("SFW requested an image"); }, map -> picked.set(map.id()))) {
                layout(view);
                var source = (ComboBox<?>) view.lookup("#map-source");
                var search = (TextField) view.lookup("#map-search");
                var choices = (ListView<?>) view.lookup("#map-list");
                assertEquals(library.mod().contains("bhe_mapB06_HellGate02.map") ? 114 : 112, choices.getItems().size());
                source.getSelectionModel().select(2);
                assertEquals(70, choices.getItems().size());
                source.getSelectionModel().select(0);
                assertEquals(library.maps().size(), choices.getItems().size());
                for (var map : library.maps()) {
                    search.setText(map.key());
                    assertFalse(choices.getItems().isEmpty());
                    search.setText(NameMode.EN.map(map.id()));
                    assertFalse(choices.getItems().isEmpty());
                    search.setText(NameMode.JP.map(map.id()));
                    assertFalse(choices.getItems().isEmpty());
                }
                search.setText("no match anywhere");
                search.fireEvent(new ActionEvent());
                assertEquals(-1, picked.get());
                search.setText("373");
                search.fireEvent(new ActionEvent());
                assertEquals(373, picked.get());
                assertEquals(1, choices.getItems().size());
                layout(view);
                assertTrue(view.lookupAll("*").stream().noneMatch(ImageView.class::isInstance));
                var tile = (Button) view.lookup(".map-choice");
                assertTrue(tile.getText().contains(StageMaps.find(373).japanese()));
                tile.fire();
            }
            return null;
        });
    }

    @Test void gridOnlyDecodesVisibleRowsAndIgnoresAStaleResponse() throws Exception {
        var count = new AtomicInteger();
        var picked = new AtomicReference<GameLibrary.Arena>();
        var first = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var view = fx(() -> {
            var picker = new MapPicker(library.maps(), 1, NameMode.EN, false, map -> {
                if (Platform.isFxApplicationThread()) throw new AssertionError("Decode on UI thread");
                count.incrementAndGet();
                first.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    return null;
                }
                return library.preview(map);
            }, picked::set);
            layout(picker);
            return picker;
        });
        try {
            assertTrue(first.await(5, TimeUnit.SECONDS));
            fx(() -> {
                assertTrue(view.lookupAll(".map-choice").size() <= 28);
                assertEquals(46, ((ListView<?>) view.lookup("#map-list")).getItems().size());
                var filter = (TextField) view.lookup("#map-search");
                filter.setText("373");
                layout(view);
                return null;
            });
            release.countDown();
            var limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
            while (System.nanoTime() < limit && !fx(() -> {
                layout(view);
                var button = (Button) view.lookup("#map-373");
                return button != null && ((ImageView) button.getGraphic()).getImage() != null;
            })) Thread.sleep(25);
            fx(() -> {
                var button = (Button) view.lookup("#map-373");
                assertNotNull(button);
                var icon = (ImageView) button.getGraphic();
                assertNotNull(icon.getImage());
                assertFalse(icon.getImage().isError());
                assertTrue(icon.getImage().getWidth() <= 150);
                button.fire();
                assertEquals(373, picked.get().id());
                return null;
            });
            assertTrue(count.get() < 32, () -> "Unexpected preview count " + count);
        } finally {
            release.countDown();
            fx(() -> { view.close(); return null; });
        }
    }

    private static void layout(MapPicker view) {
        if (view.getScene() == null) new Scene(view, 706, 505).getStylesheets().add(StageStudioApplication.stylesheet());
        view.applyCss();
        view.layout();
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        var result = new FutureTask<>(action);
        Platform.runLater(result);
        return result.get(20, TimeUnit.SECONDS);
    }
}
