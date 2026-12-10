package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.database.DatabaseSelect;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.tree.CustomTreeItem.TreeItemStatus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import com.backtoend.file_management_system.tree.CustomTreeItem.TreeChildrenStatus;
import javafx.application.Platform;

/// Runnable executor class used to perform database fetches
/// relevant to a tree building operation
/// @author Rogue049
public class TreeOperationExecutor implements Runnable {
    /// Logger instance
    private final AppLogger logger = AppLogger.getLogger(TreeOperationExecutor.class);
    /// What operation this instance is supposed to perform
    private final TreeOperation operation;
    /// All data relevant to this operation
    private final TreeData data;
    /// A map between `TreeData` instances and their contained IDs
    private final HashMap<Integer, TreeData> treeDataMap;
    /// `Database` instance singleton
    private final Database db;
    /// This operation's UUID
    private final Consumer<UUID> uuid;

    /// Constructor. Returns a new `TreeOperationExecutor` based on all arguments.\
    /// Is capable of dealing with `data` objects where {@link ItemRow} or {@link ScanLocation} are `null`.
    /// @param operation details on the information to be performed
    /// @param data all information relevant to this operation
    /// @param uuid the operation's UUID
    public TreeOperationExecutor(TreeOperation operation, TreeData data, Consumer<UUID> uuid) {
        this.operation = operation;
        if (data != null) {
            this.data = data;
        } else {
            IItemInformation affected = operation.affectedItem();
            ScanLocation scan = (affected instanceof ScanLocation) ? (ScanLocation) affected : null;
            ItemRow item = affected.getItem();
            this.data = new TreeData(item, scan, new ArrayList<TreeData>(), null, null);
        }
        this.db = MainApplication.getDbInstance();
        this.treeDataMap = new HashMap<>();
        this.uuid = uuid;
        translateTreeData(this.data);
    }

    @Override
    public void run() {
        TreeData root;
        if (this.operation.affectedItem() == null) {
            logger.info("Processing tree-wide operation");
            root = fetchBaseItems();
        } else {
            logger.info("Processing operation affecting ID " + this.operation.affectedItem().getItem().id());
            root = fetchItemInfo(this.data);
        }
        if (root == null) {
            logger.error("Something went wrong - unable to conclude operation");
        } else {
            logger.info("Successfully concluded operation; updating overview");
            Platform.runLater(() -> { this.operation.callback().update(root, operation.uuid()); });
        }
        Platform.runLater(() -> this.uuid.accept(this.operation.uuid()));
    }

    // === Private Helper Methods === \\
    /// Performs a database fetch of all base items
    /// @return obtained `TreeData` object; everything other than `children` is `null`; `children` contains
    /// all base items. Returns `null` if the database fetch fails.
    private TreeData fetchBaseItems() {
        logger.debug("Fetching base items");
        try {
            TreeData root = new TreeData(null, null, new ArrayList<>(), null, null);
            ArrayList<ScanLocation> baseItems = db.read(DatabaseSelect::getBaseItems).get();
            logger.debug("Found " + baseItems.size() + " base items");
            baseItems.forEach(item -> {
                root.children().add(this.format(item));
            });
            return root;
        } catch (ExecutionException e) {
            logger.error("Fetching base DB items was not possible:", e.getCause());
        } catch (InterruptedException e) {
            logger.error("Thread was interrupted while fetching base items:", e);
            Thread.currentThread().interrupt();
        }
        return null;
    }

    /// Performs a database fetch of information regarding this particular item
    /// @param item what item to fetch information on
    /// @return either the created `TreeData` object, or `null` if an error was encountered.
    private TreeData fetchItemInfo(TreeData item) {
        logger.debug("Fetching info on item " + item.item().id());
        try {
            IItemInformation itemInfo = db.read(conn -> DatabaseSelect.getAllInfo(item.item().id(), conn)).get();
            return this.format(itemInfo);
        } catch (ExecutionException e) {
            logger.error("Fetching info on item " + item.item().id() + "failed:", e.getCause());
        } catch(InterruptedException e) {
            logger.error(("Thread was interrupted while fetching info on item " + item.item().id() + ":"), e);
            Thread.currentThread().interrupt();
        }
        return null;
    }

