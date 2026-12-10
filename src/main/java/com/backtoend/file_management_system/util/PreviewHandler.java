package com.backtoend.file_management_system.util;

import com.backtoend.file_management_system.controller.IShowModal;
import com.backtoend.file_management_system.controller.ImportController;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.model.ScannedItem;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;

/// General helper class that deals with displaying import preview modals.\
/// Provides methods to interact with {@link ImportController}.
/// @author Rogue049
public class PreviewHandler implements IShowModal {
    /// Logger instance
    private final static AppLogger logger = AppLogger.getLogger(PreviewHandler.class);
    /// I18n instance for translations
    private final I18n i = I18n.getInstance();

    /// The window title of the preview modal; defaults to `modal.import.preview.title.default`
    private String modalTitle = "modal.import.preview.title.default";
    /// The window modality of the preview modal; is always {@link Modality#WINDOW_MODAL}
    private final Modality modality = Modality.WINDOW_MODAL;
    /// The name of the FXML file associated with {@link ImportController}; `import-overview.fxml`
    private final String fxmlFile = "import-overview.fxml";
    /// Window where the preview modal should be displayed
    private Window owner;
    /// Whether this modal is currently available or busy
    private boolean isAvailable;
    /// {@link FXMLLoader} instance
    private FXMLLoader fxml;
    /// Root element loaded by the {@link FXMLLoader}
    private Parent root;
    /// `ImportController` instance loaded by {@link FXMLLoader}
    private ImportController controller;
    /// Tracks whether the user approved or rejected the import
    private Boolean isAccepted;
    /// Tracks scan location settings defined by the user
    private ScanLocation settings;
    /// Stores the prepared modal until shown by {@link #showModal(CompletableFuture, Runnable)}
    private Stage preparedStage;

    /// Constructor. Sets {@link #isAvailable} to `true`.
    public PreviewHandler() { this.isAvailable = true; }

    // region Implementing interface
    @Override
    public String getTitle() { return i.get(this.modalTitle); }
    @Override
    public Window getOwner() { return this.owner; }
    @Override
    public Modality getModality() { return this.modality; }
    @Override
    public String getFxmlFile() { return this.fxmlFile; }
    @Override
    public FXMLLoader getFxmlLoader() { return this.fxml; }
    @Override
    public String getModalName() { return "import_preview"; }
    @Override
    public boolean respectsQueue() { return true; }
    @Override
    public boolean acceptsOwnDuplicate() { return false; }
    @Override
    public void showModal(CompletableFuture<Void> completion, Runnable showNext) {
        logger.debug("Calling showAndWait");
        this.preparedStage.showAndWait();
        this.isAccepted = controller.isAccepted();
        this.settings = controller.getSettings();
        completion.complete(null);
        showNext.run();
    }
    // endregion

    /// Displays an import preview based on all provided parameters. This method should only be called on the FX thread.
    /// @param title translation key of the window title
    /// @param label String text of the preview label
    /// @param list a list of scanned items to be displayed on the preview
    /// @param settings a nullable collection of scan location settings
    /// @param owner window on which the preview should be displayed
    /// @throws AssertionError if this method is called on a thread that is not the FX thread
    public void showPreview(String title, String label, ArrayList<ScannedItem> list, ScanLocation settings, Window owner) {
        if (!this.isAvailable) {
            logger.warning("Unable to display two previews at the same time");
            return;
        }
        assert Platform.isFxApplicationThread() : "showPreview() must be called on the FX thread";
        try {
            this.isAccepted = null;
            this.settings = null;
            this.owner = owner;
            this.isAvailable = false;
            if (title != null) { this.modalTitle = title; }
            this.fxml = loadFxml();
            this.root = getRoot();
            this.controller = (ImportController) getController();
            if (label != null) { this.controller.setLabel(label); }
            controller.setAll(list, settings);
            this.preparedStage = setStage(this.root);
        } catch (IOException e) {
            logger.error("Unable to read FXML file:", e);
        }
    }

    /// Displays an import preview based on all provided parameters. This method should only be called on the FX thread.\
    /// Uses the default scan location settings specified by {@link #settings}
    /// @param title translation key of the window title
    /// @param label String text of the preview label
    /// @param list a list of scanned items to be displayed on the preview
    /// @param owner window on which the preview should be displayed
    /// @throws AssertionError if this method is called on a thread that is not the FX thread
    public void showPreview(String title, String label, ArrayList<ScannedItem> list, Window owner) {
        showPreview(title, label, list, null, owner);
    }

    /// Displays an import preview based on all provided parameters. This method should only be called on the FX thread.\
    /// Uses the default label specified by {@link ImportController}
    /// @param title translation key of the window title
    /// @param list a list of scanned items to be displayed on the preview
    /// @param settings a nullable collection of scan location settings
    /// @param owner window on which the preview should be displayed
    /// @throws AssertionError if this method is called on a thread that is not the FX thread
    public void showPreview(String title, ArrayList<ScannedItem> list, ScanLocation settings, Window owner) {
        showPreview(title, null, list, settings, owner);
    }

    /// Displays an import preview based on all provided parameters. This method should only be called on the FX thread.\
    /// Uses the default scan location settings specified by {@link #settings}, and the default label
    /// specified by {@link ImportController}
    /// @param title translation key of the window title
    /// @param list a list of scanned items to be displayed on the preview
    /// @param owner window on which the preview should be displayed
    /// @throws AssertionError if this method is called on a thread that is not the FX thread
    public void showPreview(String title, ArrayList<ScannedItem> list, Window owner) {
        showPreview(title, null, list, null, owner);
    }

    /// Checks whether the user accepted or rejected the import.
    /// @return `true` if the user accepted, otherwise `false`
    public Boolean isAccepted() {
        return this.isAccepted;
    }

    /// Fetches the selected scan location settings
    /// @return scan location settings
    public ScanLocation getSettings() {
        return this.settings;
    }
}
