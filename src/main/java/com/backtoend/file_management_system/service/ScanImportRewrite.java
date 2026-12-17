package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.util.I18n;
import com.backtoend.file_management_system.util.IRequiresShutdown;
import javafx.application.Platform;

import java.text.MessageFormat;
import java.time.Instant;
import java.util.HashSet;
import java.util.concurrent.*;

/// Scan-Import service class. Maintains scan-import workflows.
/// Only one instance of this class should exist at a time.\
/// @author Rogue049
public class ScanImportRewrite implements IRequiresShutdown {
    private static final AppLogger logger = AppLogger.getLogger(ScanImportRewrite.class);
    private final int untilTimeout;
    private final I18n i = I18n.getInstance();
    private final Database db = MainApplication.getDbInstance();
    private final DirectoryHandler dirHandler = MainApplication.getDirHandler();
    private final CompletableFuture<Void> shutdownCompleted = new CompletableFuture<>();
    private AvailabilityStatus availability;
    private final int maxOngoingScans;
    private final HashSet<String> currentTargetPaths;
    private Instant shutdownTimerStartedAt;
    private final ExecutorService scanImportExecutor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("shutdown-worker-", 1).factory()
    );

    public ScanImportRewrite(int untilTimeout, int maxOngoingScans) {
        this.untilTimeout = untilTimeout;
        this.maxOngoingScans = maxOngoingScans;
        this.currentTargetPaths = new HashSet<>();
        markTerminated();
    }
    public ScanImportRewrite() {
        this(5, 5);
    }

    // === Interface Implementation === \\
    // region
    @Override
    public void setStatus(AvailabilityStatus status) {
        this.availability = status;
    }

    @Override
    public CompletableFuture<Void> getShutdownFuture() {
        return this.shutdownCompleted;
    }

    @Override
    public void initiateShutdown() {
        logger.info("Scan-import service shutdown requested");
        this.scanImportExecutor.shutdown();
        this.availability = AvailabilityStatus.SHUTTING_DOWN;
    }

    @Override
    public boolean timedAwaitTermination() throws InterruptedException {
        boolean terminated = this.scanImportExecutor.awaitTermination(this.untilTimeout, TimeUnit.SECONDS);
        logger.info("Scan-import executor: " + ((terminated) ? "terminated" : "running"));
        if (terminated) {
            this.shutdownCompleted.complete(null);
        }
        return terminated;
    }

    @Override
    public void unlimitedAwaitTermination(ExecutorService executor) {
        CompletableFuture.supplyAsync(() -> {
            try {
                awaitExecutorTermination(scanImportExecutor);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CompletionException(e);
            }
            return null;
        }, executor)
                .whenCompleteAsync((result, error) -> {
                    if (error == null) {
                        shutdownCompleted.complete(null);
                    }
                }, Platform::runLater);
    }

    @Override
    public AvailabilityStatus getAvailability() {
        return this.availability;
    }

    @Override
    public void forceShutdown() {
        logger.warning("Scan-import shutdown was forced. Terminating all ongoing operations immediately.");
        this.scanImportExecutor.shutdownNow();
    }

    @Override
    public int getShutdownTimeout() {
        return this.untilTimeout;
    }

    @Override
    public boolean isTerminated() {
        boolean isTerminated = this.scanImportExecutor.isTerminated();
        if (isTerminated) {
            this.shutdownCompleted.complete(null);
        }
        return isTerminated;
    }
    // endregion
    // === Utility Methods === \\

    // === Private Helper Methods === \\
}
