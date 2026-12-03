package com.backtoend.file_management_system.database;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.error_handling.FeedbackMsg;
import com.backtoend.file_management_system.error_handling.OperationResult;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.model.ScannedItem;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/// Database bulk insertion helper class, primarily used by
/// {@link com.backtoend.file_management_system.service.ScanImportService}.
/// @author Rogue049
public class DatabaseBulkInsert {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(DatabaseBulkInsert.class);

    /// List of feedback messages collected during this instance's lifecycle
    private final ArrayList<FeedbackMsg> feedback;
    /// `Database` instance singleton
    private final Database db;

    /// Constructor. Defines the {@link #feedback} field and fetches the {@link Database}
    /// instance singleton from {@link MainApplication}.
    public DatabaseBulkInsert() {
        this.feedback = new ArrayList<>();
        this.db = MainApplication.getDbInstance();
    }

    /// Inserts a new data set after scanning and importing a previously unknown directory. Properly
    /// matches the new directory and its content with already discovered items to attach child directories scanned
    /// before their parent once their parent was scanned.
    /// @param parent information about the scanned parent directory
    /// @param settings scan location settings for the parent directory
    /// @param list all scanned child items
    /// @return an `OperationResult` with status, obtained scan location of the parent directory, and feedback
    /// messages
    public OperationResult<ScanLocation> insertNewSet(
            ScannedItem parent, ScanLocation settings, ArrayList<ScannedItem> list
    ) {
        logger.info("Beginning asynchronously inserting new set");
        HashMap<String, Integer> descendants;
        try {
            descendants = db.read(conn -> DatabaseSelect.reverseEngineerParents(parent.path(), conn)).get();

        } catch (InterruptedException e) {
            logger.error("Read task was interrupted:", e);
            feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.interrupted"));
            Thread.currentThread().interrupt();
            return OperationResult.canceled(null, feedback, e);
        } catch (ExecutionException e) {
            logger.error("Read task threw:", e.getCause());
            feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.exception"));
            return OperationResult.failed(null, feedback, e.getCause());
        }
        feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.success", descendants.size()));

        try {
            int obtainedId = db.writeWithTransaction(conn -> {
                int parentId = DatabaseInsert.insertChildOf(null, parent, conn);
                logger.info(
                        "Obtained parent ID: " + parentId,
                        "insertNewSet {db.writeWithTransaction}",
                        this.getClass().getName()
                );
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.parent.id.success",
                        "insertNewSet {db.writeWithTransaction}",
                        this.getClass().getName(),
                        parentId
                ));
                DatabaseInsert.createScanLocation(parentId, settings, conn);
                logger.info(
                        "Inserted scan location",
                        "insertNewSet {db.writeWithTransaction}",
                        this.getClass().getName()
                );
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.parent.scan.success",
                        "insertNewSet {db.writeWithTransaction}",
                        this.getClass().getName()
                ));
                DatabaseInsert.insertChildrenOf(parentId, list, descendants, conn);
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.children.success",
                        "insertNewSet {db.writeWithTransaction}",
                        this.getClass().getName()
                ));
                logger.info(
                        "Inserted child items",
                        "insertNewSet {db.writeWithTransaction}",
                        this.getClass().getName()
                );
                return parentId;
            }).get();
            feedback.add(FeedbackMsg.create(
                    "database.insert.bulk.transaction.success"
            ));
            IItemInformation result = db.read(conn -> DatabaseSelect.getAllInfo(obtainedId, conn)).get();
            assert result instanceof ScanLocation : "Newly inserted item does not exist as scan location";
            return OperationResult.success((ScanLocation) result, feedback);
        } catch (InterruptedException e) {
            logger.error("Write task was interrupted:", e);
            feedback.add(FeedbackMsg.create("database.insert.bulk.children.interrupted"));
            Thread.currentThread().interrupt();
            return OperationResult.canceled(null, feedback, e);
        } catch (ExecutionException e) {
            logger.error("Write task threw:", e.getCause());
            feedback.add(FeedbackMsg.create("database.insert.bulk.children.exception"));
            return OperationResult.failed(null, feedback, e.getCause());
        }
    }

    /// Transforms an existing item into a scan location and bulk-inserts all its children. Properly
    /// matches all newly scanned children with already discovered items to attach child directories scanned
    /// after this one was transformed to this parent item.
    /// @param parent database information of the parent directory
    /// @param settings scan location settings for the parent directory
    /// @param list all scanned child items
    /// @return an `OperationResult` with status, obtained scan location of the parent directory, and feedback
    /// messages
    public OperationResult<ScanLocation> transformItem(
            ItemRow parent, ScanLocation settings, ArrayList<ScannedItem> list
    ) {
        HashMap<String, Integer> descendants;
       try {
           descendants = db.read(conn -> DatabaseSelect.reverseEngineerParents(parent.path(), conn)).get();
       } catch (InterruptedException e) {
           feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.interrupted"));
           Thread.currentThread().interrupt();
           return OperationResult.canceled(null, feedback, e);
       } catch (ExecutionException e) {
           feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.exception"));
           return OperationResult.failed(null, feedback, e.getCause());
       }
       feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.success", descendants.size()));

        try {
            db.writeWithTransaction(conn -> {
                DatabaseInsert.updateItem(parent, conn);
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.parent.update.success"
                ));
                DatabaseInsert.createScanLocation(parent.id(), settings, conn);
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.parent.scan.success",
                        "transformItem {db.writeWithTransaction}",
                        this.getClass().getName()
                ));
                DatabaseInsert.insertChildrenOf(parent.id(), list, descendants, conn);
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.children.success",
                        "transformItem {db.writeWithTransaction}",
                        this.getClass().getName()
                ));
                return null;
            }).get();
            feedback.add(FeedbackMsg.create(
                    "database.insert.bulk.transaction.success"
            ));
            return OperationResult.success(settings.mergeItemRow(parent), feedback);
        } catch (InterruptedException e) {
            feedback.add(FeedbackMsg.create("database.insert.bulk.children.interrupted"));
            Thread.currentThread().interrupt();
            return OperationResult.canceled(null, feedback, e);
        } catch (ExecutionException e) {
            feedback.add(FeedbackMsg.create("database.insert.bulk.children.exception"));
            return OperationResult.failed(null, feedback, e.getCause());
        }
    }

    /// Updates an existing scan location and bulk-updating all its children, inserting new children and
    /// marking missing children as disabled. Also deals with existing items now being descendants of this
    /// directory.
    /// @param parent database information for the parent directory and scan location
    /// @param list all scanned child items
    /// @return an `OperationResult` with status, updated scan location of the parent directory, and feedback
    /// messages.
    public OperationResult<ScanLocation> rescanPath(
            ScanLocation parent, ArrayList<ScannedItem> list
    ) {
        HashMap<String, Integer> potentialDescendants;
        HashMap<String, Integer> dbDescendants;
        try {
            potentialDescendants = db.read(conn -> DatabaseSelect.reverseEngineerParents(parent.item().path(), conn)).get();
            dbDescendants = db.read(conn -> DatabaseSelect.getDescendantInfo(parent.item().id(), conn)).get();
        } catch (InterruptedException e) {
            feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.interrupted"));
            Thread.currentThread().interrupt();
            return OperationResult.canceled(null, feedback, e);
        } catch (ExecutionException e) {
            feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.exception"));
            return OperationResult.failed(null, feedback, e.getCause());
        }
        feedback.add(FeedbackMsg.create("database.insert.bulk.descendants.all.success", potentialDescendants.size(), dbDescendants.size()));
        try {
            db.writeWithTransaction(conn -> {
                DatabaseInsert.updateScanLocation(parent, conn);
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.parent.scan.update.success",
                        "rescanPath {db.writeWithTransaction}",
                        this.getClass().getName(),
                        parent.item().id()
                ));
                DatabaseInsert.updateItems(
                        parent.item().id(), list, potentialDescendants, dbDescendants, conn
                );
                feedback.add(FeedbackMsg.create(
                        "database.insert.bulk.children.update.success",
                        "rescanPath {db.writeWithTransaction}",
                        this.getClass().getName()
                ));
                return null;
            }).get();
            return OperationResult.success(parent, feedback);
        } catch (InterruptedException e) {
            feedback.add(FeedbackMsg.create("database.insert.bulk.children.interrupted"));
            Thread.currentThread().interrupt();
            return OperationResult.canceled(null, feedback, e);
        } catch (ExecutionException e) {
            feedback.add(FeedbackMsg.create("database.insert.bulk.children.exception"));
            return OperationResult.failed(null, feedback, e.getCause());
        }
    }
}
