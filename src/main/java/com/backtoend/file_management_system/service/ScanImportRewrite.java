package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.util.I18n;
import com.backtoend.file_management_system.util.IRequiresShutdown;

import java.text.MessageFormat;
import java.time.Instant;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;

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
    // TODO: no idea what this thing is supposed to return, or how.
    @Override
    public CompletableFuture<Boolean> initiateShutdown() {
        logger.warning("Scan import service is being shut down. Awaiting pending tasks.");
        this.shutdownTimerStartedAt = Instant.now();
        switch (this.availability) {
            case BUSY:
                logger.info("Scan-import-service shutdown initiated. Pending tasks: " + this.currentTargetPaths.size());
                this.availability = AvailabilityStatus.SHUTTING_DOWN;
                this.shutdownCompleted.whenComplete((result, error) -> {
                    Instant shutdownCEnded = Instant.now();
                    logger.debug(MessageFormat.format(
                            "Scan-import-service was shut down in {0}s",
                            this.shutdownTimerStartedAt.minusSeconds(shutdownCEnded.getEpochSecond())
                    ));
                    this.availability = AvailabilityStatus.OFFLINE;
                });
                break;
            case AVAILABLE:
                logger.info("No pending tasks, going offline");
                this.availability = AvailabilityStatus.OFFLINE;
                this.shutdownCompleted.complete(null);
                break;
        }
        return null;
    }

    @Override
    public CompletableFuture<Void> awaitShutdown() { return this.shutdownCompleted; }

    // TODO: working on it :')
    @Override
    public void forceShutDown() {
        logger.warning("Scan-import-service was forced to shut down. Terminating all ongoing tasks.");
        this.availability = AvailabilityStatus.OFFLINE;
        Thread.currentThread().interrupt();
    }

    @Override
    public void setStatus(AvailabilityStatus status) {
        this.availability = status;
    }

    // === Utility Methods === \\

    // === Private Helper Methods === \\
}
