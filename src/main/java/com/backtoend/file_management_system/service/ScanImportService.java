package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.controller.FileExplorerController;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.database.DatabaseBulkInsert;
import com.backtoend.file_management_system.database.DatabaseSelect;
import com.backtoend.file_management_system.error_handling.FeedbackMsg;
import com.backtoend.file_management_system.error_handling.OperationResult;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.logging.SourceLocation;
import com.backtoend.file_management_system.model.*;
import com.backtoend.file_management_system.util.I18n;
import com.backtoend.file_management_system.util.PreviewHandler;
import javafx.concurrent.Task;
import javafx.stage.Window;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

// TODO: way too many things:
//  - this thing can only support one active import at a time
//  - this thing does not properly deal with application shut-downs at all
//  - this thing does not seem to utilize timeout mechanics for anything either
//  This class is currently pending another rewrite. Check `ScanImportRewrite` for progress.
/// Scan-Import service class. Maintains the entire scan-import workflow.
/// Only one instance of this class should exist at a time.
/// @author Rogue049
public class ScanImportService {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(ScanImportService.class);
    /// How many times an async task may be reattempted before quitting and throwing
    private static final int UNTIL_TIMEOUT = 5;
    /// `I18n` instance
    private final I18n i = I18n.getInstance();
    /// `Database` singleton instance
    private final Database db = MainApplication.getDbInstance();
    /// `DirectoryHandler` singleton instance
    private final DirectoryHandler dirHandler = MainApplication.getDirHandler();
    /// `CompletableFuture` relevant for process shutdown. Will be completed as soon
    /// as this process can shut down.
    private final CompletableFuture<Void> shutdownCompleted = new CompletableFuture<>();
    /// Availability status; new scans can only be initiated if the status is `AVAILABLE`.
    private volatile AvailabilityStatus status = AvailabilityStatus.AVAILABLE;
    /// Counter of how many times an async task has been reattempted. If it exceeds {@link #UNTIL_TIMEOUT},
    /// the task is not attempted anymore and an error is displayed.
    private volatile int untilTimeout = 0;
    /// Whether a new scan-import can be processed; will be `false` if the process is or has shut down
    private boolean acceptingImports = true;
    /// Tracks information on the parent directory being processed
    private IItemInformation parentItem;
    /// Tracks information on the parent directory's scan location settings
    private ScanLocation settings;
    /// Tracks import mode
    private ImportMode mode;
    /// Tracks feedback messages
    private ArrayList<FeedbackMsg> feedback;
    /// Tracks what to do with the final result
    private Consumer<ScanLocation> callback;
    /// Tracks whether an import is currently ongoing; relevant for shutting down
    private CompletableFuture<Void> activeImport;
    /// Where the scan-import windows (directory chooser + import preview) should be displayed
    private Window window;

    /// Enum tracking all possible import modes:
    /// - `NEW`: this directory is not yet known to the DB
    /// - `TRANSFORM`: this directory is known as an item, but not as a scan location
    /// - `RESCAN`: this directory is already a known scan location
    /// @author Rogue049
    enum ImportMode {
        NEW,
        TRANSFORM,
        RESCAN
    }
    /// Enum tracking all possible availability states of this service:
    /// - `AVAILABLE`: this service is ready to accept new scan-import processes
    /// - `BUSY`: this service is currently busy and cannot accept new scan-import processes
    /// - `SHUTTING_DOWN`: this service is currently shutting down and unable to accept new scan-import processes
    /// - `OFFLINE`: this service has shut down completely
    /// @author Rogue049
    enum AvailabilityStatus {
        AVAILABLE,
        BUSY,
        SHUTTING_DOWN,
        OFFLINE
    }

    /// Is supposed to handle service shutdown, no idea whether that is in any way implemented anywhere else though.\
    /// The entire shutdown process has to be redone anyway.
    /// @return a CompletableFuture representing when this service has shut down
    public CompletableFuture<Void> shutdown() {
        this.acceptingImports = false;
        status = AvailabilityStatus.SHUTTING_DOWN;
        if (this.activeImport == null) {
            return CompletableFuture.completedFuture(null);
        }
        return this.activeImport;
    }

