package com.backtoend.file_management_system.controller;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.model.ScannedItem;
import com.backtoend.file_management_system.util.I18n;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.awt.*;
import java.util.ArrayList;

/// Controller class implementing {@link IModalController}.\
/// The modal controller associated with {@link com.backtoend.file_management_system.util.PreviewHandler}.
/// @author Rogue049
public class ImportController implements IModalController {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(ImportController.class);
    /// {@link I18n} instance
    private final I18n i = I18n.getInstance();
    /// Default settings for a newly obtained {@link ScanLocation}.
    private final ScanLocation DEFAULT_SETTINGS = new ScanLocation(
            null, 1, IItemInformation.UpdateMode.MANUAL,
            IItemInformation.ScanSource.USER_INPUT, 0, IItemInformation.ItemStatus.ACTIVE
    );
    @FXML
    private Label tableLabel;
    @FXML
    private Button buttonImport;
    @FXML
    private Button buttonCancel;
    @FXML
    private TabPane tabPane;
    @FXML
    private Tab previewTab;
    @FXML
    private Tab settingsTab;
    private Slider scanDepth;
    private ChoiceBox<String> updateMode;
    private ChoiceBox<String> scanSource;
    private Slider generation;
    private ChoiceBox<String> status;

    /// Stores whether the user wants to proceed with the import (`true`)
    /// or abort it (`false`).
    private boolean accepted = false;
    /// Stores information on the {@link ScanLocation} created for a scanned
    /// directory.
    private ScanLocation settings;

    @FXML
    private void initialize() {
        tableLabel.setText(i.get("modal.import.preview.label"));
        buttonImport.setText(i.get("modal.import.preview.button.import"));
        buttonCancel.setText(i.get("modal.import.preview.button.cancel"));
        previewTab.setText(i.get("modal.import.preview.tabs.preview"));
        settingsTab.setText(i.get("modal.import.preview.tabs.settings"));
    }

    /// Should be called after the import preview is shown and user input was
    /// received
    /// @return `true` if the user wants to proceed with the import, `false`
    /// otherwise.
    public boolean isAccepted() {
        return this.accepted;
    }

    /// Should be called after the import preview is shown and the user input was received.
    /// @return the selected {@link ScanLocation} settings
    public ScanLocation getSettings() {
        return (this.settings != null) ? this.settings : this.DEFAULT_SETTINGS;
    }

    public void defineSettings(ScanLocation settings) {
        this.tabPane.getTabs().remove(this.previewTab);
        this.setSettings(settings);
    }

    /// Configures the list of scanned items displayed on the modal.
    /// If the list is `null`, a placeholder label will be
    /// shown instead.
    /// @param list list of scanned items
    public void setList(ArrayList<ScannedItem> list) {
        TableView<ScannedItem> table = new TableView<>();
        TableColumn<ScannedItem, String> nameCol = new TableColumn<>();
        nameCol.textProperty().bind(i.bind("modal.import.preview.table.header.name"));
        nameCol.setCellValueFactory(cellData ->
                new ReadOnlyStringWrapper(cellData.getValue().name()));
        TableColumn<ScannedItem, String> typeCol = new TableColumn<>();
        typeCol.textProperty().bind(i.bind("modal.import.preview.table.header.type"));
        typeCol.setCellValueFactory(cellData ->
                new ReadOnlyStringWrapper(cellData.getValue().fileType()));
        table.getColumns().addAll(nameCol, typeCol);
        if (list == null || list.isEmpty()) {
            table.setPlaceholder(
                    new Label(i.get("modal.import.preview.table.placeholder"))
            );
            return;
        }
        table.setItems(FXCollections.observableArrayList(list));
        previewTab.setContent(table);
    }

    /// Configures the {@link ScanLocation} settings to adopt. Call this method even if no scan location
    /// exists, passing `null` as an argument, otherwise the settings tab will be empty.
    /// @param settings scan location settings
    public void setSettings(ScanLocation settings) {
        this.settings = (settings == null) ? this.DEFAULT_SETTINGS : settings;
        this.loadSettingsScreen();
    }

    /// Shortcut to configure both displayed items and {@link ScanLocation} settings through one method.
    /// Both parameters can be `null`.
    /// @param list list of items to display
    /// @param settings scan location settings
    public void setAll(ArrayList<ScannedItem> list, ScanLocation settings) {
        setList(list);
        setSettings(settings);
    }

