package com.giga.nexas;

import com.giga.nexas.controller.MainViewController;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.util.Locale;

public class MainApplication extends Application {
    @Override
    public void start(Stage stage) throws Exception {

        Locale.setDefault(Locale.ENGLISH);
        var mode = new SfwMode(getParameters().getRaw());
        var loader = new FXMLLoader(getClass().getResource("/fxml/MainView.fxml"));
        loader.setControllerFactory(type -> new MainViewController(mode));
        var scene = new Scene(loader.load(), 1000, 720);
        MainViewController controller = loader.getController();
        controller.configureWindow(stage);
        stage.setScene(scene);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