    /// Initiates a new scan-import process. I will properly comment how this works after
    /// reworking this process to be more coherent, and easier to shut down.
    /// @param window where scan-import-related windows are supposed to be shown
    /// @param callback what to do after the scan-import process concludes
    public void handleScanImport(Window window, Consumer<ScanLocation> callback) {
        // Checking if a scan is currently in progress
        if (!acceptingImports && this.status != AvailabilityStatus.AVAILABLE) {
            String logMsg = (this.status == AvailabilityStatus.BUSY) ?
                    "Unable to begin new scan-import while one is already being processed" :
                    "Unable to begin new scan-import; this service is shutting down";
            String errorKey = (this.status == AvailabilityStatus.BUSY) ?
                    "import.scan.ongoing.error" : "import.scan.ongoing.offline";
            logger.warning(logMsg);
            handleError(null, errorKey, false);
            return;
        }
        this.status = AvailabilityStatus.BUSY;
        this.activeImport = new CompletableFuture<>();
        this.untilTimeout = 0;
        this.window = window;
        this.parentItem = null;
        this.settings = null;
        this.feedback = new ArrayList<>();
        this.feedback.add(FeedbackMsg.create(
                "import.scan.ongoing.success"
        ));

        // Checking if the database is ready
        if (!this.db.ready()) {
            logger.warning("Unable to begin scan-import before the database has been initialized");
            handleError(null, "import.db.initialization.error", false);
            this.onCompletion();
            return;
        }
        this.feedback.add(FeedbackMsg.create(
                "import.db.initialization.success"
        ));

        logger.info("Initiating scan-import process");
        this.parentItem = null;
        this.mode = null;
        this.feedback = new ArrayList<>();
        this.callback = callback;

        String directory = this.openDirectoryChooser();
        if (directory == null) {
            logger.warning("Received invalid directory from the user");
            this.onCompletion();
            return;
        }
        this.feedback.add(FeedbackMsg.create(
                "import.directory.picked.success", directory
        ));

        // Fetching directory content and info
        getDirectoryInfo(directory);
    }

    // === Private Helper Methods === \\

    /// Opens a directory chooser and returns the path selected by the user.
    /// @return either the user's selection, or `null` if the process was canceled
    /// without any user input
    private String openDirectoryChooser() {
        FileExplorerController fExCon = new FileExplorerController();
        return fExCon.openDirectoryChooser(window);
    }

    /// Asynchronously fetches the content of the given directory
    /// @param path user selected path to scan
    private void getDirectoryInfo(String path) {
        logger.info("Starting directory parsing");
        feedback.add(FeedbackMsg.create(
                "import.directory.parse.initiated"
        ));
        Task<ArrayList<ScannedItem>> directoryContent = new Task<>() {
            @Override
            protected ArrayList<ScannedItem> call() throws IOException {
                // Fetching info on the parent
                parentItem = dirHandler.parseParent(path);
                logger.info(parentItem.display());
                mode = ImportMode.NEW;
                feedback.add(FeedbackMsg.create(
                        "import.directory.parse.parent.success",
                        "call",
                        "Task {directoryContent}"
                ));

                // Attempting to fetch path info from database
                try {
                    ItemRow dbParent = db.read(conn -> DatabaseSelect.getInfo((ScannedItem) parentItem, conn)).get();
                    // If this method returns null, the path does not exist in the DB yet
                    if (dbParent != null) {
                        feedback.add(FeedbackMsg.create(
                                "import.directory.parse.parent.success",
                                "call",
                                "Task {directoryContent}"
                        ));
                        logger.info(dbParent.display());
                        mode = ImportMode.TRANSFORM;
                        parentItem = ItemRow.create((ScannedItem) parentItem, dbParent.id(), dbParent.parentId());

                        // Attempting to fetch scan location
                        ScanLocation scanLocation = db.read(conn -> DatabaseSelect.getScanLocationOf(dbParent, conn)).get();
                        if (scanLocation != null) {
                            feedback.add(FeedbackMsg.create(
                                    "import.directory.parse.parent.location.success",
                                    "call",
                                    "Task {directoryContent}"
                            ));
                            logger.info(scanLocation.display());
                            mode = ImportMode.RESCAN;
                            parentItem = scanLocation;
                            settings = scanLocation;
                        }
                    }
                } catch (InterruptedException e) {
                    logger.error(
                            "Thread interrupted while processing DB read",
                            "call",
                            "Task {directoryContent}",
                            e
                    );
                    feedback.add(FeedbackMsg.create(
                            "import.interrupted.parse.parent",
                            "call",
                            "Task {directoryContent}"
                    ));
                    if (status != AvailabilityStatus.SHUTTING_DOWN) {
                        feedback.add(FeedbackMsg.create(
                                "import.shutdown.initiated",
                                "call",
                                "Task {directoryContent}"
                        ));
                        shutdown();
                    }
                    handleError(feedback, "import.interrupted", false);
                    onCompletion();
                    return null;
                } catch (ExecutionException e) {
                    logger.error(
                            "Encountered an exception while fetching information on the selected path",
                            "call",
                            "Task {directoryContent}",
                            e.getCause()
                    );
                    handleError(feedback, "import.directory.parse.error", false);
                    onCompletion();
                    return null;
                }
                feedback.add(FeedbackMsg.create(
                        "import.directory.parse.parent.all.success",
                        "call",
                        "Task {directoryContent}"
                ));

                // Attempting to parse directory content
                ArrayList<ScannedItem> children = dirHandler.parseDirectory(path);
                dirHandler.setLastDir(path);
                feedback.add(FeedbackMsg.create(
                        "import.directory.parse.children.success",
                        "call",
                        "Task {directoryContent}",
                        children.size()
                ));
                return children;
            }
        };
        directoryContent.setOnCancelled(event -> {
            feedback.add(FeedbackMsg.create(
                    "import.directory.canceled",
                    "setOnCanceled", "Task {directoryContent}"
                    ));
            logger.result(OperationResult.canceled(
                    null, feedback, new SourceLocation("Task {directoryContent}", "setOnCancelled", Thread.currentThread().getName())
            ));
            onCompletion();
        });
        directoryContent.setOnFailed(event -> {
            logger.error(
                    "Encountered an error while parsing directory:",
                    "setOnFailed",
                    "Task {directoryContent}",
                    directoryContent.getException()
            );
            handleError(feedback, "import.directory.failed", false);
            onCompletion();
        });
        directoryContent.setOnSucceeded(event -> {
            feedback.add(FeedbackMsg.create(
                    "import.directory.success",
                    "setOnSucceeded",
                    "Task {directoryContent}"
            ));
            showOverview(directoryContent.getValue());
        });
        Thread thread = new Thread(directoryContent);
        thread.setDaemon(true);
        thread.start();
    }

