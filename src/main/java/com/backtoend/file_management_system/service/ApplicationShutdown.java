package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.tree.TreeOperationScheduler;
import com.backtoend.file_management_system.util.IRequiresShutdown;
import javafx.application.Platform;

import java.text.MessageFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Objects;
import java.util.concurrent.*;

/// Helper class providing various methods to handle application shutdown
/// @author Rogue049
public class ApplicationShutdown {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(ApplicationShutdown.class);
    /// `Database` singleton
    private static final Database db = MainApplication.getDbInstance();
    /// `DirectoryHandler` singleton
    private static final DirectoryHandler dir = MainApplication.getDirHandler();
    /// `ScanImportService` singleton
    private static final ScanImportRewrite scan = MainApplication.getScanImport();
    /// `TreeOperationScheduler` singleton
    private static final TreeOperationScheduler tree = MainApplication.getTreeOperationScheduler();
    /// Shutdown executer through which blocking operations are executed during application shutdown
    private static final ExecutorService shutdownExecutor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("shutdown-worker-", 1).factory()
    );
    /// Tracks at which point the application shutdown was initiated; mostly relevant for profiling
    private static Instant shutdownInitiatedAt = null;
    /// Maps `IRequiresShutdown` services to their states. Should NEVER be mutated via
    /// `serviceStates.put()`, always use {@link #updateServiceState(IRequiresShutdown, ShutdownState)}
    private static final HashMap<IRequiresShutdown, ShutdownState> serviceStates = new HashMap<>();

    /// This class should not be instantiated
    private ApplicationShutdown() { }

    /// Enum tracking all possible shutdown states a service can have
    /// @author Rogue049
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

    /// Prepares this class to handle application shutdown by registering all relevant listeners
    /// for {@link CompletableFuture} completions. This method does not initiate application shutdown.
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

    /// Attempts to shut down all services requiring shutdown, terminating this application if
    /// all services shut down successfully
    public static void initiateShutdown() {
        logger.info("Initiating application shutdown");
        shutdownInitiatedAt = Instant.now();
        CompletableFuture<ShutdownState> scanImportShutdown = attemptScanImportShutdown();
        CompletableFuture<ShutdownState> treeShutdown = shutdownMinorService(tree);
        CompletableFuture.allOf(scanImportShutdown, treeShutdown)
                .handle((result, exception) -> {
                    if (exception != null) {
                        logger.error(
                                "Unable to finalize shutdown process. Printing unpacked exception:",
                                "initiateShutdown",
                                ApplicationShutdown.class.getName(),
                                exception
                        );
                    }
                    return null;
                });
    }

    // === Private Helper Methods === \\
    // region

    /// Attempts to shut down {@link ScanImportRewrite} by first putting it into shutdown mode, then
    /// awaiting its termination for the duration of its shutdown timeout. If it has not terminated by
    /// then, the user may choose to wait longer or force a shut-down. If `ScanImportService` shuts down
    /// or a shutdown is forced, all dependencies are shut down.
    /// @return a `CompletableFuture` containing the final shutdown state of `ScanImportService`
    private static CompletableFuture<ShutdownState> attemptScanImportShutdown() {
        scan.initiateShutdown();
        scan.unlimitedAwaitTermination(shutdownExecutor);
        return CompletableFuture.supplyAsync(() -> {
            if (scan.isTerminated()) {
                return ShutdownState.COMPLETE;
            }
            try {
                updateServiceState(scan, ShutdownState.TIMED_WAITING);
                return scan.timedAwaitTermination() ? ShutdownState.COMPLETE : ShutdownState.TIMED_FAILED;
            } catch (InterruptedException e) {
                logger.warning(
                        "Interrupted while attempting to shut down scan-import service",
                        "attemptScanImportShutdown {supplyAsync-1}",
                        ApplicationShutdown.class.getName()
                );
                Thread.currentThread().interrupt();
                throw new CompletionException(e);
            }
        }, shutdownExecutor)
                .handle((result, exception) -> {
                    if (exception != null) {
                        logger.error(
                                "Unable to await shutdown of scan-import service",
                                "attemptScanImportShutdown {handle-1}",
                                ApplicationShutdown.class.getName(),
                                exception
                        );
                        return scan.isTerminated() ? ShutdownState.COMPLETE : ShutdownState.EXCEPTIONAL;
                    }
                    return Objects.requireNonNullElseGet(
                            result,
                            () -> scan.isTerminated() ? ShutdownState.COMPLETE : ShutdownState.TIMED_FAILED
                    );
                })
                .thenApplyAsync(result -> {
                    if (scan.isTerminated()) {
                        return null;
                    }
                    try {
                        return userRequestsForcedShutdown();
                    } catch (InterruptedException e) {
                        logger.warning(
                                "Interrupted while awaiting user input",
                                "attemptScanImportShutdown {thenApplyAsync-1}",
                                ApplicationShutdown.class.getName()
                        );
                        Thread.currentThread().interrupt();
                        throw new CompletionException(e);
                    }
                }, shutdownExecutor)
                .handle((result, exception) -> {
                    if (exception != null) {
                        logger.error(
                                "Unable to wait for user input; detaulting to forcing a shut-down",
                                "attemptScanImportShutdown {handle-2}",
                                ApplicationShutdown.class.getName(),
                                exception
                        );
                        return true;
                    }
                    return result;
                })
                .thenComposeAsync((result) -> {
                    if (result != null && !result) {
                        return attemptScanImportShutdown();
                    }
                    return shutdownScanImportDependencies();
                }, shutdownExecutor)
                .handle((result, exception) -> {
                    if (scan.isTerminated()) {
                        return ShutdownState.COMPLETE;
                    }
                    if (exception != null) {
                        logger.error(
                                "Something went wrong while either reattempting the scan-import shutdown, " +
                                        "trying to force it, or trying to shut down dependencies",
                                "attemptingScanImportShutdown {handle-3}",
                                ApplicationShutdown.class.getName(),
                                exception
                        );
                        return ShutdownState.EXCEPTIONAL;
                    }
                    logger.warning(
                            "Scan-import could not be shut down by any means. Something is horribly wrong.",
                            "attemptingScanImportShutdown {handle-3}",
                            ApplicationShutdown.class.getName()
                    );
                    return ShutdownState.FORCING_FAILED;
                });
    }

    /// Gives the user the option to either continue waiting for {@link ScanImportRewrite} to shut
    /// down, or force a shutdown immediately
    /// @return `true` if the user demands a forced shutdown, `false` if the user wants to wait
    /// @throws InterruptedException if the calling thread was interrupted while awaiting
    /// user input
    private static boolean userRequestsForcedShutdown() throws InterruptedException {
        logger.info(
                "This message will eventually be replaced with a modal interface." +
                        "For now, this method will always be returning TRUE."
        );
        return true;
    }

    /// Attempts to shut down {@link Database} and {@link DirectoryHandler} by calling {@link #shutdownMinorService(IRequiresShutdown)}
    /// on both of them.
    /// @return a `CompletableFuture` containing NOT the final shutdown states of `DirectoryHandler` and/or `Database`,
    /// but {@link ScanImportRewrite}. Failures to shut down `Database` and/or `DirectoryHandler` are handled
    /// either via {@link #shutdownMinorService(IRequiresShutdown)} or {@link #allServicesShutDown(Throwable)}
    private static CompletableFuture<ShutdownState> shutdownScanImportDependencies() {
        CompletableFuture<ShutdownState> dbShutdown = shutdownMinorService(db);
        CompletableFuture<ShutdownState> dirShutdown = shutdownMinorService(dir);
        return CompletableFuture.allOf(dbShutdown, dirShutdown)
                .handle((result, exception) -> {
                    // The thrown exception is actually completely irrelevant;
                    // it's been printed to the logs already.
                    // The CompletableFuture returned by this method must contain a result of datatype
                    // ShutdownState though, so .handle() has to be used, not .apply()
                    return (scan.isTerminated()) ? ShutdownState.COMPLETE : ShutdownState.EXCEPTIONAL;
                });
    }

    /// Attempts to shut down the provided minor service by first putting it into shutdown mode, then
    /// awaiting its termination for the duration of its shutdown timeout. If it has not terminated by
    /// then, termination is forced.
    /// @param instance any service that requires to be shut down
    /// @return a `CompletableFuture` containing the final shutdown state of the provided service
    private static CompletableFuture<ShutdownState> shutdownMinorService(IRequiresShutdown instance) {
        instance.initiateShutdown();
        instance.unlimitedAwaitTermination(shutdownExecutor);
        return CompletableFuture.supplyAsync(() -> {
            if (instance.isTerminated()) {
                return ShutdownState.COMPLETE;
            } try {
                updateServiceState(instance, ShutdownState.TIMED_WAITING);
                return instance.timedAwaitTermination() ? ShutdownState.COMPLETE : ShutdownState.TIMED_FAILED;
            } catch (InterruptedException e) {
                logger.warning(
                        "Interrupted while attempting to shut down " + instance.getClass(),
                        "shutdownMinorService {supplyAsync-1}",
                        ApplicationShutdown.class.getName()
                );
                Thread.currentThread().interrupt();
                throw new CompletionException(e);
            }
        }, shutdownExecutor)
                .handle((result, exception) -> {
                    if (exception != null) {
                        logger.error(
                                "Unable to await shutdown of service " + instance.getClass(),
                                "shutdownMinorService {handle-1}",
                                ApplicationShutdown.class.getName(),
                                exception
                        );
                        return instance.isTerminated() ? ShutdownState.COMPLETE : ShutdownState.EXCEPTIONAL;
                    }
                    return Objects.requireNonNullElseGet(
                            result,
                            () -> (instance.isTerminated() ? ShutdownState.COMPLETE : ShutdownState.TIMED_FAILED)
                            );
                    })
                .thenApplyAsync(result -> {
                    if (instance.isTerminated()) {
                        return ShutdownState.COMPLETE;
                    }
                    updateServiceState(instance, ShutdownState.FORCING);
                    instance.forceShutdown();
                    try {
                        return instance.timedAwaitTermination() ? ShutdownState.COMPLETE : ShutdownState.FORCING_FAILED;
                    } catch (InterruptedException e) {
                        logger.error(
                                "Interrupted while forcing " + instance.getClass() + " to shut down",
                                "shutdownMinorService {thenApplyAsync-1}",
                                ApplicationShutdown.class.getName(),
                                e
                        );
                        Thread.currentThread().interrupt();
                        throw new CompletionException(e);
                    }
                }, shutdownExecutor)
                .handle((result, exception) -> {
                    if (instance.isTerminated()) {
                        return ShutdownState.COMPLETE;
                    }
                    if (exception != null) {
                        logger.error(
                                "Unable to await forced shutdown of service " + instance.getClass()
                                + ". Printing exception if one was thrown",
                                "shutdownMinorService {handle-2}",
                                ApplicationShutdown.class.getName(),
                                exception
                        );
                    }
                    logger.warning(
                            "Service " + instance.getClass().getName() + " repeatedly timed out while shutting down." +
                                    "This should NEVER happen. Please report.",
                            "shutdownMinorService {handle-2}",
                            ApplicationShutdown.class.getName()
                    );
                    return Objects.requireNonNullElseGet(
                            result,
                            () -> ShutdownState.FORCING_FAILED
                    );
                });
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

    /// This method is automatically called as soon as all services have shut down. If they have done
    /// so exceptionally, the exception will be logged and an error displayed to the user (not yet implemented),
    /// otherwise the application is terminated via {@link Platform#exit()}.
    /// @param exception an exception obtained by the {@link CompletableFuture} representing the completion
    ///                  of all shutdown processes if any of them completes exceptionally. This should never happen.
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
            shutdownExecutor.shutdown();
            if (!shutdownExecutor.isTerminated()) {
                logger.warning("Shutdown executor failed to be shut down.");
            }
            if (shutdownInitiatedAt == null) {
                logger.info("Successfully shut down all services. Terminating.");
            }
            Instant current = Instant.now();
            Duration duration = Duration.between(shutdownInitiatedAt, current);
            logger.info(MessageFormat.format(
                    "Shut down all services in {0} seconds. Terminating.",
                    duration.toMillis() / 1000.0
                    )
            );
            Platform.runLater(Platform::exit);
        }
    }
    // endregion
}
