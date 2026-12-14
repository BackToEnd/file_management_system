package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.util.IRequiresShutdown;
import javafx.application.Platform;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/// Helper class providing various methods to handle application shutdown
public class ApplicationShutdown {
    private static final AppLogger logger = AppLogger.getLogger(ApplicationShutdown.class);
    private static final CompletableFuture<Void> dbShutdown = MainApplication.getDbInstance().getShutdownFuture();
    private static final CompletableFuture<Void> dirHandlerShutdown = MainApplication.getDirHandler().getShutdownFuture();
    private static final CompletableFuture<Void> scanImportShutdown = MainApplication.getScanImport().getShutdownFuture();
    private static final CompletableFuture<Void> treeOpShutdown = MainApplication.getTreeOperationScheduler().getShutdownFuture();
    private static final ExecutorService shutdownExecutor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("shutdown-worker-", 1).factory()
    );
    private static Instant shutdownInitiatedAt;

    public static void initialize() {
        dbShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Database service",
                        MainApplication.getDbInstance()::forceShutdown
                ));
        dirHandlerShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Directory Handler service",
                        MainApplication.getDirHandler()::forceShutdown
                ));
        scanImportShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Scan-Import service",
                        MainApplication.getScanImport()::forceShutdown
                ));
        treeOpShutdown.whenComplete((result, error) ->
                handleShutdown(
                        error, "Tree Operation Scheduler",
                        MainApplication.getTreeOperationScheduler()::forceShutdown
                ));
        CompletableFuture.allOf(
                dbShutdown, dirHandlerShutdown,
                scanImportShutdown, treeOpShutdown
        ).handleAsync((result, error) -> {
            if (error != null) {
                logger.error(
                        "One or more services have failed to shut down:",
                        "initialize",
                        ApplicationShutdown.class.getName(),
                        unwrapException(error)
                );
                if (!shutDownSuccessfully(MainApplication.getDbInstance())) {
                    // TODO
                }
                if (!shutDownSuccessfully(MainApplication.getDirHandler())) {
                    // TODO
                }
                if (!shutDownSuccessfully(MainApplication.getScanImport())) {
                    // TODO
                }
                if (!shutDownSuccessfully(MainApplication.getTreeOperationScheduler())) {
                    // TODO
                }
            } else {
                long shutdownTimer = shutdownInitiatedAt
                        .minusSeconds(Instant.now().getEpochSecond())
                        .getEpochSecond();
                logger.info(
                        "All services shut down within " + shutdownTimer + "s",
                        "initialize",
                        ApplicationShutdown.class.getName()
                );
                terminate();
            }
            return null;
        }, shutdownExecutor);
    }

    public static void beginShutdown() {
        logger.warning("Application shutdown initiated. Shutting down all services.");

    }

    // === Private Helper Methods === \\
    // region
    private static void handleScanImport() {
        ScanImportRewrite scanImport = MainApplication.getScanImport();
        shutdownService(scanImport);
        CompletableFuture.supplyAsync(() -> {
            return awaitTermination(scanImport);
        }, shutdownExecutor)
                .handle((result, error) -> {
                    handleAwaitTerminationResult(error, scanImport);
                    return (result != null) ? result
                            : scanImport.getAvailability() == IRequiresShutdown.AvailabilityStatus.OFFLINE;
                })
                .thenApplyAsync((result) -> {
                    if (!result) {
                        return handleTerminationTimeout(scanImport);
                    }
                    return true;
                }, shutdownExecutor)
                .handle((result, error) -> {

                })
    }

    private static boolean shutDownSuccessfully(IRequiresShutdown handle) {
        CompletableFuture<Void> shutdownResult = handle.getShutdownFuture();
        if (shutdownResult.isCompletedExceptionally()) {
            logger.error(
                    "Service " + handle.getClass().getName() + " failed to shut down:",
                    "handleShutdownFuture",
                    ApplicationShutdown.class.getName(),
                    unwrapException(shutdownResult.exceptionNow())
            );
            return false;
        } else {
            logger.info(
                    "Service " + handle.getClass().getName() + " shut down successfully",
                    "handleShutdownFuture",
                    ApplicationShutdown.class.getName()
            );
            return true;
        }
    }

    private static Throwable unwrapException(Throwable exception) {
        while (exception instanceof CompletionException
        && exception.getCause() != null) {
            exception = exception.getCause();
        }
        return exception;
    }

    // TODO: Actually allow user input here
    private static boolean userDemandsForceQuitting(IRequiresShutdown instance) {
        logger.info(
                "Service " + instance.getClass().getName()
                + " has taken too long to shut down. Forcing shut-down."
        );
        return true;
    }

    private static void handleShutdown(Throwable error, String serviceName, Runnable forceShutDown) {
        if (error != null) {
            logger.error("Unable to shut down " + serviceName, error);
            Platform.runLater(forceShutDown);
        } else {
            logger.info("Successfully shut down " + serviceName);
        }
    }

    private static void shutdownService(IRequiresShutdown instance) {
        instance.initiateShutdown();
        instance.unlimitedAwaitTermination(shutdownExecutor);
    }

    private static boolean awaitTermination(IRequiresShutdown instance) {
        boolean threw = false;
        try {
            return instance.timedAwaitTermination();
        } catch (InterruptedException e) {
            logger.error("Interrupted while shutting down service: " + instance.getClass().getName(), e);
            threw = true;
            return instance.getAvailability() == IRequiresShutdown.AvailabilityStatus.OFFLINE;
        } finally {
            if (threw) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void handleAwaitTerminationResult(Throwable error, IRequiresShutdown instance) {
        if (error != null) {
            logger.error(
                    "Attempting to shut down " + instance.getClass().getName()
                    + " threw:",
                    "handleAwaitTerminationResult",
                    ApplicationShutdown.class.getName(),
                    error
            );
        }
    }

    private static boolean handleTerminationTimeout(IRequiresShutdown instance) {
        Platform.runLater(instance::forceShutdown);
        return awaitTermination(instance);
    }

    private static void terminate() {
        logger.info("All services have shut down. Exiting application.");
        Platform.exit();
    }
    // endregion
}