    // TODO: does not work with recursive scans. The user should be able to
    //  define scan location settings before scanning anything.
    /// Shows an import preview, allowing the user to go forward with the input,
    /// or reject and abort.
    /// @param list all discovered child items
    private void showOverview(ArrayList<ScannedItem> list) {
        feedback.add(FeedbackMsg.create("import.preview.initiated"));
        String suffix = mode.toString().toLowerCase();
        String title = "modal.import.preview.title." + suffix;
        String label = "modal.import.preview.label." + suffix;
        PreviewHandler preview = new PreviewHandler();
        preview.showPreview(title, label, list, settings, window);
        MainApplication.getModalEngine().queueModal(preview)
                .thenRun(() -> {
                    Boolean importStatus = preview.isAccepted();
                    ScanLocation newSettings = preview.getSettings();
                    if (importStatus == null || newSettings == null) {
                        handleError(feedback, "import.preview.error", false);
                        onCompletion();
                        return;
                    }
                    if (!importStatus) {
                        logger.info("User rejected import");
                        onCompletion();
                        return;
                    }
                    settings = newSettings;
                    // Proceeding with the bulk-import
                    dbBulkWrite(list);
                });
    }

    /// Inserts all obtained items (parent and children) into the database
    /// @param list all discovered child items
    private void dbBulkWrite(ArrayList<ScannedItem> list) {
        logger.info("Creating task for import mode: " + mode);
        DatabaseBulkInsert insert = new DatabaseBulkInsert();
        Task<OperationResult<ScanLocation>> task;
        switch (mode) {
            case TRANSFORM -> task = getTransformTask(list, insert);
            case RESCAN -> task = getRescanTask(list, insert);
            case NEW -> task = getNewInsertTask(list, insert);
            case null, default -> throw new IllegalStateException(
                    "Unknown scan-import mode: " + mode
            );
        }
        task.setOnCancelled(event -> {
            logger.warning(
                    "Bulk DB insert was canceled",
                    "dbBulkWrite {task.setOnCancelled}",
                    this.getClass().getName()
            );
            handleError(feedback, "import.insert.canceled", false);
            onCompletion();
        });
        task.setOnFailed(event -> {
            logger.error(
                    "Caught error while attempting bulk DB insert:",
                    "dbBulkWrite {task.setOnFailed}",
                    this.getClass().getName(),
                    task.getException()
            );
            handleError(feedback, "import.insert.failed", false);
            onCompletion();
        });
        task.setOnSucceeded(event -> {
            OperationResult<ScanLocation> result = task.getValue();
            feedback.addAll(result.msgs());
            if (result.isSuccess()) {
                callback.accept(task.getValue().value());
                logger.result(
                        OperationResult.success(null, feedback, new SourceLocation(this.getClass().getName(), "dbBulkWrite {task.setOnSucceeded}", Thread.currentThread().getName())),
                        "dbBulkWrite {task.setOnSuccess}",
                        this.getClass().getName()
                );
            } else {
                logger.result(
                        OperationResult.create(
                                result.status(), result.value(), feedback,
                                result.source(), result.error()
                        ),
                        "dbBulkWrite {task.setOnSuccess}",
                        this.getClass().getName()
                );
                handleError(feedback, null, null, false);
            }
            onCompletion();
        });
        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
    }