    /// Changes the text displayed in the preview label.\
    /// Note that `text` is treated as a String text, not a translation key.
    /// @param text new label text
    public void setLabel(String text) {
        this.tableLabel.setText(text);
    }

    // === Private Helper Methods === \\
    /// Closes the stage
    private void close() {
        Stage stage = (Stage) tabPane.getScene().getWindow();
        stage.close();
    }

    @FXML
    protected void handleImport() {
        this.accepted = true;
        this.settings = new ScanLocation(
                null, (int) this.scanDepth.getValue(),
                IItemInformation.UpdateMode.valueOf(this.updateMode.getValue()),
                IItemInformation.ScanSource.valueOf(this.scanSource.getValue()),
                (int) this.generation.getValue(),
                IItemInformation.ItemStatus.valueOf(this.status.getValue())
        );
        logger.trace("Updated scan location settings: " + this.settings.display());
        close();
    }

    @FXML
    protected void cancelImport() {
        close();
    }

    // === Private Helper Methods === \\
    /// Prepares the modal's settings screen by providing all input fields
    private void loadSettingsScreen() {
        ScanLocation settings = this.getSettings();
        VBox container = new VBox();
        container.setPadding(new Insets(15));
        container.setSpacing(15);
        // int scan depth
        this.scanDepth = new Slider();
        this.scanDepth.setMin(0);
        this.scanDepth.setMax(15);
        this.scanDepth.setValue(settings.scanDepth());
        this.scanDepth.setShowTickLabels(true);
        this.scanDepth.setShowTickMarks(true);
        this.scanDepth.setMajorTickUnit(5);
        this.scanDepth.setMinorTickCount(1);
        this.scanDepth.setBlockIncrement(10);
        Label depthLabel = new Label(i.get("modal.import.settings.depth"));
        depthLabel.setTooltip(new Tooltip(i.get("modal.import.settings.depth.tooltip")));
        // chice update mode
        this.updateMode = new ChoiceBox<>(FXCollections.observableArrayList(
                IItemInformation.UpdateMode.MANUAL.toString(),
                IItemInformation.UpdateMode.AUTOMATIC.toString()
        ));
        this.updateMode.setValue(settings.updateMode().toString());
        Label modeLabel = new Label(i.get("modal.import.settings.update"));
        modeLabel.setTooltip(new Tooltip(i.get("modal.import.settings.update.tooltip")));
        // choice scan source (disabled?)
        this.scanSource = new ChoiceBox<>(FXCollections.observableArrayList(
                IItemInformation.ScanSource.USER_INPUT.toString(),
                IItemInformation.ScanSource.RECURSIVE.toString(),
                IItemInformation.ScanSource.USER_UPDATE.toString()
        ));
        this.scanSource.setValue(settings.scanSource().toString());
        this.scanSource.setDisable(true);
        Label sourceLabel = new Label(i.get("modal.import.settings.source"));
        sourceLabel.setTooltip(new Tooltip(i.get("modal.import.settings.source.tooltip")));
        // int generation
        this.generation = new Slider();
        this.generation.setMin(0);
        this.generation.setMax(15);
        this.generation.setValue(settings.generation());
        this.generation.setShowTickLabels(true);
        this.generation.setShowTickMarks(true);
        this.generation.setMajorTickUnit(5);
        this.generation.setMinorTickCount(1);
        this.generation.setBlockIncrement(10);
        Label generationLabel = new Label(i.get("modal.import.settings.generation"));
        generationLabel.setTooltip(new Tooltip("modal.import.settings.generation.tooltip"));
        // choice status
        this.status = new ChoiceBox<>(FXCollections.observableArrayList(
                IItemInformation.ItemStatus.ACTIVE.toString(),
                IItemInformation.ItemStatus.DISABLED.toString(),
                IItemInformation.ItemStatus.NOT_FOUND.toString()
        ));
        this.status.setDisable(true);
        this.status.setValue(settings.status().toString());
        Label statusLabel = new Label(i.get("modal.import.settings.status"));
        statusLabel.setTooltip(new Tooltip(i.get("modal.import.settings.status.tooltip")));
        // Attaching everything
        container.getChildren().addAll(
                new HBox(10, depthLabel, this.scanDepth),
                new HBox(10, modeLabel, this.updateMode),
                new HBox(10, sourceLabel, this.scanSource),
                new HBox(10, generationLabel, this.generation),
                new HBox(10, statusLabel, this.status)
        );
        this.settingsTab.setContent(container);
    }
}