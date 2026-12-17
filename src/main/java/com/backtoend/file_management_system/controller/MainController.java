package com.backtoend.file_management_system.controller;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.error_handling.ErrorHandler;
import com.backtoend.file_management_system.error_handling.OperationResult;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.service.ScanImportService;
import com.backtoend.file_management_system.tree.TreeOperationScheduler;
import com.backtoend.file_management_system.util.I18n;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.stage.Window;

import java.io.IOException;
import java.sql.SQLException;
import java.text.MessageFormat;
import java.util.function.Consumer;

/// Main controller class. Handles user interactions with main application elements,
/// initiates relevant processes, maintains all other base UI controllers.
/// @author Rogue049
public class MainController {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(MainController.class);
    /// How many times the shutdown may be re-attempted before considering the shutdown
    /// failed
    private static final int PREVENT_SOFTLOCK = 20;
    /// `ErrorHandler` singleton instance
    private final ErrorHandler errors = MainApplication.getErrorHandler();
    /// `I18n` instance
    private final I18n i = I18n.getInstance();
    /// `ScanImportService` instance
    private final ScanImportService scanImport;
    private static OverviewController staticOverview;

    // region FXML elements
    /// {@link OverviewController} instance
    @FXML
    private OverviewController overviewController;
    /// Pressing this button initiates a scan-import process
    @FXML
    private Button browseBtn;
    /// Pressing this button terminates the application
    @FXML
    private Button killBtn;
    @FXML
    private Button errorBtn;
    // endregion

    // TODO: Replace scan-import constructor with MainApplication getter
    /// Constructor. Creates a new `MainController` instance and configures all required attributes.
    public MainController() {
        this.scanImport = new ScanImportService();
        // Initialization things
        try {
            MainApplication.getDbInstance().initAsync()
                            .thenAccept(operationResult -> Platform.runLater(() -> databaseInitialized(operationResult)));
            logger.info("Attempting to initialize DB");
        } catch (IOException e) {
            logger.error("Unable to create or access DB directory:", e);
        }
    }

    public TreeOperationScheduler getTreeOperationScheduler() {
        return this.overviewController.scheduler();
    }

    /// Initialization of this controller. Creates string bindings for
    /// all main UI elements.
    @FXML
    private void initialize() {
        logger.info("Initiating main application interface");
        browseBtn.textProperty().bind(i.bind("main.buttons.browse"));
        killBtn.textProperty().bind(i.bind("main.buttons.kill"));
        errorBtn.textProperty().bind(i.bind("main.buttons.error"));
        MainController.staticOverview = this.overviewController;
    }

    /// Initiate the scan-import process.
    /// @param event event created by the import button being pressed
    /// @see ScanImportService#handleScanImport(Window, Consumer)
    @FXML
    private void onChooseDirectory(ActionEvent event) {
        logger.info("Initiating scan-import sequence");
        Window window = ((Button) event.getSource()).getScene().getWindow();
        scanImport.handleScanImport(window, this::updateAfterImport);
    }

    /// Updates the overview tree after a scan-import process concludes
    /// @param scanLocation scan location obtained through the scan-import process
    private void updateAfterImport(ScanLocation scanLocation) {
        logger.info("Updating overview tree with ID: " + scanLocation.getItem().id());
        this.overviewController.updateAfterScanImport(scanLocation);
    }

    // TODO: Make sure this method works with any ongoing background processes
    /// Shut down the application
    @FXML
    private void onExit() {
        MainApplication.shutDown();
    }

    /// Shows a test error to verify the error modal works
    /// @see ErrorHandler
    @FXML
    private void showTestError() {
        try {
            throw new RuntimeException("Test exception thrown");
        } catch (RuntimeException e) {
            try {
                throw new RuntimeException("Caught text exception", e);
            } catch (RuntimeException ex) {
                try {
                    throw new RuntimeException("Added suppressed exception");
                } catch (RuntimeException exception) {
                    ex.addSuppressed(exception);
                    logger.error("Test exception thrown:", ex);
                    ErrorHandler showThis = new ErrorHandler();
                    showThis.showError(null, null, errorBtn.getScene().getWindow(), false);
                    MainApplication.getModalEngine().queueModal(showThis)
                            .thenRun(MainApplication::shutDown);
                }
            }
        }
    }

    /// Deals with an `OperationResult` obtained from a process.\
    /// If the operation status is `FAILED`, the error is treated as fatal and the application is terminated.
    /// @param result `OperationResult` to be handled
    private void databaseInitialized(OperationResult<?> result) {
        logger.result(
                result,
                "handleOperationResult",
                this.getClass().getName()
        );
        if (result.isFailed()) {
            errors.showOperationResult(
                    killBtn.getScene().getWindow(), result
            );
        } else if (result.isSuccess()) {
            MainApplication.getDbInstance().setReady();
            this.overviewController.enableOverview();
        }
    }
}