    /// Creates a Task to insert children of a newly discovered directory.
    /// @param list all discovered child items
    /// @param insert bulk-insert helper class instance
    /// @return the created Task. The task is not yet configured, and what it does on success,
    /// cancellation, and failure is not yet defined.
    private Task<OperationResult<ScanLocation>> getNewInsertTask(
            ArrayList<ScannedItem> list, DatabaseBulkInsert insert
    ) {
        return new Task<>() {
            @Override
            protected OperationResult<ScanLocation> call() {
                logger.debug(
                        "Started async task",
                        "getNewInsertTask",
                        this.getClass().getName()
                );
                return insert.insertNewSet((ScannedItem) parentItem, settings, list);
            }
        };
    }

    /// Creates a Task to insert children of known item, which is transformed into a scan location.
    /// @param list all discovered child items
    /// @param insert bulk-insert helper class instance
    /// @return the created Task. The task is not yet configured, and what it does on success,
    /// cancellation, and failure is not yet defined.
    private Task<OperationResult<ScanLocation>> getTransformTask(
            ArrayList<ScannedItem> list, DatabaseBulkInsert insert
    ) {
        return new Task<>() {
            @Override
            protected OperationResult<ScanLocation> call() {
                logger.debug(
                    "Started async task",
                    "getTransformTask",
                    this.getClass().getName()
            );
                return insert.transformItem((ItemRow) parentItem, settings, list);
            }
        };
    }

    /// Creates a Task to insert or update children of a known scan location.
    /// @param list all discovered child items
    /// @param insert bulk-insert helper class instance
    /// @return the created Task. The task is not yet configured, and what it does on success,
    /// cancellation, and failure is not yet defined.
    private Task<OperationResult<ScanLocation>> getRescanTask(
            ArrayList<ScannedItem> list, DatabaseBulkInsert insert
    ) {
        return new Task<>() {
            @Override
            protected OperationResult<ScanLocation> call() {
                logger.debug(
                    "Started async task",
                    "getRescanTask",
                    this.getClass().getName()
            );
                return insert.rescanPath((ScanLocation) parentItem, list);
            }
        };
    }

    /// Defines what to do when a scan-import process completes under any circumstances
    /// (due to a critical failure or success). Completes and clears {@link #activeImport},
    /// and updates its status.
    private void onCompletion() {
        this.activeImport.complete(null);
        this.activeImport = null;
        if (this.status == AvailabilityStatus.BUSY) {
            this.status = AvailabilityStatus.AVAILABLE;
        } else if (this.status == AvailabilityStatus.SHUTTING_DOWN) {
            this.status = AvailabilityStatus.OFFLINE;
            this.shutdownCompleted.complete(null);
        }
    }

    // Error-handling

    /// Displays an error modal via {@link com.backtoend.file_management_system.error_handling.ErrorHandler}.
    /// @param msgs a list of feedback messages to display on the modal
    /// @param header error header translation key
    /// @param body error body translation key
    /// @param isFatal `true` if the error should terminate the application, otherwise `false`
    private void handleError(ArrayList<FeedbackMsg> msgs, String header, String body, boolean isFatal) {
        logger.warning("An error was encountered and is now being handled. Printing all collected messages:");
        logger.feedback(msgs, logger::error);
        OperationResult<Void> result = OperationResult.failed(null, msgs);
        String headerText = (header != null) ? i.get(header) : null;
        String bodyText = (body != null) ? i.get(body) : null;
        MainApplication.getErrorHandler().showOperationResult(headerText, bodyText, window, result, isFatal);
    }

    /// Displays an error modal via {@link com.backtoend.file_management_system.error_handling.ErrorHandler}.
    /// @param msgs a list of feedback messages to display on the modal
    /// @param key translation key of error header and body. '.header' and '.body' will be appended
    ///            to the key before it is translated.
    /// @param isFatal `true` if the error should terminate the application, otherwise `false`
    private void handleError(ArrayList<FeedbackMsg> msgs, String key, boolean isFatal) {
        String header = key + ".header";
        String body = key + ".body";
        handleError(msgs, header, body, isFatal);
    }
}
