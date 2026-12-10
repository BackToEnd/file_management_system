package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.util.I18n;
import com.backtoend.file_management_system.util.IRequiresShutdown;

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
    private AvailabilityStatus status;
    private final int maxOngoingScans;
    private final HashSet<String> currentTargetPaths;

    public ScanImportRewrite(int untilTimeout, int maxOngoingScans) {
        this.untilTimeout = untilTimeout;
        this.maxOngoingScans = maxOngoingScans;
        this.currentTargetPaths = new HashSet<>();
    }
    public ScanImportRewrite() {
        this(5, 5);
    }

    // === Interface Implementation === \\

    // === Utility Methods === \\

    // === Private Helper Methods === \\
}
