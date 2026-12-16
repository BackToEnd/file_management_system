package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.tree.TreeOperationScheduler;
import com.backtoend.file_management_system.util.IRequiresShutdown;
import javafx.application.Platform;

import javax.swing.plaf.basic.ComboPopup;
import java.text.MessageFormat;
import java.time.Instant;
import java.util.HashMap;
import java.util.concurrent.*;

/// Helper class providing various methods to handle application shutdown
/// @author Rogue049
public class ApplicationShutdown {
    private static final AppLogger logger = AppLogger.getLogger(ApplicationShutdown.class);
    private static final Database db = MainApplication.getDbInstance();
    private static final DirectoryHandler dir = MainApplication.getDirHandler();
    private static final ScanImportRewrite scan = MainApplication.getScanImport();
    private static final TreeOperationScheduler tree = MainApplication.getTreeOperationScheduler();
    private static final ExecutorService shutdownExecutor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("shutdown-worker-", 1).factory()
    );
    private static Instant shutdownInitiatedAt;
    private static final HashMap<IRequiresShutdown, ShutdownState> serviceStates = new HashMap<>();

    private ApplicationShutdown() { }

    enum ShutdownState {
        RUNNING,        /// Service is still running, no shutdown was initiated
        TIMED_WAITING,  /// Service is being shut down, initial waiting grace period started
        TIMED_FAILED,   /// Shutdown timeout was exceeded without the service being shut down
        FORCING,        /// Service is being forced to shut down
        FORCING_FAILED, /// Shutdown timeout was exceeded after shutdown was forced
        REATTEMPTING,   /// Re-attempting the initial waiting period before attempting to force a shutdown
        EXCEPTIONAL,    /// The previous step produced an exception
        COMPLETE        /// Service was successfully shut down
    }

    public static void initialize() {
        logger.config("Setting up shutdown process");
        db.getShutdownFuture().whenComplete((result, exception) -> logAndHandleShutdown(db));
        serviceStates.put(db, ShutdownState.RUNNING);
        dir.getShutdownFuture().whenComplete((result, exception) -> logAndHandleShutdown(dir));
        serviceStates.put(dir, ShutdownState.RUNNING);
        scan.getShutdownFuture().whenComplete((result, exception) -> logAndHandleShutdown(scan));
        serviceStates.put(scan, ShutdownState.RUNNING);
        tree.getShutdownFuture().whenComplete((result, exception) -> logAndHandleShutdown(tree));
        serviceStates.put(tree, ShutdownState.RUNNING);
        logger.debug("Event listeners for shutdown completion created");

        CompletableFuture.allOf(
                db.getShutdownFuture(),
                dir.getShutdownFuture(),
                scan.getShutdownFuture(),
                tree.getShutdownFuture()
        ).whenComplete((result, exception) -> allServicesShutDown(exception));
    }

    public static void initiateShutdown() {
        logger.info("Initiating application shutdown");
        shutdownInitiatedAt = Instant.now();
    }

    // === Private Helper Methods === \\
    // region

    private static CompletableFuture<ShutdownState> attemptScanImportShutdown() {
        scan.initiateShutdown();
        scan.unlimitedAwaitTermination(shutdownExecutor);
        return null;
    }

    // TODO: Actually allow user input
    private static boolean forceScanImportShutdown(String cause) {
        logger.info("Scan-import could not shut down normally. This will be a modal GUI at some point," +
                "but until then, the service will be forced to shut down by default.");
        logger.info("Cause for this message: " + cause);
        return true;
    }

    private static void logTimedWaitingFailure(String serviceName, String sourceMethod, Throwable exception) {
        logger.error(
                "Interrupted while waiting for " + serviceName + " to shut down. This should NEVER happen. Printing exception:",
                sourceMethod,
                ApplicationShutdown.class.getName(),
                unpackException(exception)
        );
    }

    /// Updates the state of the given `IRequiresShutdown` instance in {@link #serviceStates}.\
    /// This method is `synchronized` and can safely be accessed by any thread, its changes are immediately
    /// visible to all other threads.
    /// @param instance service whose status to update
    /// @param state new status
    private synchronized static void updateServiceState(IRequiresShutdown instance, ShutdownState state) {
        assert serviceStates.containsKey(instance) : "Unknown service class: " + instance.getClass();
        if (serviceStates.get(instance) != ShutdownState.COMPLETE) {
            logger.debug(MessageFormat.format(
                    "Updating status of {0}: {1} (OLD) -> {2} (NEW)",
                    instance.getClass(), serviceStates.get(instance), state
            ));
            serviceStates.put(instance, state);
        } else {
            logger.info("Attempted to override status of " + instance.getClass()
            + ", but status was already READY");
        }
    }

    /// Logs the shutdown state of the given `IRequiresShutdown`. Will log the unpacked
    /// exception that caused the shutdown to complete exceptionally if this occurred.\
    /// Should only be called if the passed service has actually shut down.
    /// @param instance the service whose shutdown {@link CompletableFuture} has completed
    private static void logAndHandleShutdown(IRequiresShutdown instance) {
        ShutdownState state;
        if (instance.getShutdownFuture().isCompletedExceptionally()) {
            logger.error(
                    "Unable to shut down " + instance.getClass()
                    + ". This should NEVER happen. Please report.",
                    unpackException(instance.getShutdownFuture().exceptionNow())
            );
            state = ShutdownState.EXCEPTIONAL;
        } else {
            logger.info("Successfully shut down " + instance.getClass());
            state = ShutdownState.COMPLETE;
        }
        updateServiceState(instance, state);
    }

    /// Unpacks {@link CompletionException}s by calling {@link Throwable#getCause()}
    /// until no cause was provided or the cause is something other than a `CompletionException`.
    /// @param exception an exception to unpack, usually that would be a `CompletionException`,
    ///                  but any `Throwable` works
    /// @return either the last `CompletionException` without a cause, or the first exception
    /// that is not a `CompletionException`
    private static Throwable unpackException(Throwable exception) {
        while (exception instanceof CompletionException && exception.getCause() != null) {
            exception = exception.getCause();
        }
        return exception;
    }

    private static void allServicesShutDown(Throwable exception) {
        if (exception != null) {
            logger.error(MessageFormat.format(
                            "Unable to shut down all services. Database: {0} | DirectoryHandler: {1} | " +
                                    "ScanImportService: {2} | TreeOperationScheduler: {3}",
                            serviceStates.get(db), serviceStates.get(dir), serviceStates.get(scan), serviceStates.get(tree)
            ));
            logger.error(
                    "This should NEVER happen. Please report. Printing all exceptions caught:",
                    exception
            );
        } else {
            logger.info(
                    "All services were shut down successfully. Application terminating.",
                    "initialize",
                    ApplicationShutdown.class.getName()
            );
            Platform.runLater(Platform::exit);
        }
    }
    // endregion
}
