package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.controller.MainController;
import com.backtoend.file_management_system.logging.AppLogger;
import javafx.application.Platform;

import java.util.concurrent.CompletableFuture;

/// Helper class providing various methods to handle application shutdown
public class ApplicationShutdown {
    private static final AppLogger logger = AppLogger.getLogger(ApplicationShutdown.class);
    private static final CompletableFuture<Void> dbShutdown = MainApplication.getDbInstance().awaitShutdown();
    private static final CompletableFuture<Void> dirHandlerShutdown = MainApplication.getDirHandler().awaitShutdown();
    private static final CompletableFuture<Void> scanImportShutdown = MainApplication.getScanImport().awaitShutdown();
    private static final CompletableFuture<Void> treeOpShutdown = MainApplication.getTreeOperationScheduler().awaitShutdown();

    public static void initialize() {
        dbShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Database service",
                        MainApplication.getDbInstance()::forceShutDown
                ));
        dirHandlerShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Directory Handler service",
                        MainApplication.getDirHandler()::forceShutDown
                ));
        scanImportShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Scan-Import service",
                        MainApplication.getScanImport()::forceShutDown
                ));
        treeOpShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Tree Operation Scheduler",
                        MainApplication.getTreeOperationScheduler()::forceShutDown
                ));
        CompletableFuture.allOf(
                dbShutdown, dirHandlerShutdown,
                scanImportShutdown, treeOpShutdown
        ).thenRun(ApplicationShutdown::terminate);
    }

    public static void beginShutdown() {
        logger.warning("Application shutdown initiated. Shutting down all services.");

    }

    // === Private Helper Methods === \\
    // region
    private static void handleShutdown(Throwable error, String serviceName, Runnable forceShutDown) {
        if (error != null) {
            logger.error("Unable to shut down " + serviceName, error);
            Platform.runLater(forceShutDown);
        } else {
            logger.info("Successfully shut down " + serviceName);
        }
    }

    private static void terminate() {
        logger.info("All services have shut down. Exiting application.");
        Platform.exit();
    }

    private void handleScanImportShutdown() {
        // TODO
    }
    // endregion
}
