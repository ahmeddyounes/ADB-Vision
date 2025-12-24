package com.adbvision;

import com.adbvision.controller.MainController;
import com.adbvision.util.AdbPathResolver;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

public class App extends Application {

    private static final Logger log = LoggerFactory.getLogger(App.class);
    private MainController controller;

    @Override
    public void start(Stage primaryStage) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/main.fxml"));
            Parent root = loader.load();
            controller = loader.getController();

            Scene scene = new Scene(root, 800, 600);
            scene.getStylesheets().add(getClass().getResource("/css/style.css").toExternalForm());

            primaryStage.setTitle("ADB Vision - STB Controller");
            primaryStage.setScene(scene);
            primaryStage.setMinWidth(700);
            primaryStage.setMinHeight(500);
            primaryStage.show();

            log.info("Application started");

        } catch (IOException e) {
            log.error("Failed to start application", e);
            throw new RuntimeException("Failed to load FXML", e);
        }
    }

    @Override
    public void stop() {
        log.info("Application stopping");
        if (controller != null) {
            controller.shutdown();
        }
        AdbPathResolver.cleanup();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
