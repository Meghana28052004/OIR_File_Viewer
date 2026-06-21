package com.oirviewer;

import com.oirviewer.service.AppLogger;
import com.oirviewer.ui.MainView;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class OirExplorerApp extends Application {
    @Override
    public void start(Stage stage) {
        AppLogger logger = new AppLogger();
        MainView mainView = new MainView(stage, logger);
        Scene scene = new Scene(mainView.getRoot(), 1280, 820);
        stage.setTitle("Olympus OIR Explorer");
        stage.setMinWidth(1040);
        stage.setMinHeight(680);
        stage.setScene(scene);
        stage.show();
        logger.info("Application started.");
    }

    public static void main(String[] args) {
        launch(args);
    }
}
