package com.backtoend.file_management_system;

import com.backtoend.file_management_system.controller.MainController;
import com.backtoend.file_management_system.controller.ModalEngine;
import com.backtoend.file_management_system.error_handling.ErrorHandler;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.logging.LoggingConfig;
import com.backtoend.file_management_system.service.ApplicationShutdown;
import com.backtoend.file_management_system.service.DirectoryHandler;
import com.backtoend.file_management_system.service.ScanImportRewrite;
import com.backtoend.file_management_system.tree.TreeOperationScheduler;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;

/// Main application class and starting point of this application.
/// Defines all app-wide singleton instances, builds the initial stage, and handles application shutdown once all
/// executors and other services have safely shut down or been forcefully terminated.
public class MainApplication extends Application {
    /// Logger instance
    private final static AppLogger logger = AppLogger.getLogger(MainApplication.class);
    /// `Database` singleton instance
    private static final Database db = new Database("filesystem.db", 20);
    /// `DirectoryHandler` singleton instance
    private static final DirectoryHandler dirHandler = new DirectoryHandler(2, 20);
    /// `ScanImportService` singleton
    private static final ScanImportRewrite scanImport = new ScanImportRewrite(30, 5);
    /// `TreeOperationScheduler` singleton
    private static final TreeOperationScheduler treeOperationScheduler = new TreeOperationScheduler(1, 5);
    /// `ModalEngine` singleton instance
    private static final ModalEngine modals = new ModalEngine();
    /// Static instantiation of `MainController`, possibly irrelevant
    private static MainController mainController;

    // deprecated
    private static final ErrorHandler errorHandler = new ErrorHandler();

    @Override
    public void start(Stage stage) throws IOException {
        LoggingConfig.configure();
        ApplicationShutdown.initialize();

        // Loading main application
        logger.debug("Attempting to load main view FXML file");
        FXMLLoader fxml = new FXMLLoader(
                MainApplication.class.getResource("main-view.fxml")
        );
        MainApplication.mainController = fxml.getController();
        Scene scene = new Scene(fxml.load(), 700, 400);

        // Installing the scene on a stack pane; relevant for toasts
        Parent root = scene.getRoot();
        StackPane overlay = new StackPane();
        VBox toastLayer = new VBox(16);
        toastLayer.setAlignment(Pos.BOTTOM_RIGHT);
        toastLayer.setPadding(new Insets(16, 20, 70, 16));
        toastLayer.setPickOnBounds(false);
        overlay.getChildren().addAll(
                root,toastLayer
        );
        StackPane.setAlignment(toastLayer, Pos.BOTTOM_RIGHT);
        scene.setRoot(overlay);

        // Configuring stage
        stage.setTitle("File Management System");
        stage.setScene(scene);
        stage.show();
    }

    // Getters, Setters
    public static Database getDbInstance() {
        return db;
    }
    public static ErrorHandler getErrorHandler() {
        return errorHandler;
    }
    public static DirectoryHandler getDirHandler() { return dirHandler; }
    public static ModalEngine getModalEngine() { return modals; }
    public static ScanImportRewrite getScanImport() { return scanImport; }
    public static TreeOperationScheduler getTreeOperationScheduler() { return treeOperationScheduler; }

    public static void shutDown() {
        ApplicationShutdown.initiateShutdown();
    }
    
    public static void main(String[] args) {
        launch();
    }
}