    /// Performs a database fetch of information regarding all children of this particular item
    /// @param item whose children to fetch
    /// @return either the created `ArrayList`, or `null` if an error was encountered
    private ArrayList<TreeData> fetchChildrenInfo(TreeData item) {
        logger.trace("Fetching child info for item " + item.item().id());
        try {
            ArrayList<TreeData> result = new ArrayList<>();
            ArrayList<IItemInformation> children = db.read(conn -> DatabaseSelect.getChildrenOf(item.item().id(), conn)).get();
            logger.trace("Found " + children.size() + " child items");
            children.forEach(i -> {
                TreeData newChild = this.format(i);
                if (newChild == null) {
                    logger.info("Something went wrong; unable to format child item " + i.getItem().id());
                }
                result.add(newChild);
            });
            return result;
        } catch (ExecutionException e) {
            logger.error("Fetching children of item " + item.item().id() + "failed:", e.getCause());
        } catch (InterruptedException e) {
            logger.error("Thread was interrupted while fetching children of item " + item.item().id() + ":", e);
            Thread.currentThread().interrupt();
        }
        return null;
    }

    /// Maps `TreeData` instances to their database IDs in {@link #treeDataMap}.
    /// Ignores the `ItemRow` within `item` if it is `null` (e.g. if this operation
    /// affects the entire tree and no one starting item is defined), and iterates
    /// over all children.
    /// @param item all data collected on affected items
    private void translateTreeData(TreeData item) {
        if (item.item() != null) {
            this.treeDataMap.put(item.item().id(), item);
        }
        item.children().forEach(this::translateTreeData);
    }

    /// Starting point of a recursive tree rebuild based on the target `TreeData` instance.
    /// Creates a new `TreeData` instance for the passed `itemInfo` (accepts {@link ScanLocation} or {@link ItemRow}).\
    /// If the item's ID was not known in the original `TreeData` instance, a new instance is created, and children and item
    /// status defined according to database output.\
    /// If the item's ID was known and its children are contained within the reload, its children are recursively
    /// reloaded and its children status updated to `READY`.\
    /// If the item's ID was known but the item's children are either not present or not reloaded, its children status is
    /// adjusted based on database output or left as it was; its item status remains.
    /// @param itemInfo a piece of information obtained from a database fetch
    /// @return the created `TreeData` instance, of `null` if an error was encountered.
    private TreeData format(IItemInformation itemInfo) {
        TreeData original = this.treeDataMap.get(itemInfo.getItem().id());
        ArrayList<TreeData> children;
        TreeChildrenStatus childrenStatus;
        TreeItemStatus itemStatus;
        ItemRow itemRow = itemInfo.getItem();
        ScanLocation scan = (itemInfo instanceof ScanLocation) ? (ScanLocation) itemInfo : null;
        if (original == null) {
            logger.trace("Item is newly discovered and was not previously loaded");
            children = new ArrayList<>();
            childrenStatus = (itemRow.hasChildren()) ? TreeChildrenStatus.NOT_LOADED : TreeChildrenStatus.LEAF;
            itemStatus = TreeItemStatus.READY;
        } else if (original.hasRelevantChildren()) {
            logger.trace("Item was previously loaded and required reload of its own children");
            children = fetchChildrenInfo(original);
            childrenStatus = TreeChildrenStatus.READY;
            itemStatus = original.itemStatus();
        } else {
            logger.trace("Item was previously loaded, but does not require children reload");
            children = new ArrayList<>();
            childrenStatus = (itemInfo.getItem().hasChildren()) ? TreeChildrenStatus.NOT_LOADED : original.childrenStatus();
            itemStatus = original.itemStatus();
        }
        logger.trace("Finished processing and formatting item " + itemInfo.getItem().id());
        if (children == null) {
            logger.warning("Something went wrong; child items could not be obtained");
            return null;
        }
        return new TreeData(itemRow, scan, children, itemStatus, childrenStatus);
    }
}
